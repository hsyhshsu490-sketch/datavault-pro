package com.datavault.pro.ui.screens

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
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
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.EmojiEvents
import androidx.compose.material.icons.rounded.LocalFireDepartment
import androidx.compose.material.icons.rounded.PersonAdd
import androidx.compose.material.icons.rounded.Share
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.datavault.pro.model.VipTier
import com.datavault.pro.ui.components.SectionTitle
import com.datavault.pro.ui.components.StatusPill
import com.datavault.pro.ui.components.VaultGlassCard
import com.datavault.pro.ui.theme.VaultColors
import com.datavault.pro.viewmodel.MainUiState

@Composable
fun EarnPlusScreen(
    uiState: MainUiState,
    onClaimStreak: () -> Unit,
    onShowToast: (String) -> Unit
) {
    val context = LocalContext.current
    val user = uiState.appState.user
    val tier = user.vipTier
    val nextGb = tier.nextTierGb
    val tierProgress = if (nextGb != null) {
        ((user.totalGbSold - tier.minGb) / (nextGb - tier.minGb)).toFloat().coerceIn(0f, 1f)
    } else 1f

    LazyColumn(
        modifier = Modifier
            .fillMaxSize()
            .background(VaultColors.ObsidianBg),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        // VIP Multiplier Card
        item {
            VaultGlassCard(
                borderColor = VaultColors.Violet.copy(alpha = 0.5f),
                gradient = Brush.linearGradient(
                    listOf(VaultColors.SurfaceElevated, VaultColors.Violet.copy(alpha = 0.16f))
                )
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column {
                        Text("VIP Multiplier Tier", color = VaultColors.TextSecondary, fontSize = 12.sp)
                        Text(
                            text = "${tier.title} Seller (${tier.multiplier}x)",
                            color = VaultColors.TextPrimary,
                            fontSize = 22.sp,
                            fontWeight = FontWeight.ExtraBold
                        )
                    }
                    StatusPill("${user.xpPoints} XP", VaultColors.Violet)
                }

                Spacer(Modifier.height(10.dp))
                Text(
                    text = if (nextGb != null) {
                        "Sell ${"%.1f".format((nextGb - user.totalGbSold).coerceAtLeast(0.0))} GB more to unlock next tier"
                    } else {
                        "Maximum Diamond 2.0x rate & ₹1,00,000/day limit unlocked"
                    },
                    color = VaultColors.Cyan,
                    fontSize = 12.sp
                )
                Spacer(Modifier.height(8.dp))
                LinearProgressIndicator(
                    progress = { tierProgress },
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(8.dp)
                        .clip(RoundedCornerShape(50)),
                    color = VaultColors.Violet,
                    trackColor = VaultColors.SurfaceDark
                )
                Spacer(Modifier.height(12.dp))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    VipTier.entries.forEach { t ->
                        val active = t == tier
                        Surface(
                            shape = RoundedCornerShape(10.dp),
                            color = if (active) VaultColors.Violet.copy(alpha = 0.28f) else VaultColors.SurfaceElevated,
                            border = if (active) BorderStroke(1.dp, VaultColors.Violet) else null
                        ) {
                            Column(
                                modifier = Modifier.padding(horizontal = 8.dp, vertical = 6.dp),
                                horizontalAlignment = Alignment.CenterHorizontally
                            ) {
                                Text(
                                    t.title,
                                    color = if (active) VaultColors.TextPrimary else VaultColors.TextSecondary,
                                    fontSize = 10.sp,
                                    fontWeight = FontWeight.Bold
                                )
                                Text(
                                    "${t.multiplier}x",
                                    color = VaultColors.Emerald,
                                    fontSize = 10.sp
                                )
                            }
                        }
                    }
                }
            }
        }

        // Daily Streak Bonus
        item {
            VaultGlassCard(borderColor = VaultColors.Amber.copy(alpha = 0.45f)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        Box(
                            modifier = Modifier
                                .size(42.dp)
                                .clip(CircleShape)
                                .background(VaultColors.Amber.copy(alpha = 0.16f)),
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(Icons.Rounded.LocalFireDepartment, contentDescription = null, tint = VaultColors.Amber)
                        }
                        Column {
                            Text("Daily Check-in Streak", color = VaultColors.TextPrimary, fontWeight = FontWeight.Bold, fontSize = 16.sp)
                            Text("${user.streakDays} Days Active • Earn up to ₹50/day", color = VaultColors.TextSecondary, fontSize = 12.sp)
                        }
                    }
                }
                Spacer(Modifier.height(12.dp))
                Button(
                    onClick = onClaimStreak,
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(14.dp),
                    colors = ButtonDefaults.buttonColors(containerColor = VaultColors.Amber, contentColor = VaultColors.ObsidianBg)
                ) {
                    Text("Claim Today's Streak Reward", fontWeight = FontWeight.ExtraBold)
                }
            }
        }

        // Referral Tree & Share Hub
        item {
            VaultGlassCard {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Icon(Icons.Rounded.PersonAdd, contentDescription = null, tint = VaultColors.Emerald)
                    SectionTitle(
                        title = "Refer & Earn ${uiState.appState.rates.referralPercent.toInt()}% Lifetime",
                        subtitle = "Earn ₹50 instant + lifetime share of friends' data sales"
                    )
                }
                Spacer(Modifier.height(12.dp))
                Surface(
                    shape = RoundedCornerShape(14.dp),
                    color = VaultColors.SurfaceElevated,
                    border = BorderStroke(1.dp, VaultColors.Emerald.copy(alpha = 0.35f))
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 14.dp, vertical = 12.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = user.referralCode,
                            color = VaultColors.Emerald,
                            fontSize = 18.sp,
                            fontWeight = FontWeight.ExtraBold,
                            fontFamily = FontFamily.Monospace
                        )
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            OutlinedButton(
                                onClick = {
                                    val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
                                    cm.setPrimaryClip(ClipData.newPlainText("Referral Code", user.referralCode))
                                    onShowToast("Referral code copied: ${user.referralCode}")
                                },
                                shape = RoundedCornerShape(10.dp),
                                contentPadding = PaddingValues(horizontal = 10.dp, vertical = 6.dp)
                            ) {
                                Icon(Icons.Rounded.ContentCopy, contentDescription = null, modifier = Modifier.size(15.dp))
                                Spacer(Modifier.width(4.dp))
                                Text("Copy", fontSize = 12.sp)
                            }
                            Button(
                                onClick = {
                                    val intent = Intent(Intent.ACTION_SEND).apply {
                                        type = "text/plain"
                                        putExtra(
                                            Intent.EXTRA_TEXT,
                                            "Sell unused internet & withdraw via UPI/Bank on DataVault Pro! Use code ${user.referralCode} for ₹50 bonus."
                                        )
                                    }
                                    context.startActivity(Intent.createChooser(intent, "Invite Friends"))
                                },
                                shape = RoundedCornerShape(10.dp),
                                colors = ButtonDefaults.buttonColors(containerColor = VaultColors.Emerald, contentColor = VaultColors.ObsidianBg),
                                contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp)
                            ) {
                                Icon(Icons.Rounded.Share, contentDescription = null, modifier = Modifier.size(15.dp))
                                Spacer(Modifier.width(4.dp))
                                Text("Invite", fontSize = 12.sp, fontWeight = FontWeight.Bold)
                            }
                        }
                    }
                }

                Spacer(Modifier.height(12.dp))
                uiState.appState.referrals.forEach { ref ->
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(vertical = 6.dp),
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Column {
                            Text(ref.name, color = VaultColors.TextPrimary, fontWeight = FontWeight.SemiBold, fontSize = 13.sp)
                            Text("${ref.joinedLabel} • ${ref.totalGbSold} GB shared", color = VaultColors.TextSecondary, fontSize = 11.sp)
                        }
                        Text(
                            text = "+₹${"%.0f".format(ref.commissionEarnedInr)}",
                            color = VaultColors.Emerald,
                            fontWeight = FontWeight.Bold,
                            fontSize = 13.sp
                        )
                    }
                }
            }
        }

        // Leaderboard
        item {
            VaultGlassCard {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Icon(Icons.Rounded.EmojiEvents, contentDescription = null, tint = VaultColors.Amber)
                    SectionTitle(title = "Top India Data Sellers", subtitle = "Monthly volume & payout leaderboard")
                }
                Spacer(Modifier.height(10.dp))
                uiState.appState.leaderboard.forEachIndexed { idx, entry ->
                    Surface(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(vertical = 4.dp),
                        shape = RoundedCornerShape(14.dp),
                        color = if (entry.isCurrentUser) VaultColors.Emerald.copy(alpha = 0.12f) else VaultColors.SurfaceElevated,
                        border = if (entry.isCurrentUser) BorderStroke(1.dp, VaultColors.Emerald.copy(alpha = 0.5f)) else null
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(12.dp),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                                Text(
                                    text = "#${idx + 1}",
                                    color = if (idx == 0) VaultColors.Amber else VaultColors.Cyan,
                                    fontWeight = FontWeight.ExtraBold,
                                    fontSize = 14.sp
                                )
                                Column {
                                    Text(
                                        text = if (entry.isCurrentUser) "${entry.name} (You)" else entry.name,
                                        color = VaultColors.TextPrimary,
                                        fontWeight = FontWeight.SemiBold,
                                        fontSize = 13.sp
                                    )
                                    Text("${entry.totalGbSold} GB • ${entry.streakDays}d streak", color = VaultColors.TextSecondary, fontSize = 11.sp)
                                }
                            }
                            Text(
                                text = "₹${entry.totalEarnedInr.toInt()}",
                                color = VaultColors.Emerald,
                                fontWeight = FontWeight.Bold,
                                fontSize = 14.sp
                            )
                        }
                    }
                }
            }
        }
    }
}
