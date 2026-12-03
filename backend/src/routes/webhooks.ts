import { DatabaseSync } from 'node:sqlite';
import { Router } from 'express';
import { AppConfig } from '../config.js';
import { realtimeHub } from '../services/realtime.js';
import { verifyHmacSignature } from '../utils/security.js';
import { getUserById, sanitizeUser } from './helpers.js';

interface WithdrawalWebhookRow {
  id: string;
  user_id: string;
  gross_amount: number;
  tds_amount: number;
  net_amount: number;
  status: string;
}

export function createWebhooksRouter(
  db: DatabaseSync,
  config: AppConfig,
): Router {
  const router = Router();

  router.post('/payout', (req, res) => {
    const signature = String(
      req.headers['x-razorpay-signature'] ??
        req.headers['x-webhook-signature'] ??
        '',
    );
    const secret =
      config.razorpayxWebhookSecret ||
      config.cashfreeWebhookSecret ||
      config.adminSecret;

    const rawBody = JSON.stringify(req.body ?? {});
    if (!verifyHmacSignature(rawBody, signature, secret)) {
      res.status(401).json({ error: 'Invalid webhook HMAC signature' });
      return;
    }

    const withdrawalId = String(req.body?.withdrawalId ?? '');
    const event = String(req.body?.event ?? '');
    const utrNumber = req.body?.utrNumber ? String(req.body.utrNumber) : null;

    const wd = db
      .prepare('SELECT * FROM withdrawals WHERE id = ?')
      .get(withdrawalId) as unknown as WithdrawalWebhookRow | undefined;

    if (!wd) {
      res.status(404).json({ error: 'Withdrawal not found' });
      return;
    }

    const now = new Date().toISOString();
    if (event === 'payout.processed') {
      db.prepare(
        `UPDATE withdrawals
         SET status = 'settled', utr_number = COALESCE(?, utr_number), updated_at = ?
         WHERE id = ?`,
      ).run(utrNumber, now, wd.id);
    } else if (
      (event === 'payout.failed' || event === 'payout.reversed') &&
      wd.status !== 'reversed' &&
      wd.status !== 'rejected'
    ) {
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
           SET status = 'reversed', rejection_reason = ?, updated_at = ?
           WHERE id = ?`,
        ).run(
          String(req.body?.reason ?? 'Bank payout reversed by NPCI'),
          now,
          wd.id,
        );
        db.exec('COMMIT');
      } catch (err) {
        db.exec('ROLLBACK');
        throw err;
      }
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

    res.json({ ok: true });
  });

  return router;
}
