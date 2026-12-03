package com.datavault.pro.service

import android.content.Context
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.net.TrafficStats
import android.os.BatteryManager
import com.datavault.pro.model.NetworkMode
import com.datavault.pro.model.NodeConfig
import kotlin.math.min
import kotlin.random.Random

data class DeviceTelemetry(
    val isConnected: Boolean,
    val networkMode: NetworkMode,
    val linkSpeedMbps: Int,
    val batteryPct: Int,
    val isMetered: Boolean,
    val deviceTrafficKb: Long
)

class BandwidthSharingEngine(private val context: Context) {

    fun readTelemetry(): DeviceTelemetry {
        val cm = context.getSystemService(Context.CONNECTIVITY_SERVICE) as ConnectivityManager
        val network = cm.activeNetwork
        val caps = if (network != null) cm.getNetworkCapabilities(network) else null

        val isConnected = caps?.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET) == true
        val isWifi = caps?.hasTransport(NetworkCapabilities.TRANSPORT_WIFI) == true
        val isCellular = caps?.hasTransport(NetworkCapabilities.TRANSPORT_CELLULAR) == true
        val isMetered = cm.isActiveNetworkMetered

        val rawDownMbps = ((caps?.linkDownstreamBandwidthKbps ?: 45_000) / 1000).coerceIn(5, 500)
        val networkMode = when {
            isWifi -> NetworkMode.WIFI
            isCellular && rawDownMbps >= 50 -> NetworkMode.CELLULAR_5G
            isCellular -> NetworkMode.CELLULAR_4G
            else -> NetworkMode.WIFI
        }

        val bm = context.getSystemService(Context.BATTERY_SERVICE) as BatteryManager
        val battery = bm.getIntProperty(BatteryManager.BATTERY_PROPERTY_CAPACITY).let {
            if (it in 1..100) it else 86
        }

        val txBytes = TrafficStats.getTotalTxBytes()
        val rxBytes = TrafficStats.getTotalRxBytes()
        val totalKb = if (txBytes > 0 && rxBytes > 0) (txBytes + rxBytes) / 1024L else 0L

        return DeviceTelemetry(
            isConnected = isConnected,
            networkMode = networkMode,
            linkSpeedMbps = rawDownMbps,
            batteryPct = battery,
            isMetered = isMetered,
            deviceTrafficKb = totalKb
        )
    }

    fun sampleBandwidthTick(
        telemetry: DeviceTelemetry,
        config: NodeConfig,
        todayMbShared: Double
    ): Pair<Double, Double>? {
        if (!telemetry.isConnected) return null
        if (config.wifiOnlyMode && telemetry.networkMode != NetworkMode.WIFI) return null
        if (telemetry.batteryPct < config.pauseBelowBatteryPct) return null
        if (todayMbShared >= config.dailyCapMb) return null

        val cappedMbps = min(config.maxSpeedMbps, telemetry.linkSpeedMbps).toDouble()
        val activeMbps = (cappedMbps * (0.28 + Random.nextDouble(0.05, 0.32)))
            .coerceIn(1.2, config.maxSpeedMbps.toDouble())

        // 2-second interval -> MB shared
        val mbPerTick = (activeMbps / 8.0) * 2.0
        return activeMbps to mbPerTick
    }
}
