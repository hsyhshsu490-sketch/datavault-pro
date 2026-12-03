package com.datavault.pro.viewmodel

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.datavault.pro.data.AuthSessionPrefs
import com.datavault.pro.data.FinancialEngine
import com.datavault.pro.data.LocalStore
import com.datavault.pro.model.BandwidthDayStat
import com.datavault.pro.model.IfscLookupResult
import com.datavault.pro.model.LeaderboardEntry
import com.datavault.pro.model.NetworkMode
import com.datavault.pro.model.NodeConfig
import com.datavault.pro.model.PayoutMethod
import com.datavault.pro.model.PayoutRail
import com.datavault.pro.model.PlatformRates
import com.datavault.pro.model.ReferralItem
import com.datavault.pro.model.UpiVerifyResult
import com.datavault.pro.model.UserProfile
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
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch

data class MainUiState(
    val sessionToken: String = "",
    val isAuthenticated: Boolean = false,
    val isAuthLoading: Boolean = false,
    val user: UserProfile = UserProfile(),
    val rates: PlatformRates = PlatformRates(),
    val nodeConfig: NodeConfig = NodeConfig(),
    val dailyStats: List<BandwidthDayStat> = emptyList(),
    val payoutMethods: List<PayoutMethod> = emptyList(),
    val withdrawals: List<WithdrawalReceipt> = emptyList(),
    val referrals: List<ReferralItem> = emptyList(),
    val leaderboard: List<LeaderboardEntry> = emptyList(),
    val telemetry: DeviceTelemetry = DeviceTelemetry(
        isConnected = true,
        networkMode = NetworkMode.WIFI,
        linkSpeedMbps = 0,
        batteryPct = 100,
        isMetered = false,
        totalDeviceBytes = 0L
    ),
    val liveThroughputMbps: Double = 0.0,
    val throughputHistory: List<Float> = List(12) { 0f },
    val nodePauseReason: String? = null,
    val sseConnected: Boolean = false,
    val toastMessage: String? = null,
    val verifiedUpiResult: UpiVerifyResult? = null,
    val lookedUpIfsc: IfscLookupResult? = null,
    val activeReceipt: WithdrawalReceipt? = null
)

class MainViewModel(application: Application) : AndroidViewModel(application) {
    private val store = LocalStore(application)
    private val api = ApiClient()
    private val engine = BandwidthSharingEngine(application)

    private val initialPrefs = store.load()

    private val _uiState = MutableStateFlow(
        MainUiState(
            sessionToken = initialPrefs.token,
            isAuthenticated = initialPrefs.token.isNotBlank(),
            nodeConfig = initialPrefs.nodeConfig,
            telemetry = engine.readTelemetry()
        )
    )
    val uiState: StateFlow<MainUiState> = _uiState.asStateFlow()

    private var sellingJob: Job? = null
    private var sseJob: Job? = null

    init {
        if (initialPrefs.token.isNotBlank()) {
            startRealtimeSync()
            if (initialPrefs.nodeConfig.isSellingActive) {
                startSellingLoop()
            }
        }
    }

    private fun savePrefs() {
        val st = _uiState.value
        store.save(AuthSessionPrefs(token = st.sessionToken, nodeConfig = st.nodeConfig))
    }

    fun dismissToast() {
        _uiState.update { it.copy(toastMessage = null) }
    }

    fun showToast(msg: String) {
        _uiState.update { it.copy(toastMessage = msg) }
    }

    fun updateServerUrl(url: String) {
        _uiState.update { it.copy(nodeConfig = it.nodeConfig.copy(serverUrl = url.trim())) }
        savePrefs()
    }

    fun testServerConnection(url: String) {
        updateServerUrl(url)
        viewModelScope.launch {
            val ok = api.pingHealth(url)
            showToast(
                if (ok) "Backend server reachable (Real-Time SSE Ready)"
                else "Cannot reach $url — check URL or network"
            )
        }
    }

    fun register(
        serverUrl: String,
        name: String,
        phone: String,
        email: String,
        password: String,
        pin: String,
        referralCode: String
    ) {
        updateServerUrl(serverUrl)
        viewModelScope.launch {
            _uiState.update { it.copy(isAuthLoading = true) }
            val res = api.register(serverUrl, name, phone, email, password, pin, referralCode)
            _uiState.update { it.copy(isAuthLoading = false) }
            res.onSuccess { auth ->
                _uiState.update {
                    it.copy(
                        sessionToken = auth.token,
                        isAuthenticated = true,
                        user = auth.user
                    )
                }
                savePrefs()
                startRealtimeSync()
            }.onFailure { err ->
                showToast(err.message ?: "Registration failed")
            }
        }
    }

    fun login(serverUrl: String, phone: String, password: String) {
        updateServerUrl(serverUrl)
        viewModelScope.launch {
            _uiState.update { it.copy(isAuthLoading = true) }
            val res = api.login(serverUrl, phone, password)
            _uiState.update { it.copy(isAuthLoading = false) }
            res.onSuccess { auth ->
                _uiState.update {
                    it.copy(
                        sessionToken = auth.token,
                        isAuthenticated = true,
                        user = auth.user
                    )
                }
                savePrefs()
                startRealtimeSync()
            }.onFailure { err ->
                showToast(err.message ?: "Login failed")
            }
        }
    }

    fun logout() {
        sellingJob?.cancel()
        sseJob?.cancel()
        _uiState.update {
            MainUiState(
                nodeConfig = it.nodeConfig.copy(isSellingActive = false),
                telemetry = engine.readTelemetry()
            )
        }
        savePrefs()
    }

    private fun startRealtimeSync() {
        refreshAllData()
        sseJob?.cancel()
        sseJob = viewModelScope.launch {
            while (isActive && _uiState.value.isAuthenticated) {
                val url = _uiState.value.nodeConfig.serverUrl
                val tok = _uiState.value.sessionToken
                api.streamUserEvents(
                    baseUrl = url,
                    token = tok,
                    onConnected = { connected ->
                        _uiState.update { it.copy(sseConnected = connected) }
                    },
                    onEvent = {
                        refreshAllData()
                    }
                )
                delay(4000)
            }
        }
    }

    fun refreshAllData() {
        val st = _uiState.value
        if (!st.isAuthenticated || st.sessionToken.isBlank()) return
        val url = st.nodeConfig.serverUrl
        val tok = st.sessionToken
        viewModelScope.launch {
            api.fetchDashboard(url, tok).onSuccess { dash ->
                _uiState.update { cur ->
                    cur.copy(
                        user = dash.user,
                        rates = dash.rates,
                        dailyStats = dash.dailyStats,
                        withdrawals = dash.withdrawals
                    )
                }
            }.onFailure { err ->
                if ((err.message ?: "").contains("token", ignoreCase = true)) {
                    logout()
                    showToast("Session expired, please log in again")
                }
            }
            api.fetchPayoutMethods(url, tok).onSuccess { list ->
                _uiState.update { it.copy(payoutMethods = list) }
            }
            val uid = _uiState.value.user.id
            api.fetchGamification(url, tok, uid).onSuccess { gam ->
                _uiState.update {
                    it.copy(referrals = gam.referrals, leaderboard = gam.leaderboard)
                }
            }
        }
    }

    fun toggleSelling() {
        val active = _uiState.value.nodeConfig.isSellingActive
        if (active) {
            sellingJob?.cancel()
            sellingJob = null
            _uiState.update {
                it.copy(
                    nodeConfig = it.nodeConfig.copy(isSellingActive = false),
                    liveThroughputMbps = 0.0,
                    nodePauseReason = null
                )
            }
            savePrefs()
        } else {
            if (_uiState.value.user.isFrozen) {
                showToast("Account is frozen pending security review")
                return
            }
            _uiState.update {
                it.copy(nodeConfig = it.nodeConfig.copy(isSellingActive = true))
            }
            savePrefs()
            startSellingLoop()
        }
    }

    private fun startSellingLoop() {
        sellingJob?.cancel()
        engine.resetCounter()
        sellingJob = viewModelScope.launch {
            while (isActive) {
                val telemetry = engine.readTelemetry()
                val snapshot = _uiState.value
                val measurement = engine.measureRealDelta(
                    telemetry = telemetry,
                    config = snapshot.nodeConfig,
                    todayMbShared = snapshot.user.todayMbShared
                )

                if (measurement == null) {
                    val reason = when {
                        !telemetry.isConnected -> "Waiting for internet connection"
                        snapshot.nodeConfig.wifiOnlyMode && telemetry.networkMode != NetworkMode.WIFI ->
                            "Paused: Wi-Fi Only Guard active"
                        telemetry.batteryPct > 0 && telemetry.batteryPct < snapshot.nodeConfig.pauseBelowBatteryPct ->
                            "Paused: Battery below ${snapshot.nodeConfig.pauseBelowBatteryPct}%"
                        snapshot.user.todayMbShared >= snapshot.nodeConfig.dailyCapMb ->
                            "Daily cap (${snapshot.nodeConfig.dailyCapMb / 1024} GB) reached"
                        else -> "Node paused"
                    }
                    _uiState.update {
                        it.copy(
                            telemetry = telemetry,
                            liveThroughputMbps = 0.0,
                            nodePauseReason = reason
                        )
                    }
                } else {
                    _uiState.update { cur ->
                        val nextWave = cur.throughputHistory.drop(1) + measurement.speedMbps.toFloat()
                        cur.copy(
                            telemetry = telemetry,
                            liveThroughputMbps = FinancialEngine.roundMoney(measurement.speedMbps),
                            throughputHistory = nextWave,
                            nodePauseReason = null
                        )
                    }

                    // Only transmit & credit real bytes measured by TrafficStats (>= 0.01 MB)
                    if (measurement.mbTransferred >= 0.01 && snapshot.sessionToken.isNotBlank()) {
                        api.sendBandwidthHeartbeat(
                            baseUrl = snapshot.nodeConfig.serverUrl,
                            token = snapshot.sessionToken,
                            mbShared = measurement.mbTransferred,
                            networkType = telemetry.networkMode.apiValue,
                            batteryPct = telemetry.batteryPct
                        ).onSuccess { updatedUser ->
                            _uiState.update { it.copy(user = updatedUser) }
                        }
                    }
                }
                delay(2000)
            }
        }
    }

    fun updateNodeConfig(config: NodeConfig) {
        _uiState.update { it.copy(nodeConfig = config) }
        savePrefs()
    }

    fun claimDailyStreak() {
        val st = _uiState.value
        viewModelScope.launch {
            api.claimDailyCheckin(st.nodeConfig.serverUrl, st.sessionToken)
                .onSuccess { updated ->
                    _uiState.update { it.copy(user = updated) }
                    showToast("Streak checked in! Day ${updated.streakDays}")
                }
                .onFailure { err ->
                    showToast(err.message ?: "Check-in failed")
                }
        }
    }

    fun verifyUpi(vpa: String) {
        val st = _uiState.value
        viewModelScope.launch {
            api.verifyUpi(st.nodeConfig.serverUrl, st.sessionToken, vpa)
                .onSuccess { res ->
                    _uiState.update { it.copy(verifiedUpiResult = res) }
                }
                .onFailure { err ->
                    _uiState.update { it.copy(verifiedUpiResult = null) }
                    showToast(err.message ?: "Invalid UPI ID")
                }
        }
    }

    fun clearUpiVerification() {
        _uiState.update { it.copy(verifiedUpiResult = null) }
    }

    fun lookupIfsc(ifsc: String) {
        val st = _uiState.value
        viewModelScope.launch {
            api.lookupIfsc(st.nodeConfig.serverUrl, st.sessionToken, ifsc)
                .onSuccess { info ->
                    _uiState.update { it.copy(lookedUpIfsc = info) }
                }
                .onFailure { err ->
                    _uiState.update { it.copy(lookedUpIfsc = null) }
                    showToast(err.message ?: "IFSC lookup failed")
                }
        }
    }

    fun addUpiMethod(vpa: String, holderName: String, setPrimary: Boolean, onDone: () -> Unit) {
        val st = _uiState.value
        viewModelScope.launch {
            api.addUpiMethod(st.nodeConfig.serverUrl, st.sessionToken, vpa, holderName, setPrimary)
                .onSuccess {
                    _uiState.update { it.copy(verifiedUpiResult = null) }
                    refreshAllData()
                    showToast("UPI ID saved")
                    onDone()
                }
                .onFailure { err ->
                    showToast(err.message ?: "Unable to save UPI ID")
                }
        }
    }

    fun addBankMethod(
        holderName: String,
        accountNumber: String,
        confirmAccountNumber: String,
        ifscCode: String,
        setPrimary: Boolean,
        onDone: () -> Unit
    ) {
        val st = _uiState.value
        viewModelScope.launch {
            api.addBankMethod(
                st.nodeConfig.serverUrl,
                st.sessionToken,
                holderName,
                accountNumber,
                confirmAccountNumber,
                ifscCode,
                setPrimary
            ).onSuccess {
                _uiState.update { it.copy(lookedUpIfsc = null) }
                refreshAllData()
                showToast("Bank account verified & linked")
                onDone()
            }.onFailure { err ->
                showToast(err.message ?: "Unable to link bank account")
            }
        }
    }

    fun deletePayoutMethod(id: String) {
        val st = _uiState.value
        viewModelScope.launch {
            api.deletePayoutMethod(st.nodeConfig.serverUrl, st.sessionToken, id)
                .onSuccess {
                    refreshAllData()
                    showToast("Payout method removed")
                }
                .onFailure { err ->
                    showToast(err.message ?: "Failed to remove method")
                }
        }
    }

    fun getWithdrawalQuote(amount: Double, rail: PayoutRail): WithdrawalQuote {
        val st = _uiState.value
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
        enteredPin: String,
        onSuccess: () -> Unit
    ) {
        val st = _uiState.value
        viewModelScope.launch {
            api.withdraw(st.nodeConfig.serverUrl, st.sessionToken, method.id, rail.name, amount, enteredPin)
                .onSuccess { (receipt, updatedUser) ->
                    _uiState.update {
                        it.copy(
                            user = updatedUser,
                            withdrawals = listOf(receipt) + it.withdrawals,
                            activeReceipt = receipt
                        )
                    }
                    onSuccess()
                }
                .onFailure { err ->
                    showToast(err.message ?: "Withdrawal failed")
                }
        }
    }

    fun openReceipt(receipt: WithdrawalReceipt) {
        _uiState.update { it.copy(activeReceipt = receipt) }
    }

    fun closeReceipt() {
        _uiState.update { it.copy(activeReceipt = null) }
    }

    fun submitKyc(pan: String, aadhaar: String, onSuccess: () -> Unit) {
        val st = _uiState.value
        viewModelScope.launch {
            api.submitKyc(st.nodeConfig.serverUrl, st.sessionToken, pan, aadhaar)
                .onSuccess { updatedUser ->
                    _uiState.update { it.copy(user = updatedUser) }
                    showToast("KYC submitted to Admin verification queue")
                    onSuccess()
                }
                .onFailure { err ->
                    showToast(err.message ?: "KYC submission failed")
                }
        }
    }

    fun changePin(currentPin: String, newPin: String, onSuccess: () -> Unit) {
        val st = _uiState.value
        viewModelScope.launch {
            api.changePin(st.nodeConfig.serverUrl, st.sessionToken, currentPin, newPin)
                .onSuccess {
                    showToast("Transaction PIN updated")
                    onSuccess()
                }
                .onFailure { err ->
                    showToast(err.message ?: "PIN update failed")
                }
        }
    }
}
