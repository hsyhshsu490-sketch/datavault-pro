package com.datavault.pro.data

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

    fun detectUpiHandle(vpaRaw: String): UpiVerifyResult? {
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
            else -> "NPCI UPI Network" to "${handle.uppercase()} Partner Bank"
        }
        return UpiVerifyResult(
            valid = true,
            upiVpa = vpa,
            providerApp = app,
            sponsorBank = bank,
            verificationSource = "syntax_and_npci_handle"
        )
    }
}
