export interface AppConfig {
  port: number;
  dbPath: string;
  adminSecret: string;
  payoutGatewayMode: 'sandbox' | 'razorpayx' | 'cashfree';
  razorpayxKeyId: string;
  razorpayxKeySecret: string;
  razorpayxAccountNumber: string;
  razorpayxWebhookSecret: string;
  cashfreeClientId: string;
  cashfreeClientSecret: string;
  cashfreeEnv: 'sandbox' | 'production';
  cashfreeWebhookSecret: string;
}

export function loadConfig(): AppConfig {
  const mode = process.env.PAYOUT_GATEWAY_MODE;
  const payoutGatewayMode =
    mode === 'razorpayx' || mode === 'cashfree' ? mode : 'sandbox';

  return {
    port: Number(process.env.PORT ?? 4000),
    dbPath: process.env.DB_PATH ?? './data/datavault.db',
    adminSecret: process.env.ADMIN_SECRET ?? 'datavault-admin-key-change-me',
    payoutGatewayMode,
    razorpayxKeyId: process.env.RAZORPAYX_KEY_ID ?? '',
    razorpayxKeySecret: process.env.RAZORPAYX_KEY_SECRET ?? '',
    razorpayxAccountNumber: process.env.RAZORPAYX_ACCOUNT_NUMBER ?? '',
    razorpayxWebhookSecret: process.env.RAZORPAYX_WEBHOOK_SECRET ?? '',
    cashfreeClientId: process.env.CASHFREE_CLIENT_ID ?? '',
    cashfreeClientSecret: process.env.CASHFREE_CLIENT_SECRET ?? '',
    cashfreeEnv:
      process.env.CASHFREE_ENV === 'production' ? 'production' : 'sandbox',
    cashfreeWebhookSecret: process.env.CASHFREE_WEBHOOK_SECRET ?? '',
  };
}
