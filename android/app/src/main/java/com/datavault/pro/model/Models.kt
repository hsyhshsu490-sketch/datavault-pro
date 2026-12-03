package com.datavault.pro.model

import kotlinx.serialization.Serializable

enum class VipTier(
    val title: String,
    val minGb: Double,
    val nextTierGb: Double?,
    val multiplier: Double,
    val dailyLimitInr: Double,
    val waivesImpsFee: Boolean
) {
    BRONZE("Bronze", 0.0, 5.0, 1.0, 2000.0, false),
    SILVER("Silver", 5.0, 25.0, 1.15, 5000.0, false),
    GOLD("Gold", 25.0, 100.0, 1.30, 15000.0, true),
    PLATINUM("Platinum", 100.0, 300.0, 1.55, 35000.0, true),
    DIAMOND("Diamond", 300.0, null, 2.0, 100000.0, true);

    companion object {
        fun fromGb(totalGbSold: Double): VipTier {
            return entries.lastOrNull { totalGbSold >= it.minGb } ?: BRONZE
        }
    }
}

enum class NetworkMode(val label: String, val apiValue: String) {
    WIFI("Wi-Fi Fiber", "WIFI"),
    CELLULAR_5G("5G Turbo", "CELLULAR_5G"),
    CELLULAR_4G("4G LTE", "CELLULAR_4G")
}

enum class PayoutRail(val label: String, val eta: String) {
    UPI("UPI Instant", "Instant (< 10 sec)"),
    IMPS("IMPS 24x7", "Instant (1-2 mins)"),
    NEFT("NEFT Zero-Fee", "30 mins batch")
}

enum class KycStatus(val label: String) {
    UNVERIFIED("Unverified"),
    PENDING("Under Review"),
    VERIFIED("Verified"),
    REJECTED("Rejected")
}

@Serializable
data class UserProfile(
    val id: String = "usr_rahul",
    val name: String = "Rahul Verma",
    val phone: String = "+919876543210",
    val email: String = "rahul.verma@datavault.in",
    val balanceInr: Double = 1842.50,
    val bonusLockedInr: Double = 120.0,
    val totalEarnedInr: Double = 4942.50,
    val totalWithdrawnInr: Double = 3100.0,
    val ytdWithdrawnInr: Double = 3100.0,
    val tdsDeductedInr: Double = 0.0,
    val totalGbSold: Double = 34.6,
    val todayMbShared: Double = 642.4,
    val streakDays: Int = 5,
    val lastCheckinDate: String? = null,
    val xpPoints: Int = 2840,
    val referralCode: String = "RAHUL2026",
    val kycStatus: String = "verified",
    val kycPanMasked: String? = "AB••••4F",
    val kycAadhaarLast4: String? = "4829",
    val trustScore: Int = 98,
    val isFrozen: Boolean = false
) {
    val vipTier: VipTier get() = VipTier.fromGb(totalGbSold)
    val kycEnum: KycStatus
        get() = when (kycStatus.lowercase()) {
            "verified" -> KycStatus.VERIFIED
            "pending" -> KycStatus.PENDING
            "rejected" -> KycStatus.REJECTED
            else -> KycStatus.UNVERIFIED
        }
}

@Serializable
data class PlatformRates(
    val baseRatePerGb: Double = 18.0,
    val wifiBonusFactor: Double = 1.0,
    val cellularBonusFactor: Double = 1.35,
    val minUpiWithdrawal: Double = 50.0,
    val minBankWithdrawal: Double = 200.0,
    val upiFee: Double = 0.0,
    val impsBaseFee: Double = 5.0,
    val neftFee: Double = 0.0,
    val tdsRatePercent: Double = 10.0,
    val tdsThresholdAnnual: Double = 10000.0,
    val referralPercent: Double = 10.0
)

@Serializable
data class NodeConfig(
    val isSellingActive: Boolean = false,
    val wifiOnlyMode: Boolean = false,
    val dailyCapMb: Int = 4096,
    val maxSpeedMbps: Int = 40,
    val pauseBelowBatteryPct: Int = 20,
    val serverUrl: String = "http://10.0.2.2:4000"
)

@Serializable
data class BandwidthDayStat(
    val label: String,
    val mbShared: Double,
    val earnedInr: Double
)

@Serializable
data class PayoutMethod(
    val id: String,
    val type: String, // "UPI" or "BANK"
    val label: String,
    val upiVpa: String? = null,
    val upiApp: String? = null,
    val accountHolderName: String,
    val accountNumberMasked: String? = null,
    val ifscCode: String? = null,
    val bankName: String? = null,
    val branchName: String? = null,
    val isVerified: Boolean = true,
    val isPrimary: Boolean = false
)

@Serializable
data class WithdrawalReceipt(
    val id: String,
    val userId: String = "usr_rahul",
    val userName: String = "Rahul Verma",
    val rail: String,
    val destinationLabel: String,
    val destinationSub: String,
    val grossAmount: Double,
    val platformFee: Double,
    val tdsAmount: Double,
    val netAmount: Double,
    val status: String, // pending, processing, settled, rejected, reversed
    val gatewayProvider: String,
    val gatewayPayoutId: String,
    val utrNumber: String? = null,
    val riskScore: Int = 10,
    val rejectionReason: String? = null,
    val createdAt: String
)

data class WithdrawalQuote(
    val grossAmount: Double,
    val platformFee: Double,
    val tdsAmount: Double,
    val netAmount: Double,
    val dailyLimitInr: Double,
    val singleTxnLimitInr: Double,
    val minAllowed: Double
)

data class UpiVerifyResult(
    val valid: Boolean,
    val upiVpa: String,
    val beneficiaryName: String,
    val providerApp: String,
    val sponsorBank: String
)

data class IfscLookupResult(
    val ifsc: String,
    val bank: String,
    val branch: String,
    val city: String,
    val state: String,
    val imps: Boolean = true,
    val neft: Boolean = true
)

@Serializable
data class LeaderboardEntry(
    val name: String,
    val totalGbSold: Double,
    val totalEarnedInr: Double,
    val streakDays: Int,
    val isCurrentUser: Boolean = false
)

@Serializable
data class ReferralItem(
    val name: String,
    val totalGbSold: Double,
    val commissionEarnedInr: Double,
    val joinedLabel: String
)

@Serializable
data class FraudAlertItem(
    val id: String,
    val userId: String,
    val userName: String,
    val severity: String,
    val category: String,
    val message: String,
    val resolved: Boolean
)
