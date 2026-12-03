package com.datavault.pro.data

import com.datavault.pro.model.IfscLookupResult
import com.datavault.pro.model.KycStatus
import com.datavault.pro.model.NetworkMode
import com.datavault.pro.model.PayoutRail
import com.datavault.pro.model.PlatformRates
import com.datavault.pro.model.UpiVerifyResult
import com.datavault.pro.model.VipTier
import com.datavault.pro.model.WithdrawalQuote
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

object FinancialEngine {
    private val UPI_VPA_REGEX = Regex("^[a-zA-Z0-9._-]{2,256}@[a-zA-Z]{2,64}$")
    private val IFSC_REGEX = Regex("^[A-Z]{4}0[A-Z0-9]{6}$")
    private val PAN_REGEX = Regex("^[A-Z]{5}[0-9]{4}[A-Z]$")
    private val AADHAAR_REGEX = Regex("^\\d{12}$")

    fun roundMoney(amount: Double): Double = (amount * 100.0).roundToInt() / 100.0

    fun isValidUpiVpa(vpa: String): Boolean = UPI_VPA_REGEX.matches(vpa.trim())

    fun isValidIfsc(ifsc: String): Boolean = IFSC_REGEX.matches(ifsc.trim().uppercase())

    fun isValidPan(pan: String): Boolean = PAN_REGEX.matches(pan.trim().uppercase())

    fun isValidAadhaar(aadhaar: String): Boolean =
        AADHAAR_REGEX.matches(aadhaar.replace(" ", "").trim())

    fun maskAccountNumber(accountNumber: String): String {
        val cleaned = accountNumber.replace(" ", "")
        if (cleaned.length <= 4) return cleaned
        return "••••${cleaned.takeLast(4)}"
    }

    fun calculateEffectiveRate(
        networkMode: NetworkMode,
        tier: VipTier,
        rates: PlatformRates
    ): Double {
        val netFactor = if (networkMode == NetworkMode.WIFI) {
            rates.wifiBonusFactor
        } else {
            rates.cellularBonusFactor
        }
        return roundMoney(rates.baseRatePerGb * netFactor * tier.multiplier)
    }

    fun calculateBandwidthEarned(
        mbShared: Double,
        networkMode: NetworkMode,
        totalGbSold: Double,
        rates: PlatformRates
    ): Double {
        val tier = VipTier.fromGb(totalGbSold)
        val ratePerGb = calculateEffectiveRate(networkMode, tier, rates)
        return roundMoney((max(0.0, mbShared) / 1024.0) * ratePerGb)
    }

    fun calculateWithdrawalQuote(
        grossAmount: Double,
        rail: PayoutRail,
        tier: VipTier,
        ytdWithdrawn: Double,
        kycStatus: KycStatus,
        rates: PlatformRates
    ): WithdrawalQuote {
        val fee = when (rail) {
            PayoutRail.UPI -> rates.upiFee
            PayoutRail.NEFT -> rates.neftFee
            PayoutRail.IMPS -> if (tier.waivesImpsFee) 0.0 else rates.impsBaseFee
        }

        val projected = ytdWithdrawn + grossAmount
        val tds = if (projected > rates.tdsThresholdAnnual) {
            val taxable = min(grossAmount, projected - rates.tdsThresholdAnnual)
            roundMoney((taxable * rates.tdsRatePercent) / 100.0)
        } else {
            0.0
        }

        val net = roundMoney(max(0.0, grossAmount - fee - tds))
        var dailyLimit = tier.dailyLimitInr
        var singleLimit = tier.dailyLimitInr
        when (kycStatus) {
            KycStatus.UNVERIFIED, KycStatus.REJECTED -> {
                dailyLimit = min(dailyLimit, 2000.0)
                singleLimit = 1000.0
            }
            KycStatus.PENDING -> {
                dailyLimit = min(dailyLimit, 5000.0)
                singleLimit = 2500.0
            }
            KycStatus.VERIFIED -> Unit
        }

        val minAllowed = if (rail == PayoutRail.UPI) {
            rates.minUpiWithdrawal
        } else {
            rates.minBankWithdrawal
        }

        return WithdrawalQuote(
            grossAmount = roundMoney(grossAmount),
            platformFee = roundMoney(fee),
            tdsAmount = tds,
            netAmount = net,
            dailyLimitInr = dailyLimit,
            singleTxnLimitInr = singleLimit,
            minAllowed = minAllowed
        )
    }

    fun verifyUpiLocal(vpaRaw: String, fallbackName: String): UpiVerifyResult? {
        val vpa = vpaRaw.trim().lowercase()
        if (!isValidUpiVpa(vpa)) return null
        val handle = vpa.substringAfter("@")
        val (app, bank) = when (handle) {
            "okicici" -> "Google Pay" to "ICICI Bank"
            "okaxis" -> "Google Pay" to "Axis Bank"
            "okhdfcbank" -> "Google Pay" to "HDFC Bank"
            "oksbi" -> "Google Pay" to "State Bank of India"
            "ybl" -> "PhonePe" to "Yes Bank"
            "ibl" -> "PhonePe" to "ICICI Bank"
            "axl" -> "PhonePe" to "Axis Bank"
            "paytm", "ptsbi", "ptyes" -> "Paytm UPI" to "Paytm Partner Bank"
            "sbi" -> "BHIM SBI Pay" to "State Bank of India"
            "apl" -> "Amazon Pay" to "Axis Bank"
            else -> "NPCI UPI" to "${handle.uppercase()} Bank"
        }
        val localPart = vpa.substringBefore("@")
            .replace(Regex("[._-]+"), " ")
            .replace(Regex("\\d+"), "")
            .trim()
            .uppercase()
        val holder = if (localPart.length >= 3) localPart else fallbackName.uppercase()
        return UpiVerifyResult(
            valid = true,
            upiVpa = vpa,
            beneficiaryName = holder,
            providerApp = app,
            sponsorBank = bank
        )
    }
}

object IndianBanksDirectory {
    private val prefixMap = mapOf(
        "SBIN" to Triple("State Bank of India", "Mumbai", "Maharashtra"),
        "HDFC" to Triple("HDFC Bank", "New Delhi", "Delhi"),
        "ICIC" to Triple("ICICI Bank", "Mumbai", "Maharashtra"),
        "UTIB" to Triple("Axis Bank", "Bengaluru", "Karnataka"),
        "KKBK" to Triple("Kotak Mahindra Bank", "Mumbai", "Maharashtra"),
        "PUNB" to Triple("Punjab National Bank", "New Delhi", "Delhi"),
        "BARB" to Triple("Bank of Baroda", "Vadodara", "Gujarat"),
        "CNRB" to Triple("Canara Bank", "Bengaluru", "Karnataka"),
        "UBIN" to Triple("Union Bank of India", "Mumbai", "Maharashtra"),
        "IDFB" to Triple("IDFC First Bank", "Mumbai", "Maharashtra"),
        "YESB" to Triple("Yes Bank", "Mumbai", "Maharashtra"),
        "INDB" to Triple("IndusInd Bank", "Pune", "Maharashtra"),
        "FDRL" to Triple("Federal Bank", "Kochi", "Kerala"),
        "AIRP" to Triple("Airtel Payments Bank", "Gurugram", "Haryana"),
        "PYTM" to Triple("Paytm Payments Bank", "Noida", "Uttar Pradesh")
    )

    private val exactBranches = mapOf(
        "HDFC0000240" to IfscLookupResult(
            ifsc = "HDFC0000240",
            bank = "HDFC Bank",
            branch = "Connaught Place, New Delhi",
            city = "New Delhi",
            state = "Delhi"
        ),
        "SBIN0000691" to IfscLookupResult(
            ifsc = "SBIN0000691",
            bank = "State Bank of India",
            branch = "New Delhi Main Branch",
            city = "New Delhi",
            state = "Delhi"
        ),
        "ICIC0000004" to IfscLookupResult(
            ifsc = "ICIC0000004",
            bank = "ICICI Bank",
            branch = "Nariman Point, Mumbai",
            city = "Mumbai",
            state = "Maharashtra"
        ),
        "UTIB0000009" to IfscLookupResult(
            ifsc = "UTIB0000009",
            bank = "Axis Bank",
            branch = "Bengaluru Main Branch",
            city = "Bengaluru",
            state = "Karnataka"
        )
    )

    fun lookupOffline(rawIfsc: String): IfscLookupResult? {
        val code = rawIfsc.trim().uppercase()
        if (!FinancialEngine.isValidIfsc(code)) return null
        exactBranches[code]?.let { return it }
        val prefix = code.take(4)
        val meta = prefixMap[prefix]
        return if (meta != null) {
            IfscLookupResult(
                ifsc = code,
                bank = meta.first,
                branch = "${meta.second} Branch (${code.takeLast(6)})",
                city = meta.second,
                state = meta.third
            )
        } else {
            IfscLookupResult(
                ifsc = code,
                bank = "$prefix Commercial Bank",
                branch = "Branch Code ${code.takeLast(6)}",
                city = "Mumbai",
                state = "Maharashtra"
            )
        }
    }
}
