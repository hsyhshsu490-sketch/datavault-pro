package com.datavault.pro.ui.components

import android.content.Intent
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.Backspace
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.Share
import androidx.compose.material.icons.rounded.Verified
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import com.datavault.pro.model.WithdrawalReceipt
import com.datavault.pro.ui.theme.VaultColors

@Composable
fun PinConfirmationDialog(
    amountInr: Double,
    destination: String,
    railLabel: String,
    onDismiss: () -> Unit,
    onConfirmPin: (String) -> Unit
) {
    var pin by remember { mutableStateOf("") }

    Dialog(onDismissRequest = onDismiss) {
        Surface(
            shape = RoundedCornerShape(26.dp),
            color = VaultColors.SurfaceDark,
            border = BorderStroke(1.dp, VaultColors.BorderSubtle)
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(20.dp),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                Box(
                    modifier = Modifier
                        .size(48.dp)
                        .clip(CircleShape)
                        .background(VaultColors.Emerald.copy(alpha = 0.15f)),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Lock,
                        contentDescription = null,
                        tint = VaultColors.Emerald
                    )
                }
                Spacer(Modifier.height(10.dp))
                Text(
                    text = "Authorize Payout",
                    color = VaultColors.TextPrimary,
                    fontSize = 18.sp,
                    fontWeight = FontWeight.Bold
                )
                Text(
                    text = "₹${"%.2f".format(amountInr)} via $railLabel → $destination",
                    color = VaultColors.TextSecondary,
                    fontSize = 12.sp,
                    modifier = Modifier.padding(top = 4.dp)
                )
                Text(
                    text = "Default Demo PIN: 1234",
                    color = VaultColors.Cyan,
                    fontSize = 11.sp,
                    modifier = Modifier.padding(top = 4.dp)
                )

                Spacer(Modifier.height(16.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(14.dp)) {
                    repeat(4) { index ->
                        val filled = index < pin.length
                        Box(
                            modifier = Modifier
                                .size(16.dp)
                                .clip(CircleShape)
                                .background(
                                    if (filled) VaultColors.Emerald else VaultColors.BorderSubtle
                                )
                        )
                    }
                }

                Spacer(Modifier.height(18.dp))
                val rows = listOf(
                    listOf("1", "2", "3"),
                    listOf("4", "5", "6"),
                    listOf("7", "8", "9"),
                    listOf("CLR", "0", "DEL")
                )
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    rows.forEach { row ->
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceEvenly
                        ) {
                            row.forEach { key ->
                                Surface(
                                    modifier = Modifier
                                        .size(62.dp, 46.dp)
                                        .clip(RoundedCornerShape(14.dp))
                                        .clickable {
                                            when (key) {
                                                "CLR" -> pin = ""
                                                "DEL" -> if (pin.isNotEmpty()) pin = pin.dropLast(1)
                                                else -> if (pin.length < 4) {
                                                    pin += key
                                                    if (pin.length == 4) {
                                                        onConfirmPin(pin)
                                                    }
                                                }
                                            }
                                        },
                                    shape = RoundedCornerShape(14.dp),
                                    color = VaultColors.SurfaceElevated
                                ) {
                                    Box(contentAlignment = Alignment.Center) {
                                        if (key == "DEL") {
                                            Icon(
                                                imageVector = Icons.AutoMirrored.Rounded.Backspace,
                                                contentDescription = "Backspace",
                                                tint = VaultColors.TextPrimary,
                                                modifier = Modifier.size(18.dp)
                                            )
                                        } else {
                                            Text(
                                                text = key,
                                                color = VaultColors.TextPrimary,
                                                fontSize = 16.sp,
                                                fontWeight = FontWeight.Bold
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    }
                }

                Spacer(Modifier.height(14.dp))
                OutlinedButton(
                    onClick = onDismiss,
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(14.dp)
                ) {
                    Text("Cancel", color = VaultColors.TextSecondary)
                }
            }
        }
    }
}

@Composable
fun TransactionReceiptDialog(
    receipt: WithdrawalReceipt,
    onDismiss: () -> Unit
) {
    val context = LocalContext.current
    val statusColor = when (receipt.status.lowercase()) {
        "settled" -> VaultColors.Emerald
        "pending", "processing" -> VaultColors.Amber
        else -> VaultColors.Rose
    }

    Dialog(onDismissRequest = onDismiss) {
        Surface(
            shape = RoundedCornerShape(26.dp),
            color = VaultColors.SurfaceDark,
            border = BorderStroke(1.dp, statusColor.copy(alpha = 0.45f))
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(20.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Icon(
                            imageVector = if (receipt.status == "settled") {
                                Icons.Rounded.Verified
                            } else {
                                Icons.Rounded.CheckCircle
                            },
                            contentDescription = null,
                            tint = statusColor
                        )
                        Text(
                            text = "Payout Receipt",
                            color = VaultColors.TextPrimary,
                            fontWeight = FontWeight.Bold,
                            fontSize = 17.sp
                        )
                    }
                    StatusPill(receipt.status.uppercase(), statusColor, showDot = true)
                }

                Spacer(Modifier.height(14.dp))
                Text(
                    text = "₹${"%.2f".format(receipt.netAmount)}",
                    color = VaultColors.TextPrimary,
                    fontSize = 30.sp,
                    fontWeight = FontWeight.ExtraBold
                )
                Text(
                    text = "Net Sent via ${receipt.rail} • ${receipt.createdAt}",
                    color = VaultColors.TextSecondary,
                    fontSize = 12.sp
                )

                Spacer(Modifier.height(14.dp))
                HorizontalDivider(color = VaultColors.BorderSubtle)
                Spacer(Modifier.height(12.dp))

                ReceiptRow("Destination", receipt.destinationLabel)
                ReceiptRow("Details", receipt.destinationSub)
                ReceiptRow("Gross Amount", "₹${"%.2f".format(receipt.grossAmount)}")
                ReceiptRow("Gateway Fee", "₹${"%.2f".format(receipt.platformFee)}")
                ReceiptRow("TDS Deducted", "₹${"%.2f".format(receipt.tdsAmount)}")
                ReceiptRow("Gateway ID", receipt.gatewayPayoutId, mono = true)
                ReceiptRow("UTR / Ref", receipt.utrNumber ?: "Pending Bank Clearing", mono = true)

                if (!receipt.rejectionReason.isNullOrBlank()) {
                    Spacer(Modifier.height(8.dp))
                    Text(
                        text = "Note: ${receipt.rejectionReason}",
                        color = VaultColors.Rose,
                        fontSize = 12.sp
                    )
                }

                Spacer(Modifier.height(16.dp))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    OutlinedButton(
                        onClick = {
                            val shareText = buildString {
                                appendLine("DataVault Pro Payout Receipt")
                                appendLine("Amount: ₹${"%.2f".format(receipt.netAmount)} (${receipt.rail})")
                                appendLine("To: ${receipt.destinationLabel}")
                                appendLine("Status: ${receipt.status.uppercase()}")
                                appendLine("UTR: ${receipt.utrNumber ?: "Pending"}")
                                appendLine("Ref: ${receipt.gatewayPayoutId}")
                            }
                            val intent = Intent(Intent.ACTION_SEND).apply {
                                type = "text/plain"
                                putExtra(Intent.EXTRA_TEXT, shareText)
                            }
                            context.startActivity(Intent.createChooser(intent, "Share Receipt"))
                        },
                        modifier = Modifier.weight(1f),
                        shape = RoundedCornerShape(14.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Share,
                            contentDescription = null,
                            modifier = Modifier.size(16.dp),
                            tint = VaultColors.Cyan
                        )
                        Spacer(Modifier.size(6.dp))
                        Text("Share", color = VaultColors.Cyan)
                    }

                    Button(
                        onClick = onDismiss,
                        modifier = Modifier.weight(1f),
                        shape = RoundedCornerShape(14.dp),
                        colors = ButtonDefaults.buttonColors(
                            containerColor = VaultColors.Emerald,
                            contentColor = VaultColors.ObsidianBg
                        )
                    ) {
                        Text("Done", fontWeight = FontWeight.Bold)
                    }
                }
            }
        }
    }
}

@Composable
private fun ReceiptRow(label: String, value: String, mono: Boolean = false) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 4.dp),
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        Text(label, color = VaultColors.TextSecondary, fontSize = 12.sp)
        Text(
            text = value,
            color = VaultColors.TextPrimary,
            fontSize = 12.sp,
            fontWeight = FontWeight.Medium,
            fontFamily = if (mono) FontFamily.Monospace else FontFamily.Default
        )
    }
}
