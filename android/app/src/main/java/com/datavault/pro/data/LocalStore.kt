package com.datavault.pro.data

import android.content.Context
import com.datavault.pro.model.BandwidthDayStat
import com.datavault.pro.model.FraudAlertItem
import com.datavault.pro.model.LeaderboardEntry
import com.datavault.pro.model.NodeConfig
import com.datavault.pro.model.PayoutMethod
import com.datavault.pro.model.PlatformRates
import com.datavault.pro.model.ReferralItem
import com.datavault.pro.model.UserProfile
import com.datavault.pro.model.WithdrawalReceipt
import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json

@Serializable
data class PersistedAppState(
    val user: UserProfile = UserProfile(),
    val rates: PlatformRates = PlatformRates(),
    val nodeConfig: NodeConfig = NodeConfig(),
    val pinCode: String = "1234",
    val biometricEnabled: Boolean = true,
    val dailyStats: List<BandwidthDayStat> = defaultDailyStats(),
    val payoutMethods: List<PayoutMethod> = defaultMethods(),
    val withdrawals: List<WithdrawalReceipt> = defaultWithdrawals(),
    val referrals: List<ReferralItem> = defaultReferrals(),
    val leaderboard: List<LeaderboardEntry> = defaultLeaderboard(),
    val fraudAlerts: List<FraudAlertItem> = defaultFraudAlerts()
) {
    companion object {
        fun defaultDailyStats() = listOf(
            BandwidthDayStat("Mon", 410.0, 9.37),
            BandwidthDayStat("Tue", 560.0, 17.28),
            BandwidthDayStat("Wed", 490.0, 11.20),
            BandwidthDayStat("Thu", 780.0, 24.06),
            BandwidthDayStat("Fri", 620.0, 14.17),
            BandwidthDayStat("Sat", 890.0, 27.46),
            BandwidthDayStat("Today", 642.4, 19.82)
        )

        fun defaultMethods() = listOf(
            PayoutMethod(
                id = "pm_rahul_upi",
                type = "UPI",
                label = "Google Pay Primary",
                upiVpa = "rahul.verma@okicici",
                upiApp = "Google Pay",
                accountHolderName = "RAHUL VERMA",
                bankName = "ICICI Bank",
                isVerified = true,
                isPrimary = true
            ),
            PayoutMethod(
                id = "pm_rahul_bank",
                type = "BANK",
                label = "HDFC Savings",
                accountHolderName = "RAHUL VERMA",
                accountNumberMasked = "••••9123",
                ifscCode = "HDFC0000240",
                bankName = "HDFC Bank",
                branchName = "Connaught Place, New Delhi",
                isVerified = true,
                isPrimary = false
            )
        )

        fun defaultWithdrawals() = listOf(
            WithdrawalReceipt(
                id = "wd_1003",
                userId = "usr_vikram",
                userName = "Vikram Singh",
                rail = "UPI",
                destinationLabel = "vikram.singh@ybl",
                destinationSub = "PhonePe • KYC Pending Review",
                grossAmount = 650.0,
                platformFee = 0.0,
                tdsAmount = 0.0,
                netAmount = 650.0,
                status = "pending",
                gatewayProvider = "razorpayx-review",
                gatewayPayoutId = "pout_q_1003",
                utrNumber = null,
                riskScore = 42,
                createdAt = "Today, 05:40 PM"
            ),
            WithdrawalReceipt(
                id = "wd_1002",
                userId = "usr_rahul",
                userName = "Rahul Verma",
                rail = "IMPS",
                destinationLabel = "HDFC Bank ••••9123",
                destinationSub = "HDFC0000240 • Connaught Place",
                grossAmount = 1900.0,
                platformFee = 0.0,
                tdsAmount = 0.0,
                netAmount = 1900.0,
                status = "settled",
                gatewayProvider = "cashfree-sandbox",
                gatewayPayoutId = "cf_pout_772104",
                utrNumber = "IMPS881204912334",
                riskScore = 11,
                createdAt = "2 days ago"
            ),
            WithdrawalReceipt(
                id = "wd_1001",
                userId = "usr_rahul",
                userName = "Rahul Verma",
                rail = "UPI",
                destinationLabel = "rahul.verma@okicici",
                destinationSub = "Google Pay • Verified",
                grossAmount = 1200.0,
                platformFee = 0.0,
                tdsAmount = 0.0,
                netAmount = 1200.0,
                status = "settled",
                gatewayProvider = "razorpayx-sandbox",
                gatewayPayoutId = "pout_Rzp9981201",
                utrNumber = "UPI410293847120",
                riskScore = 8,
                createdAt = "4 days ago"
            )
        )

        fun defaultReferrals() = listOf(
            ReferralItem("Ananya Iyer", 128.4, 1124.0, "Active • Platinum"),
            ReferralItem("Vikram Singh", 18.2, 246.5, "Active • Silver"),
            ReferralItem("Karan Mehta", 9.6, 134.8, "Active • Silver")
        )

        fun defaultLeaderboard() = listOf(
            LeaderboardEntry("Priya Nair", 342.8, 19280.0, 21),
            LeaderboardEntry("Ananya Iyer", 128.4, 11240.0, 12),
            LeaderboardEntry("Rahul Verma", 34.6, 4942.5, 5, isCurrentUser = true),
            LeaderboardEntry("Vikram Singh", 18.2, 2465.25, 3)
        )

        fun defaultFraudAlerts() = listOf(
            FraudAlertItem(
                id = "fa_001",
                userId = "usr_vikram",
                userName = "Vikram Singh",
                severity = "MEDIUM",
                category = "VELOCITY_CHECK",
                message = "Burst upload spike detected (410 MB in 18 mins) while KYC is pending.",
                resolved = false
            ),
            FraudAlertItem(
                id = "fa_002",
                userId = "usr_unknown",
                userName = "Node #9421",
                severity = "HIGH",
                category = "DATACENTER_ASN",
                message = "Residential IP check failed; ASN flagged as cloud VPS proxy.",
                resolved = false
            )
        )
    }
}

class LocalStore(context: Context) {
    private val prefs = context.getSharedPreferences("datavault_pro_store", Context.MODE_PRIVATE)
    private val json = Json {
        ignoreUnknownKeys = true
        encodeDefaults = true
    }

    fun load(): PersistedAppState {
        val raw = prefs.getString("state_json", null) ?: return PersistedAppState()
        return try {
            json.decodeFromString<PersistedAppState>(raw)
        } catch (_: Exception) {
            PersistedAppState()
        }
    }

    fun save(state: PersistedAppState) {
        prefs.edit().putString("state_json", json.encodeToString(state)).apply()
    }
}
