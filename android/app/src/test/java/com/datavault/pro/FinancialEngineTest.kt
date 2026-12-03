package com.datavault.pro

import com.datavault.pro.data.FinancialEngine
import com.datavault.pro.data.IndianBanksDirectory
import com.datavault.pro.model.KycStatus
import com.datavault.pro.model.NetworkMode
import com.datavault.pro.model.PayoutRail
import com.datavault.pro.model.PlatformRates
import com.datavault.pro.model.VipTier
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test

class FinancialEngineTest {

    @Test
    fun `validates Indian UPI VPA and detects payment app`() {
        assertTrue(FinancialEngine.isValidUpiVpa("rahul.verma@okicici"))
        assertTrue(FinancialEngine.isValidUpiVpa("9876543210@ybl"))
        assertFalse(FinancialEngine.isValidUpiVpa("invalid-upi"))

        val res = FinancialEngine.verifyUpiLocal("rahul@ybl", "Rahul")
        assertNotNull(res)
        assertEquals("PhonePe", res?.providerApp)
        assertEquals("Yes Bank", res?.sponsorBank)
    }

    @Test
    fun `validates IFSC code and resolves bank metadata offline`() {
        assertTrue(FinancialEngine.isValidIfsc("HDFC0000240"))
        assertFalse(FinancialEngine.isValidIfsc("INVALID123"))

        val hdfc = IndianBanksDirectory.lookupOffline("HDFC0000240")
        assertNotNull(hdfc)
        assertEquals("HDFC Bank", hdfc?.bank)

        val sbi = IndianBanksDirectory.lookupOffline("SBIN0001234")
        assertNotNull(sbi)
        assertEquals("State Bank of India", sbi?.bank)
    }

    @Test
    fun `computes bandwidth reward with 5G and Gold VIP multiplier`() {
        val rates = PlatformRates()
        val earned = FinancialEngine.calculateBandwidthEarned(
            mbShared = 512.0,
            networkMode = NetworkMode.CELLULAR_5G,
            totalGbSold = 34.6, // Gold (1.30x)
            rates = rates
        )
        // 18 * 1.35 * 1.30 = 31.59 / GB -> 0.5 GB = 15.80
        assertEquals(15.80, earned, 0.01)
    }

    @Test
    fun `computes withdrawal fee waiver and TDS accurately`() {
        val rates = PlatformRates()
        val goldImps = FinancialEngine.calculateWithdrawalQuote(
            grossAmount = 2000.0,
            rail = PayoutRail.IMPS,
            tier = VipTier.GOLD,
            ytdWithdrawn = 9500.0,
            kycStatus = KycStatus.VERIFIED,
            rates = rates
        )
        // Gold waives IMPS fee -> 0; taxable portion above 10,000 is 1,500 -> 10% = 150 TDS
        assertEquals(0.0, goldImps.platformFee, 0.01)
        assertEquals(150.0, goldImps.tdsAmount, 0.01)
        assertEquals(1850.0, goldImps.netAmount, 0.01)
    }
}
