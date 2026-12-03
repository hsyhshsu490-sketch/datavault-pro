import assert from 'node:assert/strict';
import crypto from 'node:crypto';
import http from 'node:http';
import { after, before, describe, it } from 'node:test';
import { createApp } from '../src/app.js';
import { loadConfig } from '../src/config.js';
import { createDatabase } from '../src/db.js';
import { realtimeHub } from '../src/services/realtime.js';

describe('DataVault Pro Real-Time Backend API (Zero Fake Data)', () => {
  let server: http.Server;
  let baseUrl = '';
  let userToken = '';
  let adminToken = '';
  const config = {
    ...loadConfig(),
    dbPath: ':memory:',
    adminSecret: 'test-admin-secret-999',
    payoutGatewayMode: 'manual' as const,
  };

  const mockIfscFetch = async (url: string) => {
    if (url.endsWith('/SBIN0000691')) {
      return new Response(
        JSON.stringify({
          BANK: 'State Bank of India',
          BRANCH: 'New Delhi Main Branch',
          ADDRESS: '11 Sansad Marg',
          CITY: 'New Delhi',
          STATE: 'Delhi',
          IMPS: true,
          NEFT: true,
          RTGS: true,
          UPI: true,
        }),
        { status: 200, headers: { 'Content-Type': 'application/json' } },
      );
    }
    return new Response('Not Found', { status: 404 });
  };

  before(async () => {
    const db = createDatabase(':memory:');
    const app = createApp(db, config, mockIfscFetch);
    await new Promise<void>((resolve) => {
      server = app.listen(0, '127.0.0.1', () => {
        const addr = server.address() as { port: number };
        baseUrl = `http://127.0.0.1:${addr.port}`;
        resolve();
      });
    });
  });

  after(async () => {
    realtimeHub.closeAll();
    await new Promise<void>((resolve) => server.close(() => resolve()));
  });

  async function api(
    path: string,
    options: {
      method?: string;
      token?: string;
      body?: unknown;
      headers?: Record<string, string>;
    } = {},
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

  it('starts completely empty and registers a real user at zero balance', async () => {
    const adminLogin = await api('/api/admin/login', {
      method: 'POST',
      body: { adminSecret: config.adminSecret },
    });
    assert.equal(adminLogin.status, 200);
    adminToken = adminLogin.json.token;

    const initialOverview = await api('/api/admin/overview', { token: adminToken });
    assert.equal(initialOverview.status, 200);
    assert.equal(initialOverview.json.stats.totalUsers, 0);
    assert.equal(initialOverview.json.withdrawals.length, 0);

    const reg = await api('/api/auth/register', {
      method: 'POST',
      body: {
        phone: '+919900112233',
        name: 'Aarav Sharma',
        email: 'aarav@example.com',
        password: 'Password@123',
        pin: '4589',
      },
    });
    assert.equal(reg.status, 201);
    userToken = reg.json.token;
    assert.equal(reg.json.user.balanceInr, 0);
    assert.equal(reg.json.user.totalGbSold, 0);
    assert.equal(reg.json.user.vipTier, 'Bronze');
  });

  it('credits real bandwidth heartbeats and verifies SSE real-time stream', async () => {
    const sseController = new AbortController();
    const sseRes = await fetch(`${baseUrl}/api/admin/events?token=${adminToken}`, {
      signal: sseController.signal,
    });
    assert.equal(sseRes.status, 200);
    const reader = sseRes.body!.getReader();

    // Read initial connected frame
    const firstChunk = await reader.read();
    const firstText = new TextDecoder().decode(firstChunk.value);
    assert.ok(firstText.includes('event: connected'));

    // Record 5120 MB (5 GB) on 5G network -> 5 * (18 * 1.35 * 1.0) = 121.50 INR
    const hb = await api('/api/bandwidth/heartbeat', {
      method: 'POST',
      token: userToken,
      body: { mbShared: 5120, networkType: 'CELLULAR_5G', batteryPct: 92 },
    });
    assert.equal(hb.status, 200);
    assert.equal(hb.json.effectiveRatePerGb, 24.3);
    assert.equal(hb.json.earnedInr, 121.5);

    const eventChunk = await reader.read();
    const eventText = new TextDecoder().decode(eventChunk.value);
    assert.ok(eventText.includes('event: bandwidth_recorded'));

    sseController.abort();
  });

  it('verifies UPI syntax, resolves real IFSC via fetch, queues withdrawals, and settles with real UTR', async () => {
    const upiCheck = await api('/api/payouts/verify-upi', {
      method: 'POST',
      token: userToken,
      body: { upiVpa: 'aarav@okicici' },
    });
    assert.equal(upiCheck.status, 200);
    assert.equal(upiCheck.json.providerApp, 'Google Pay');
    assert.equal(upiCheck.json.verificationSource, 'syntax_and_npci_handle');

    const ifscRes = await api('/api/payouts/ifsc/SBIN0000691', { token: userToken });
    assert.equal(ifscRes.status, 200);
    assert.equal(ifscRes.json.bank, 'State Bank of India');

    const ifscMissing = await api('/api/payouts/ifsc/SBIN0999999', { token: userToken });
    assert.equal(ifscMissing.status, 404);

    const saveUpi = await api('/api/payouts/methods', {
      method: 'POST',
      token: userToken,
      body: {
        type: 'UPI',
        upiVpa: 'aarav@okicici',
        accountHolderName: 'AARAV SHARMA',
        isPrimary: true,
      },
    });
    assert.equal(saveUpi.status, 201);
    const upiMethodId = saveUpi.json.method.id;

    // Wrong PIN fails
    const badPin = await api('/api/payouts/withdraw', {
      method: 'POST',
      token: userToken,
      body: { methodId: upiMethodId, rail: 'UPI', amount: 60, pin: '1234' },
    });
    assert.equal(badPin.status, 401);

    // Valid withdrawal enters real pending queue (no fake UTR fabricated)
    const wd = await api('/api/payouts/withdraw', {
      method: 'POST',
      token: userToken,
      body: { methodId: upiMethodId, rail: 'UPI', amount: 60, pin: '4589' },
    });
    assert.equal(wd.status, 201);
    assert.equal(wd.json.withdrawal.status, 'pending');
    assert.equal(wd.json.withdrawal.utr_number, null);

    // Admin approve requires real UTR
    const missingUtr = await api(
      `/api/admin/withdrawals/${wd.json.withdrawal.id}/approve`,
      { method: 'POST', token: adminToken, body: {} },
    );
    assert.equal(missingUtr.status, 400);

    const settled = await api(
      `/api/admin/withdrawals/${wd.json.withdrawal.id}/approve`,
      {
        method: 'POST',
        token: adminToken,
        body: { utrNumber: '433819204812' },
      },
    );
    assert.equal(settled.status, 200);
    assert.equal(settled.json.withdrawal.status, 'settled');
    assert.equal(settled.json.withdrawal.utr_number, '433819204812');

    // Reversal webhook restores balance
    const payload = {
      withdrawalId: wd.json.withdrawal.id,
      event: 'payout.reversed',
      reason: 'NPCI reversal',
    };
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

    const dash = await api('/api/dashboard', { token: userToken });
    assert.equal(dash.json.user.balanceInr, 121.5);
  });
});
