import { DatabaseSync } from 'node:sqlite';
import { NextFunction, Request, Response } from 'express';
import { AppConfig } from '../config.js';
import { KycStatus, resolveVipTier } from '../utils/financial.js';

export interface UserRow {
  id: string;
  phone: string;
  name: string;
  email: string;
  password_hash: string;
  pin_hash: string;
  role: 'user' | 'admin';
  balance_inr: number;
  bonus_locked_inr: number;
  total_earned_inr: number;
  total_withdrawn_inr: number;
  ytd_withdrawn_inr: number;
  tds_deducted_inr: number;
  total_gb_sold: number;
  today_mb_shared: number;
  streak_days: number;
  last_checkin_date: string | null;
  xp_points: number;
  referral_code: string;
  referred_by: string | null;
  kyc_status: KycStatus;
  kyc_pan: string | null;
  kyc_aadhaar_last4: string | null;
  trust_score: number;
  is_frozen: number;
  created_at: string;
}

export interface AuthedRequest extends Request {
  user?: UserRow;
}

export function sanitizeUser(user: UserRow) {
  const tierMeta = resolveVipTier(user.total_gb_sold);
  return {
    id: user.id,
    phone: user.phone,
    name: user.name,
    email: user.email,
    role: user.role,
    balanceInr: user.balance_inr,
    bonusLockedInr: user.bonus_locked_inr,
    totalEarnedInr: user.total_earned_inr,
    totalWithdrawnInr: user.total_withdrawn_inr,
    ytdWithdrawnInr: user.ytd_withdrawn_inr,
    tdsDeductedInr: user.tds_deducted_inr,
    totalGbSold: user.total_gb_sold,
    todayMbShared: user.today_mb_shared,
    streakDays: user.streak_days,
    lastCheckinDate: user.last_checkin_date,
    xpPoints: user.xp_points,
    referralCode: user.referral_code,
    referredBy: user.referred_by,
    kycStatus: user.kyc_status,
    kycPanMasked: user.kyc_pan
      ? `${user.kyc_pan.slice(0, 2)}••••${user.kyc_pan.slice(-2)}`
      : null,
    kycAadhaarLast4: user.kyc_aadhaar_last4,
    trustScore: user.trust_score,
    isFrozen: Boolean(user.is_frozen),
    vipTier: tierMeta.tier,
    vipMultiplier: tierMeta.multiplier,
    nextTierGb: tierMeta.nextTierGb,
    dailyLimitInr: tierMeta.dailyLimitInr,
  };
}

export function getUserById(
  db: DatabaseSync,
  userId: string,
): UserRow | undefined {
  return db
    .prepare('SELECT * FROM users WHERE id = ?')
    .get(userId) as unknown as UserRow | undefined;
}

export function getAllRegularUsers(db: DatabaseSync): UserRow[] {
  return db
    .prepare("SELECT * FROM users WHERE role = 'user' ORDER BY total_gb_sold DESC")
    .all() as unknown as UserRow[];
}

export function requireAuth(db: DatabaseSync) {
  return (req: AuthedRequest, res: Response, next: NextFunction): void => {
    const authHeader = req.headers.authorization ?? '';
    const token = authHeader.startsWith('Bearer ')
      ? authHeader.slice(7).trim()
      : '';
    if (!token) {
      res.status(401).json({ error: 'Authentication token required' });
      return;
    }

    const row = db
      .prepare(
        `SELECT u.* FROM sessions s
         JOIN users u ON u.id = s.user_id
         WHERE s.token = ?`,
      )
      .get(token) as UserRow | undefined;

    if (!row) {
      res.status(401).json({ error: 'Invalid or expired session token' });
      return;
    }

    req.user = row;
    next();
  };
}

export function requireAdmin(db: DatabaseSync, config: AppConfig) {
  return (req: AuthedRequest, res: Response, next: NextFunction): void => {
    const adminHeader = req.headers['x-admin-secret'];
    if (typeof adminHeader === 'string' && adminHeader === config.adminSecret) {
      next();
      return;
    }

    const authHeader = req.headers.authorization ?? '';
    const token = authHeader.startsWith('Bearer ')
      ? authHeader.slice(7).trim()
      : '';
    if (token) {
      const row = db
        .prepare(
          `SELECT u.* FROM sessions s
           JOIN users u ON u.id = s.user_id
           WHERE s.token = ?`,
        )
        .get(token) as UserRow | undefined;
      if (row && row.role === 'admin') {
        req.user = row;
        next();
        return;
      }
    }

    res.status(403).json({ error: 'Admin access required' });
  };
}
