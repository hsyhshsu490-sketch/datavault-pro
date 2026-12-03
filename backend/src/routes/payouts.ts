import { DatabaseSync } from 'node:sqlite';
import { Router } from 'express';
import { AppConfig } from '../config.js';
import { getPlatformRates } from '../db.js';
import { FetchLike, lookupIfsc } from '../services/ifscService.js';
import { PayoutGatewayService } from '../services/payoutGateway.js';
import { realtimeHub } from '../services/realtime.js';
import {
  calculateWithdrawalBreakdown,
  detectUpiProvider,
  isValidIfsc,
  isValidUpiVpa,
  PayoutRail,
  resolveVipTier,
  roundMoney,
} from '../utils/financial.js';
import {
  generateToken,
  maskAccountNumber,
  verifySecret,
} from '../utils/security.js';
import {
  AuthedRequest,
  getUserById,
  requireAuth,
  sanitizeUser,
} from './helpers.js';

interface PayoutMethodRow {
  id: string;
  user_id: string;
  type: 'UPI' | 'BANK';
  label: string;
  upi_vpa: string | null;
  upi_app: string | null;
  account_holder_name: string;
  account_number_masked: string | null;
  account_number_raw: string | null;
  ifsc_code: string | null;
  bank_name: string | null;
  branch_name: string | null;
  is_verified: number;
  is_primary: number;
  created_at: string;
}

export function createPayoutsRouter(
  db: DatabaseSync,
  config: AppConfig,
  fetchFn: FetchLike = fetch,
): Router {
  const router = Router();
  const auth = requireAuth(db);
  const gateway = new PayoutGatewayService(config);

  router.post('/verify-upi', auth, (req: AuthedRequest, res) => {
    const vpa = String(req.body?.upiVpa ?? '').trim().toLowerCase();
    if (!isValidUpiVpa(vpa)) {
      res.status(400).json({
        valid: false,
        error: 'Invalid UPI ID format. Example: yourname@okicici or 9876543210@ybl',
      });
      return;
    }

    const provider = detectUpiProvider(vpa);
    res.json({
      valid: true,
      upiVpa: vpa,
      providerApp: provider.providerApp,
      sponsorBank: provider.sponsorBank,
      verificationSource: 'syntax_and_npci_handle',
    });
  });

  router.get('/ifsc/:code', auth, async (req, res) => {
    const code = String(req.params.code ?? '').trim().toUpperCase();
    const result = await lookupIfsc(code, fetchFn);

    if (result.status === 'ok') {
      res.json(result.data);
      return;
    }
    if (result.status === 'invalid') {
      res.status(400).json({
        error: 'Invalid 11-character IFSC code (e.g. HDFC0000240)',
      });
      return;
    }
    if (result.status === 'not_found') {
      res.status(404).json({ error: 'IFSC code not found in RBI/NPCI directory' });
      return;
    }
    res.status(503).json({
      error: 'Live IFSC directory temporarily unreachable; try again shortly',
    });
  });

  router.get('/methods', auth, (req: AuthedRequest, res) => {
    const rows = db
      .prepare(
        `SELECT id, type, label, upi_vpa, upi_app, account_holder_name,
                account_number_masked, ifsc_code, bank_name, branch_name,
                is_verified, is_primary, created_at
         FROM payout_methods
         WHERE user_id = ?
         ORDER BY is_primary DESC, created_at DESC`,
      )
      .all(req.user!.id);
    res.json({ methods: rows });
  });

  router.post('/methods', auth, async (req: AuthedRequest, res) => {
    const user = req.user!;
    const type = String(req.body?.type ?? '').toUpperCase();
    const setPrimary = Boolean(req.body?.isPrimary);
    const now = new Date().toISOString();
    const id = generateToken('pm');

    if (type === 'UPI') {
      const upiVpa = String(req.body?.upiVpa ?? '').trim().toLowerCase();
      const holderName = String(
        req.body?.accountHolderName ?? '',
      ).trim().toUpperCase();

      if (!isValidUpiVpa(upiVpa)) {
        res.status(400).json({ error: 'Invalid UPI ID (VPA)' });
        return;
      }
      if (holderName.length < 3) {
        res.status(400).json({ error: 'Account holder name is required' });
        return;
      }

      const provider = detectUpiProvider(upiVpa);
      const label =
        String(req.body?.label ?? '').trim() || `${provider.providerApp} UPI`;

      if (setPrimary) {
        db.prepare(
          'UPDATE payout_methods SET is_primary = 0 WHERE user_id = ?',
        ).run(user.id);
      }

      db.prepare(
        `INSERT INTO payout_methods (
          id, user_id, type, label, upi_vpa, upi_app, account_holder_name,
          account_number_masked, account_number_raw, ifsc_code, bank_name, branch_name,
          is_verified, is_primary, created_at
        ) VALUES (?, ?, 'UPI', ?, ?, ?, ?, NULL, NULL, NULL, ?, NULL, 1, ?, ?)`,
      ).run(
        id,
        user.id,
        label,
        upiVpa,
        provider.providerApp,
        holderName,
        provider.sponsorBank,
        setPrimary ? 1 : 0,
        now,
      );
    } else if (type === 'BANK') {
      const accountHolderName = String(req.body?.accountHolderName ?? '')
        .trim()
        .toUpperCase();
      const accountNumber = String(req.body?.accountNumber ?? '').replace(
        /\s+/g,
        '',
      );
      const confirmAccountNumber = String(
        req.body?.confirmAccountNumber ?? '',
      ).replace(/\s+/g, '');
      const ifscCode = String(req.body?.ifscCode ?? '').trim().toUpperCase();

      if (accountHolderName.length < 3) {
        res.status(400).json({ error: 'Valid account holder name is required' });
        return;
      }
      if (!/^\d{9,18}$/.test(accountNumber)) {
        res
          .status(400)
          .json({ error: 'Account number must be 9 to 18 digits' });
        return;
      }
      if (accountNumber !== confirmAccountNumber) {
        res.status(400).json({ error: 'Account numbers do not match' });
        return;
      }
      if (!isValidIfsc(ifscCode)) {
        res.status(400).json({ error: 'Valid 11-character IFSC code is required' });
        return;
      }

      const ifscLookup = await lookupIfsc(ifscCode, fetchFn);
      if (ifscLookup.status !== 'ok') {
        res.status(ifscLookup.status === 'not_found' ? 404 : 503).json({
          error:
            ifscLookup.status === 'not_found'
              ? 'IFSC code not found in RBI/NPCI directory'
              : 'Unable to verify IFSC live right now',
        });
        return;
      }

      const bankName = ifscLookup.data.bank;
      const branchName = `${ifscLookup.data.branch}, ${ifscLookup.data.city}`;
      const label =
        String(req.body?.label ?? '').trim() ||
        `${bankName} ••••${accountNumber.slice(-4)}`;

      if (setPrimary) {
        db.prepare(
          'UPDATE payout_methods SET is_primary = 0 WHERE user_id = ?',
        ).run(user.id);
      }

      db.prepare(
        `INSERT INTO payout_methods (
          id, user_id, type, label, upi_vpa, upi_app, account_holder_name,
          account_number_masked, account_number_raw, ifsc_code, bank_name, branch_name,
          is_verified, is_primary, created_at
        ) VALUES (?, ?, 'BANK', ?, NULL, NULL, ?, ?, ?, ?, ?, ?, 1, ?, ?)`,
      ).run(
        id,
        user.id,
        label,
        accountHolderName,
        maskAccountNumber(accountNumber),
        accountNumber,
        ifscCode,
        bankName,
        branchName,
        setPrimary ? 1 : 0,
        now,
      );
    } else {
      res.status(400).json({ error: 'Method type must be UPI or BANK' });
      return;
    }

    const created = db
      .prepare(
        `SELECT id, type, label, upi_vpa, upi_app, account_holder_name,
                account_number_masked, ifsc_code, bank_name, branch_name,
                is_verified, is_primary, created_at
         FROM payout_methods WHERE id = ?`,
      )
      .get(id);
    res.status(201).json({ method: created });
  });

  router.delete('/methods/:id', auth, (req: AuthedRequest, res) => {
    const result = db
      .prepare('DELETE FROM payout_methods WHERE id = ? AND user_id = ?')
      .run(String(req.params.id), req.user!.id);
    if (result.changes === 0) {
      res.status(404).json({ error: 'Payout method not found' });
      return;
    }
    res.json({ ok: true });
  });

  router.post('/quote', auth, (req: AuthedRequest, res) => {
    const user = req.user!;
    const amount = Number(req.body?.amount ?? 0);
    const rawRail = String(req.body?.rail ?? 'UPI').toUpperCase();
    const rail: PayoutRail =
      rawRail === 'IMPS' || rawRail === 'NEFT' ? rawRail : 'UPI';

    const rates = getPlatformRates(db);
    const tier = resolveVipTier(user.total_gb_sold).tier;
    const breakdown = calculateWithdrawalBreakdown({
      grossAmount: amount,
      rail,
      tier,
      ytdWithdrawn: user.ytd_withdrawn_inr,
      kycStatus: user.kyc_status,
      rates,
    });

    const minAllowed =
      rail === 'UPI' ? rates.minUpiWithdrawal : rates.minBankWithdrawal;
    res.json({
      rail,
      tier,
      minAllowed,
      ...breakdown,
    });
  });

  router.post('/withdraw', auth, async (req: AuthedRequest, res) => {
    const user = req.user!;
    if (user.is_frozen) {
      res.status(403).json({
        error: 'Withdrawals are disabled while account is frozen',
      });
      return;
    }

    const methodId = String(req.body?.methodId ?? '');
    const rawRail = String(req.body?.rail ?? 'UPI').toUpperCase();
    const rail: PayoutRail =
      rawRail === 'IMPS' || rawRail === 'NEFT' ? rawRail : 'UPI';
    const amount = roundMoney(Number(req.body?.amount ?? 0));
    const pin = String(req.body?.pin ?? '');

    if (!verifySecret(pin, user.pin_hash)) {
      res.status(401).json({ error: 'Invalid 4-digit Transaction PIN' });
      return;
    }

    const method = db
      .prepare('SELECT * FROM payout_methods WHERE id = ? AND user_id = ?')
      .get(methodId, user.id) as unknown as PayoutMethodRow | undefined;

    if (!method) {
      res.status(404).json({ error: 'Selected payout method not found' });
      return;
    }
    if (rail === 'UPI' && method.type !== 'UPI') {
      res.status(400).json({ error: 'UPI rail requires a UPI payout method' });
      return;
    }
    if ((rail === 'IMPS' || rail === 'NEFT') && method.type !== 'BANK') {
      res
        .status(400)
        .json({ error: `${rail} rail requires a Bank Account payout method` });
      return;
    }

    const rates = getPlatformRates(db);
    const minRequired =
      rail === 'UPI' ? rates.minUpiWithdrawal : rates.minBankWithdrawal;
    if (!Number.isFinite(amount) || amount < minRequired) {
      res.status(400).json({
        error: `Minimum ${rail} withdrawal is ₹${minRequired}`,
      });
      return;
    }

    const tierMeta = resolveVipTier(user.total_gb_sold);
    const breakdown = calculateWithdrawalBreakdown({
      grossAmount: amount,
      rail,
      tier: tierMeta.tier,
      ytdWithdrawn: user.ytd_withdrawn_inr,
      kycStatus: user.kyc_status,
      rates,
    });

    if (amount > breakdown.singleTxnLimitInr) {
      res.status(400).json({
        error: `Amount exceeds your KYC single transaction limit of ₹${breakdown.singleTxnLimitInr}`,
      });
      return;
    }

    const todayPrefix = new Date().toISOString().slice(0, 10);
    const todayTotalRow = db
      .prepare(
        `SELECT COALESCE(SUM(gross_amount), 0) as total
         FROM withdrawals
         WHERE user_id = ? AND status != 'rejected' AND status != 'reversed' AND created_at LIKE ?`,
      )
      .get(user.id, `${todayPrefix}%`) as { total: number };

    if (todayTotalRow.total + amount > breakdown.dailyLimitInr) {
      res.status(400).json({
        error: `Exceeds daily withdrawal limit of ₹${breakdown.dailyLimitInr}`,
      });
      return;
    }

    const riskFlags: string[] = [];
    let riskScore = 0;
    if (user.kyc_status !== 'verified') {
      riskFlags.push('KYC_NOT_VERIFIED');
      riskScore += 30;
    }
    if (amount >= 1500) {
      riskFlags.push('HIGH_VALUE_PAYOUT');
      riskScore += 25;
    }
    if (user.trust_score < 85) {
      riskFlags.push('LOW_TRUST_SCORE');
      riskScore += 20;
    }

    const withdrawalId = generateToken('wd');
    const now = new Date().toISOString();

    const destinationLabel =
      method.type === 'UPI'
        ? method.upi_vpa ?? method.label
        : `${method.bank_name ?? 'Bank'} ${method.account_number_masked ?? ''}`.trim();
    const destinationSub =
      method.type === 'UPI'
        ? `${method.upi_app ?? 'UPI'} • ${method.account_holder_name}`
        : `${method.ifsc_code ?? ''} • ${method.branch_name ?? ''}`;

    db.exec('BEGIN IMMEDIATE');
    try {
      const freshUser = db
        .prepare('SELECT balance_inr FROM users WHERE id = ?')
        .get(user.id) as { balance_inr: number };
      if (freshUser.balance_inr < amount) {
        db.exec('ROLLBACK');
        res.status(400).json({ error: 'Insufficient withdrawable balance' });
        return;
      }

      db.prepare(
        `UPDATE users
         SET balance_inr = ROUND(balance_inr - ?, 2),
             total_withdrawn_inr = ROUND(total_withdrawn_inr + ?, 2),
             ytd_withdrawn_inr = ROUND(ytd_withdrawn_inr + ?, 2),
             tds_deducted_inr = ROUND(tds_deducted_inr + ?, 2)
         WHERE id = ?`,
      ).run(
        amount,
        breakdown.netAmount,
        amount,
        breakdown.tdsAmount,
        user.id,
      );

      db.prepare(
        `INSERT INTO withdrawals (
          id, user_id, method_id, rail, destination_label, destination_sub,
          gross_amount, platform_fee, tds_amount, net_amount, status,
          gateway_provider, gateway_payout_id, utr_number, risk_score, risk_flags,
          rejection_reason, created_at, updated_at
        ) VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, 'pending', 'pending', 'pending', NULL, ?, ?, NULL, ?, ?)`,
      ).run(
        withdrawalId,
        user.id,
        method.id,
        rail,
        destinationLabel,
        destinationSub,
        breakdown.grossAmount,
        breakdown.platformFee,
        breakdown.tdsAmount,
        breakdown.netAmount,
        riskScore,
        JSON.stringify(riskFlags),
        now,
        now,
      );

      db.exec('COMMIT');
    } catch (err) {
      db.exec('ROLLBACK');
      throw err;
    }

    try {
      const gwResult = await gateway.initiatePayout({
        withdrawalId,
        rail,
        netAmountInr: breakdown.netAmount,
        accountHolderName: method.account_holder_name,
        upiVpa: method.upi_vpa,
        accountNumber: method.account_number_raw,
        ifscCode: method.ifsc_code,
      });

      db.prepare(
        `UPDATE withdrawals
         SET status = ?, gateway_provider = ?, gateway_payout_id = ?, utr_number = ?, updated_at = ?
         WHERE id = ?`,
      ).run(
        gwResult.status,
        gwResult.provider,
        gwResult.gatewayPayoutId,
        gwResult.utrNumber,
        new Date().toISOString(),
        withdrawalId,
      );
    } catch (gwErr) {
      db.exec('BEGIN IMMEDIATE');
      db.prepare(
        `UPDATE users
         SET balance_inr = ROUND(balance_inr + ?, 2),
             total_withdrawn_inr = ROUND(MAX(0, total_withdrawn_inr - ?), 2),
             ytd_withdrawn_inr = ROUND(MAX(0, ytd_withdrawn_inr - ?), 2),
             tds_deducted_inr = ROUND(MAX(0, tds_deducted_inr - ?), 2)
         WHERE id = ?`,
      ).run(
        amount,
        breakdown.netAmount,
        amount,
        breakdown.tdsAmount,
        user.id,
      );
      db.prepare(
        `UPDATE withdrawals
         SET status = 'reversed', rejection_reason = ?, updated_at = ?
         WHERE id = ?`,
      ).run(
        gwErr instanceof Error ? gwErr.message : 'Gateway error',
        new Date().toISOString(),
        withdrawalId,
      );
      db.exec('COMMIT');
      res.status(502).json({ error: 'Payout gateway error; balance refunded' });
      return;
    }

    const withdrawal = db
      .prepare('SELECT * FROM withdrawals WHERE id = ?')
      .get(withdrawalId);
    const updatedUser = sanitizeUser(getUserById(db, user.id)!);

    realtimeHub.broadcastUser(user.id, 'withdrawal_updated', {
      withdrawal,
      user: updatedUser,
    });
    realtimeHub.broadcastAdmin('withdrawal_created', { withdrawal });

    res.status(201).json({
      withdrawal,
      user: updatedUser,
    });
  });

  router.get('/history', auth, (req: AuthedRequest, res) => {
    const rows = db
      .prepare(
        'SELECT * FROM withdrawals WHERE user_id = ? ORDER BY created_at DESC LIMIT 50',
      )
      .all(req.user!.id);
    res.json({ withdrawals: rows });
  });

  return router;
}
