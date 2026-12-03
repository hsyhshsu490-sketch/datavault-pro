import { DatabaseSync } from 'node:sqlite';
import { Router } from 'express';
import { getPlatformRates } from '../db.js';
import {
  calculateBandwidthReward,
  roundMoney,
  VIP_TIERS,
} from '../utils/financial.js';
import { generateToken, hashSecret, verifySecret } from '../utils/security.js';
import { AuthedRequest, getUserById, requireAuth, sanitizeUser } from './helpers.js';

export function createUserRouter(db: DatabaseSync): Router {
  const router = Router();
  const auth = requireAuth(db);

  router.get('/dashboard', auth, (req: AuthedRequest, res) => {
    const user = req.user!;
    const rates = getPlatformRates(db);
    const logs = db
      .prepare(
        `SELECT id, mb_shared, network_type, earned_inr, effective_rate, device_battery_pct, created_at
         FROM bandwidth_logs
         WHERE user_id = ?
         ORDER BY created_at DESC
         LIMIT 14`,
      )
      .all(user.id);

    const recentWithdrawals = db
      .prepare(
        `SELECT * FROM withdrawals WHERE user_id = ? ORDER BY created_at DESC LIMIT 10`,
      )
      .all(user.id);

    res.json({
      user: sanitizeUser(user),
      rates,
      tiers: VIP_TIERS,
      bandwidthLogs: logs,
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
    const batteryPct = Math.min(100, Math.max(0, Number(req.body?.batteryPct ?? 85)));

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
    const xpGained = Math.max(5, Math.round(mbShared / 5));
    const now = new Date().toISOString();

    db.exec('BEGIN IMMEDIATE');
    try {
      db.prepare(
        `UPDATE users
         SET balance_inr = ROUND(balance_inr + ?, 2),
             total_earned_inr = ROUND(total_earned_inr + ?, 2),
             total_gb_sold = ROUND(total_gb_sold + ?, 4),
             today_mb_shared = ROUND(today_mb_shared + ?, 2),
             xp_points = xp_points + ?
         WHERE id = ?`,
      ).run(
        reward.earnedInr,
        reward.earnedInr,
        gbAdded,
        mbShared,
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

      // Credit referrer lifetime commission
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

      // Anti-fraud check on abnormally large single burst
      if (mbShared > 2048) {
        db.prepare(
          `INSERT INTO fraud_alerts (id, user_id, severity, category, message, resolved, created_at)
           VALUES (?, ?, 'high', 'THROUGHPUT_SPIKE', ?, 0, ?)`,
        ).run(
          generateToken('fa'),
          user.id,
          `Single heartbeat burst of ${mbShared} MB exceeded 2 GB threshold.`,
          now,
        );
      }

      db.exec('COMMIT');
    } catch (err) {
      db.exec('ROLLBACK');
      throw err;
    }

    const updated = getUserById(db, user.id)!;

    res.json({
      earnedInr: reward.earnedInr,
      effectiveRatePerGb: reward.effectiveRatePerGb,
      multiplier: reward.multiplier,
      xpGained,
      user: sanitizeUser(updated),
    });
  });

  router.post('/gamification/checkin', auth, (req: AuthedRequest, res) => {
    const user = req.user!;
    const today = new Date().toISOString().slice(0, 10);
    if (user.last_checkin_date === today) {
      res.status(400).json({ error: 'Daily streak reward already claimed today' });
      return;
    }

    const nextStreak = user.streak_days + 1;
    const bonusInr = roundMoney(Math.min(50, 5 + nextStreak * 2));
    const bonusXp = 50 + nextStreak * 15;

    db.prepare(
      `UPDATE users
       SET streak_days = ?,
           last_checkin_date = ?,
           balance_inr = ROUND(balance_inr + ?, 2),
           total_earned_inr = ROUND(total_earned_inr + ?, 2),
           xp_points = xp_points + ?
       WHERE id = ?`,
    ).run(nextStreak, today, bonusInr, bonusInr, bonusXp, user.id);

    const updated = getUserById(db, user.id)!;

    res.json({
      streakDays: nextStreak,
      bonusInr,
      bonusXp,
      user: sanitizeUser(updated),
    });
  });

  router.get('/gamification/overview', auth, (req: AuthedRequest, res) => {
    const user = req.user!;
    const leaderboard = db
      .prepare(
        `SELECT id, name, total_gb_sold, total_earned_inr, xp_points, streak_days
         FROM users
         WHERE role = 'user'
         ORDER BY total_gb_sold DESC
         LIMIT 10`,
      )
      .all() as Array<{
      id: string;
      name: string;
      total_gb_sold: number;
      total_earned_inr: number;
      xp_points: number;
      streak_days: number;
    }>;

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

    const updated = getUserById(db, user.id)!;
    res.json({ user: sanitizeUser(updated) });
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
