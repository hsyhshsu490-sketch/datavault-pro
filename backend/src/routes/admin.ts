import crypto from 'node:crypto';
import { DatabaseSync } from 'node:sqlite';
import { Router } from 'express';
import { AppConfig } from '../config.js';
import { getPlatformRates, setPlatformRates } from '../db.js';
import { realtimeHub } from '../services/realtime.js';
import { PlatformRates } from '../utils/financial.js';
import { generateToken } from '../utils/security.js';
import {
  getAllRegularUsers,
  getUserById,
  requireAdmin,
  sanitizeUser,
} from './helpers.js';

interface WithdrawalRow {
  id: string;
  user_id: string;
  rail: string;
  gross_amount: number;
  tds_amount: number;
  net_amount: number;
  status: string;
  utr_number: string | null;
}

export function createAdminRouter(
  db: DatabaseSync,
  config: AppConfig,
): Router {
  const router = Router();
  const adminOnly = requireAdmin(db, config);

  router.post('/login', (req, res) => {
    const secret = String(req.body?.adminSecret ?? '');
    const a = Buffer.from(secret);
    const b = Buffer.from(config.adminSecret);
    if (a.length === 0 || a.length !== b.length || !crypto.timingSafeEqual(a, b)) {
      res.status(401).json({ error: 'Invalid Admin Secret Key' });
      return;
    }

    const token = generateToken('adm');
    db.prepare('INSERT INTO admin_sessions (token, created_at) VALUES (?, ?)').run(
      token,
      new Date().toISOString(),
    );
    res.json({ token });
  });

  // Real-time Server-Sent Events stream for GitHub Web Admin Console
  router.get('/events', adminOnly, (_req, res) => {
    realtimeHub.subscribeAdmin(res);
  });

  router.get('/overview', adminOnly, (_req, res) => {
    const totals = db
      .prepare(
        `SELECT
          COUNT(*) as totalUsers,
          COALESCE(SUM(total_gb_sold), 0) as totalGbSold,
          COALESCE(SUM(total_earned_inr), 0) as totalUserEarnings,
          COALESCE(SUM(total_withdrawn_inr), 0) as totalWithdrawnInr,
          COALESCE(SUM(tds_deducted_inr), 0) as totalTdsDeducted
         FROM users WHERE role = 'user'`,
      )
      .get() as Record<string, number>;

    const pendingCountRow = db
      .prepare(
        `SELECT COUNT(*) as cnt, COALESCE(SUM(gross_amount), 0) as amount
         FROM withdrawals WHERE status IN ('pending', 'processing')`,
      )
      .get() as { cnt: number; amount: number };

    const settledRow = db
      .prepare(
        `SELECT COALESCE(SUM(net_amount), 0) as settledAmount
         FROM withdrawals WHERE status = 'settled'`,
      )
      .get() as { settledAmount: number };

    const withdrawals = db
      .prepare(
        `SELECT w.*, u.name as user_name, u.phone as user_phone, u.kyc_status as user_kyc_status
         FROM withdrawals w
         JOIN users u ON u.id = w.user_id
         ORDER BY
           CASE WHEN w.status = 'pending' THEN 0 WHEN w.status = 'processing' THEN 1 ELSE 2 END,
           w.created_at DESC
         LIMIT 100`,
      )
      .all();

    const users = getAllRegularUsers(db).map(sanitizeUser);

    const recentBandwidth = db
      .prepare(
        `SELECT b.*, u.name as user_name, u.phone as user_phone
         FROM bandwidth_logs b
         JOIN users u ON u.id = b.user_id
         ORDER BY b.created_at DESC
         LIMIT 30`,
      )
      .all();

    const fraudAlerts = db
      .prepare(
        `SELECT f.*, u.name as user_name, u.phone as user_phone
         FROM fraud_alerts f
         JOIN users u ON u.id = f.user_id
         ORDER BY f.resolved ASC, f.created_at DESC
         LIMIT 50`,
      )
      .all();

    res.json({
      stats: {
        ...totals,
        totalSettledOut: settledRow.settledAmount,
        pendingPayoutCount: pendingCountRow.cnt,
        pendingPayoutAmount: pendingCountRow.amount,
      },
      rates: getPlatformRates(db),
      withdrawals,
      users,
      recentBandwidth,
      fraudAlerts,
    });
  });

  router.post('/withdrawals/:id/approve', adminOnly, (req, res) => {
    const wdId = String(req.params.id);
    const wd = db
      .prepare('SELECT * FROM withdrawals WHERE id = ?')
      .get(wdId) as unknown as WithdrawalRow | undefined;
    if (!wd) {
      res.status(404).json({ error: 'Withdrawal not found' });
      return;
    }
    if (wd.status === 'settled') {
      res.json({ withdrawal: wd });
      return;
    }
    if (wd.status === 'rejected' || wd.status === 'reversed') {
      res.status(400).json({ error: `Cannot approve a ${wd.status} withdrawal` });
      return;
    }

    const suppliedUtr = String(req.body?.utrNumber ?? '').trim().toUpperCase();
    const finalUtr = suppliedUtr || (wd.utr_number ?? '');
    if (finalUtr.length < 6) {
      res.status(400).json({
        error: 'Real bank/UPI UTR reference number (6+ chars) is required to mark settled',
      });
      return;
    }

    const now = new Date().toISOString();
    db.prepare(
      `UPDATE withdrawals
       SET status = 'settled', utr_number = ?, updated_at = ?
       WHERE id = ?`,
    ).run(finalUtr, now, wd.id);

    const updated = db
      .prepare('SELECT * FROM withdrawals WHERE id = ?')
      .get(wd.id);
    const user = sanitizeUser(getUserById(db, wd.user_id)!);

    realtimeHub.broadcastUser(wd.user_id, 'withdrawal_updated', {
      withdrawal: updated,
      user,
    });
    realtimeHub.broadcastAdmin('withdrawal_updated', { withdrawal: updated });

    res.json({ withdrawal: updated });
  });

  router.post('/withdrawals/:id/reject', adminOnly, (req, res) => {
    const wdId = String(req.params.id);
    const reason = String(req.body?.reason ?? '').trim();
    if (reason.length < 3) {
      res.status(400).json({ error: 'Rejection reason is required' });
      return;
    }

    const wd = db
      .prepare('SELECT * FROM withdrawals WHERE id = ?')
      .get(wdId) as unknown as WithdrawalRow | undefined;

    if (!wd) {
      res.status(404).json({ error: 'Withdrawal not found' });
      return;
    }
    if (wd.status === 'rejected' || wd.status === 'reversed') {
      res.json({ withdrawal: wd });
      return;
    }
    if (wd.status === 'settled') {
      res.status(400).json({ error: 'Cannot reject an already settled withdrawal' });
      return;
    }

    const now = new Date().toISOString();
    db.exec('BEGIN IMMEDIATE');
    try {
      db.prepare(
        `UPDATE users
         SET balance_inr = ROUND(balance_inr + ?, 2),
             total_withdrawn_inr = ROUND(MAX(0, total_withdrawn_inr - ?), 2),
             ytd_withdrawn_inr = ROUND(MAX(0, ytd_withdrawn_inr - ?), 2),
             tds_deducted_inr = ROUND(MAX(0, tds_deducted_inr - ?), 2)
         WHERE id = ?`,
      ).run(
        wd.gross_amount,
        wd.net_amount,
        wd.gross_amount,
        wd.tds_amount,
        wd.user_id,
      );

      db.prepare(
        `UPDATE withdrawals
         SET status = 'rejected', rejection_reason = ?, updated_at = ?
         WHERE id = ?`,
      ).run(reason, now, wd.id);

      db.exec('COMMIT');
    } catch (err) {
      db.exec('ROLLBACK');
      throw err;
    }

    const updated = db
      .prepare('SELECT * FROM withdrawals WHERE id = ?')
      .get(wd.id);
    const user = sanitizeUser(getUserById(db, wd.user_id)!);

    realtimeHub.broadcastUser(wd.user_id, 'withdrawal_updated', {
      withdrawal: updated,
      user,
    });
    realtimeHub.broadcastAdmin('withdrawal_updated', { withdrawal: updated });

    res.json({ withdrawal: updated, refundedAmount: wd.gross_amount });
  });

  router.put('/rates', adminOnly, (req, res) => {
    const current = getPlatformRates(db);
    const body = req.body ?? {};
    const nextRates: PlatformRates = {
      baseRatePerGb: positiveOr(body.baseRatePerGb, current.baseRatePerGb),
      wifiBonusFactor: positiveOr(body.wifiBonusFactor, current.wifiBonusFactor),
      cellularBonusFactor: positiveOr(
        body.cellularBonusFactor,
        current.cellularBonusFactor,
      ),
      minUpiWithdrawal: positiveOr(
        body.minUpiWithdrawal,
        current.minUpiWithdrawal,
      ),
      minBankWithdrawal: positiveOr(
        body.minBankWithdrawal,
        current.minBankWithdrawal,
      ),
      upiFee: nonNegativeOr(body.upiFee, current.upiFee),
      impsBaseFee: nonNegativeOr(body.impsBaseFee, current.impsBaseFee),
      neftFee: nonNegativeOr(body.neftFee, current.neftFee),
      tdsRatePercent: nonNegativeOr(body.tdsRatePercent, current.tdsRatePercent),
      tdsThresholdAnnual: positiveOr(
        body.tdsThresholdAnnual,
        current.tdsThresholdAnnual,
      ),
      referralPercent: nonNegativeOr(body.referralPercent, current.referralPercent),
    };

    setPlatformRates(db, nextRates);
    realtimeHub.broadcastAllUsers('rates_updated', { rates: nextRates });
    realtimeHub.broadcastAdmin('rates_updated', { rates: nextRates });
    res.json({ rates: nextRates });
  });

  router.post('/kyc/:userId/decision', adminOnly, (req, res) => {
    const userId = String(req.params.userId);
    const decision = req.body?.decision === 'approve' ? 'verified' : 'rejected';
    const result = db
      .prepare('UPDATE users SET kyc_status = ? WHERE id = ?')
      .run(decision, userId);
    if (result.changes === 0) {
      res.status(404).json({ error: 'User not found' });
      return;
    }
    const updated = sanitizeUser(getUserById(db, userId)!);
    realtimeHub.broadcastUser(userId, 'kyc_updated', { user: updated });
    realtimeHub.broadcastAdmin('user_updated', { user: updated });
    res.json({ user: updated });
  });

  router.post('/users/:userId/freeze', adminOnly, (req, res) => {
    const userId = String(req.params.userId);
    const frozen = req.body?.frozen ? 1 : 0;
    const result = db
      .prepare('UPDATE users SET is_frozen = ? WHERE id = ?')
      .run(frozen, userId);
    if (result.changes === 0) {
      res.status(404).json({ error: 'User not found' });
      return;
    }
    const updated = sanitizeUser(getUserById(db, userId)!);
    realtimeHub.broadcastUser(userId, 'account_status_updated', { user: updated });
    realtimeHub.broadcastAdmin('user_updated', { user: updated });
    res.json({ user: updated });
  });

  router.post('/fraud/:alertId/resolve', adminOnly, (req, res) => {
    const alertId = String(req.params.alertId);
    const result = db
      .prepare('UPDATE fraud_alerts SET resolved = 1 WHERE id = ?')
      .run(alertId);
    if (result.changes === 0) {
      res.status(404).json({ error: 'Fraud alert not found' });
      return;
    }
    realtimeHub.broadcastAdmin('fraud_resolved', { alertId });
    res.json({ ok: true });
  });

  return router;
}

function positiveOr(val: unknown, fallback: number): number {
  const n = Number(val);
  return Number.isFinite(n) && n > 0 ? n : fallback;
}

function nonNegativeOr(val: unknown, fallback: number): number {
  const n = Number(val);
  return Number.isFinite(n) && n >= 0 ? n : fallback;
}
