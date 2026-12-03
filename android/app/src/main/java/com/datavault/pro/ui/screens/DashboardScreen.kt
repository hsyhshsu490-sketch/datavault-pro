package com.datavault.pro.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AccountBalanceWallet
import androidx.compose.material.icons.rounded.BatteryChargingFull
import androidx.compose.material.icons.rounded.Bolt
import androidx.compose.material.icons.rounded.CellTower
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Speed
import androidx.compose.material.icons.rounded.Wifi
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.datavault.pro.data.FinancialEngine
import com.datavault.pro.model.NetworkMode
import com.datavault.pro.model.NodeConfig
import com.datavault.pro.ui.components.LiveThroughputChart
import com.datavault.pro.ui.components.MetricMiniTile
import com.datavault.pro.ui.components.NodePulseGauge
import com.datavault.pro.ui.components.SectionTitle
import com.datavault.pro.ui.components.SevenDayEarningsChart
import com.datavault.pro.ui.components.StatusPill
import com.datavault.pro.ui.components.VaultGlassCard
import com.datavault.pro.ui.theme.VaultColors
import com.datavault.pro.viewmodel.MainUiState

@Composable
fun DashboardScreen(
    uiState: MainUiState,
    onToggleSelling: () -> Unit,
    onUpdateConfig: (NodeConfig) -> Unit,
    onNavigateWallet: () -> Unit,
    onNavigateEarnPlus: () -> Unit
) {
    val user = uiState.user
    val rates = uiState.rates
    val cfg = uiState.nodeConfig
    val effectiveRate = FinancialEngine.calculateEffectiveRate(
        networkMode = uiState.telemetry.networkMode,
        tier = user.vipTier,
        rates = rates
    )
    val dailyProgress = (user.todayMbShared / cfg.dailyCapMb.toDouble()).toFloat().coerceIn(0f, 1f)

    LazyColumn(
        modifier = Modifier
            .fillMaxSize()
            .background(VaultColors.ObsidianBg),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        item {
            VaultGlassCard(
                borderColor = if (cfg.isSellingActive) VaultColors.Emerald.copy(alpha = 0.55f) else VaultColors.BorderSubtle,
                gradient = Brush.linearGradient(
                    listOf(
                        VaultColors.SurfaceElevated,
                        VaultColors.SurfaceDark,
                        if (cfg.isSellingActive) VaultColors.EmeraldDim.copy(alpha = 0.45f) else VaultColors.SurfaceDark
                    )
                )
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column {
                        Text("Withdrawable Balance", color = VaultColors.TextSecondary, fontSize = 12.sp)
                        Text(
                            text = "₹${"%.2f".format(user.balanceInr)}",
                            color = VaultColors.TextPrimary,
                            fontSize = 32.sp,
                            fontWeight = FontWeight.ExtraBold
                        )
                    }
                    Column(horizontalAlignment = Alignment.End, verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        StatusPill("${user.vipTier.title} • ${user.vipTier.multiplier}x", VaultColors.Violet)
                        StatusPill(
                            text = if (uiState.sseConnected) "Real-Time Live" else "Connecting...",
                            color = if (uiState.sseConnected) VaultColors.Emerald else VaultColors.Amber,
                            showDot = true
                        )
                    }
                }

                Spacer(Modifier.height(14.dp))
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    MetricMiniTile("Total Sold", "${"%.3f".format(user.totalGbSold)} GB", VaultColors.Cyan, Modifier.weight(1f))
                    MetricMiniTile("Today Shared", "${"%.1f".format(user.todayMbShared)} MB", VaultColors.Emerald, Modifier.weight(1f))
                    MetricMiniTile("Lifetime ₹", "₹${"%.2f".format(user.totalEarnedInr)}", VaultColors.Amber, Modifier.weight(1f))
                }

                Spacer(Modifier.height(14.dp))
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    Button(
                        onClick = onNavigateWallet,
                        modifier = Modifier.weight(1f),
                        shape = RoundedCornerShape(14.dp),
                        colors = ButtonDefaults.buttonColors(containerColor = VaultColors.Emerald, contentColor = VaultColors.ObsidianBg)
                    ) {
                        Icon(Icons.Rounded.AccountBalanceWallet, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(6.dp))
                        Text("Withdraw", fontWeight = FontWeight.Bold)
                    }
                    OutlinedButton(
                        onClick = onNavigateEarnPlus,
                        modifier = Modifier.weight(1f),
                        shape = RoundedCornerShape(14.dp),
                        border = BorderStroke(1.dp, VaultColors.Cyan.copy(alpha = 0.5f))
                    ) {
                        Icon(Icons.Rounded.Bolt, contentDescription = null, tint = VaultColors.Cyan, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(6.dp))
                        Text("${user.streakDays}d Streak", color = VaultColors.Cyan, fontWeight = FontWeight.SemiBold)
                    }
                }
            }
        }

        item {
            VaultGlassCard(
                borderColor = if (cfg.isSellingActive) VaultColors.Emerald.copy(alpha = 0.45f) else VaultColors.BorderSubtle
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    SectionTitle(
                        title = "Live OS Traffic Meter",
                        subtitle = if (cfg.isSellingActive) "Metering TrafficStats bytes in real time" else "Tap Start to meter & earn"
                    )
                    StatusPill(
                        text = if (cfg.isSellingActive) "METERING" else "IDLE",
                        color = if (cfg.isSellingActive) VaultColors.Emerald else VaultColors.TextSecondary,
                        showDot = cfg.isSellingActive
                    )
                }

                Spacer(Modifier.height(12.dp))
                Box(modifier = Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
                    NodePulseGauge(
                        isActive = cfg.isSellingActive && uiState.nodePauseReason == null,
                        liveMbps = uiState.liveThroughputMbps,
                        effectiveRateInr = effectiveRate,
                        networkLabel = uiState.telemetry.networkMode.label
                    )
                }

                if (!uiState.nodePauseReason.isNullOrBlank()) {
                    Text(
                        text = uiState.nodePauseReason,
                        color = VaultColors.Amber,
                        fontSize = 12.sp,
                        fontWeight = FontWeight.Medium,
                        modifier = Modifier.align(Alignment.CenterHorizontally)
                    )
                }

                Spacer(Modifier.height(12.dp))
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    TelemetryChip(
                        icon = if (uiState.telemetry.networkMode == NetworkMode.WIFI) Icons.Rounded.Wifi else Icons.Rounded.CellTower,
                        label = uiState.telemetry.networkMode.label,
                        modifier = Modifier.weight(1f)
                    )
                    TelemetryChip(
                        icon = Icons.Rounded.Speed,
                        label = "Link ${uiState.telemetry.linkSpeedMbps} Mbps",
                        modifier = Modifier.weight(1f)
                    )
                    TelemetryChip(
                        icon = Icons.Rounded.BatteryChargingFull,
                        label = "Bat ${uiState.telemetry.batteryPct}%",
                        modifier = Modifier.weight(1f)
                    )
                }

                Spacer(Modifier.height(14.dp))
                Button(
                    onClick = onToggleSelling,
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(50.dp),
                    shape = RoundedCornerShape(16.dp),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = if (cfg.isSellingActive) VaultColors.Rose else VaultColors.Emerald,
                        contentColor = if (cfg.isSellingActive) VaultColors.TextPrimary else VaultColors.ObsidianBg
                    )
                ) {
                    Icon(if (cfg.isSellingActive) Icons.Rounded.Pause else Icons.Rounded.PlayArrow, contentDescription = null)
                    Spacer(Modifier.width(8.dp))
                    Text(
                        text = if (cfg.isSellingActive) "Pause Data Selling" else "Start Real-Time Data Selling",
                        fontWeight = FontWeight.ExtraBold,
                        fontSize = 15.sp
                    )
                }
            }
        }

        item {
            VaultGlassCard {
                SectionTitle("Real-Time Throughput Stream", "Live device MB/s & daily cap guard")
                Spacer(Modifier.height(8.dp))
                LiveThroughputChart(points = uiState.throughputHistory, isActive = cfg.isSellingActive)
                Spacer(Modifier.height(14.dp))

                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                    Text("Daily Quota: ${"%.1f".format(user.todayMbShared)} / ${cfg.dailyCapMb} MB", color = VaultColors.TextSecondary, fontSize = 12.sp)
                    Text("${(dailyProgress * 100).toInt()}%", color = VaultColors.Emerald, fontSize = 12.sp, fontWeight = FontWeight.Bold)
                }
                Spacer(Modifier.height(6.dp))
                LinearProgressIndicator(
                    progress = { dailyProgress },
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(8.dp)
                        .clip(RoundedCornerShape(50)),
                    color = VaultColors.Emerald,
                    trackColor = VaultColors.SurfaceElevated
                )

                Spacer(Modifier.height(14.dp))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text("Wi-Fi Only Saver", color = VaultColors.TextPrimary, fontWeight = FontWeight.SemiBold, fontSize = 14.sp)
                        Text("Pause automatically on SIM 4G/5G", color = VaultColors.TextSecondary, fontSize = 11.sp)
                    }
                    Switch(
                        checked = cfg.wifiOnlyMode,
                        onCheckedChange = { onUpdateConfig(cfg.copy(wifiOnlyMode = it)) },
                        colors = SwitchDefaults.colors(checkedThumbColor = VaultColors.ObsidianBg, checkedTrackColor = VaultColors.Emerald)
                    )
                }

                Spacer(Modifier.height(8.dp))
                Text("Max Daily Cap: ${cfg.dailyCapMb / 1024} GB", color = VaultColors.TextPrimary, fontSize = 13.sp, fontWeight = FontWeight.Medium)
                Slider(
                    value = (cfg.dailyCapMb / 1024f),
                    onValueChange = { gb -> onUpdateConfig(cfg.copy(dailyCapMb = gb.toInt().coerceIn(1, 20) * 1024)) },
                    valueRange = 1f..20f,
                    steps = 18,
                    colors = SliderDefaults.colors(thumbColor = VaultColors.Cyan, activeTrackColor = VaultColors.Cyan)
                )
            }
        }

        item {
            VaultGlassCard {
                SectionTitle("7-Day Recorded Earnings", "Real SQLite bandwidth logs in INR (₹)")
                Spacer(Modifier.height(12.dp))
                if (uiState.dailyStats.isEmpty()) {
                    Text(
                        text = "No bandwidth logs recorded yet. Start metering to populate live daily charts.",
                        color = VaultColors.TextSecondary,
                        fontSize = 12.sp
                    )
                } else {
                    SevenDayEarningsChart(days = uiState.dailyStats)
                }
            }
        }
    }
}

@Composable
private fun TelemetryChip(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    label: String,
    modifier: Modifier = Modifier
) {
    Row(
        modifier = modifier
            .clip(RoundedCornerShape(12.dp))
            .background(VaultColors.SurfaceElevated)
            .padding(horizontal = 10.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(6.dp)
    ) {
        Icon(icon, contentDescription = null, tint = VaultColors.Cyan, modifier = Modifier.size(16.dp))
        Text(label, color = VaultColors.TextPrimary, fontSize = 11.sp, fontWeight = FontWeight.Medium)
    }
}
