import fs from 'node:fs';
import path from 'node:path';
import { DatabaseSync } from 'node:sqlite';
import { PlatformRates } from './utils/financial.js';

export const DEFAULT_RATES: PlatformRates = {
  baseRatePerGb: 18,
  wifiBonusFactor: 1.0,
  cellularBonusFactor: 1.35,
  minUpiWithdrawal: 50,
  minBankWithdrawal: 200,
  upiFee: 0,
  impsBaseFee: 5,
  neftFee: 0,
  tdsRatePercent: 10,
  tdsThresholdAnnual: 10000,
  referralPercent: 10,
};

export function createDatabase(dbPath: string): DatabaseSync {
  if (dbPath !== ':memory:') {
    fs.mkdirSync(path.dirname(path.resolve(dbPath)), { recursive: true });
  }
  const db = new DatabaseSync(dbPath);
  db.exec('PRAGMA journal_mode = WAL;');
  db.exec('PRAGMA foreign_keys = ON;');

  db.exec(`
    CREATE TABLE IF NOT EXISTS users (
      id TEXT PRIMARY KEY,
      phone TEXT UNIQUE NOT NULL,
      name TEXT NOT NULL,
      email TEXT NOT NULL,
      password_hash TEXT NOT NULL,
      pin_hash TEXT NOT NULL,
      role TEXT NOT NULL DEFAULT 'user',
      balance_inr REAL NOT NULL DEFAULT 0,
      bonus_locked_inr REAL NOT NULL DEFAULT 0,
      total_earned_inr REAL NOT NULL DEFAULT 0,
      total_withdrawn_inr REAL NOT NULL DEFAULT 0,
      ytd_withdrawn_inr REAL NOT NULL DEFAULT 0,
      tds_deducted_inr REAL NOT NULL DEFAULT 0,
      total_gb_sold REAL NOT NULL DEFAULT 0,
      today_mb_shared REAL NOT NULL DEFAULT 0,
      streak_days INTEGER NOT NULL DEFAULT 0,
      last_checkin_date TEXT,
      xp_points INTEGER NOT NULL DEFAULT 0,
      referral_code TEXT UNIQUE NOT NULL,
      referred_by TEXT,
      kyc_status TEXT NOT NULL DEFAULT 'unverified',
      kyc_pan TEXT,
      kyc_aadhaar_last4 TEXT,
      trust_score INTEGER NOT NULL DEFAULT 100,
      is_frozen INTEGER NOT NULL DEFAULT 0,
      created_at TEXT NOT NULL
    );

    CREATE TABLE IF NOT EXISTS sessions (
      token TEXT PRIMARY KEY,
      user_id TEXT NOT NULL,
      created_at TEXT NOT NULL,
      FOREIGN KEY (user_id) REFERENCES users(id) ON DELETE CASCADE
    );

    CREATE TABLE IF NOT EXISTS admin_sessions (
      token TEXT PRIMARY KEY,
      created_at TEXT NOT NULL
    );

    CREATE TABLE IF NOT EXISTS platform_settings (
      key TEXT PRIMARY KEY,
      value TEXT NOT NULL
    );

    CREATE TABLE IF NOT EXISTS bandwidth_logs (
      id TEXT PRIMARY KEY,
      user_id TEXT NOT NULL,
      mb_shared REAL NOT NULL,
      network_type TEXT NOT NULL,
      earned_inr REAL NOT NULL,
      effective_rate REAL NOT NULL,
      device_battery_pct INTEGER NOT NULL DEFAULT 100,
      created_at TEXT NOT NULL,
      FOREIGN KEY (user_id) REFERENCES users(id) ON DELETE CASCADE
    );

    CREATE TABLE IF NOT EXISTS payout_methods (
      id TEXT PRIMARY KEY,
      user_id TEXT NOT NULL,
      type TEXT NOT NULL,
      label TEXT NOT NULL,
      upi_vpa TEXT,
      upi_app TEXT,
      account_holder_name TEXT NOT NULL,
      account_number_masked TEXT,
      account_number_raw TEXT,
      ifsc_code TEXT,
      bank_name TEXT,
      branch_name TEXT,
      is_verified INTEGER NOT NULL DEFAULT 1,
      is_primary INTEGER NOT NULL DEFAULT 0,
      created_at TEXT NOT NULL,
      FOREIGN KEY (user_id) REFERENCES users(id) ON DELETE CASCADE
    );

    CREATE TABLE IF NOT EXISTS withdrawals (
      id TEXT PRIMARY KEY,
      user_id TEXT NOT NULL,
      method_id TEXT NOT NULL,
      rail TEXT NOT NULL,
      destination_label TEXT NOT NULL,
      destination_sub TEXT NOT NULL,
      gross_amount REAL NOT NULL,
      platform_fee REAL NOT NULL,
      tds_amount REAL NOT NULL,
      net_amount REAL NOT NULL,
      status TEXT NOT NULL,
      gateway_provider TEXT NOT NULL,
      gateway_payout_id TEXT NOT NULL,
      utr_number TEXT,
      risk_score INTEGER NOT NULL DEFAULT 0,
      risk_flags TEXT NOT NULL DEFAULT '[]',
      rejection_reason TEXT,
      created_at TEXT NOT NULL,
      updated_at TEXT NOT NULL,
      FOREIGN KEY (user_id) REFERENCES users(id) ON DELETE CASCADE
    );

    CREATE TABLE IF NOT EXISTS fraud_alerts (
      id TEXT PRIMARY KEY,
      user_id TEXT NOT NULL,
      severity TEXT NOT NULL,
      category TEXT NOT NULL,
      message TEXT NOT NULL,
      resolved INTEGER NOT NULL DEFAULT 0,
      created_at TEXT NOT NULL,
      FOREIGN KEY (user_id) REFERENCES users(id) ON DELETE CASCADE
    );
  `);

  // Initialize default rate rules only (zero fake users, zero fake transactions)
  const existingSettings = db
    .prepare('SELECT key FROM platform_settings WHERE key = ?')
    .get('rates');
  if (!existingSettings) {
    setPlatformRates(db, DEFAULT_RATES);
  }

  return db;
}

export function getPlatformRates(db: DatabaseSync): PlatformRates {
  const row = db
    .prepare('SELECT value FROM platform_settings WHERE key = ?')
    .get('rates') as { value: string } | undefined;
  if (!row) return { ...DEFAULT_RATES };
  try {
    return { ...DEFAULT_RATES, ...(JSON.parse(row.value) as Partial<PlatformRates>) };
  } catch {
    return { ...DEFAULT_RATES };
  }
}

export function setPlatformRates(db: DatabaseSync, rates: PlatformRates): void {
  db.prepare(
    `INSERT INTO platform_settings (key, value) VALUES ('rates', ?)
     ON CONFLICT(key) DO UPDATE SET value = excluded.value`,
  ).run(JSON.stringify(rates));
}
