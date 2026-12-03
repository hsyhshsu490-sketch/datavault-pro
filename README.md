# DataVault Pro — Bandwidth Selling & Instant UPI/Bank Payout Platform

DataVault Pro is a full-stack **Unused Internet & Bandwidth Selling** ecosystem built with:

- **`android/`** — Native **Kotlin + Jetpack Compose** Android app featuring a dark cyber-emerald fintech UI, animated radar node gauge, live Canvas throughput waveforms & 7-day charts, real Android `ConnectivityManager`/`BatteryManager` telemetry, advanced **UPI VPA + Bank IMPS/NEFT** payouts, 4-digit PIN lock, shareable UTR receipts, gamification (VIP tiers, daily streak, referrals, leaderboard), KYC verification, and an in-app **Admin Operations Mode**.
- **`backend/`** — **Node.js + TypeScript + Express + built-in `node:sqlite`** REST API with atomic wallet ledger, VPA/IFSC validation, RazorpayX & Cashfree Payouts adapters (plus deterministic sandbox), HMAC webhook verification, and Admin approval/rate/fraud endpoints.
- **`admin-web/`** — **React + TypeScript + Vite + Tailwind CSS** standalone Operations & Risk Admin Console.

---

## Key Features

### 1. Unused Data Monetization Engine
- Real device network (`Wi-Fi`, `5G`, `4G LTE`) and battery telemetry via Android system APIs.
- Smart safety guards: **Wi-Fi Only Saver**, **Daily GB Cap Slider**, **Speed Throttle**, and **Low-Battery Auto-Pause**.
- Live `₹/GB` calculation with **VIP Tier Multipliers** (`Bronze 1.0x` → `Diamond 2.0x`) and `1.35x` 5G/4G cellular bonus.

### 2. Advanced UPI & Bank Withdrawal Suite
- **UPI Instant**: VPA syntax check, handle chips (`@okicici`, `@ybl`, `@paytm`, `@axl`, `@sbi`), beneficiary name & provider detection.
- **Bank IMPS (24×7) & NEFT (Zero-Fee)**: Account number match check + **11-char IFSC bank/branch lookup** (online Razorpay IFSC API + offline Indian banks directory).
- **Live Fee & TDS Calculator**: Shows Gross amount, gateway fee (waived for Gold+ VIPs), TDS breakdown, and net receivable INR before confirmation.
- **Security & Receipts**: 4-digit PIN keypad confirmation (default demo PIN: `1234`), UTR tracking, and shareable transaction receipts.

### 3. Gamification & Admin Control Panel
- **VIP Tiers**, **Daily Streak Bonus**, **10% Lifetime Referral Code**, and **Seller Leaderboard**.
- **Admin Console** (both in-app toggle and `admin-web/`): Approve pending withdrawals (generates UTR), Reject with automatic wallet refund, adjust live `₹/GB` & fee rules, verify PAN/Aadhaar KYC, and resolve anti-fraud alerts.

---

## Local Development

```bash
# Install workspace dependencies
pnpm install

# Run Backend API tests & start server (port 4000)
pnpm --filter datavault-pro-backend test
pnpm --filter datavault-pro-backend dev

# Run Admin Web Console (port 5173)
pnpm --filter datavault-pro-admin-web dev
```

## GitHub Actions Builds & APK Downloads
Every push to `main` automatically runs:
1. **`Android APK Build & Release`** — Runs `FinancialEngineTest`, builds `DataVaultPro-debug.apk` and signed `DataVaultPro-release.apk`, uploads workflow artifacts, and publishes APKs to GitHub Releases (`v1.0.0`).
2. **`Backend API & Admin Web CI`** — Typechecks, builds, and runs SQLite/API integration tests + builds `admin-web`.
