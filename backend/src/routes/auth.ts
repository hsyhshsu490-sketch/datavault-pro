import { DatabaseSync } from 'node:sqlite';
import { Router } from 'express';
import { generateToken, hashSecret, verifySecret } from '../utils/security.js';
import { getUserById, sanitizeUser, UserRow } from './helpers.js';

export function createAuthRouter(db: DatabaseSync): Router {
  const router = Router();

  router.post('/demo', (req, res) => {
    const role = req.body?.role === 'admin' ? 'admin' : 'user';
    const userId = role === 'admin' ? 'usr_admin' : 'usr_rahul';
    const user = db
      .prepare('SELECT * FROM users WHERE id = ?')
      .get(userId) as UserRow | undefined;

    if (!user) {
      res.status(404).json({ error: 'Demo user not found' });
      return;
    }

    const token = generateToken('sess');
    db.prepare(
      'INSERT INTO sessions (token, user_id, created_at) VALUES (?, ?, ?)',
    ).run(token, user.id, new Date().toISOString());

    res.json({
      token,
      user: sanitizeUser(user),
      demoPin: role === 'admin' ? '9999' : '1234',
    });
  });

  router.post('/register', (req, res) => {
    const { phone, name, email, password, pin, referralCode } = req.body ?? {};
    if (
      typeof phone !== 'string' ||
      typeof name !== 'string' ||
      typeof password !== 'string' ||
      phone.trim().length < 8 ||
      name.trim().length < 2
    ) {
      res.status(400).json({ error: 'Valid phone, name, and password are required' });
      return;
    }

    const cleanPin = typeof pin === 'string' && /^\d{4}$/.test(pin) ? pin : '1234';
    const existing = db
      .prepare('SELECT id FROM users WHERE phone = ?')
      .get(phone.trim());
    if (existing) {
      res.status(409).json({ error: 'Phone number already registered' });
      return;
    }

    const userId = generateToken('usr');
    const generatedRef = `${name
      .replace(/[^a-zA-Z0-9]/g, '')
      .toUpperCase()
      .slice(0, 5)}${Math.floor(100 + Math.random() * 900)}`;

    const referrer =
      typeof referralCode === 'string' && referralCode.trim()
        ? (db
            .prepare('SELECT referral_code FROM users WHERE referral_code = ?')
            .get(referralCode.trim().toUpperCase()) as { referral_code: string } | undefined)
        : undefined;

    const welcomeBonus = referrer ? 50 : 25;
    const now = new Date().toISOString();

    db.prepare(
      `INSERT INTO users (
        id, phone, name, email, password_hash, pin_hash, role,
        balance_inr, bonus_locked_inr, total_earned_inr, total_withdrawn_inr,
        ytd_withdrawn_inr, tds_deducted_inr, total_gb_sold, today_mb_shared,
        streak_days, last_checkin_date, xp_points, referral_code, referred_by,
        kyc_status, trust_score, is_frozen, created_at
      ) VALUES (?, ?, ?, ?, ?, ?, 'user', ?, ?, ?, 0, 0, 0, 0, 0, 1, NULL, 100, ?, ?, 'unverified', 95, 0, ?)`,
    ).run(
      userId,
      phone.trim(),
      name.trim(),
      typeof email === 'string' && email.includes('@')
        ? email.trim()
        : `${phone.replace(/\D/g, '')}@datavault.in`,
      hashSecret(password),
      hashSecret(cleanPin),
      welcomeBonus,
      welcomeBonus,
      welcomeBonus,
      generatedRef,
      referrer?.referral_code ?? null,
      now,
    );

    const created = getUserById(db, userId)!;
    const token = generateToken('sess');
    db.prepare(
      'INSERT INTO sessions (token, user_id, created_at) VALUES (?, ?, ?)',
    ).run(token, userId, now);

    res.status(201).json({ token, user: sanitizeUser(created) });
  });

  router.post('/login', (req, res) => {
    const { phone, password } = req.body ?? {};
    if (typeof phone !== 'string' || typeof password !== 'string') {
      res.status(400).json({ error: 'Phone and password are required' });
      return;
    }

    const user = db
      .prepare('SELECT * FROM users WHERE phone = ?')
      .get(phone.trim()) as UserRow | undefined;

    if (!user || !verifySecret(password, user.password_hash)) {
      res.status(401).json({ error: 'Invalid credentials' });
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
