export interface PlatformRates {
  baseRatePerGb: number;
  wifiBonusFactor: number;
  cellularBonusFactor: number;
  minUpiWithdrawal: number;
  minBankWithdrawal: number;
  upiFee: number;
  impsBaseFee: number;
  neftFee: number;
  tdsRatePercent: number;
  tdsThresholdAnnual: number;
  referralPercent: number;
}

export interface AdminWithdrawal {
  id: string;
  user_id: string;
  user_name?: string;
  user_phone?: string;
  user_kyc_status?: string;
  rail: 'UPI' | 'IMPS' | 'NEFT';
  destination_label: string;
  destination_sub: string;
  gross_amount: number;
  platform_fee: number;
  tds_amount: number;
  net_amount: number;
  status: 'pending' | 'processing' | 'settled' | 'rejected' | 'reversed';
  gateway_provider: string;
  gateway_payout_id: string;
  utr_number: string | null;
  risk_score: number;
  risk_flags: string;
  rejection_reason: string | null;
  created_at: string;
}

export interface AdminUser {
  id: string;
  name: string;
  phone: string;
  email: string;
  balanceInr: number;
  totalEarnedInr: number;
  totalWithdrawnInr: number;
  totalGbSold: number;
  vipTier: string;
  kycStatus: 'unverified' | 'pending' | 'verified' | 'rejected';
  kycPanMasked: string | null;
  kycAadhaarLast4: string | null;
  trustScore: number;
  isFrozen: boolean;
}

export interface BandwidthLogEntry {
  id: string;
  user_id: string;
  user_name?: string;
  user_phone?: string;
  mb_shared: number;
  network_type: string;
  earned_inr: number;
  effective_rate: number;
  device_battery_pct: number;
  created_at: string;
}

export interface FraudAlert {
  id: string;
  user_id: string;
  user_name?: string;
  user_phone?: string;
  severity: 'low' | 'medium' | 'high';
  category: string;
  message: string;
  resolved: number;
  created_at: string;
}

export interface AdminOverview {
  stats: {
    totalUsers: number;
    totalGbSold: number;
    totalUserEarnings: number;
    totalWithdrawnInr: number;
    totalTdsDeducted: number;
    totalSettledOut: number;
    pendingPayoutCount: number;
    pendingPayoutAmount: number;
  };
  rates: PlatformRates;
  withdrawals: AdminWithdrawal[];
  users: AdminUser[];
  recentBandwidth: BandwidthLogEntry[];
  fraudAlerts: FraudAlert[];
}
