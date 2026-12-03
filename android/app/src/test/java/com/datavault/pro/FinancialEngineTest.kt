package com.datavault.pro

import com.datavault.pro.data.FinancialEngine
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
    fun `validates Indian UPI VPA and detects NPCI handle`() {
        assertTrue(FinancialEngine.isValidUpiVpa("rahul.verma@okicici"))
        assertTrue(FinancialEngine.isValidUpiVpa("9876543210@ybl"))
        assertFalse(FinancialEngine.isValidUpiVpa("invalid-upi"))

        val res = FinancialEngine.detectUpiHandle("rahul@ybl")
        assertNotNull(res)
        assertEquals("PhonePe", res?.providerApp)
        assertEquals("Yes Bank", res?.sponsorBank)
    }

    @Test
    fun `validates IFSC, PAN and Aadhaar syntax`() {
        assertTrue(FinancialEngine.isValidIfsc("HDFC0000240"))
        assertFalse(FinancialEngine.isValidIfsc("INVALID123"))
        assertTrue(FinancialEngine.isValidPan("ABCDE1234F"))
        assertFalse(FinancialEngine.isValidPan("12345ABCDE"))
        assertTrue(FinancialEngine.isValidAadhaar("123456789012"))
        assertFalse(FinancialEngine.isValidAadhaar("12345"))
    }

    @Test
    fun `computes bandwidth reward with 5G and Gold VIP multiplier`() {
        val rates = PlatformRates()
        val earned = FinancialEngine.calculateBandwidthEarned(
            mbShared = 512.0,
            networkMode = NetworkMode.CELLULAR_5G,
            totalGbSold = 34.6,
            rates = rates
        )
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
        assertEquals(0.0, goldImps.platformFee, 0.01)
        assertEquals(150.0, goldImps.tdsAmount, 0.01)
        assertEquals(1850.0, goldImps.netAmount, 0.01)
    }
}
