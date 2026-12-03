# DataVault Pro — Real-Time Bandwidth Selling & Instant UPI/Bank Payout Platform

DataVault Pro is a 100% real-time **Unused Internet & Bandwidth Selling** platform with zero seeded or fake data:

- **`android/`** — Native **Kotlin + Jetpack Compose** Seller App (no in-app admin panel):
  - Real user registration & login connected directly to the backend API + live Server-Sent Events (`/api/events`) stream.
  - Real OS bandwidth metering via Android `TrafficStats`, `ConnectivityManager` (Wi-Fi / 5G / 4G LTE), and `BatteryManager`.
  - Advanced **UPI** (VPA syntax + NPCI handle check) and **Bank IMPS / NEFT** payouts (live RBI/NPCI IFSC lookup via `ifsc.razorpay.com`), Fee & TDS calculator, 4-digit PIN lock, and shareable UTR receipts.
  - VIP Tiers, daily streak check-in, referral tracking, leaderboard, and PAN/Aadhaar KYC submission.
- **`admin-web/`** — Standalone **GitHub Web Admin Console** (deployed to **GitHub Pages**):
  - Authenticates via `ADMIN_SECRET` against the backend API and listens over real-time SSE (`/api/admin/events`).
  - Live withdrawal queue (settle with actual Bank/UPI UTR or reject with atomic wallet refund), live bandwidth telemetry stream, dynamic `₹/GB` rate editor, KYC verification, and anti-fraud alerts.
- **`backend/`** — **Node.js + TypeScript + Express + `node:sqlite`** real-time API + SSE hub + RazorpayX / Cashfree / Manual UTR payout handling.

---

## Local Backend & Web Admin

```bash
pnpm install

# Run Backend integration tests (empty DB -> real user -> SSE -> IFSC -> UPI payout -> UTR)
pnpm --filter datavault-pro-backend test

# Start Backend API on port 4000
ADMIN_SECRET=your-secret pnpm --filter datavault-pro-backend dev

# Start Web Admin locally on port 5173 (or open the deployed GitHub Pages Web Admin)
pnpm --filter datavault-pro-admin-web dev
```

## GitHub Workflows
1. **`Android APK Build & Release`** — Runs unit tests, builds `DataVaultPro-debug.apk` & signed `DataVaultPro-release.apk`, and publishes to GitHub Releases.
2. **`Deploy GitHub Web Admin`** — Builds `admin-web` and deploys directly to **GitHub Pages**.
3. **`Backend API & Admin Web CI`** — Typechecks, builds, and runs SQLite + SSE integration tests.
