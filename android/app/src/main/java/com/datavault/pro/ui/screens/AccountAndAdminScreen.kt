package com.datavault.pro.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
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
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AdminPanelSettings
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Security
import androidx.compose.material.icons.rounded.Shield
import androidx.compose.material.icons.rounded.Sync
import androidx.compose.material.icons.rounded.Warning
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.datavault.pro.model.PlatformRates
import com.datavault.pro.ui.components.SectionTitle
import com.datavault.pro.ui.components.StatusPill
import com.datavault.pro.ui.components.VaultGlassCard
import com.datavault.pro.ui.theme.VaultColors
import com.datavault.pro.viewmodel.MainUiState

@Composable
fun AccountAndAdminScreen(
    uiState: MainUiState,
    onSubmitKyc: (String, String) -> Boolean,
    onChangePin: (String, String) -> Boolean,
    onSyncServer: (String) -> Unit,
    onToggleAdmin: (Boolean) -> Unit,
    onAdminApprove: (String) -> Unit,
    onAdminReject: (String, String) -> Unit,
    onAdminUpdateRates: (PlatformRates) -> Unit,
    onAdminApproveKyc: () -> Unit,
    onAdminResolveAlert: (String) -> Unit
) {
    val user = uiState.appState.user
    val rates = uiState.appState.rates

    var pan by remember { mutableStateOf("") }
    var aadhaar by remember { mutableStateOf("") }
    var currentPin by remember { mutableStateOf("") }
    var newPin by remember { mutableStateOf("") }
    var serverUrl by remember(uiState.appState.nodeConfig.serverUrl) {
        mutableStateOf(uiState.appState.nodeConfig.serverUrl)
    }

    var ratePerGbInput by remember(rates.baseRatePerGb) { mutableStateOf(rates.baseRatePerGb.toString()) }
    var cellularBoostInput by remember(rates.cellularBonusFactor) { mutableStateOf(rates.cellularBonusFactor.toString()) }
    var minUpiInput by remember(rates.minUpiWithdrawal) { mutableStateOf(rates.minUpiWithdrawal.toInt().toString()) }

    LazyColumn(
        modifier = Modifier
            .fillMaxSize()
            .background(VaultColors.ObsidianBg),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        // Profile Overview
        item {
            VaultGlassCard {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column {
                        Text(user.name, color = VaultColors.TextPrimary, fontSize = 19.sp, fontWeight = FontWeight.Bold)
                        Text("${user.phone} • ${user.email}", color = VaultColors.TextSecondary, fontSize = 12.sp)
                    }
                    StatusPill("Trust ${user.trustScore}/100", VaultColors.Emerald)
                }

                Spacer(Modifier.height(14.dp))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Icon(Icons.Rounded.AdminPanelSettings, contentDescription = null, tint = VaultColors.Violet)
                        Column {
                            Text("Admin Operations Console", color = VaultColors.TextPrimary, fontWeight = FontWeight.SemiBold, fontSize = 14.sp)
                            Text("Approve payouts, KYC & rate rules", color = VaultColors.TextSecondary, fontSize = 11.sp)
                        }
                    }
                    Switch(
                        checked = uiState.isAdminMode,
                        onCheckedChange = onToggleAdmin,
                        colors = SwitchDefaults.colors(checkedThumbColor = VaultColors.ObsidianBg, checkedTrackColor = VaultColors.Violet)
                    )
                }
            }
        }

        if (uiState.isAdminMode) {
            // Admin Withdrawals Queue
            item {
                VaultGlassCard(borderColor = VaultColors.Violet.copy(alpha = 0.55f)) {
                    SectionTitle(
                        title = "Admin: Withdrawal Approval Queue",
                        subtitle = "Approve to generate UTR or Reject to auto-refund user wallet"
                    )
                    Spacer(Modifier.height(10.dp))
                    val pendingList = uiState.appState.withdrawals.filter {
                        it.status == "pending" || it.status == "processing"
                    }
                    if (pendingList.isEmpty()) {
                        Text("All withdrawals settled! Queue is clear.", color = VaultColors.Emerald, fontSize = 13.sp)
                    } else {
                        pendingList.forEach { w ->
                            Surface(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(vertical = 5.dp),
                                shape = RoundedCornerShape(14.dp),
                                color = VaultColors.SurfaceElevated,
                                border = BorderStroke(1.dp, VaultColors.Amber.copy(alpha = 0.4f))
                            ) {
                                Column(modifier = Modifier.padding(12.dp)) {
                                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                                        Text("${w.userName} • ${w.rail}", color = VaultColors.TextPrimary, fontWeight = FontWeight.Bold, fontSize = 13.sp)
                                        Text("₹${"%.2f".format(w.netAmount)}", color = VaultColors.Amber, fontWeight = FontWeight.ExtraBold)
                                    }
                                    Text("${w.destinationLabel} • Risk Score: ${w.riskScore}", color = VaultColors.TextSecondary, fontSize = 11.sp)
                                    Spacer(Modifier.height(8.dp))
                                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                        Button(
                                            onClick = { onAdminApprove(w.id) },
                                            modifier = Modifier.weight(1f),
                                            shape = RoundedCornerShape(10.dp),
                                            colors = ButtonDefaults.buttonColors(containerColor = VaultColors.Emerald, contentColor = VaultColors.ObsidianBg)
                                        ) {
                                            Text("Approve & Settle", fontSize = 12.sp, fontWeight = FontWeight.Bold)
                                        }
                                        OutlinedButton(
                                            onClick = { onAdminReject(w.id, "Admin review rejected — balance refunded") },
                                            modifier = Modifier.weight(1f),
                                            shape = RoundedCornerShape(10.dp)
                                        ) {
                                            Text("Reject + Refund", color = VaultColors.Rose, fontSize = 12.sp)
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }

            // Admin Dynamic Rate Controller
            item {
                VaultGlassCard(borderColor = VaultColors.Violet.copy(alpha = 0.4f)) {
                    SectionTitle(
                        title = "Admin: Dynamic Pricing & Rules",
                        subtitle = "Updates take effect immediately across node earnings"
                    )
                    Spacer(Modifier.height(10.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        OutlinedTextField(
                            value = ratePerGbInput,
                            onValueChange = { ratePerGbInput = it },
                            label = { Text("Base ₹/GB") },
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                            modifier = Modifier.weight(1f),
                            singleLine = true
                        )
                        OutlinedTextField(
                            value = cellularBoostInput,
                            onValueChange = { cellularBoostInput = it },
                            label = { Text("5G Boost (x)") },
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                            modifier = Modifier.weight(1f),
                            singleLine = true
                        )
                        OutlinedTextField(
                            value = minUpiInput,
                            onValueChange = { minUpiInput = it },
                            label = { Text("Min UPI ₹") },
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                            modifier = Modifier.weight(1f),
                            singleLine = true
                        )
                    }
                    Spacer(Modifier.height(10.dp))
                    Button(
                        onClick = {
                            onAdminUpdateRates(
                                rates.copy(
                                    baseRatePerGb = ratePerGbInput.toDoubleOrNull() ?: rates.baseRatePerGb,
                                    cellularBonusFactor = cellularBoostInput.toDoubleOrNull() ?: rates.cellularBonusFactor,
                                    minUpiWithdrawal = minUpiInput.toDoubleOrNull() ?: rates.minUpiWithdrawal
                                )
                            )
                        },
                        modifier = Modifier.fillMaxWidth(),
                        shape = RoundedCornerShape(12.dp),
                        colors = ButtonDefaults.buttonColors(containerColor = VaultColors.Violet, contentColor = VaultColors.TextPrimary)
                    ) {
                        Text("Apply Dynamic Rates", fontWeight = FontWeight.Bold)
                    }

                    if (user.kycStatus != "verified") {
                        Spacer(Modifier.height(8.dp))
                        OutlinedButton(
                            onClick = onAdminApproveKyc,
                            modifier = Modifier.fillMaxWidth(),
                            shape = RoundedCornerShape(12.dp)
                        ) {
                            Text("Approve Current User KYC", color = VaultColors.Emerald)
                        }
                    }
                }
            }

            // Admin Fraud Alerts
            item {
                VaultGlassCard(borderColor = VaultColors.Amber.copy(alpha = 0.4f)) {
                    SectionTitle(title = "Admin: Anti-Fraud & Proxy Telemetry")
                    Spacer(Modifier.height(8.dp))
                    uiState.appState.fraudAlerts.forEach { alert ->
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(vertical = 6.dp),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Row(modifier = Modifier.weight(1f), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                Icon(
                                    imageVector = if (alert.resolved) Icons.Rounded.CheckCircle else Icons.Rounded.Warning,
                                    contentDescription = null,
                                    tint = if (alert.resolved) VaultColors.Emerald else VaultColors.Amber
                                )
                                Column {
                                    Text("${alert.userName} • ${alert.category}", color = VaultColors.TextPrimary, fontWeight = FontWeight.Bold, fontSize = 12.sp)
                                    Text(alert.message, color = VaultColors.TextSecondary, fontSize = 11.sp)
                                }
                            }
                            if (!alert.resolved) {
                                OutlinedButton(onClick = { onAdminResolveAlert(alert.id) }, contentPadding = PaddingValues(horizontal = 10.dp)) {
                                    Text("Resolve", fontSize = 11.sp)
                                }
                            }
                        }
                    }
                }
            }
        }

        // KYC Compliance Section
        item {
            VaultGlassCard {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Icon(Icons.Rounded.Shield, contentDescription = null, tint = VaultColors.Cyan)
                        SectionTitle("KYC Verification", "Unlock ₹1,00,000/day UPI & IMPS payouts")
                    }
                    StatusPill(
                        user.kycEnum.label,
                        if (user.kycStatus == "verified") VaultColors.Emerald else VaultColors.Amber
                    )
                }
                Spacer(Modifier.height(10.dp))
                Text(
                    text = "Current Linked: PAN ${user.kycPanMasked ?: "None"} • Aadhaar ••••${user.kycAadhaarLast4 ?: "----"}",
                    color = VaultColors.TextSecondary,
                    fontSize = 12.sp
                )
                Spacer(Modifier.height(10.dp))
                OutlinedTextField(
                    value = pan,
                    onValueChange = { pan = it.uppercase().take(10) },
                    label = { Text("PAN Number (e.g. ABCDE1234F)") },
                    keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Characters),
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(12.dp)
                )
                Spacer(Modifier.height(8.dp))
                OutlinedTextField(
                    value = aadhaar,
                    onValueChange = { aadhaar = it.filter(Char::isDigit).take(12) },
                    label = { Text("12-Digit Aadhaar Number") },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(12.dp)
                )
                Spacer(Modifier.height(10.dp))
                Button(
                    onClick = {
                        if (onSubmitKyc(pan, aadhaar)) {
                            pan = ""
                            aadhaar = ""
                        }
                    },
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(12.dp),
                    colors = ButtonDefaults.buttonColors(containerColor = VaultColors.Cyan, contentColor = VaultColors.ObsidianBg)
                ) {
                    Text("Submit KYC Documents", fontWeight = FontWeight.Bold)
                }
            }
        }

        // Security PIN & Backend Server Sync
        item {
            VaultGlassCard {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Icon(Icons.Rounded.Security, contentDescription = null, tint = VaultColors.Emerald)
                    SectionTitle("Transaction PIN Lock", "Required before every UPI & Bank payout")
                }
                Spacer(Modifier.height(10.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(
                        value = currentPin,
                        onValueChange = { currentPin = it.filter(Char::isDigit).take(4) },
                        label = { Text("Current PIN") },
                        visualTransformation = PasswordVisualTransformation(),
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.NumberPassword),
                        modifier = Modifier.weight(1f),
                        singleLine = true
                    )
                    OutlinedTextField(
                        value = newPin,
                        onValueChange = { newPin = it.filter(Char::isDigit).take(4) },
                        label = { Text("New 4-Digit PIN") },
                        visualTransformation = PasswordVisualTransformation(),
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.NumberPassword),
                        modifier = Modifier.weight(1f),
                        singleLine = true
                    )
                }
                Spacer(Modifier.height(10.dp))
                OutlinedButton(
                    onClick = {
                        if (onChangePin(currentPin, newPin)) {
                            currentPin = ""
                            newPin = ""
                        }
                    },
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(12.dp)
                ) {
                    Text("Update 4-Digit PIN", color = VaultColors.Emerald)
                }

                Spacer(Modifier.height(14.dp))
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Icon(Icons.Rounded.Sync, contentDescription = null, tint = VaultColors.Cyan)
                    SectionTitle("Backend API Sync", "Optional Node/SQLite server endpoint")
                }
                Spacer(Modifier.height(8.dp))
                OutlinedTextField(
                    value = serverUrl,
                    onValueChange = { serverUrl = it },
                    label = { Text("Server URL") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(12.dp)
                )
                Spacer(Modifier.height(8.dp))
                Button(
                    onClick = { onSyncServer(serverUrl) },
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(12.dp),
                    colors = ButtonDefaults.buttonColors(containerColor = VaultColors.SurfaceElevated, contentColor = VaultColors.Cyan)
                ) {
                    Icon(Icons.Rounded.Sync, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(Modifier.width(6.dp))
                    Text("Test & Sync Backend")
                }
            }
        }
    }
}
