package com.datavault.pro.service

import android.content.Context
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.net.TrafficStats
import android.os.BatteryManager
import com.datavault.pro.model.NetworkMode
import com.datavault.pro.model.NodeConfig

data class DeviceTelemetry(
    val isConnected: Boolean,
    val networkMode: NetworkMode,
    val linkSpeedMbps: Int,
    val batteryPct: Int,
    val isMetered: Boolean,
    val totalDeviceBytes: Long
)

data class BandwidthMeasurement(
    val speedMbps: Double,
    val mbTransferred: Double
)

class BandwidthSharingEngine(private val context: Context) {

    private var lastBytes: Long = -1L
    private var lastTimestampMs: Long = 0L

    fun resetCounter() {
        lastBytes = readTotalBytesSafe()
        lastTimestampMs = System.currentTimeMillis()
    }

    private fun readTotalBytesSafe(): Long {
        val tx = TrafficStats.getTotalTxBytes()
        val rx = TrafficStats.getTotalRxBytes()
        if (tx == TrafficStats.UNSUPPORTED.toLong() || rx == TrafficStats.UNSUPPORTED.toLong()) {
            return 0L
        }
        return (tx + rx).coerceAtLeast(0L)
    }

    fun readTelemetry(): DeviceTelemetry {
        val cm = context.getSystemService(Context.CONNECTIVITY_SERVICE) as ConnectivityManager
        val network = cm.activeNetwork
        val caps = if (network != null) cm.getNetworkCapabilities(network) else null

        val isConnected = caps?.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET) == true
        val isWifi = caps?.hasTransport(NetworkCapabilities.TRANSPORT_WIFI) == true
        val isCellular = caps?.hasTransport(NetworkCapabilities.TRANSPORT_CELLULAR) == true
        val isMetered = cm.isActiveNetworkMetered

        val rawDownMbps = ((caps?.linkDownstreamBandwidthKbps ?: 0) / 1000).coerceAtLeast(0)
        val networkMode = when {
            isWifi -> NetworkMode.WIFI
            isCellular && rawDownMbps >= 50 -> NetworkMode.CELLULAR_5G
            isCellular -> NetworkMode.CELLULAR_4G
            else -> NetworkMode.WIFI
        }

        val bm = context.getSystemService(Context.BATTERY_SERVICE) as BatteryManager
        val battery = bm.getIntProperty(BatteryManager.BATTERY_PROPERTY_CAPACITY).coerceIn(0, 100)

        return DeviceTelemetry(
            isConnected = isConnected,
            networkMode = networkMode,
            linkSpeedMbps = rawDownMbps,
            batteryPct = battery,
            isMetered = isMetered,
            totalDeviceBytes = readTotalBytesSafe()
        )
    }

    /**
     * Measures genuine OS-reported network bytes transferred since the previous sample.
     * Returns null when paused by safety guards; returns 0.0 MB if no real bytes moved.
     */
    fun measureRealDelta(
        telemetry: DeviceTelemetry,
        config: NodeConfig,
        todayMbShared: Double
    ): BandwidthMeasurement? {
        if (!telemetry.isConnected) return null
        if (config.wifiOnlyMode && telemetry.networkMode != NetworkMode.WIFI) return null
        if (telemetry.batteryPct > 0 && telemetry.batteryPct < config.pauseBelowBatteryPct) return null
        if (todayMbShared >= config.dailyCapMb) return null

        val now = System.currentTimeMillis()
        val currentBytes = telemetry.totalDeviceBytes
        if (lastBytes < 0L || lastTimestampMs == 0L) {
            lastBytes = currentBytes
            lastTimestampMs = now
            return BandwidthMeasurement(0.0, 0.0)
        }

        val elapsedSec = ((now - lastTimestampMs).coerceAtLeast(500L)) / 1000.0
        val deltaBytes = (currentBytes - lastBytes).coerceAtLeast(0L)
        lastBytes = currentBytes
        lastTimestampMs = now

        val mbTransferred = deltaBytes / (1024.0 * 1024.0)
        val speedMbps = (deltaBytes * 8.0) / (elapsedSec * 1_000_000.0)
        return BandwidthMeasurement(speedMbps = speedMbps, mbTransferred = mbTransferred)
    }
}
