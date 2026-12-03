package com.datavault.pro.network

import com.datavault.pro.model.BandwidthDayStat
import com.datavault.pro.model.IfscLookupResult
import com.datavault.pro.model.LeaderboardEntry
import com.datavault.pro.model.PayoutMethod
import com.datavault.pro.model.PlatformRates
import com.datavault.pro.model.ReferralItem
import com.datavault.pro.model.UpiVerifyResult
import com.datavault.pro.model.UserProfile
import com.datavault.pro.model.WithdrawalReceipt
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.isActive
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.doubleOrNull
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.put
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import java.util.concurrent.TimeUnit

data class DashboardPayload(
    val user: UserProfile,
    val rates: PlatformRates,
    val dailyStats: List<BandwidthDayStat>,
    val withdrawals: List<WithdrawalReceipt>
)

data class GamificationPayload(
    val referralCode: String,
    val referralPercent: Double,
    val referrals: List<ReferralItem>,
    val leaderboard: List<LeaderboardEntry>
)

data class AuthPayload(
    val token: String,
    val user: UserProfile
)

class ApiClient {
    private val json = Json { ignoreUnknownKeys = true }
    private val client = OkHttpClient.Builder()
        .connectTimeout(5, TimeUnit.SECONDS)
        .readTimeout(10, TimeUnit.SECONDS)
        .build()

    private val sseClient = OkHttpClient.Builder()
        .connectTimeout(5, TimeUnit.SECONDS)
        .readTimeout(0, TimeUnit.MILLISECONDS)
        .build()

    private val mediaType = "application/json; charset=utf-8".toMediaType()

    private fun clean(baseUrl: String): String = baseUrl.trim().trimEnd('/')

    private fun parseError(body: String?, status: Int): String {
        return try {
            val obj = json.parseToJsonElement(body ?: "{}").jsonObject
            obj["error"]?.jsonPrimitive?.content ?: "Request failed ($status)"
        } catch (_: Exception) {
            "Request failed ($status)"
        }
    }

    suspend fun pingHealth(baseUrl: String): Boolean = withContext(Dispatchers.IO) {
        try {
            val req = Request.Builder().url("${clean(baseUrl)}/api/health").get().build()
            client.newCall(req).execute().use { it.isSuccessful }
        } catch (_: Exception) {
            false
        }
    }

    suspend fun register(
        baseUrl: String,
        name: String,
        phone: String,
        email: String,
        password: String,
        pin: String,
        referralCode: String
    ): Result<AuthPayload> = withContext(Dispatchers.IO) {
        runCatching {
            val payload = buildJsonObject {
                put("name", name)
                put("phone", phone)
                put("email", email)
                put("password", password)
                put("pin", pin)
                if (referralCode.isNotBlank()) put("referralCode", referralCode)
            }.toString()
            val req = Request.Builder()
                .url("${clean(baseUrl)}/api/auth/register")
                .post(payload.toRequestBody(mediaType))
                .build()
            client.newCall(req).execute().use { res ->
                val raw = res.body?.string()
                if (!res.isSuccessful) error(parseError(raw, res.code))
                val obj = json.parseToJsonElement(raw ?: "{}").jsonObject
                AuthPayload(
                    token = obj["token"]!!.jsonPrimitive.content,
                    user = parseUser(obj["user"]!!.jsonObject)
                )
            }
        }
    }

    suspend fun login(
        baseUrl: String,
        phone: String,
        password: String
    ): Result<AuthPayload> = withContext(Dispatchers.IO) {
        runCatching {
            val payload = buildJsonObject {
                put("phone", phone)
                put("password", password)
            }.toString()
            val req = Request.Builder()
                .url("${clean(baseUrl)}/api/auth/login")
                .post(payload.toRequestBody(mediaType))
                .build()
            client.newCall(req).execute().use { res ->
                val raw = res.body?.string()
                if (!res.isSuccessful) error(parseError(raw, res.code))
                val obj = json.parseToJsonElement(raw ?: "{}").jsonObject
                AuthPayload(
                    token = obj["token"]!!.jsonPrimitive.content,
                    user = parseUser(obj["user"]!!.jsonObject)
                )
            }
        }
    }

    suspend fun fetchDashboard(baseUrl: String, token: String): Result<DashboardPayload> =
        withContext(Dispatchers.IO) {
            runCatching {
                val req = Request.Builder()
                    .url("${clean(baseUrl)}/api/dashboard")
                    .header("Authorization", "Bearer $token")
                    .get()
                    .build()
                client.newCall(req).execute().use { res ->
                    val raw = res.body?.string()
                    if (!res.isSuccessful) error(parseError(raw, res.code))
                    val obj = json.parseToJsonElement(raw ?: "{}").jsonObject
                    DashboardPayload(
                        user = parseUser(obj["user"]!!.jsonObject),
                        rates = parseRates(obj["rates"]!!.jsonObject),
                        dailyStats = parseDailyStats(obj["dailyStats"]?.jsonArray),
                        withdrawals = parseWithdrawals(obj["recentWithdrawals"]?.jsonArray)
                    )
                }
            }
        }

    suspend fun fetchGamification(
        baseUrl: String,
        token: String,
        currentUserId: String
    ): Result<GamificationPayload> = withContext(Dispatchers.IO) {
        runCatching {
            val req = Request.Builder()
                .url("${clean(baseUrl)}/api/gamification/overview")
                .header("Authorization", "Bearer $token")
                .get()
                .build()
            client.newCall(req).execute().use { res ->
                val raw = res.body?.string()
                if (!res.isSuccessful) error(parseError(raw, res.code))
                val obj = json.parseToJsonElement(raw ?: "{}").jsonObject
                val refs = obj["referrals"]?.jsonArray?.map { el ->
                    val r = el.jsonObject
                    ReferralItem(
                        name = r["name"]?.jsonPrimitive?.content ?: "",
                        totalGbSold = r["total_gb_sold"]?.jsonPrimitive?.doubleOrNull ?: 0.0,
                        totalEarnedInr = r["total_earned_inr"]?.jsonPrimitive?.doubleOrNull ?: 0.0,
                        createdAt = r["created_at"]?.jsonPrimitive?.content ?: ""
                    )
                } ?: emptyList()
                val board = obj["leaderboard"]?.jsonArray?.map { el ->
                    val b = el.jsonObject
                    val id = b["id"]?.jsonPrimitive?.content ?: ""
                    LeaderboardEntry(
                        id = id,
                        name = b["name"]?.jsonPrimitive?.content ?: "",
                        totalGbSold = b["total_gb_sold"]?.jsonPrimitive?.doubleOrNull ?: 0.0,
                        totalEarnedInr = b["total_earned_inr"]?.jsonPrimitive?.doubleOrNull ?: 0.0,
                        streakDays = b["streak_days"]?.jsonPrimitive?.intOrNull ?: 0,
                        isCurrentUser = id == currentUserId
                    )
                } ?: emptyList()
                GamificationPayload(
                    referralCode = obj["referralCode"]?.jsonPrimitive?.content ?: "",
                    referralPercent = obj["referralCommissionPercent"]?.jsonPrimitive?.doubleOrNull ?: 10.0,
                    referrals = refs,
                    leaderboard = board
                )
            }
        }
    }

    suspend fun sendBandwidthHeartbeat(
        baseUrl: String,
        token: String,
        mbShared: Double,
        networkType: String,
        batteryPct: Int
    ): Result<UserProfile> = withContext(Dispatchers.IO) {
        runCatching {
            val payload = buildJsonObject {
                put("mbShared", mbShared)
                put("networkType", networkType)
                put("batteryPct", batteryPct)
            }.toString()
            val req = Request.Builder()
                .url("${clean(baseUrl)}/api/bandwidth/heartbeat")
                .header("Authorization", "Bearer $token")
                .post(payload.toRequestBody(mediaType))
                .build()
            client.newCall(req).execute().use { res ->
                val raw = res.body?.string()
                if (!res.isSuccessful) error(parseError(raw, res.code))
                val obj = json.parseToJsonElement(raw ?: "{}").jsonObject
                parseUser(obj["user"]!!.jsonObject)
            }
        }
    }

    suspend fun claimDailyCheckin(baseUrl: String, token: String): Result<UserProfile> =
        withContext(Dispatchers.IO) {
            runCatching {
                val req = Request.Builder()
                    .url("${clean(baseUrl)}/api/gamification/checkin")
                    .header("Authorization", "Bearer $token")
                    .post("{}".toRequestBody(mediaType))
                    .build()
                client.newCall(req).execute().use { res ->
                    val raw = res.body?.string()
                    if (!res.isSuccessful) error(parseError(raw, res.code))
                    val obj = json.parseToJsonElement(raw ?: "{}").jsonObject
                    parseUser(obj["user"]!!.jsonObject)
                }
            }
        }

    suspend fun verifyUpi(baseUrl: String, token: String, vpa: String): Result<UpiVerifyResult> =
        withContext(Dispatchers.IO) {
            runCatching {
                val payload = buildJsonObject { put("upiVpa", vpa) }.toString()
                val req = Request.Builder()
                    .url("${clean(baseUrl)}/api/payouts/verify-upi")
                    .header("Authorization", "Bearer $token")
                    .post(payload.toRequestBody(mediaType))
                    .build()
                client.newCall(req).execute().use { res ->
                    val raw = res.body?.string()
                    if (!res.isSuccessful) error(parseError(raw, res.code))
                    val obj = json.parseToJsonElement(raw ?: "{}").jsonObject
                    UpiVerifyResult(
                        valid = obj["valid"]?.jsonPrimitive?.booleanOrNull ?: true,
                        upiVpa = obj["upiVpa"]?.jsonPrimitive?.content ?: vpa,
                        providerApp = obj["providerApp"]?.jsonPrimitive?.content ?: "UPI",
                        sponsorBank = obj["sponsorBank"]?.jsonPrimitive?.content ?: "",
                        verificationSource = obj["verificationSource"]?.jsonPrimitive?.content ?: "syntax_and_npci_handle"
                    )
                }
            }
        }

    suspend fun lookupIfsc(
        baseUrl: String,
        token: String,
        ifsc: String
    ): Result<IfscLookupResult> = withContext(Dispatchers.IO) {
        runCatching {
            val req = Request.Builder()
                .url("${clean(baseUrl)}/api/payouts/ifsc/${ifsc.trim().uppercase()}")
                .header("Authorization", "Bearer $token")
                .get()
                .build()
            client.newCall(req).execute().use { res ->
                val raw = res.body?.string()
                if (!res.isSuccessful) error(parseError(raw, res.code))
                val obj = json.parseToJsonElement(raw ?: "{}").jsonObject
                IfscLookupResult(
                    ifsc = obj["ifsc"]?.jsonPrimitive?.content ?: ifsc.uppercase(),
                    bank = obj["bank"]?.jsonPrimitive?.content ?: "",
                    branch = obj["branch"]?.jsonPrimitive?.content ?: "",
                    city = obj["city"]?.jsonPrimitive?.content ?: "",
                    state = obj["state"]?.jsonPrimitive?.content ?: "",
                    imps = obj["imps"]?.jsonPrimitive?.booleanOrNull ?: true,
                    neft = obj["neft"]?.jsonPrimitive?.booleanOrNull ?: true
                )
            }
        }
    }

    suspend fun fetchPayoutMethods(baseUrl: String, token: String): Result<List<PayoutMethod>> =
        withContext(Dispatchers.IO) {
            runCatching {
                val req = Request.Builder()
                    .url("${clean(baseUrl)}/api/payouts/methods")
                    .header("Authorization", "Bearer $token")
                    .get()
                    .build()
                client.newCall(req).execute().use { res ->
                    val raw = res.body?.string()
                    if (!res.isSuccessful) error(parseError(raw, res.code))
                    val obj = json.parseToJsonElement(raw ?: "{}").jsonObject
                    parseMethods(obj["methods"]?.jsonArray)
                }
            }
        }

    suspend fun addUpiMethod(
        baseUrl: String,
        token: String,
        upiVpa: String,
        holderName: String,
        isPrimary: Boolean
    ): Result<PayoutMethod> = withContext(Dispatchers.IO) {
        runCatching {
            val payload = buildJsonObject {
                put("type", "UPI")
                put("upiVpa", upiVpa)
                put("accountHolderName", holderName)
                put("isPrimary", isPrimary)
            }.toString()
            val req = Request.Builder()
                .url("${clean(baseUrl)}/api/payouts/methods")
                .header("Authorization", "Bearer $token")
                .post(payload.toRequestBody(mediaType))
                .build()
            client.newCall(req).execute().use { res ->
                val raw = res.body?.string()
                if (!res.isSuccessful) error(parseError(raw, res.code))
                val obj = json.parseToJsonElement(raw ?: "{}").jsonObject
                parseMethod(obj["method"]!!.jsonObject)
            }
        }
    }

    suspend fun addBankMethod(
        baseUrl: String,
        token: String,
        holderName: String,
        accountNumber: String,
        confirmAccountNumber: String,
        ifscCode: String,
        isPrimary: Boolean
    ): Result<PayoutMethod> = withContext(Dispatchers.IO) {
        runCatching {
            val payload = buildJsonObject {
                put("type", "BANK")
                put("accountHolderName", holderName)
                put("accountNumber", accountNumber)
                put("confirmAccountNumber", confirmAccountNumber)
                put("ifscCode", ifscCode)
                put("isPrimary", isPrimary)
            }.toString()
            val req = Request.Builder()
                .url("${clean(baseUrl)}/api/payouts/methods")
                .header("Authorization", "Bearer $token")
                .post(payload.toRequestBody(mediaType))
                .build()
            client.newCall(req).execute().use { res ->
                val raw = res.body?.string()
                if (!res.isSuccessful) error(parseError(raw, res.code))
                val obj = json.parseToJsonElement(raw ?: "{}").jsonObject
                parseMethod(obj["method"]!!.jsonObject)
            }
        }
    }

    suspend fun deletePayoutMethod(baseUrl: String, token: String, methodId: String): Result<Unit> =
        withContext(Dispatchers.IO) {
            runCatching {
                val req = Request.Builder()
                    .url("${clean(baseUrl)}/api/payouts/methods/$methodId")
                    .header("Authorization", "Bearer $token")
                    .delete()
                    .build()
                client.newCall(req).execute().use { res ->
                    val raw = res.body?.string()
                    if (!res.isSuccessful) error(parseError(raw, res.code))
                }
            }
        }

    suspend fun withdraw(
        baseUrl: String,
        token: String,
        methodId: String,
        rail: String,
        amount: Double,
        pin: String
    ): Result<Pair<WithdrawalReceipt, UserProfile>> = withContext(Dispatchers.IO) {
        runCatching {
            val payload = buildJsonObject {
                put("methodId", methodId)
                put("rail", rail)
                put("amount", amount)
                put("pin", pin)
            }.toString()
            val req = Request.Builder()
                .url("${clean(baseUrl)}/api/payouts/withdraw")
                .header("Authorization", "Bearer $token")
                .post(payload.toRequestBody(mediaType))
                .build()
            client.newCall(req).execute().use { res ->
                val raw = res.body?.string()
                if (!res.isSuccessful) error(parseError(raw, res.code))
                val obj = json.parseToJsonElement(raw ?: "{}").jsonObject
                parseWithdrawal(obj["withdrawal"]!!.jsonObject) to parseUser(obj["user"]!!.jsonObject)
            }
        }
    }

    suspend fun submitKyc(
        baseUrl: String,
        token: String,
        pan: String,
        aadhaar: String
    ): Result<UserProfile> = withContext(Dispatchers.IO) {
        runCatching {
            val payload = buildJsonObject {
                put("pan", pan)
                put("aadhaar", aadhaar)
            }.toString()
            val req = Request.Builder()
                .url("${clean(baseUrl)}/api/kyc/submit")
                .header("Authorization", "Bearer $token")
                .post(payload.toRequestBody(mediaType))
                .build()
            client.newCall(req).execute().use { res ->
                val raw = res.body?.string()
                if (!res.isSuccessful) error(parseError(raw, res.code))
                val obj = json.parseToJsonElement(raw ?: "{}").jsonObject
                parseUser(obj["user"]!!.jsonObject)
            }
        }
    }

    suspend fun changePin(
        baseUrl: String,
        token: String,
        currentPin: String,
        newPin: String
    ): Result<Unit> = withContext(Dispatchers.IO) {
        runCatching {
            val payload = buildJsonObject {
                put("currentPin", currentPin)
                put("newPin", newPin)
            }.toString()
            val req = Request.Builder()
                .url("${clean(baseUrl)}/api/security/pin")
                .header("Authorization", "Bearer $token")
                .post(payload.toRequestBody(mediaType))
                .build()
            client.newCall(req).execute().use { res ->
                val raw = res.body?.string()
                if (!res.isSuccessful) error(parseError(raw, res.code))
            }
        }
    }

    suspend fun streamUserEvents(
        baseUrl: String,
        token: String,
        onConnected: (Boolean) -> Unit,
        onEvent: (String) -> Unit
    ) = withContext(Dispatchers.IO) {
        val req = Request.Builder()
            .url("${clean(baseUrl)}/api/events?token=$token")
            .header("Accept", "text/event-stream")
            .get()
            .build()
        try {
            sseClient.newCall(req).execute().use { res ->
                if (!res.isSuccessful || res.body == null) {
                    onConnected(false)
                    return@withContext
                }
                onConnected(true)
                val source = res.body!!.source()
                var currentEvent = ""
                while (isActive && !source.exhausted()) {
                    val line = source.readUtf8Line() ?: break
                    if (line.startsWith("event:")) {
                        currentEvent = line.removePrefix("event:").trim()
                    } else if (line.isBlank() && currentEvent.isNotEmpty()) {
                        if (currentEvent != "ping" && currentEvent != "connected") {
                            onEvent(currentEvent)
                        }
                        currentEvent = ""
                    }
                }
            }
        } catch (_: Exception) {
            onConnected(false)
        }
    }

    private fun parseUser(obj: JsonObject): UserProfile = UserProfile(
        id = obj["id"]?.jsonPrimitive?.content ?: "",
        name = obj["name"]?.jsonPrimitive?.content ?: "",
        phone = obj["phone"]?.jsonPrimitive?.content ?: "",
        email = obj["email"]?.jsonPrimitive?.content ?: "",
        balanceInr = obj["balanceInr"]?.jsonPrimitive?.doubleOrNull ?: 0.0,
        bonusLockedInr = obj["bonusLockedInr"]?.jsonPrimitive?.doubleOrNull ?: 0.0,
        totalEarnedInr = obj["totalEarnedInr"]?.jsonPrimitive?.doubleOrNull ?: 0.0,
        totalWithdrawnInr = obj["totalWithdrawnInr"]?.jsonPrimitive?.doubleOrNull ?: 0.0,
        ytdWithdrawnInr = obj["ytdWithdrawnInr"]?.jsonPrimitive?.doubleOrNull ?: 0.0,
        tdsDeductedInr = obj["tdsDeductedInr"]?.jsonPrimitive?.doubleOrNull ?: 0.0,
        totalGbSold = obj["totalGbSold"]?.jsonPrimitive?.doubleOrNull ?: 0.0,
        todayMbShared = obj["todayMbShared"]?.jsonPrimitive?.doubleOrNull ?: 0.0,
        streakDays = obj["streakDays"]?.jsonPrimitive?.intOrNull ?: 0,
        lastCheckinDate = obj["lastCheckinDate"]?.jsonPrimitive?.content,
        xpPoints = obj["xpPoints"]?.jsonPrimitive?.intOrNull ?: 0,
        referralCode = obj["referralCode"]?.jsonPrimitive?.content ?: "",
        kycStatus = obj["kycStatus"]?.jsonPrimitive?.content ?: "unverified",
        kycPanMasked = obj["kycPanMasked"]?.jsonPrimitive?.content,
        kycAadhaarLast4 = obj["kycAadhaarLast4"]?.jsonPrimitive?.content,
        trustScore = obj["trustScore"]?.jsonPrimitive?.intOrNull ?: 100,
        isFrozen = obj["isFrozen"]?.jsonPrimitive?.booleanOrNull ?: false
    )

    private fun parseRates(obj: JsonObject): PlatformRates = PlatformRates(
        baseRatePerGb = obj["baseRatePerGb"]?.jsonPrimitive?.doubleOrNull ?: 18.0,
        wifiBonusFactor = obj["wifiBonusFactor"]?.jsonPrimitive?.doubleOrNull ?: 1.0,
        cellularBonusFactor = obj["cellularBonusFactor"]?.jsonPrimitive?.doubleOrNull ?: 1.35,
        minUpiWithdrawal = obj["minUpiWithdrawal"]?.jsonPrimitive?.doubleOrNull ?: 50.0,
        minBankWithdrawal = obj["minBankWithdrawal"]?.jsonPrimitive?.doubleOrNull ?: 200.0,
        upiFee = obj["upiFee"]?.jsonPrimitive?.doubleOrNull ?: 0.0,
        impsBaseFee = obj["impsBaseFee"]?.jsonPrimitive?.doubleOrNull ?: 5.0,
        neftFee = obj["neftFee"]?.jsonPrimitive?.doubleOrNull ?: 0.0,
        tdsRatePercent = obj["tdsRatePercent"]?.jsonPrimitive?.doubleOrNull ?: 10.0,
        tdsThresholdAnnual = obj["tdsThresholdAnnual"]?.jsonPrimitive?.doubleOrNull ?: 10000.0,
        referralPercent = obj["referralPercent"]?.jsonPrimitive?.doubleOrNull ?: 10.0
    )

    private fun parseDailyStats(arr: JsonArray?): List<BandwidthDayStat> {
        if (arr == null) return emptyList()
        return arr.map { el ->
            val o = el.jsonObject
            BandwidthDayStat(
                label = (o["day"]?.jsonPrimitive?.content ?: "").takeLast(5),
                mbShared = o["mb_shared"]?.jsonPrimitive?.doubleOrNull ?: 0.0,
                earnedInr = o["earned_inr"]?.jsonPrimitive?.doubleOrNull ?: 0.0
            )
        }
    }

    private fun parseMethods(arr: JsonArray?): List<PayoutMethod> {
        return arr?.map { parseMethod(it.jsonObject) } ?: emptyList()
    }

    private fun parseMethod(o: JsonObject): PayoutMethod = PayoutMethod(
        id = o["id"]?.jsonPrimitive?.content ?: "",
        type = o["type"]?.jsonPrimitive?.content ?: "UPI",
        label = o["label"]?.jsonPrimitive?.content ?: "",
        upiVpa = o["upi_vpa"]?.jsonPrimitive?.content,
        upiApp = o["upi_app"]?.jsonPrimitive?.content,
        accountHolderName = o["account_holder_name"]?.jsonPrimitive?.content ?: "",
        accountNumberMasked = o["account_number_masked"]?.jsonPrimitive?.content,
        ifscCode = o["ifsc_code"]?.jsonPrimitive?.content,
        bankName = o["bank_name"]?.jsonPrimitive?.content,
        branchName = o["branch_name"]?.jsonPrimitive?.content,
        isVerified = (o["is_verified"]?.jsonPrimitive?.intOrNull ?: 1) == 1,
        isPrimary = (o["is_primary"]?.jsonPrimitive?.intOrNull ?: 0) == 1
    )

    private fun parseWithdrawals(arr: JsonArray?): List<WithdrawalReceipt> {
        return arr?.map { parseWithdrawal(it.jsonObject) } ?: emptyList()
    }

    private fun parseWithdrawal(o: JsonObject): WithdrawalReceipt = WithdrawalReceipt(
        id = o["id"]?.jsonPrimitive?.content ?: "",
        userId = o["user_id"]?.jsonPrimitive?.content ?: "",
        rail = o["rail"]?.jsonPrimitive?.content ?: "UPI",
        destinationLabel = o["destination_label"]?.jsonPrimitive?.content ?: "",
        destinationSub = o["destination_sub"]?.jsonPrimitive?.content ?: "",
        grossAmount = o["gross_amount"]?.jsonPrimitive?.doubleOrNull ?: 0.0,
        platformFee = o["platform_fee"]?.jsonPrimitive?.doubleOrNull ?: 0.0,
        tdsAmount = o["tds_amount"]?.jsonPrimitive?.doubleOrNull ?: 0.0,
        netAmount = o["net_amount"]?.jsonPrimitive?.doubleOrNull ?: 0.0,
        status = o["status"]?.jsonPrimitive?.content ?: "pending",
        gatewayProvider = o["gateway_provider"]?.jsonPrimitive?.content ?: "",
        gatewayPayoutId = o["gateway_payout_id"]?.jsonPrimitive?.content ?: "",
        utrNumber = o["utr_number"]?.jsonPrimitive?.content,
        riskScore = o["risk_score"]?.jsonPrimitive?.intOrNull ?: 0,
        rejectionReason = o["rejection_reason"]?.jsonPrimitive?.content,
        createdAt = (o["created_at"]?.jsonPrimitive?.content ?: "").replace("T", " ").take(16)
    )
}
