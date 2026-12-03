package com.datavault.pro.data

import android.content.Context
import com.datavault.pro.model.NodeConfig
import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json

@Serializable
data class AuthSessionPrefs(
    val token: String = "",
    val nodeConfig: NodeConfig = NodeConfig()
)

class LocalStore(context: Context) {
    private val prefs = context.getSharedPreferences("datavault_pro_prefs", Context.MODE_PRIVATE)
    private val json = Json {
        ignoreUnknownKeys = true
        encodeDefaults = true
    }

    fun load(): AuthSessionPrefs {
        val raw = prefs.getString("session_prefs", null) ?: return AuthSessionPrefs()
        return try {
            json.decodeFromString<AuthSessionPrefs>(raw)
        } catch (_: Exception) {
            AuthSessionPrefs()
        }
    }

    fun save(data: AuthSessionPrefs) {
        prefs.edit().putString("session_prefs", json.encodeToString(data)).apply()
    }
}
