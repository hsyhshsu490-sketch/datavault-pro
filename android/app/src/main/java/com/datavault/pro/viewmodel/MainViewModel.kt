package com.datavault.pro.viewmodel

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.datavault.pro.data.FinancialEngine
import com.datavault.pro.data.IndianBanksDirectory
import com.datavault.pro.data.LocalStore
import com.datavault.pro.data.PersistedAppState
import com.datavault.pro.model.IfscLookupResult
import com.datavault.pro.model.NetworkMode
import com.datavault.pro.model.NodeConfig
import com.datavault.pro.model.PayoutMethod
import com.datavault.pro.model.PayoutRail
import com.datavault.pro.model.PlatformRates
import com.datavault.pro.model.UpiVerifyResult
import com.datavault.pro.model.WithdrawalQuote
import com.datavault.pro.model.WithdrawalReceipt
import com.datavault.pro.network.ApiClient
import com.datavault.pro.service.BandwidthSharingEngine
import com.datavault.pro.service.DeviceTelemetry
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlin.math.max
import kotlin.random.Random

data class MainUiState(
    val appState: PersistedAppState = PersistedAppState(),
    val telemetry: DeviceTelemetry = DeviceTelemetry(
        isConnected = true,
        networkMode = NetworkMode.WIFI,
        linkSpeedMbps = 72,
        batteryPct = 86,
        isMetered = false,
        deviceTrafficKb = 0L
    ),
    val liveThroughputMbps: Double = 0.0,
    val throughputHistory: List<Float> = listOf(12f, 18f, 15f, 24f, 21f, 29f, 25f, 31f, 26f, 22f, 28f, 34f),
    val nodePauseReason: String? = null,
    val backendConnected: Boolean = false,
    val backendToken: String? = null,
    val isAdminMode: Boolean = false,
    val toastMessage: String? = null,
    val verifiedUpiResult: UpiVerifyResult? = null,
    val lookedUpIfsc: IfscLookupResult? = null,
    val activeReceipt: WithdrawalReceipt? = null
)

class MainViewModel(application: Application) : AndroidViewModel(application) {
    private val store = LocalStore(application)
    private val api = ApiClient()
    private val engine = BandwidthSharingEngine(application)

    private val _uiState = MutableStateFlow(
        MainUiState(
            appState = store.load(),
            telemetry = engine.readTelemetry()
        )
    )
    val uiState: StateFlow<MainUiState> = _uiState.asStateFlow()

    private var sellingJob: Job? = null

    init {
        if (_uiState.value.appState.nodeConfig.isSellingActive) {
            startSellingLoop()
        }
        tryConnectBackend(_uiState.value.appState.nodeConfig.serverUrl, silent = true)
    }

    private fun updateAndPersist(transform: (PersistedAppState) -> PersistedAppState) {
        _uiState.update { current ->
            val updated = transform(current.appState)
            store.save(updated)
            current.copy(appState = updated)
        }
    }

    fun dismissToast() {
        _uiState.update { it.copy(toastMessage = null) }
    }

    fun showToast(msg: String) {
        _uiState.update { it.copy(toastMessage = msg) }
    }

    fun toggleSelling() {
        val currentActive = _uiState.value.appState.nodeConfig.isSellingActive
        if (currentActive) {
            sellingJob?.cancel()
            sellingJob = null
            updateAndPersist { it.copy(nodeConfig = it.nodeConfig.copy(isSellingActive = false)) }
            _uiState.update { it.copy(liveThroughputMbps = 0.0, nodePauseReason = null) }
        } else {
            if (_uiState.value.appState.user.isFrozen) {
                showToast("Account is frozen. Contact Admin Console.")
                return
            }
            updateAndPersist { it.copy(nodeConfig = it.nodeConfig.copy(isSellingActive = true)) }
            startSellingLoop()
        }
    }

    private fun startSellingLoop() {
        sellingJob?.cancel()
        sellingJob = viewModelScope.launch {
            while (true) {
                val telemetry = engine.readTelemetry()
                val snapshot = _uiState.value.appState
                val tick = engine.sampleBandwidthTick(
                    telemetry = telemetry,
                    config = snapshot.nodeConfig,
                    todayMbShared = snapshot.user.todayMbShared
                )

                if (tick == null) {
                    val reason = when {
                        !telemetry.isConnected -> "Waiting for internet connection"
                        snapshot.nodeConfig.wifiOnlyMode && telemetry.networkMode != NetworkMode.WIFI ->
                            "Paused: Wi-Fi Only Guard enabled"
                        telemetry.batteryPct < snapshot.nodeConfig.pauseBelowBatteryPct ->
                            "Paused: Battery below ${snapshot.nodeConfig.pauseBelowBatteryPct}%"
                        snapshot.user.todayMbShared >= snapshot.nodeConfig.dailyCapMb ->
                            "Daily cap (${snapshot.nodeConfig.dailyCapMb / 1024} GB) reached"
                        else -> "Node standing by"
                    }
                    _uiState.update {
                        it.copy(
                            telemetry = telemetry,
                            liveThroughputMbps = 0.0,
                            nodePauseReason = reason
                        )
                    }
                } else {
                    val (speedMbps, mbShared) = tick
                    val earned = FinancialEngine.calculateBandwidthEarned(
                        mbShared = mbShared,
                        networkMode = telemetry.networkMode,
                        totalGbSold = snapshot.user.totalGbSold,
                        rates = snapshot.rates
                    )

                    updateAndPersist { st ->
                        val u = st.user
                        val updatedUser = u.copy(
                            balanceInr = FinancialEngine.roundMoney(u.balanceInr + earned),
                            totalEarnedInr = FinancialEngine.roundMoney(u.totalEarnedInr + earned),
                            totalGbSold = ((u.totalGbSold + (mbShared / 1024.0)) * 10000).toInt() / 10000.0,
                            todayMbShared = FinancialEngine.roundMoney(u.todayMbShared + mbShared),
                            xpPoints = u.xpPoints + max(1, (mbShared / 2.0).toInt())
                        )
                        val updatedDays = st.dailyStats.mapIndexed { idx, day ->
                            if (idx == st.dailyStats.lastIndex) {
                                day.copy(
                                    mbShared = FinancialEngine.roundMoney(day.mbShared + mbShared),
                                    earnedInr = FinancialEngine.roundMoney(day.earnedInr + earned)
                                )
                            } else {
                                day
                            }
                        }
                        st.copy(user = updatedUser, dailyStats = updatedDays)
                    }

                    _uiState.update { cur ->
                        val nextWave = (cur.throughputHistory.drop(1) + speedMbps.toFloat())
                        cur.copy(
                            telemetry = telemetry,
                            liveThroughputMbps = FinancialEngine.roundMoney(speedMbps),
                            throughputHistory = nextWave,
                            nodePauseReason = null
                        )
                    }

                    val token = _uiState.value.backendToken
                    if (token != null) {
                        api.syncHeartbeat(
                            baseUrl = snapshot.nodeConfig.serverUrl,
                            token = token,
                            mbShared = mbShared,
                            networkType = telemetry.networkMode.apiValue,
                            batteryPct = telemetry.batteryPct
                        )
                    }
                }
                delay(2000)
            }
        }
    }

    fun updateNodeConfig(config: NodeConfig) {
        updateAndPersist { it.copy(nodeConfig = config) }
    }

    fun tryConnectBackend(url: String, silent: Boolean = false) {
        updateNodeConfig(_uiState.value.appState.nodeConfig.copy(serverUrl = url))
        viewModelScope.launch {
            val ok = api.pingHealth(url)
            val tok = if (ok) api.loginDemo(url, "user") else null
            _uiState.update {
                it.copy(
                    backendConnected = tok != null,
                    backendToken = tok,
                    toastMessage = when {
                        tok != null -> "Synced with DataVault Backend API"
                        !silent -> "Backend unreachable — Running Offline + Local Sync mode"
                        else -> it.toastMessage
                    }
                )
            }
        }
    }

    fun claimDailyStreak() {
        val today = SimpleDateFormat("yyyy-MM-dd", Locale.US).format(Date())
        val user = _uiState.value.appState.user
        if (user.lastCheckinDate == today) {
            showToast("Today's streak reward already claimed!")
            return
        }
        val nextStreak = user.streakDays + 1
        val bonus = minOf(50.0, 5.0 + nextStreak * 2.0)
        val xp = 50 + nextStreak * 15
        updateAndPersist { st ->
            st.copy(
                user = st.user.copy(
                    streakDays = nextStreak,
                    lastCheckinDate = today,
                    balanceInr = FinancialEngine.roundMoney(st.user.balanceInr + bonus),
                    totalEarnedInr = FinancialEngine.roundMoney(st.user.totalEarnedInr + bonus),
                    xpPoints = st.user.xpPoints + xp
                )
            )
        }
        showToast("Day $nextStreak Streak Claimed: +₹${bonus.toInt()} & +$xp XP")
    }

    fun verifyUpi(vpa: String) {
        val res = FinancialEngine.verifyUpiLocal(vpa, _uiState.value.appState.user.name)
        _uiState.update {
            it.copy(
                verifiedUpiResult = res,
                toastMessage = if (res == null) "Enter a valid UPI ID (e.g. name@okicici)" else null
            )
        }
    }

    fun clearUpiVerification() {
        _uiState.update { it.copy(verifiedUpiResult = null) }
    }

    fun lookupIfsc(ifsc: String) {
        val clean = ifsc.trim().uppercase()
        if (!FinancialEngine.isValidIfsc(clean)) {
            _uiState.update {
                it.copy(
                    lookedUpIfsc = null,
                    toastMessage = "Invalid 11-char IFSC (e.g. HDFC0000240)"
                )
            }
            return
        }
        val offline = IndianBanksDirectory.lookupOffline(clean)
        _uiState.update { it.copy(lookedUpIfsc = offline) }
        viewModelScope.launch {
            val remote = api.lookupIfscRemote(clean)
            if (remote != null) {
                _uiState.update { it.copy(lookedUpIfsc = remote) }
            }
        }
    }

    fun addUpiMethod(vpa: String, holderName: String, setPrimary: Boolean) {
        val verified = FinancialEngine.verifyUpiLocal(vpa, holderName)
        if (verified == null) {
            showToast("Invalid UPI VPA format")
            return
        }
        val method = PayoutMethod(
            id = "pm_${System.currentTimeMillis()}",
            type = "UPI",
            label = "${verified.providerApp} UPI",
            upiVpa = verified.upiVpa,
            upiApp = verified.providerApp,
            accountHolderName = holderName.ifBlank { verified.beneficiaryName }.uppercase(),
            bankName = verified.sponsorBank,
            isVerified = true,
            isPrimary = setPrimary
        )
        updateAndPersist { st ->
            val updatedList = st.payoutMethods.map {
                if (setPrimary) it.copy(isPrimary = false) else it
            } + method
            st.copy(payoutMethods = updatedList)
        }
        _uiState.update { it.copy(verifiedUpiResult = null) }
        showToast("Added verified UPI ID: ${verified.upiVpa}")
    }

    fun addBankMethod(
        holderName: String,
        accountNumber: String,
        confirmAccountNumber: String,
        ifscCode: String,
        setPrimary: Boolean
    ): Boolean {
        val cleanAcc = accountNumber.replace(" ", "")
        val cleanConfirm = confirmAccountNumber.replace(" ", "")
        val cleanIfsc = ifscCode.trim().uppercase()

        if (holderName.trim().length < 3) {
            showToast("Enter account holder's full name")
            return false
        }
        if (!Regex("^\\d{9,18}$").matches(cleanAcc)) {
            showToast("Account number must be 9–18 digits")
            return false
        }
        if (cleanAcc != cleanConfirm) {
            showToast("Account numbers do not match")
            return false
        }
        val bankInfo = _uiState.value.lookedUpIfsc
            ?.takeIf { it.ifsc == cleanIfsc }
            ?: IndianBanksDirectory.lookupOffline(cleanIfsc)
        if (bankInfo == null) {
            showToast("Enter valid 11-character IFSC code")
            return false
        }

        val method = PayoutMethod(
            id = "pm_${System.currentTimeMillis()}",
            type = "BANK",
            label = "${bankInfo.bank} ${FinancialEngine.maskAccountNumber(cleanAcc)}",
            accountHolderName = holderName.trim().uppercase(),
            accountNumberMasked = FinancialEngine.maskAccountNumber(cleanAcc),
            ifscCode = cleanIfsc,
            bankName = bankInfo.bank,
            branchName = bankInfo.branch,
            isVerified = true,
            isPrimary = setPrimary
        )
        updateAndPersist { st ->
            val updatedList = st.payoutMethods.map {
                if (setPrimary) it.copy(isPrimary = false) else it
            } + method
            st.copy(payoutMethods = updatedList)
        }
        _uiState.update { it.copy(lookedUpIfsc = null) }
        showToast("Added Bank Account (${bankInfo.bank})")
        return true
    }

    fun deletePayoutMethod(id: String) {
        updateAndPersist { st ->
            st.copy(payoutMethods = st.payoutMethods.filterNot { it.id == id })
        }
        showToast("Payout method removed")
    }

    fun getWithdrawalQuote(amount: Double, rail: PayoutRail): WithdrawalQuote {
        val st = _uiState.value.appState
        return FinancialEngine.calculateWithdrawalQuote(
            grossAmount = amount,
            rail = rail,
            tier = st.user.vipTier,
            ytdWithdrawn = st.user.ytdWithdrawnInr,
            kycStatus = st.user.kycEnum,
            rates = st.rates
        )
    }

    fun executeWithdrawal(
        method: PayoutMethod,
        rail: PayoutRail,
        amount: Double,
        enteredPin: String
    ): Boolean {
        val st = _uiState.value.appState
        if (enteredPin != st.pinCode) {
            showToast("Incorrect 4-digit Transaction PIN")
            return false
        }
        if (st.user.isFrozen) {
            showToast("Account frozen pending review")
            return false
        }

        val quote = getWithdrawalQuote(amount, rail)
        if (amount < quote.minAllowed) {
            showToast("Minimum ${rail.label} withdrawal is ₹${quote.minAllowed.toInt()}")
            return false
        }
        if (amount > st.user.balanceInr) {
            showToast("Insufficient withdrawable balance")
            return false
        }
        if (amount > quote.singleTxnLimitInr) {
            showToast("Exceeds single txn limit ₹${quote.singleTxnLimitInr.toInt()} (complete KYC to unlock higher)")
            return false
        }

        val highValueOrUnverified = amount >= 1500.0 || st.user.kycStatus != "verified"
        val status = when {
            highValueOrUnverified -> "pending"
            rail == PayoutRail.NEFT -> "processing"
            else -> "settled"
        }

        val prefix = when (rail) {
            PayoutRail.UPI -> "UPI"
            PayoutRail.IMPS -> "IMPS"
            PayoutRail.NEFT -> "NEFT"
        }
        val utr = if (status == "settled") {
            "$prefix${System.currentTimeMillis().toString().takeLast(8)}${Random.nextInt(1000, 9999)}"
        } else {
            null
        }
        val destLabel = if (method.type == "UPI") {
            method.upiVpa ?: method.label
        } else {
            "${method.bankName ?: "Bank"} ${method.accountNumberMasked ?: ""}".trim()
        }
        val destSub = if (method.type == "UPI") {
            "${method.upiApp ?: "UPI"} • ${method.accountHolderName}"
        } else {
            "${method.ifscCode ?: ""} • ${method.branchName ?: ""}"
        }

        val nowLabel = SimpleDateFormat("dd MMM, hh:mm a", Locale.US).format(Date())
        val receipt = WithdrawalReceipt(
            id = "wd_${System.currentTimeMillis().toString().takeLast(5)}",
            userId = st.user.id,
            userName = st.user.name,
            rail = rail.name,
            destinationLabel = destLabel,
            destinationSub = destSub,
            grossAmount = quote.grossAmount,
            platformFee = quote.platformFee,
            tdsAmount = quote.tdsAmount,
            netAmount = quote.netAmount,
            status = status,
            gatewayProvider = if (rail == PayoutRail.UPI) "razorpayx-payouts" else "cashfree-imps",
            gatewayPayoutId = "pout_${Random.nextInt(100000, 999999)}",
            utrNumber = utr,
            riskScore = if (highValueOrUnverified) 38 else 9,
            createdAt = nowLabel
        )

        updateAndPersist { cur ->
            cur.copy(
                user = cur.user.copy(
                    balanceInr = FinancialEngine.roundMoney(cur.user.balanceInr - quote.grossAmount),
                    totalWithdrawnInr = FinancialEngine.roundMoney(cur.user.totalWithdrawnInr + quote.netAmount),
                    ytdWithdrawnInr = FinancialEngine.roundMoney(cur.user.ytdWithdrawnInr + quote.grossAmount),
                    tdsDeductedInr = FinancialEngine.roundMoney(cur.user.tdsDeductedInr + quote.tdsAmount)
                ),
                withdrawals = listOf(receipt) + cur.withdrawals
            )
        }
        _uiState.update { it.copy(activeReceipt = receipt) }
        return true
    }

    fun openReceipt(receipt: WithdrawalReceipt) {
        _uiState.update { it.copy(activeReceipt = receipt) }
    }

    fun closeReceipt() {
        _uiState.update { it.copy(activeReceipt = null) }
    }

    fun submitKyc(pan: String, aadhaar: String): Boolean {
        val cleanPan = pan.trim().uppercase()
        val cleanAadhaar = aadhaar.replace(" ", "").trim()
        if (!FinancialEngine.isValidPan(cleanPan)) {
            showToast("Invalid PAN (expected e.g. ABCDE1234F)")
            return false
        }
        if (!FinancialEngine.isValidAadhaar(cleanAadhaar)) {
            showToast("Aadhaar must be 12 digits")
            return false
        }
        updateAndPersist { st ->
            st.copy(
                user = st.user.copy(
                    kycStatus = "pending",
                    kycPanMasked = "${cleanPan.take(2)}••••${cleanPan.takeLast(2)}",
                    kycAadhaarLast4 = cleanAadhaar.takeLast(4)
                )
            )
        }
        showToast("KYC submitted! Use Admin Mode to verify instantly.")
        return true
    }

    fun changePin(currentPin: String, newPin: String): Boolean {
        val st = _uiState.value.appState
        if (currentPin != st.pinCode) {
            showToast("Current PIN is incorrect")
            return false
        }
        if (!Regex("^\\d{4}$").matches(newPin)) {
            showToast("New PIN must be 4 digits")
            return false
        }
        updateAndPersist { it.copy(pinCode = newPin) }
        showToast("4-digit Transaction PIN updated")
        return true
    }

    fun toggleAdminMode(enabled: Boolean) {
        _uiState.update { it.copy(isAdminMode = enabled) }
    }

    fun adminApproveWithdrawal(id: String) {
        updateAndPersist { st ->
            st.copy(
                withdrawals = st.withdrawals.map { w ->
                    if (w.id == id && (w.status == "pending" || w.status == "processing")) {
                        w.copy(
                            status = "settled",
                            utrNumber = w.utrNumber ?: "${w.rail}${System.currentTimeMillis().toString().takeLast(8)}91"
                        )
                    } else w
                }
            )
        }
        showToast("Admin settled withdrawal $id")
    }

    fun adminRejectWithdrawal(id: String, reason: String) {
        var target: WithdrawalReceipt? = null
        updateAndPersist { st ->
            val updatedList = st.withdrawals.map { w ->
                if (w.id == id && (w.status == "pending" || w.status == "processing")) {
                    target = w
                    w.copy(status = "rejected", rejectionReason = reason)
                } else w
            }
            val updatedUser = if (target != null && target!!.userId == st.user.id) {
                st.user.copy(
                    balanceInr = FinancialEngine.roundMoney(st.user.balanceInr + target!!.grossAmount),
                    totalWithdrawnInr = FinancialEngine.roundMoney(max(0.0, st.user.totalWithdrawnInr - target!!.netAmount)),
                    ytdWithdrawnInr = FinancialEngine.roundMoney(max(0.0, st.user.ytdWithdrawnInr - target!!.grossAmount)),
                    tdsDeductedInr = FinancialEngine.roundMoney(max(0.0, st.user.tdsDeductedInr - target!!.tdsAmount))
                )
            } else st.user
            st.copy(user = updatedUser, withdrawals = updatedList)
        }
        showToast("Rejected $id & refunded balance")
    }

    fun adminUpdateRates(rates: PlatformRates) {
        updateAndPersist { it.copy(rates = rates) }
        showToast("Live platform ₹/GB rates updated")
    }

    fun adminVerifyUserKyc() {
        updateAndPersist { st ->
            st.copy(user = st.user.copy(kycStatus = "verified"))
        }
        showToast("User KYC approved -> Diamond/Tier limits unlocked")
    }

    fun adminResolveAlert(alertId: String) {
        updateAndPersist { st ->
            st.copy(
                fraudAlerts = st.fraudAlerts.map {
                    if (it.id == alertId) it.copy(resolved = true) else it
                }
            )
        }
        showToast("Security alert resolved")
    }
}
