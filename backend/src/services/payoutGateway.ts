import { AppConfig } from '../config.js';
import { PayoutRail } from '../utils/financial.js';
import { generateToken, generateUtr } from '../utils/security.js';

export interface GatewayPayoutRequest {
  withdrawalId: string;
  rail: PayoutRail;
  netAmountInr: number;
  accountHolderName: string;
  upiVpa?: string | null;
  accountNumber?: string | null;
  ifscCode?: string | null;
  requiresManualReview: boolean;
}

export interface GatewayPayoutResult {
  provider: string;
  gatewayPayoutId: string;
  status: 'pending' | 'processing' | 'settled';
  utrNumber: string | null;
}

export class PayoutGatewayService {
  constructor(private readonly config: AppConfig) {}

  async initiatePayout(req: GatewayPayoutRequest): Promise<GatewayPayoutResult> {
    if (req.requiresManualReview) {
      return {
        provider: `${this.config.payoutGatewayMode}-review`,
        gatewayPayoutId: generateToken('pout_q'),
        status: 'pending',
        utrNumber: null,
      };
    }

    if (
      this.config.payoutGatewayMode === 'razorpayx' &&
      this.config.razorpayxKeyId &&
      this.config.razorpayxKeySecret &&
      this.config.razorpayxAccountNumber
    ) {
      return this.dispatchRazorpayX(req);
    }

    if (
      this.config.payoutGatewayMode === 'cashfree' &&
      this.config.cashfreeClientId &&
      this.config.cashfreeClientSecret
    ) {
      return this.dispatchCashfree(req);
    }

    // Deterministic instant sandbox settlement for verified UPI/IMPS, processing for NEFT
    const status = req.rail === 'NEFT' ? 'processing' : 'settled';
    return {
      provider: 'razorpayx-sandbox',
      gatewayPayoutId: generateToken('pout_rzp'),
      status,
      utrNumber: status === 'settled' ? generateUtr(req.rail) : null,
    };
  }

  private async dispatchRazorpayX(
    req: GatewayPayoutRequest,
  ): Promise<GatewayPayoutResult> {
    const auth = Buffer.from(
      `${this.config.razorpayxKeyId}:${this.config.razorpayxKeySecret}`,
    ).toString('base64');

    const fundAccount =
      req.rail === 'UPI'
        ? {
            account_type: 'vpa',
            vpa: { address: req.upiVpa },
            contact: { name: req.accountHolderName, type: 'customer' },
          }
        : {
            account_type: 'bank_account',
            bank_account: {
              name: req.accountHolderName,
              ifsc: req.ifscCode,
              account_number: req.accountNumber,
            },
            contact: { name: req.accountHolderName, type: 'customer' },
          };

    const res = await fetch('https://api.razorpay.com/v1/payouts', {
      method: 'POST',
      headers: {
        Authorization: `Basic ${auth}`,
        'Content-Type': 'application/json',
        'X-Payout-Idempotency': req.withdrawalId,
      },
      body: JSON.stringify({
        account_number: this.config.razorpayxAccountNumber,
        amount: Math.round(req.netAmountInr * 100),
        currency: 'INR',
        mode: req.rail,
        purpose: 'payout',
        reference_id: req.withdrawalId,
        fund_account: fundAccount,
      }),
    });

    if (!res.ok) {
      const body = await res.text();
      throw new Error(`RazorpayX payout failed (${res.status}): ${body}`);
    }

    const json = (await res.json()) as Record<string, unknown>;
    return {
      provider: 'razorpayx-live',
      gatewayPayoutId: String(json.id ?? generateToken('pout_rzp')),
      status: json.status === 'processed' ? 'settled' : 'processing',
      utrNumber: json.utr ? String(json.utr) : null,
    };
  }

  private async dispatchCashfree(
    req: GatewayPayoutRequest,
  ): Promise<GatewayPayoutResult> {
    const baseUrl =
      this.config.cashfreeEnv === 'production'
        ? 'https://api.cashfree.com/payout'
        : 'https://sandbox.cashfree.com/payout';

    const res = await fetch(`${baseUrl}/transfers`, {
      method: 'POST',
      headers: {
        'x-client-id': this.config.cashfreeClientId,
        'x-client-secret': this.config.cashfreeClientSecret,
        'x-api-version': '2024-01-01',
        'Content-Type': 'application/json',
      },
      body: JSON.stringify({
        transfer_id: req.withdrawalId,
        transfer_amount: req.netAmountInr,
        transfer_mode: req.rail.toLowerCase(),
        beneficiary_details: {
          beneficiary_name: req.accountHolderName,
          beneficiary_instrument_details:
            req.rail === 'UPI'
              ? { vpa: req.upiVpa }
              : {
                  bank_account_number: req.accountNumber,
                  bank_ifsc: req.ifscCode,
                },
        },
      }),
    });

    if (!res.ok) {
      const body = await res.text();
      throw new Error(`Cashfree payout failed (${res.status}): ${body}`);
    }

    const json = (await res.json()) as Record<string, unknown>;
    return {
      provider: 'cashfree-live',
      gatewayPayoutId: String(json.cf_transfer_id ?? generateToken('cf_pout')),
      status: json.status === 'SUCCESS' ? 'settled' : 'processing',
      utrNumber: json.transfer_utr ? String(json.transfer_utr) : null,
    };
  }
}
