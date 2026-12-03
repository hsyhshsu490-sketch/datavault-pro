package com.datavault.pro.network

import com.datavault.pro.model.IfscLookupResult
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.doubleOrNull
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import java.util.concurrent.TimeUnit

class ApiClient {
    private val json = Json { ignoreUnknownKeys = true }
    private val client = OkHttpClient.Builder()
        .connectTimeout(3, TimeUnit.SECONDS)
        .readTimeout(4, TimeUnit.SECONDS)
        .build()

    private val mediaType = "application/json; charset=utf-8".toMediaType()

    suspend fun pingHealth(baseUrl: String): Boolean = withContext(Dispatchers.IO) {
        try {
            val clean = baseUrl.trimEnd('/')
            val req = Request.Builder().url("$clean/api/health").get().build()
            client.newCall(req).execute().use { it.isSuccessful }
        } catch (_: Exception) {
            false
        }
    }

    suspend fun loginDemo(baseUrl: String, role: String = "user"): String? =
        withContext(Dispatchers.IO) {
            try {
                val clean = baseUrl.trimEnd('/')
                val body = """{"role":"$role"}""".toRequestBody(mediaType)
                val req = Request.Builder()
                    .url("$clean/api/auth/demo")
                    .post(body)
                    .build()
                client.newCall(req).execute().use { res ->
                    if (!res.isSuccessful) return@withContext null
                    val obj = json.parseToJsonElement(res.body?.string() ?: "{}").jsonObject
                    obj["token"]?.jsonPrimitive?.content
                }
            } catch (_: Exception) {
                null
            }
        }

    suspend fun syncHeartbeat(
        baseUrl: String,
        token: String,
        mbShared: Double,
        networkType: String,
        batteryPct: Int
    ): Double? = withContext(Dispatchers.IO) {
        try {
            val clean = baseUrl.trimEnd('/')
            val body = """{"mbShared":$mbShared,"networkType":"$networkType","batteryPct":$batteryPct}"""
                .toRequestBody(mediaType)
            val req = Request.Builder()
                .url("$clean/api/bandwidth/heartbeat")
                .header("Authorization", "Bearer $token")
                .post(body)
                .build()
            client.newCall(req).execute().use { res ->
                if (!res.isSuccessful) return@withContext null
                val obj = json.parseToJsonElement(res.body?.string() ?: "{}").jsonObject
                obj["earnedInr"]?.jsonPrimitive?.doubleOrNull
            }
        } catch (_: Exception) {
            null
        }
    }

    suspend fun lookupIfscRemote(ifsc: String): IfscLookupResult? =
        withContext(Dispatchers.IO) {
            try {
                val req = Request.Builder()
                    .url("https://ifsc.razorpay.com/${ifsc.trim().uppercase()}")
                    .get()
                    .build()
                client.newCall(req).execute().use { res ->
                    if (!res.isSuccessful) return@withContext null
                    val raw = res.body?.string() ?: return@withContext null
                    val obj: JsonObject = json.parseToJsonElement(raw).jsonObject
                    IfscLookupResult(
                        ifsc = ifsc.trim().uppercase(),
                        bank = obj["BANK"]?.jsonPrimitive?.content ?: "Indian Bank",
                        branch = obj["BRANCH"]?.jsonPrimitive?.content ?: "Main Branch",
                        city = obj["CITY"]?.jsonPrimitive?.content ?: "India",
                        state = obj["STATE"]?.jsonPrimitive?.content ?: "India",
                        imps = obj["IMPS"]?.jsonPrimitive?.booleanOrNull ?: true,
                        neft = obj["NEFT"]?.jsonPrimitive?.booleanOrNull ?: true
                    )
                }
            } catch (_: Exception) {
                null
            }
        }
}
