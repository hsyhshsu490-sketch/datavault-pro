import { DatabaseSync } from 'node:sqlite';
import { Router } from 'express';
import { realtimeHub } from '../services/realtime.js';
import { generateToken, hashSecret, verifySecret } from '../utils/security.js';
import { getUserById, sanitizeUser, UserRow } from './helpers.js';

export function createAuthRouter(db: DatabaseSync): Router {
  const router = Router();

  router.post('/register', (req, res) => {
    const { phone, name, email, password, pin, referralCode } = req.body ?? {};
    if (
      typeof phone !== 'string' ||
      typeof name !== 'string' ||
      typeof password !== 'string' ||
      phone.trim().length < 8 ||
      name.trim().length < 2 ||
      password.length < 6
    ) {
      res.status(400).json({
        error: 'Valid phone (8+ chars), full name, and password (6+ chars) are required',
      });
      return;
    }

    const cleanPin = typeof pin === 'string' ? pin.trim() : '';
    if (!/^\d{4}$/.test(cleanPin)) {
      res.status(400).json({ error: 'A 4-digit transaction PIN is required' });
      return;
    }

    const existing = db
      .prepare('SELECT id FROM users WHERE phone = ?')
      .get(phone.trim());
    if (existing) {
      res.status(409).json({ error: 'Phone number already registered' });
      return;
    }

    const userId = generateToken('usr');
    const baseCode = name
      .replace(/[^a-zA-Z0-9]/g, '')
      .toUpperCase()
      .slice(0, 5)
      .padEnd(3, 'X');
    const generatedRef = `${baseCode}${Math.floor(1000 + Math.random() * 9000)}`;

    const referrer =
      typeof referralCode === 'string' && referralCode.trim()
        ? (db
            .prepare('SELECT referral_code FROM users WHERE referral_code = ?')
            .get(referralCode.trim().toUpperCase()) as { referral_code: string } | undefined)
        : undefined;

    const now = new Date().toISOString();

    db.prepare(
      `INSERT INTO users (
        id, phone, name, email, password_hash, pin_hash, role,
        balance_inr, bonus_locked_inr, total_earned_inr, total_withdrawn_inr,
        ytd_withdrawn_inr, tds_deducted_inr, total_gb_sold, today_mb_shared,
        streak_days, last_checkin_date, xp_points, referral_code, referred_by,
        kyc_status, trust_score, is_frozen, created_at
      ) VALUES (?, ?, ?, ?, ?, ?, 'user', 0, 0, 0, 0, 0, 0, 0, 0, 0, NULL, 0, ?, ?, 'unverified', 100, 0, ?)`,
    ).run(
      userId,
      phone.trim(),
      name.trim(),
      typeof email === 'string' && email.includes('@')
        ? email.trim()
        : `${phone.replace(/\D/g, '')}@user.datavault.local`,
      hashSecret(password),
      hashSecret(cleanPin),
      generatedRef,
      referrer?.referral_code ?? null,
      now,
    );

    const created = getUserById(db, userId)!;
    const token = generateToken('sess');
    db.prepare(
      'INSERT INTO sessions (token, user_id, created_at) VALUES (?, ?, ?)',
    ).run(token, userId, now);

    const sanitized = sanitizeUser(created);
    realtimeHub.broadcastAdmin('user_registered', { user: sanitized });
    res.status(201).json({ token, user: sanitized });
  });

  router.post('/login', (req, res) => {
    const { phone, password } = req.body ?? {};
    if (typeof phone !== 'string' || typeof password !== 'string') {
      res.status(400).json({ error: 'Phone and password are required' });
      return;
    }

    const user = db
      .prepare('SELECT * FROM users WHERE phone = ?')
      .get(phone.trim()) as unknown as UserRow | undefined;

    if (!user || !verifySecret(password, user.password_hash)) {
      res.status(401).json({ error: 'Invalid phone or password' });
      return;
    }

    const token = generateToken('sess');
    db.prepare(
      'INSERT INTO sessions (token, user_id, created_at) VALUES (?, ?, ?)',
    ).run(token, user.id, new Date().toISOString());

    res.json({ token, user: sanitizeUser(user) });
  });

  return router;
}
