package com.datavault.pro.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.Logout
import androidx.compose.material.icons.rounded.Security
import androidx.compose.material.icons.rounded.Shield
import androidx.compose.material.icons.rounded.Sync
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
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
import com.datavault.pro.ui.components.SectionTitle
import com.datavault.pro.ui.components.StatusPill
import com.datavault.pro.ui.components.VaultGlassCard
import com.datavault.pro.ui.theme.VaultColors
import com.datavault.pro.viewmodel.MainUiState

@Composable
fun AccountScreen(
    uiState: MainUiState,
    onSubmitKyc: (String, String, () -> Unit) -> Unit,
    onChangePin: (String, String, () -> Unit) -> Unit,
    onSyncServer: (String) -> Unit,
    onLogout: () -> Unit
) {
    val user = uiState.user
    var pan by remember { mutableStateOf("") }
    var aadhaar by remember { mutableStateOf("") }
    var currentPin by remember { mutableStateOf("") }
    var newPin by remember { mutableStateOf("") }
    var serverUrl by remember(uiState.nodeConfig.serverUrl) {
        mutableStateOf(uiState.nodeConfig.serverUrl)
    }

    LazyColumn(
        modifier = Modifier
            .fillMaxSize()
            .background(VaultColors.ObsidianBg),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp)
    ) {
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
                    StatusPill(
                        text = if (uiState.sseConnected) "SSE LIVE" else "OFFLINE",
                        color = if (uiState.sseConnected) VaultColors.Emerald else VaultColors.Amber,
                        showDot = true
                    )
                }
                Spacer(Modifier.height(12.dp))
                OutlinedButton(
                    onClick = onLogout,
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(12.dp)
                ) {
                    Icon(Icons.AutoMirrored.Rounded.Logout, contentDescription = null, tint = VaultColors.Rose, modifier = Modifier.size(16.dp))
                    Spacer(Modifier.width(6.dp))
                    Text("Sign Out", color = VaultColors.Rose)
                }
            }
        }

        item {
            VaultGlassCard {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Icon(Icons.Rounded.Shield, contentDescription = null, tint = VaultColors.Cyan)
                        SectionTitle("KYC Verification", "Reviewed in real time via Web Admin")
                    }
                    StatusPill(
                        user.kycEnum.label,
                        if (user.kycStatus == "verified") VaultColors.Emerald else VaultColors.Amber
                    )
                }
                Spacer(Modifier.height(8.dp))
                Text(
                    text = "Linked: PAN ${user.kycPanMasked ?: "None"} • Aadhaar ••••${user.kycAadhaarLast4 ?: "----"}",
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
                        onSubmitKyc(pan, aadhaar) {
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
                        onChangePin(currentPin, newPin) {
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
                    SectionTitle("Backend API Endpoint", "Real-time REST + SSE sync URL")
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
                    Text("Reconnect & Sync Now")
                }
            }
        }
    }
}
