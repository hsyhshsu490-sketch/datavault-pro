import { DatabaseSync } from 'node:sqlite';
import { Router } from 'express';
import { getPlatformRates } from '../db.js';
import { realtimeHub } from '../services/realtime.js';
import {
  calculateBandwidthReward,
  roundMoney,
  VIP_TIERS,
} from '../utils/financial.js';
import { generateToken, hashSecret, verifySecret } from '../utils/security.js';
import {
  AuthedRequest,
  getUserById,
  requireAuth,
  sanitizeUser,
} from './helpers.js';

export function createUserRouter(db: DatabaseSync): Router {
  const router = Router();
  const auth = requireAuth(db);

  // Real-time Server-Sent Events stream for connected Android app users
  router.get('/events', auth, (req: AuthedRequest, res) => {
    realtimeHub.subscribeUser(req.user!.id, res);
  });

  router.get('/dashboard', auth, (req: AuthedRequest, res) => {
    const user = req.user!;
    const rates = getPlatformRates(db);
    const logs = db
      .prepare(
        `SELECT id, mb_shared, network_type, earned_inr, effective_rate, device_battery_pct, created_at
         FROM bandwidth_logs
         WHERE user_id = ?
         ORDER BY created_at DESC
         LIMIT 50`,
      )
      .all(user.id);

    const dailyAgg = db
      .prepare(
        `SELECT substr(created_at, 1, 10) as day,
                ROUND(SUM(mb_shared), 2) as mb_shared,
                ROUND(SUM(earned_inr), 2) as earned_inr
         FROM bandwidth_logs
         WHERE user_id = ?
         GROUP BY substr(created_at, 1, 10)
         ORDER BY day DESC
         LIMIT 7`,
      )
      .all(user.id)
      .reverse();

    const recentWithdrawals = db
      .prepare(
        `SELECT * FROM withdrawals WHERE user_id = ? ORDER BY created_at DESC LIMIT 20`,
      )
      .all(user.id);

    res.json({
      user: sanitizeUser(user),
      rates,
      tiers: VIP_TIERS,
      bandwidthLogs: logs,
      dailyStats: dailyAgg,
      recentWithdrawals,
    });
  });

  router.post('/bandwidth/heartbeat', auth, (req: AuthedRequest, res) => {
    const user = req.user!;
    if (user.is_frozen) {
      res.status(403).json({ error: 'Account is temporarily frozen pending security review' });
      return;
    }

    const mbShared = Number(req.body?.mbShared ?? 0);
    const rawNetwork = String(req.body?.networkType ?? 'WIFI').toUpperCase();
    const networkType: 'WIFI' | 'CELLULAR_5G' | 'CELLULAR_4G' =
      rawNetwork === 'CELLULAR_5G' || rawNetwork === 'CELLULAR_4G'
        ? rawNetwork
        : 'WIFI';
    const batteryPct = Math.min(100, Math.max(0, Number(req.body?.batteryPct ?? 100)));

    if (!Number.isFinite(mbShared) || mbShared <= 0 || mbShared > 5120) {
      res.status(400).json({ error: 'Invalid mbShared payload (must be 0 < mb <= 5120)' });
      return;
    }

    const rates = getPlatformRates(db);
    const reward = calculateBandwidthReward(
      mbShared,
      networkType,
      user.total_gb_sold,
      rates,
    );
    const gbAdded = mbShared / 1024;
    const xpGained = Math.max(1, Math.round(mbShared));
    const now = new Date().toISOString();
    const todayPrefix = now.slice(0, 10);

    db.exec('BEGIN IMMEDIATE');
    try {
      const todayRow = db
        .prepare(
          `SELECT COALESCE(SUM(mb_shared), 0) as total
           FROM bandwidth_logs
           WHERE user_id = ? AND created_at LIKE ?`,
        )
        .get(user.id, `${todayPrefix}%`) as { total: number };
      const newTodayMb = roundMoney(todayRow.total + mbShared);

      db.prepare(
        `UPDATE users
         SET balance_inr = ROUND(balance_inr + ?, 2),
             total_earned_inr = ROUND(total_earned_inr + ?, 2),
             total_gb_sold = ROUND(total_gb_sold + ?, 4),
             today_mb_shared = ?,
             xp_points = xp_points + ?
         WHERE id = ?`,
      ).run(
        reward.earnedInr,
        reward.earnedInr,
        gbAdded,
        newTodayMb,
        xpGained,
        user.id,
      );

      const logId = generateToken('bw');
      db.prepare(
        `INSERT INTO bandwidth_logs (
          id, user_id, mb_shared, network_type, earned_inr, effective_rate, device_battery_pct, created_at
        ) VALUES (?, ?, ?, ?, ?, ?, ?, ?)`,
      ).run(
        logId,
        user.id,
        roundMoney(mbShared),
        networkType,
        reward.earnedInr,
        reward.effectiveRatePerGb,
        batteryPct,
        now,
      );

      if (user.referred_by && reward.earnedInr > 0) {
        const refReward = roundMoney((reward.earnedInr * rates.referralPercent) / 100);
        if (refReward > 0) {
          db.prepare(
            `UPDATE users
             SET balance_inr = ROUND(balance_inr + ?, 2),
                 total_earned_inr = ROUND(total_earned_inr + ?, 2)
             WHERE referral_code = ?`,
          ).run(refReward, refReward, user.referred_by);
        }
      }

      if (mbShared > 2048) {
        const alertId = generateToken('fa');
        db.prepare(
          `INSERT INTO fraud_alerts (id, user_id, severity, category, message, resolved, created_at)
           VALUES (?, ?, 'high', 'THROUGHPUT_SPIKE', ?, 0, ?)`,
        ).run(
          alertId,
          user.id,
          `Single heartbeat burst of ${mbShared} MB exceeded 2 GB threshold.`,
          now,
        );
        realtimeHub.broadcastAdmin('fraud_alert', { id: alertId, userId: user.id });
      }

      db.exec('COMMIT');
    } catch (err) {
      db.exec('ROLLBACK');
      throw err;
    }

    const updated = sanitizeUser(getUserById(db, user.id)!);
    realtimeHub.broadcastUser(user.id, 'balance_updated', { user: updated });
    realtimeHub.broadcastAdmin('bandwidth_recorded', {
      userId: user.id,
      mbShared: roundMoney(mbShared),
      earnedInr: reward.earnedInr,
      networkType,
    });

    res.json({
      earnedInr: reward.earnedInr,
      effectiveRatePerGb: reward.effectiveRatePerGb,
      multiplier: reward.multiplier,
      xpGained,
      user: updated,
    });
  });

  router.post('/gamification/checkin', auth, (req: AuthedRequest, res) => {
    const user = req.user!;
    const today = new Date().toISOString().slice(0, 10);
    if (user.last_checkin_date === today) {
      res.status(400).json({ error: 'Daily streak already checked in today' });
      return;
    }

    const nextStreak = user.streak_days + 1;
    const bonusXp = 50 + nextStreak * 15;

    db.prepare(
      `UPDATE users
       SET streak_days = ?,
           last_checkin_date = ?,
           xp_points = xp_points + ?
       WHERE id = ?`,
    ).run(nextStreak, today, bonusXp, user.id);

    const updated = sanitizeUser(getUserById(db, user.id)!);
    realtimeHub.broadcastUser(user.id, 'balance_updated', { user: updated });
    realtimeHub.broadcastAdmin('user_updated', { user: updated });

    res.json({
      streakDays: nextStreak,
      bonusXp,
      user: updated,
    });
  });

  router.get('/gamification/overview', auth, (req: AuthedRequest, res) => {
    const user = req.user!;
    const leaderboard = db
      .prepare(
        `SELECT id, name, total_gb_sold, total_earned_inr, xp_points, streak_days
         FROM users
         WHERE role = 'user'
         ORDER BY total_gb_sold DESC, created_at ASC
         LIMIT 20`,
      )
      .all();

    const referrals = db
      .prepare(
        `SELECT id, name, total_gb_sold, total_earned_inr, created_at
         FROM users
         WHERE referred_by = ?
         ORDER BY total_earned_inr DESC`,
      )
      .all(user.referral_code);

    res.json({
      referralCode: user.referral_code,
      referralCommissionPercent: getPlatformRates(db).referralPercent,
      referrals,
      leaderboard,
    });
  });

  router.post('/kyc/submit', auth, (req: AuthedRequest, res) => {
    const user = req.user!;
    const pan = String(req.body?.pan ?? '').trim().toUpperCase();
    const aadhaar = String(req.body?.aadhaar ?? '').replace(/\s+/g, '');

    if (!/^[A-Z]{5}[0-9]{4}[A-Z]$/.test(pan)) {
      res.status(400).json({ error: 'Invalid PAN format (expected e.g. ABCDE1234F)' });
      return;
    }
    if (!/^\d{12}$/.test(aadhaar)) {
      res.status(400).json({ error: 'Invalid 12-digit Aadhaar number' });
      return;
    }

    db.prepare(
      `UPDATE users
       SET kyc_status = 'pending',
           kyc_pan = ?,
           kyc_aadhaar_last4 = ?
       WHERE id = ?`,
    ).run(pan, aadhaar.slice(-4), user.id);

    const updated = sanitizeUser(getUserById(db, user.id)!);
    realtimeHub.broadcastUser(user.id, 'kyc_updated', { user: updated });
    realtimeHub.broadcastAdmin('kyc_submitted', { user: updated });
    res.json({ user: updated });
  });

  router.post('/security/pin', auth, (req: AuthedRequest, res) => {
    const user = req.user!;
    const currentPin = String(req.body?.currentPin ?? '');
    const newPin = String(req.body?.newPin ?? '');

    if (!verifySecret(currentPin, user.pin_hash)) {
      res.status(400).json({ error: 'Current 4-digit PIN is incorrect' });
      return;
    }
    if (!/^\d{4}$/.test(newPin)) {
      res.status(400).json({ error: 'New PIN must be exactly 4 digits' });
      return;
    }

    db.prepare('UPDATE users SET pin_hash = ? WHERE id = ?').run(
      hashSecret(newPin),
      user.id,
    );
    res.json({ ok: true, message: 'Transaction PIN updated securely' });
  });

  return router;
}
