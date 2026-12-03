export type VipTier = 'Bronze' | 'Silver' | 'Gold' | 'Platinum' | 'Diamond';
export type PayoutRail = 'UPI' | 'IMPS' | 'NEFT';
export type KycStatus = 'unverified' | 'pending' | 'verified' | 'rejected';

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

export interface TierMetadata {
  tier: VipTier;
  minGb: number;
  nextTierGb: number | null;
  multiplier: number;
  dailyLimitInr: number;
  waivesImpsFee: boolean;
}

export const VIP_TIERS: TierMetadata[] = [
  { tier: 'Bronze', minGb: 0, nextTierGb: 5, multiplier: 1.0, dailyLimitInr: 2000, waivesImpsFee: false },
  { tier: 'Silver', minGb: 5, nextTierGb: 25, multiplier: 1.15, dailyLimitInr: 5000, waivesImpsFee: false },
  { tier: 'Gold', minGb: 25, nextTierGb: 100, multiplier: 1.3, dailyLimitInr: 15000, waivesImpsFee: true },
  { tier: 'Platinum', minGb: 100, nextTierGb: 300, multiplier: 1.55, dailyLimitInr: 35000, waivesImpsFee: true },
  { tier: 'Diamond', minGb: 300, nextTierGb: null, multiplier: 2.0, dailyLimitInr: 100000, waivesImpsFee: true },
];

export function resolveVipTier(totalGbSold: number): TierMetadata {
  for (let i = VIP_TIERS.length - 1; i >= 0; i--) {
    if (totalGbSold >= VIP_TIERS[i].minGb) {
      return VIP_TIERS[i];
    }
  }
  return VIP_TIERS[0];
}

export function roundMoney(amount: number): number {
  return Math.round((amount + Number.EPSILON) * 100) / 100;
}

export function calculateBandwidthReward(
  mbShared: number,
  networkType: 'WIFI' | 'CELLULAR_5G' | 'CELLULAR_4G',
  totalGbSold: number,
  rates: PlatformRates,
): { earnedInr: number; effectiveRatePerGb: number; multiplier: number } {
  const tierMeta = resolveVipTier(totalGbSold);
  const netFactor =
    networkType === 'WIFI'
      ? rates.wifiBonusFactor
      : rates.cellularBonusFactor;
  const effectiveRatePerGb = roundMoney(
    rates.baseRatePerGb * netFactor * tierMeta.multiplier,
  );
  const gb = Math.max(0, mbShared) / 1024;
  const earnedInr = roundMoney(gb * effectiveRatePerGb);
  return {
    earnedInr,
    effectiveRatePerGb,
    multiplier: tierMeta.multiplier,
  };
}

export function calculateWithdrawalBreakdown(params: {
  grossAmount: number;
  rail: PayoutRail;
  tier: VipTier;
  ytdWithdrawn: number;
  kycStatus: KycStatus;
  rates: PlatformRates;
}): {
  grossAmount: number;
  platformFee: number;
  tdsAmount: number;
  netAmount: number;
  dailyLimitInr: number;
  singleTxnLimitInr: number;
} {
  const { grossAmount, rail, tier, ytdWithdrawn, kycStatus, rates } = params;
  const tierMeta = VIP_TIERS.find((t) => t.tier === tier) ?? VIP_TIERS[0];

  let platformFee = 0;
  if (rail === 'UPI') {
    platformFee = rates.upiFee;
  } else if (rail === 'NEFT') {
    platformFee = rates.neftFee;
  } else if (rail === 'IMPS') {
    platformFee = tierMeta.waivesImpsFee ? 0 : rates.impsBaseFee;
  }

  // TDS applies on portion crossing annual threshold
  let tdsAmount = 0;
  const projectedTotal = ytdWithdrawn + grossAmount;
  if (projectedTotal > rates.tdsThresholdAnnual) {
    const taxablePortion = Math.min(
      grossAmount,
      projectedTotal - rates.tdsThresholdAnnual,
    );
    tdsAmount = roundMoney((taxablePortion * rates.tdsRatePercent) / 100);
  }

  const netAmount = roundMoney(Math.max(0, grossAmount - platformFee - tdsAmount));

  let dailyLimitInr = tierMeta.dailyLimitInr;
  let singleTxnLimitInr = tierMeta.dailyLimitInr;
  if (kycStatus === 'unverified' || kycStatus === 'rejected') {
    dailyLimitInr = Math.min(dailyLimitInr, 2000);
    singleTxnLimitInr = 1000;
  } else if (kycStatus === 'pending') {
    dailyLimitInr = Math.min(dailyLimitInr, 5000);
    singleTxnLimitInr = 2500;
  }

  return {
    grossAmount: roundMoney(grossAmount),
    platformFee: roundMoney(platformFee),
    tdsAmount,
    netAmount,
    dailyLimitInr,
    singleTxnLimitInr,
  };
}

const UPI_VPA_REGEX = /^[a-zA-Z0-9._-]{2,256}@[a-zA-Z]{2,64}$/;
const IFSC_REGEX = /^[A-Z]{4}0[A-Z0-9]{6}$/;

export function isValidUpiVpa(vpa: string): boolean {
  return UPI_VPA_REGEX.test(vpa.trim());
}

export function isValidIfsc(ifsc: string): boolean {
  return IFSC_REGEX.test(ifsc.trim().toUpperCase());
}

export function detectUpiProvider(vpa: string): {
  providerApp: string;
  sponsorBank: string;
} {
  const handle = (vpa.split('@')[1] ?? '').toLowerCase();
  const map: Record<string, { providerApp: string; sponsorBank: string }> = {
    okicici: { providerApp: 'Google Pay', sponsorBank: 'ICICI Bank' },
    okaxis: { providerApp: 'Google Pay', sponsorBank: 'Axis Bank' },
    okhdfcbank: { providerApp: 'Google Pay', sponsorBank: 'HDFC Bank' },
    oksbi: { providerApp: 'Google Pay', sponsorBank: 'State Bank of India' },
    ybl: { providerApp: 'PhonePe', sponsorBank: 'Yes Bank' },
    ibl: { providerApp: 'PhonePe', sponsorBank: 'ICICI Bank' },
    axl: { providerApp: 'PhonePe', sponsorBank: 'Axis Bank' },
    paytm: { providerApp: 'Paytm UPI', sponsorBank: 'Axis / Paytm Partner Bank' },
    ptsbi: { providerApp: 'Paytm UPI', sponsorBank: 'State Bank of India' },
    ptyes: { providerApp: 'Paytm UPI', sponsorBank: 'Yes Bank' },
    upi: { providerApp: 'BHIM UPI', sponsorBank: 'NPCI BHIM' },
    sbi: { providerApp: 'BHIM SBI Pay', sponsorBank: 'State Bank of India' },
    icici: { providerApp: 'iMobile Pay', sponsorBank: 'ICICI Bank' },
    hdfcbank: { providerApp: 'PayZapp / HDFC', sponsorBank: 'HDFC Bank' },
    apl: { providerApp: 'Amazon Pay', sponsorBank: 'Axis Bank' },
  };
  return (
    map[handle] ?? {
      providerApp: 'NPCI UPI Network',
      sponsorBank: `${handle.toUpperCase()} Partner Bank`,
    }
  );
}
