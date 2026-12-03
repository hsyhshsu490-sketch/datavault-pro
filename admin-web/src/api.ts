import { AdminOverview, PlatformRates } from './types';

export const DEMO_OVERVIEW: AdminOverview = {
  stats: {
    totalUsers: 4,
    totalGbSold: 524.0,
    totalUserEarnings: 37947.75,
    totalSettledOut: 26430.0,
    pendingPayoutCount: 1,
    pendingPayoutAmount: 650.0,
    estimatedPlatformRevenue: 17816.0,
  },
  rates: {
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
  },
  withdrawals: [
    {
      id: 'wd_1003',
      user_id: 'usr_vikram',
      user_name: 'Vikram Singh',
      user_phone: '+919822334455',
      user_kyc_status: 'pending',
      rail: 'UPI',
      destination_label: 'vikram.singh@ybl',
      destination_sub: 'PhonePe • Review Queue',
      gross_amount: 650,
      platform_fee: 0,
      tds_amount: 0,
      net_amount: 650,
      status: 'pending',
      gateway_provider: 'sandbox',
      gateway_payout_id: 'pout_pending_1003',
      utr_number: null,
      risk_score: 42,
      risk_flags: '["KYC_PENDING","NEW_DEVICE_IP"]',
      rejection_reason: null,
      created_at: new Date(Date.now() - 3600_000).toISOString(),
    },
    {
      id: 'wd_1002',
      user_id: 'usr_rahul',
      user_name: 'Rahul Verma',
      user_phone: '+919876543210',
      user_kyc_status: 'verified',
      rail: 'IMPS',
      destination_label: 'HDFC Bank ••••9123',
      destination_sub: 'HDFC0000240 • Connaught Place',
      gross_amount: 1900,
      platform_fee: 0,
      tds_amount: 0,
      net_amount: 1900,
      status: 'settled',
      gateway_provider: 'cashfree-sandbox',
      gateway_payout_id: 'cf_pout_772104',
      utr_number: 'IMPS881204912334',
      risk_score: 11,
      risk_flags: '[]',
      rejection_reason: null,
      created_at: new Date(Date.now() - 2 * 86400_000).toISOString(),
    },
    {
      id: 'wd_1001',
      user_id: 'usr_rahul',
      user_name: 'Rahul Verma',
      user_phone: '+919876543210',
      user_kyc_status: 'verified',
      rail: 'UPI',
      destination_label: 'rahul.verma@okicici',
      destination_sub: 'Google Pay • Verified',
      gross_amount: 1200,
      platform_fee: 0,
      tds_amount: 0,
      net_amount: 1200,
      status: 'settled',
      gateway_provider: 'razorpayx-sandbox',
      gateway_payout_id: 'pout_Rzp9981201',
      utr_number: 'UPI410293847120',
      risk_score: 8,
      risk_flags: '[]',
      rejection_reason: null,
      created_at: new Date(Date.now() - 4 * 86400_000).toISOString(),
    },
  ],
  users: [
    {
      id: 'usr_priya',
      name: 'Priya Nair',
      phone: '+919833445566',
      email: 'priya@datavault.in',
      balanceInr: 5280,
      totalEarnedInr: 19280,
      totalWithdrawnInr: 14000,
      totalGbSold: 342.8,
      vipTier: 'Diamond',
      kycStatus: 'verified',
      kycPanMasked: 'QR••••5W',
      kycAadhaarLast4: '3310',
      trustScore: 99,
      isFrozen: false,
    },
    {
      id: 'usr_ananya',
      name: 'Ananya Iyer',
      phone: '+919811112233',
      email: 'ananya@datavault.in',
      balanceInr: 3410,
      totalEarnedInr: 11240,
      totalWithdrawnInr: 7830,
      totalGbSold: 128.4,
      vipTier: 'Platinum',
      kycStatus: 'verified',
      kycPanMasked: 'FG••••8K',
      kycAadhaarLast4: '9012',
      trustScore: 99,
      isFrozen: false,
    },
    {
      id: 'usr_rahul',
      name: 'Rahul Verma',
      phone: '+919876543210',
      email: 'rahul.verma@datavault.in',
      balanceInr: 1842.5,
      totalEarnedInr: 4942.5,
      totalWithdrawnInr: 3100,
      totalGbSold: 34.6,
      vipTier: 'Gold',
      kycStatus: 'verified',
      kycPanMasked: 'AB••••4F',
      kycAadhaarLast4: '4829',
      trustScore: 98,
      isFrozen: false,
    },
    {
      id: 'usr_vikram',
      name: 'Vikram Singh',
      phone: '+919822334455',
      email: 'vikram@datavault.in',
      balanceInr: 965.25,
      totalEarnedInr: 2465.25,
      totalWithdrawnInr: 1500,
      totalGbSold: 18.2,
      vipTier: 'Silver',
      kycStatus: 'pending',
      kycPanMasked: 'LM••••1Q',
      kycAadhaarLast4: '7731',
      trustScore: 86,
      isFrozen: false,
    },
  ],
  fraudAlerts: [
    {
      id: 'fa_001',
      user_id: 'usr_vikram',
      user_name: 'Vikram Singh',
      user_phone: '+919822334455',
      severity: 'medium',
      category: 'VELOCITY_CHECK',
      message: 'Burst upload spike detected (410 MB in 18 mins) while KYC is still pending.',
      resolved: 0,
      created_at: new Date().toISOString(),
    },
  ],
};

export async function loginAdminDemo(apiBase: string): Promise<string> {
  const res = await fetch(`${apiBase}/api/auth/demo`, {
    method: 'POST',
    headers: { 'Content-Type': 'application/json' },
    body: JSON.stringify({ role: 'admin' }),
  });
  if (!res.ok) throw new Error('Backend unavailable');
  const data = (await res.json()) as { token: string };
  return data.token;
}

export async function fetchOverview(apiBase: string, token: string): Promise<AdminOverview> {
  const res = await fetch(`${apiBase}/api/admin/overview`, {
    headers: { Authorization: `Bearer ${token}` },
  });
  if (!res.ok) throw new Error('Failed to load overview');
  return (await res.json()) as AdminOverview;
}

export async function approveWithdrawal(apiBase: string, token: string, id: string) {
  const res = await fetch(`${apiBase}/api/admin/withdrawals/${id}/approve`, {
    method: 'POST',
    headers: { Authorization: `Bearer ${token}` },
  });
  if (!res.ok) throw new Error('Approve failed');
  return res.json();
}

export async function rejectWithdrawal(
  apiBase: string,
  token: string,
  id: string,
  reason: string,
) {
  const res = await fetch(`${apiBase}/api/admin/withdrawals/${id}/reject`, {
    method: 'POST',
    headers: {
      Authorization: `Bearer ${token}`,
      'Content-Type': 'application/json',
    },
    body: JSON.stringify({ reason }),
  });
  if (!res.ok) throw new Error('Reject failed');
  return res.json();
}

export async function updateRates(
  apiBase: string,
  token: string,
  rates: PlatformRates,
) {
  const res = await fetch(`${apiBase}/api/admin/rates`, {
    method: 'PUT',
    headers: {
      Authorization: `Bearer ${token}`,
      'Content-Type': 'application/json',
    },
    body: JSON.stringify(rates),
  });
  if (!res.ok) throw new Error('Rate update failed');
  return res.json();
}

export async function decideKyc(
  apiBase: string,
  token: string,
  userId: string,
  decision: 'approve' | 'reject',
) {
  const res = await fetch(`${apiBase}/api/admin/kyc/${userId}/decision`, {
    method: 'POST',
    headers: {
      Authorization: `Bearer ${token}`,
      'Content-Type': 'application/json',
    },
    body: JSON.stringify({ decision }),
  });
  if (!res.ok) throw new Error('KYC update failed');
  return res.json();
}

export async function toggleUserFreeze(
  apiBase: string,
  token: string,
  userId: string,
  frozen: boolean,
) {
  const res = await fetch(`${apiBase}/api/admin/users/${userId}/freeze`, {
    method: 'POST',
    headers: {
      Authorization: `Bearer ${token}`,
      'Content-Type': 'application/json',
    },
    body: JSON.stringify({ frozen }),
  });
  if (!res.ok) throw new Error('Freeze update failed');
  return res.json();
}

export async function resolveFraudAlert(
  apiBase: string,
  token: string,
  alertId: string,
) {
  const res = await fetch(`${apiBase}/api/admin/fraud/${alertId}/resolve`, {
    method: 'POST',
    headers: { Authorization: `Bearer ${token}` },
  });
  if (!res.ok) throw new Error('Resolve failed');
  return res.json();
}
