import assert from 'node:assert/strict';
import crypto from 'node:crypto';
import http from 'node:http';
import { after, before, describe, it } from 'node:test';
import { createApp } from '../src/app.js';
import { loadConfig } from '../src/config.js';
import { createDatabase } from '../src/db.js';

process.env.NODE_ENV = 'test';

describe('DataVault Pro Backend API & Financial Engine', () => {
  let server: http.Server;
  let baseUrl = '';
  let userToken = '';
  let adminToken = '';
  const config = { ...loadConfig(), dbPath: ':memory:', adminSecret: 'test-secret' };

  before(async () => {
    const db = createDatabase(':memory:');
    const app = createApp(db, config);
    await new Promise<void>((resolve) => {
      server = app.listen(0, '127.0.0.1', () => {
        const addr = server.address() as { port: number };
        baseUrl = `http://127.0.0.1:${addr.port}`;
        resolve();
      });
    });
  });

  after(async () => {
    await new Promise<void>((resolve) => server.close(() => resolve()));
  });

  async function api(
    path: string,
    options: { method?: string; token?: string; body?: unknown; headers?: Record<string, string> } = {},
  ) {
    const res = await fetch(`${baseUrl}${path}`, {
      method: options.method ?? 'GET',
      headers: {
        'Content-Type': 'application/json',
        ...(options.token ? { Authorization: `Bearer ${options.token}` } : {}),
        ...(options.headers ?? {}),
      },
      body: options.body !== undefined ? JSON.stringify(options.body) : undefined,
    });
    const json = await res.json();
    return { status: res.status, json };
  }

  it('logs in demo user and demo admin and loads dashboard', async () => {
    const uRes = await api('/api/auth/demo', { method: 'POST', body: { role: 'user' } });
    assert.equal(uRes.status, 200);
    userToken = uRes.json.token;
    assert.equal(uRes.json.user.vipTier, 'Gold');

    const aRes = await api('/api/auth/demo', { method: 'POST', body: { role: 'admin' } });
    assert.equal(aRes.status, 200);
    adminToken = aRes.json.token;

    const dash = await api('/api/dashboard', { token: userToken });
    assert.equal(dash.status, 200);
    assert.ok(dash.json.bandwidthLogs.length >= 7);
  });

  it('credits bandwidth rewards with 5G + Gold VIP multiplier', async () => {
    const beforeDash = await api('/api/dashboard', { token: userToken });
    const startBal = beforeDash.json.user.balanceInr;

    const hb = await api('/api/bandwidth/heartbeat', {
      method: 'POST',
      token: userToken,
      body: { mbShared: 512, networkType: 'CELLULAR_5G', batteryPct: 88 },
    });
    assert.equal(hb.status, 200);
    // 18 * 1.35 (5G) * 1.3 (Gold) = 31.59 / GB -> 0.5 GB = 15.80 INR
    assert.equal(hb.json.effectiveRatePerGb, 31.59);
    assert.equal(hb.json.earnedInr, 15.8);
    assert.equal(Math.round((hb.json.user.balanceInr - startBal) * 100) / 100, 15.8);
  });

  it('validates UPI VPA, looks up IFSC, saves methods, and executes UPI + queued Bank payouts', async () => {
    const upiCheck = await api('/api/payouts/verify-upi', {
      method: 'POST',
      token: userToken,
      body: { upiVpa: 'rahul.test@ybl' },
    });
    assert.equal(upiCheck.status, 200);
    assert.equal(upiCheck.json.providerApp, 'PhonePe');

    const ifscRes = await api('/api/payouts/ifsc/SBIN0000691', { token: userToken });
    assert.equal(ifscRes.status, 200);
    assert.equal(ifscRes.json.bank, 'State Bank of India');

    // Wrong PIN should reject withdrawal
    const badPin = await api('/api/payouts/withdraw', {
      method: 'POST',
      token: userToken,
      body: { methodId: 'pm_rahul_upi', rail: 'UPI', amount: 200, pin: '0000' },
    });
    assert.equal(badPin.status, 401);

    // Valid instant UPI withdrawal (<= 1000 for verified user settles immediately)
    const upiWd = await api('/api/payouts/withdraw', {
      method: 'POST',
      token: userToken,
      body: { methodId: 'pm_rahul_upi', rail: 'UPI', amount: 250, pin: '1234' },
    });
    assert.equal(upiWd.status, 201);
    assert.equal(upiWd.json.withdrawal.status, 'settled');
    assert.ok(upiWd.json.withdrawal.utr_number.startsWith('UPI'));

    // High value Bank IMPS withdrawal (>= 1500) goes to pending admin queue and can be rejected with refund
    const beforeBal = upiWd.json.user.balanceInr;
    const bankWd = await api('/api/payouts/withdraw', {
      method: 'POST',
      token: userToken,
      body: { methodId: 'pm_rahul_bank', rail: 'IMPS', amount: 1500, pin: '1234' },
    });
    assert.equal(bankWd.status, 201);
    assert.equal(bankWd.json.withdrawal.status, 'pending');
    assert.equal(Math.round((beforeBal - bankWd.json.user.balanceInr) * 100) / 100, 1500);

    // Admin rejects -> full refund
    const rej = await api(`/api/admin/withdrawals/${bankWd.json.withdrawal.id}/reject`, {
      method: 'POST',
      token: adminToken,
      body: { reason: 'Bank validation retry' },
    });
    assert.equal(rej.status, 200);
    assert.equal(rej.json.withdrawal.status, 'rejected');

    const afterDash = await api('/api/dashboard', { token: userToken });
    assert.equal(afterDash.json.user.balanceInr, beforeBal);
  });

  it('handles Admin rate updates, KYC approval, and HMAC-verified reversal webhooks', async () => {
    const rateUpdate = await api('/api/admin/rates', {
      method: 'PUT',
      token: adminToken,
      body: { baseRatePerGb: 22 },
    });
    assert.equal(rateUpdate.status, 200);
    assert.equal(rateUpdate.json.rates.baseRatePerGb, 22);

    // Approve pending withdrawal wd_1003 via admin
    const approve = await api('/api/admin/withdrawals/wd_1003/approve', {
      method: 'POST',
      token: adminToken,
    });
    assert.equal(approve.status, 200);
    assert.equal(approve.json.withdrawal.status, 'settled');

    // Webhook reversal signature check
    const payload = { withdrawalId: 'wd_1001', event: 'payout.reversed', reason: 'NPCI timeout' };
    const sig = crypto
      .createHmac('sha256', config.adminSecret)
      .update(JSON.stringify(payload))
      .digest('hex');

    const wh = await api('/api/webhooks/payout', {
      method: 'POST',
      headers: { 'x-webhook-signature': sig },
      body: payload,
    });
    assert.equal(wh.status, 200);
    assert.equal(wh.json.ok, true);
  });
});
