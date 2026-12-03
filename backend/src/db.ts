import fs from 'node:fs';
import path from 'node:path';
import { DatabaseSync } from 'node:sqlite';
import { PlatformRates } from './utils/financial.js';
import { hashSecret, maskAccountNumber } from './utils/security.js';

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
      trust_score INTEGER NOT NULL DEFAULT 95,
      is_frozen INTEGER NOT NULL DEFAULT 0,
      created_at TEXT NOT NULL
    );

    CREATE TABLE IF NOT EXISTS sessions (
      token TEXT PRIMARY KEY,
      user_id TEXT NOT NULL,
      created_at TEXT NOT NULL,
      FOREIGN KEY (user_id) REFERENCES users(id) ON DELETE CASCADE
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
      device_battery_pct INTEGER NOT NULL DEFAULT 85,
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
      risk_score INTEGER NOT NULL DEFAULT 12,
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

  seedInitialData(db);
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

function seedInitialData(db: DatabaseSync): void {
  const existingSettings = db
    .prepare('SELECT key FROM platform_settings WHERE key = ?')
    .get('rates');
  if (!existingSettings) {
    setPlatformRates(db, DEFAULT_RATES);
  }

  const countRow = db.prepare('SELECT COUNT(*) as cnt FROM users').get() as {
    cnt: number;
  };
  if (countRow.cnt > 0) return;

  const now = new Date().toISOString();
  const yesterday = new Date(Date.now() - 86400_000).toISOString();
  const insertUser = db.prepare(`
    INSERT INTO users (
      id, phone, name, email, password_hash, pin_hash, role,
      balance_inr, bonus_locked_inr, total_earned_inr, total_withdrawn_inr,
      ytd_withdrawn_inr, tds_deducted_inr, total_gb_sold, today_mb_shared,
      streak_days, last_checkin_date, xp_points, referral_code, referred_by,
      kyc_status, kyc_pan, kyc_aadhaar_last4, trust_score, is_frozen, created_at
    ) VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?)
  `);

  const demoPass = hashSecret('Demo@123');
  const demoPin = hashSecret('1234');
  const adminPin = hashSecret('9999');

  insertUser.run(
    'usr_rahul',
    '+919876543210',
    'Rahul Verma',
    'rahul.verma@datavault.in',
    demoPass,
    demoPin,
    'user',
    1842.5,
    120.0,
    4942.5,
    3100.0,
    3100.0,
    0,
    34.6,
    642.4,
    5,
    yesterday.slice(0, 10),
    2840,
    'RAHUL2026',
    null,
    'verified',
    'ABCDE1234F',
    '4829',
    98,
    0,
    now,
  );

  insertUser.run(
    'usr_ananya',
    '+919811112233',
    'Ananya Iyer',
    'ananya@datavault.in',
    demoPass,
    demoPin,
    'user',
    3410.0,
    50.0,
    11240.0,
    7830.0,
    7830.0,
    0,
    128.4,
    1290.0,
    12,
    now.slice(0, 10),
    6120,
    'ANANYA99',
    'RAHUL2026',
    'verified',
    'FGHIJ5678K',
    '9012',
    99,
    0,
    now,
  );

  insertUser.run(
    'usr_vikram',
    '+919822334455',
    'Vikram Singh',
    'vikram@datavault.in',
    demoPass,
    demoPin,
    'user',
    965.25,
    40.0,
    2465.25,
    1500.0,
    1500.0,
    0,
    18.2,
    410.0,
    3,
    yesterday.slice(0, 10),
    1340,
    'VIKRAM5G',
    'RAHUL2026',
    'pending',
    'LMNOP4321Q',
    '7731',
    86,
    0,
    now,
  );

  insertUser.run(
    'usr_priya',
    '+919833445566',
    'Priya Nair',
    'priya@datavault.in',
    demoPass,
    demoPin,
    'user',
    5280.0,
    200.0,
    19280.0,
    14000.0,
    14000.0,
    400.0,
    342.8,
    1850.0,
    21,
    now.slice(0, 10),
    12900,
    'PRIYA500',
    null,
    'verified',
    'QRSTU8765W',
    '3310',
    99,
    0,
    now,
  );

  insertUser.run(
    'usr_admin',
    '+919999000001',
    'DataVault Operations',
    'admin@datavault.in',
    hashSecret('Admin@123'),
    adminPin,
    'admin',
    0,
    0,
    0,
    0,
    0,
    0,
    0,
    0,
    0,
    null,
    0,
    'ADMIN001',
    null,
    'verified',
    null,
    null,
    100,
    0,
    now,
  );

  // Seed payout methods for Rahul & Vikram
  const insertMethod = db.prepare(`
    INSERT INTO payout_methods (
      id, user_id, type, label, upi_vpa, upi_app, account_holder_name,
      account_number_masked, account_number_raw, ifsc_code, bank_name, branch_name,
      is_verified, is_primary, created_at
    ) VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?)
  `);

  insertMethod.run(
    'pm_rahul_upi',
    'usr_rahul',
    'UPI',
    'Google Pay Primary',
    'rahul.verma@okicici',
    'Google Pay',
    'RAHUL VERMA',
    null,
    null,
    null,
    'ICICI Bank',
    null,
    1,
    1,
    now,
  );

  insertMethod.run(
    'pm_rahul_bank',
    'usr_rahul',
    'BANK',
    'HDFC Savings',
    null,
    null,
    'RAHUL VERMA',
    maskAccountNumber('50100234889123'),
    '50100234889123',
    'HDFC0000240',
    'HDFC Bank',
    'Connaught Place, New Delhi',
    1,
    0,
    now,
  );

  insertMethod.run(
    'pm_vikram_upi',
    'usr_vikram',
    'UPI',
    'PhonePe UPI',
    'vikram.singh@ybl',
    'PhonePe',
    'VIKRAM SINGH',
    null,
    null,
    null,
    'Yes Bank',
    null,
    1,
    1,
    now,
  );

  // Seed 7 days of bandwidth logs for Rahul
  const insertBw = db.prepare(`
    INSERT INTO bandwidth_logs (
      id, user_id, mb_shared, network_type, earned_inr, effective_rate, device_battery_pct, created_at
    ) VALUES (?, ?, ?, ?, ?, ?, ?, ?)
  `);

  const dailyMb = [410, 560, 490, 780, 620, 890, 642.4];
  for (let i = 0; i < dailyMb.length; i++) {
    const dayDate = new Date(Date.now() - (6 - i) * 86400_000).toISOString();
    const mb = dailyMb[i];
    const net = i % 2 === 0 ? 'WIFI' : 'CELLULAR_5G';
    const rate = net === 'WIFI' ? 23.4 : 31.59;
    const earned = Math.round((mb / 1024) * rate * 100) / 100;
    insertBw.run(
      `bw_seed_${i}`,
      'usr_rahul',
      mb,
      net,
      earned,
      rate,
      82 + (i % 10),
      dayDate,
    );
  }

  // Seed withdrawals (settled + pending for Admin Queue demo)
  const insertWd = db.prepare(`
    INSERT INTO withdrawals (
      id, user_id, method_id, rail, destination_label, destination_sub,
      gross_amount, platform_fee, tds_amount, net_amount, status,
      gateway_provider, gateway_payout_id, utr_number, risk_score, risk_flags,
      rejection_reason, created_at, updated_at
    ) VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?)
  `);

  insertWd.run(
    'wd_1001',
    'usr_rahul',
    'pm_rahul_upi',
    'UPI',
    'rahul.verma@okicici',
    'Google Pay • Verified',
    1200,
    0,
    0,
    1200,
    'settled',
    'razorpayx-sandbox',
    'pout_Rzp9981201',
    'UPI410293847120',
    8,
    '[]',
    null,
    new Date(Date.now() - 4 * 86400_000).toISOString(),
    new Date(Date.now() - 4 * 86400_000).toISOString(),
  );

  insertWd.run(
    'wd_1002',
    'usr_rahul',
    'pm_rahul_bank',
    'IMPS',
    'HDFC Bank ••••9123',
    'HDFC0000240 • Connaught Place',
    1900,
    0,
    0,
    1900,
    'settled',
    'cashfree-sandbox',
    'cf_pout_772104',
    'IMPS881204912334',
    11,
    '[]',
    null,
    new Date(Date.now() - 2 * 86400_000).toISOString(),
    new Date(Date.now() - 2 * 86400_000).toISOString(),
  );

  insertWd.run(
    'wd_1003',
    'usr_vikram',
    'pm_vikram_upi',
    'UPI',
    'vikram.singh@ybl',
    'PhonePe • Review Queue',
    650,
    0,
    0,
    650,
    'pending',
    'sandbox',
    'pout_pending_1003',
    null,
    42,
    '["KYC_PENDING","NEW_DEVICE_IP"]',
    null,
    new Date(Date.now() - 3600_000).toISOString(),
    new Date(Date.now() - 3600_000).toISOString(),
  );

  // Seed fraud alert
  db.prepare(`
    INSERT INTO fraud_alerts (id, user_id, severity, category, message, resolved, created_at)
    VALUES (?, ?, ?, ?, ?, ?, ?)
  `).run(
    'fa_001',
    'usr_vikram',
    'medium',
    'VELOCITY_CHECK',
    'Burst upload spike detected (410 MB in 18 mins) while KYC is still pending.',
    0,
    now,
  );
}
