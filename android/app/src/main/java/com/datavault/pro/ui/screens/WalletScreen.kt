package com.datavault.pro.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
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
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AccountBalance
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.Payments
import androidx.compose.material.icons.rounded.Verified
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import com.datavault.pro.model.PayoutMethod
import com.datavault.pro.model.PayoutRail
import com.datavault.pro.model.WithdrawalQuote
import com.datavault.pro.model.WithdrawalReceipt
import com.datavault.pro.ui.components.MetricMiniTile
import com.datavault.pro.ui.components.PinConfirmationDialog
import com.datavault.pro.ui.components.SectionTitle
import com.datavault.pro.ui.components.StatusPill
import com.datavault.pro.ui.components.VaultGlassCard
import com.datavault.pro.ui.theme.VaultColors
import com.datavault.pro.viewmodel.MainUiState

@Composable
fun WalletScreen(
    uiState: MainUiState,
    onVerifyUpi: (String) -> Unit,
    onClearUpiVerify: () -> Unit,
    onLookupIfsc: (String) -> Unit,
    onAddUpiMethod: (vpa: String, holderName: String, setPrimary: Boolean) -> Unit,
    onAddBankMethod: (holder: String, acc: String, confirmAcc: String, ifsc: String, primary: Boolean) -> Boolean,
    onDeleteMethod: (String) -> Unit,
    getQuote: (Double, PayoutRail) -> WithdrawalQuote,
    onExecuteWithdraw: (PayoutMethod, PayoutRail, Double, String) -> Boolean,
    onOpenReceipt: (WithdrawalReceipt) -> Unit
) {
    val user = uiState.appState.user
    val methods = uiState.appState.payoutMethods

    var selectedRail by remember { mutableStateOf(PayoutRail.UPI) }
    val matchingMethods = methods.filter {
        if (selectedRail == PayoutRail.UPI) it.type == "UPI" else it.type == "BANK"
    }
    var selectedMethodId by remember(selectedRail, methods) {
        mutableStateOf(
            matchingMethods.firstOrNull { it.isPrimary }?.id
                ?: matchingMethods.firstOrNull()?.id
                ?: ""
        )
    }
    val activeMethod = matchingMethods.firstOrNull { it.id == selectedMethodId } ?: matchingMethods.firstOrNull()

    var amountInput by remember { mutableStateOf("250") }
    val amountVal = amountInput.toDoubleOrNull() ?: 0.0
    val quote = getQuote(amountVal, selectedRail)

    var showPinDialog by remember { mutableStateOf(false) }
    var showAddUpiDialog by remember { mutableStateOf(false) }
    var showAddBankDialog by remember { mutableStateOf(false) }

    if (showPinDialog && activeMethod != null) {
        PinConfirmationDialog(
            amountInr = quote.netAmount,
            destination = activeMethod.upiVpa ?: activeMethod.label,
            railLabel = selectedRail.label,
            onDismiss = { showPinDialog = false },
            onConfirmPin = { pin ->
                if (onExecuteWithdraw(activeMethod, selectedRail, amountVal, pin)) {
                    showPinDialog = false
                }
            }
        )
    }

    if (showAddUpiDialog) {
        AddUpiMethodDialog(
            uiState = uiState,
            onVerifyUpi = onVerifyUpi,
            onDismiss = {
                onClearUpiVerify()
                showAddUpiDialog = false
            },
            onSave = { vpa, holder ->
                onAddUpiMethod(vpa, holder, true)
                showAddUpiDialog = false
            }
        )
    }

    if (showAddBankDialog) {
        AddBankMethodDialog(
            uiState = uiState,
            onLookupIfsc = onLookupIfsc,
            onDismiss = { showAddBankDialog = false },
            onSave = { holder, acc, confirmAcc, ifsc ->
                if (onAddBankMethod(holder, acc, confirmAcc, ifsc, true)) {
                    showAddBankDialog = false
                }
            }
        )
    }

    LazyColumn(
        modifier = Modifier
            .fillMaxSize()
            .background(VaultColors.ObsidianBg),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        // Multi-metric Wallet Header
        item {
            VaultGlassCard(
                borderColor = VaultColors.Emerald.copy(alpha = 0.45f),
                gradient = Brush.linearGradient(
                    listOf(VaultColors.SurfaceElevated, VaultColors.EmeraldDim.copy(alpha = 0.3f))
                )
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column {
                        Text("Available to Withdraw", color = VaultColors.TextSecondary, fontSize = 12.sp)
                        Text(
                            text = "₹${"%.2f".format(user.balanceInr)}",
                            color = VaultColors.Emerald,
                            fontSize = 30.sp,
                            fontWeight = FontWeight.ExtraBold
                        )
                    }
                    StatusPill(
                        text = "KYC: ${user.kycEnum.label}",
                        color = if (user.kycStatus == "verified") VaultColors.Emerald else VaultColors.Amber
                    )
                }
                Spacer(Modifier.height(12.dp))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    MetricMiniTile("Withdrawn", "₹${user.totalWithdrawnInr.toInt()}", VaultColors.TextPrimary, Modifier.weight(1f))
                    MetricMiniTile("Daily Limit", "₹${quote.dailyLimitInr.toInt()}", VaultColors.Cyan, Modifier.weight(1f))
                    MetricMiniTile("TDS YTD", "₹${user.tdsDeductedInr.toInt()}", VaultColors.Amber, Modifier.weight(1f))
                }
            }
        }

        // Withdrawal Composer (UPI / IMPS / NEFT)
        item {
            VaultGlassCard {
                SectionTitle(
                    title = "Advanced Payout Transfer",
                    subtitle = "Choose UPI Instant, IMPS 24x7, or Zero-Fee NEFT"
                )
                Spacer(Modifier.height(10.dp))

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    PayoutRail.entries.forEach { rail ->
                        val selected = rail == selectedRail
                        Surface(
                            modifier = Modifier
                                .weight(1f)
                                .clickable { selectedRail = rail },
                            shape = RoundedCornerShape(14.dp),
                            color = if (selected) VaultColors.Emerald.copy(alpha = 0.16f) else VaultColors.SurfaceElevated,
                            border = BorderStroke(
                                1.dp,
                                if (selected) VaultColors.Emerald else VaultColors.BorderSubtle
                            )
                        ) {
                            Column(
                                modifier = Modifier.padding(10.dp),
                                horizontalAlignment = Alignment.CenterHorizontally
                            ) {
                                Text(
                                    text = rail.name,
                                    color = if (selected) VaultColors.Emerald else VaultColors.TextPrimary,
                                    fontWeight = FontWeight.Bold,
                                    fontSize = 13.sp
                                )
                                Text(
                                    text = rail.eta,
                                    color = VaultColors.TextSecondary,
                                    fontSize = 10.sp
                                )
                            }
                        }
                    }
                }

                Spacer(Modifier.height(14.dp))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = if (selectedRail == PayoutRail.UPI) "Select Verified UPI ID" else "Select Bank Account",
                        color = VaultColors.TextPrimary,
                        fontWeight = FontWeight.SemiBold,
                        fontSize = 13.sp
                    )
                    OutlinedButton(
                        onClick = {
                            if (selectedRail == PayoutRail.UPI) showAddUpiDialog = true
                            else showAddBankDialog = true
                        },
                        shape = RoundedCornerShape(10.dp),
                        contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp)
                    ) {
                        Icon(Icons.Rounded.Add, contentDescription = null, modifier = Modifier.size(16.dp), tint = VaultColors.Cyan)
                        Spacer(Modifier.width(4.dp))
                        Text(
                            text = if (selectedRail == PayoutRail.UPI) "Add UPI" else "Add Bank",
                            color = VaultColors.Cyan,
                            fontSize = 12.sp
                        )
                    }
                }

                Spacer(Modifier.height(8.dp))
                if (matchingMethods.isEmpty()) {
                    Text(
                        text = "No ${if (selectedRail == PayoutRail.UPI) "UPI ID" else "Bank Account"} linked yet. Tap Add above.",
                        color = VaultColors.Amber,
                        fontSize = 12.sp
                    )
                } else {
                    matchingMethods.forEach { method ->
                        val chosen = activeMethod?.id == method.id
                        Surface(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(vertical = 4.dp)
                                .clickable { selectedMethodId = method.id },
                            shape = RoundedCornerShape(14.dp),
                            color = if (chosen) VaultColors.Cyan.copy(alpha = 0.12f) else VaultColors.SurfaceElevated,
                            border = BorderStroke(
                                1.dp,
                                if (chosen) VaultColors.Cyan else VaultColors.BorderSubtle
                            )
                        ) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(12.dp),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                                    modifier = Modifier.weight(1f)
                                ) {
                                    Icon(
                                        imageVector = if (method.type == "UPI") Icons.Rounded.Payments else Icons.Rounded.AccountBalance,
                                        contentDescription = null,
                                        tint = if (chosen) VaultColors.Cyan else VaultColors.TextSecondary
                                    )
                                    Column {
                                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                            Text(
                                                text = method.upiVpa ?: method.label,
                                                color = VaultColors.TextPrimary,
                                                fontWeight = FontWeight.Bold,
                                                fontSize = 13.sp
                                            )
                                            Icon(Icons.Rounded.Verified, contentDescription = null, tint = VaultColors.Emerald, modifier = Modifier.size(14.dp))
                                        }
                                        Text(
                                            text = if (method.type == "UPI") {
                                                "${method.upiApp ?: "UPI"} • ${method.accountHolderName}"
                                            } else {
                                                "${method.ifscCode ?: ""} • ${method.branchName ?: ""}"
                                            },
                                            color = VaultColors.TextSecondary,
                                            fontSize = 11.sp
                                        )
                                    }
                                }
                                IconButton(onClick = { onDeleteMethod(method.id) }) {
                                    Icon(Icons.Rounded.Delete, contentDescription = "Remove", tint = VaultColors.TextSecondary, modifier = Modifier.size(18.dp))
                                }
                            }
                        }
                    }
                }

                Spacer(Modifier.height(14.dp))
                OutlinedTextField(
                    value = amountInput,
                    onValueChange = { amountInput = it.filter { ch -> ch.isDigit() || ch == '.' } },
                    label = { Text("Withdrawal Amount (INR ₹)") },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(14.dp),
                    colors = OutlinedTextFieldDefaults.colors(
                        focusedBorderColor = VaultColors.Emerald,
                        unfocusedBorderColor = VaultColors.BorderSubtle
                    )
                )

                Spacer(Modifier.height(8.dp))
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    listOf("100", "250", "500", "1000", "MAX").forEach { preset ->
                        Surface(
                            modifier = Modifier.clickable {
                                amountInput = if (preset == "MAX") {
                                    user.balanceInr.toInt().toString()
                                } else preset
                            },
                            shape = RoundedCornerShape(50),
                            color = VaultColors.SurfaceElevated,
                            border = BorderStroke(1.dp, VaultColors.BorderSubtle)
                        ) {
                            Text(
                                text = if (preset == "MAX") "MAX ₹${user.balanceInr.toInt()}" else "₹$preset",
                                color = VaultColors.Cyan,
                                fontSize = 12.sp,
                                fontWeight = FontWeight.SemiBold,
                                modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp)
                            )
                        }
                    }
                }

                // Live Fee & TDS Breakdown
                Spacer(Modifier.height(14.dp))
                Surface(
                    shape = RoundedCornerShape(14.dp),
                    color = VaultColors.SurfaceElevated.copy(alpha = 0.8f),
                    border = BorderStroke(1.dp, VaultColors.BorderSubtle)
                ) {
                    Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        QuoteRow("Gross Withdrawal", "₹${"%.2f".format(quote.grossAmount)}")
                        QuoteRow("Gateway Fee (${selectedRail.name})", if (quote.platformFee == 0.0) "FREE (₹0)" else "₹${"%.2f".format(quote.platformFee)}")
                        QuoteRow("TDS Tax Deduction", "₹${"%.2f".format(quote.tdsAmount)}")
                        HorizontalDivider(color = VaultColors.BorderSubtle, modifier = Modifier.padding(vertical = 4.dp))
                        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                            Text("Net You Receive", color = VaultColors.TextPrimary, fontWeight = FontWeight.Bold, fontSize = 13.sp)
                            Text("₹${"%.2f".format(quote.netAmount)}", color = VaultColors.Emerald, fontWeight = FontWeight.ExtraBold, fontSize = 15.sp)
                        }
                    }
                }

                Spacer(Modifier.height(14.dp))
                Button(
                    onClick = { showPinDialog = true },
                    enabled = activeMethod != null && amountVal >= quote.minAllowed && amountVal <= user.balanceInr,
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(50.dp),
                    shape = RoundedCornerShape(16.dp),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = VaultColors.Emerald,
                        contentColor = VaultColors.ObsidianBg
                    )
                ) {
                    Text(
                        text = if (amountVal < quote.minAllowed) {
                            "Min ${selectedRail.name} Payout is ₹${quote.minAllowed.toInt()}"
                        } else {
                            "Withdraw ₹${"%.2f".format(quote.netAmount)} via ${selectedRail.name}"
                        },
                        fontWeight = FontWeight.ExtraBold
                    )
                }
            }
        }

        // Withdrawal History & Receipts
        item {
            SectionTitle(
                title = "Payout Receipts & History",
                subtitle = "Tap any transaction to view full UTR & timeline"
            )
        }

        items(uiState.appState.withdrawals, key = { it.id }) { wd ->
            val statusColor = when (wd.status.lowercase()) {
                "settled" -> VaultColors.Emerald
                "pending", "processing" -> VaultColors.Amber
                else -> VaultColors.Rose
            }
            VaultGlassCard(
                modifier = Modifier.clickable { onOpenReceipt(wd) },
                borderColor = VaultColors.BorderSubtle
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            StatusPill(wd.rail, VaultColors.Cyan)
                            Text(wd.destinationLabel, color = VaultColors.TextPrimary, fontWeight = FontWeight.Bold, fontSize = 13.sp)
                        }
                        Text(
                            text = "${wd.createdAt} • ${wd.utrNumber ?: wd.gatewayPayoutId}",
                            color = VaultColors.TextSecondary,
                            fontSize = 11.sp,
                            fontFamily = FontFamily.Monospace,
                            modifier = Modifier.padding(top = 4.dp)
                        )
                    }
                    Column(horizontalAlignment = Alignment.End) {
                        Text(
                            text = "₹${"%.2f".format(wd.netAmount)}",
                            color = VaultColors.TextPrimary,
                            fontWeight = FontWeight.ExtraBold,
                            fontSize = 15.sp
                        )
                        StatusPill(wd.status.uppercase(), statusColor)
                    }
                }
            }
        }
    }
}

@Composable
private fun QuoteRow(label: String, value: String) {
    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
        Text(label, color = VaultColors.TextSecondary, fontSize = 12.sp)
        Text(value, color = VaultColors.TextPrimary, fontSize = 12.sp, fontWeight = FontWeight.Medium)
    }
}

@Composable
private fun AddUpiMethodDialog(
    uiState: MainUiState,
    onVerifyUpi: (String) -> Unit,
    onDismiss: () -> Unit,
    onSave: (vpa: String, holder: String) -> Unit
) {
    var vpa by remember { mutableStateOf("") }
    var holder by remember { mutableStateOf(uiState.appState.user.name.uppercase()) }

    Dialog(onDismissRequest = onDismiss) {
        Surface(
            shape = RoundedCornerShape(24.dp),
            color = VaultColors.SurfaceDark,
            border = BorderStroke(1.dp, VaultColors.BorderSubtle)
        ) {
            Column(modifier = Modifier.padding(20.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Text("Link & Verify UPI ID", color = VaultColors.TextPrimary, fontSize = 17.sp, fontWeight = FontWeight.Bold)

                OutlinedTextField(
                    value = vpa,
                    onValueChange = { vpa = it.trim() },
                    label = { Text("UPI ID (VPA)") },
                    placeholder = { Text("yourname@okicici") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(14.dp)
                )

                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    listOf("@okicici", "@ybl", "@paytm", "@axl", "@sbi").forEach { suffix ->
                        Surface(
                            modifier = Modifier.clickable {
                                val prefix = vpa.substringBefore("@").ifBlank { "rahul" }
                                vpa = "$prefix$suffix"
                                onVerifyUpi(vpa)
                            },
                            shape = RoundedCornerShape(50),
                            color = VaultColors.SurfaceElevated
                        ) {
                            Text(suffix, color = VaultColors.Cyan, fontSize = 11.sp, modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp))
                        }
                    }
                }

                OutlinedButton(
                    onClick = { onVerifyUpi(vpa) },
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(12.dp)
                ) {
                    Text("Verify UPI VPA Name", color = VaultColors.Cyan)
                }

                uiState.verifiedUpiResult?.let { res ->
                    Surface(
                        shape = RoundedCornerShape(12.dp),
                        color = VaultColors.Emerald.copy(alpha = 0.14f),
                        border = BorderStroke(1.dp, VaultColors.Emerald.copy(alpha = 0.4f))
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(10.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Icon(Icons.Rounded.CheckCircle, contentDescription = null, tint = VaultColors.Emerald)
                            Column {
                                Text("${res.beneficiaryName} (${res.providerApp})", color = VaultColors.Emerald, fontWeight = FontWeight.Bold, fontSize = 12.sp)
                                Text("Sponsor: ${res.sponsorBank}", color = VaultColors.TextSecondary, fontSize = 11.sp)
                            }
                        }
                    }
                }

                OutlinedTextField(
                    value = holder,
                    onValueChange = { holder = it },
                    label = { Text("Account Holder Name") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(14.dp)
                )

                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    OutlinedButton(onClick = onDismiss, modifier = Modifier.weight(1f), shape = RoundedCornerShape(12.dp)) {
                        Text("Cancel")
                    }
                    Button(
                        onClick = { onSave(vpa, holder) },
                        modifier = Modifier.weight(1f),
                        shape = RoundedCornerShape(12.dp),
                        colors = ButtonDefaults.buttonColors(containerColor = VaultColors.Emerald, contentColor = VaultColors.ObsidianBg)
                    ) {
                        Text("Save UPI", fontWeight = FontWeight.Bold)
                    }
                }
            }
        }
    }
}

@Composable
private fun AddBankMethodDialog(
    uiState: MainUiState,
    onLookupIfsc: (String) -> Unit,
    onDismiss: () -> Unit,
    onSave: (holder: String, acc: String, confirmAcc: String, ifsc: String) -> Unit
) {
    var holder by remember { mutableStateOf(uiState.appState.user.name.uppercase()) }
    var acc by remember { mutableStateOf("") }
    var confirmAcc by remember { mutableStateOf("") }
    var ifsc by remember { mutableStateOf("HDFC0000240") }

    Dialog(onDismissRequest = onDismiss) {
        Surface(
            shape = RoundedCornerShape(24.dp),
            color = VaultColors.SurfaceDark,
            border = BorderStroke(1.dp, VaultColors.BorderSubtle)
        ) {
            Column(modifier = Modifier.padding(20.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text("Link Bank Account (IMPS/NEFT)", color = VaultColors.TextPrimary, fontSize = 17.sp, fontWeight = FontWeight.Bold)

                OutlinedTextField(
                    value = holder,
                    onValueChange = { holder = it },
                    label = { Text("Account Holder Name") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(12.dp)
                )
                OutlinedTextField(
                    value = acc,
                    onValueChange = { acc = it.filter(Char::isDigit) },
                    label = { Text("Bank Account Number") },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(12.dp)
                )
                OutlinedTextField(
                    value = confirmAcc,
                    onValueChange = { confirmAcc = it.filter(Char::isDigit) },
                    label = { Text("Confirm Account Number") },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(12.dp)
                )
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    OutlinedTextField(
                        value = ifsc,
                        onValueChange = { ifsc = it.uppercase().take(11) },
                        label = { Text("IFSC Code") },
                        keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Characters),
                        singleLine = true,
                        modifier = Modifier.weight(1f),
                        shape = RoundedCornerShape(12.dp)
                    )
                    Button(
                        onClick = { onLookupIfsc(ifsc) },
                        shape = RoundedCornerShape(12.dp),
                        colors = ButtonDefaults.buttonColors(containerColor = VaultColors.Cyan, contentColor = VaultColors.ObsidianBg)
                    ) {
                        Text("Find", fontWeight = FontWeight.Bold)
                    }
                }

                uiState.lookedUpIfsc?.let { bank ->
                    Surface(
                        shape = RoundedCornerShape(12.dp),
                        color = VaultColors.Emerald.copy(alpha = 0.14f)
                    ) {
                        Column(modifier = Modifier
                            .fillMaxWidth()
                            .padding(10.dp)) {
                            Text("${bank.bank} • ${bank.ifsc}", color = VaultColors.Emerald, fontWeight = FontWeight.Bold, fontSize = 12.sp)
                            Text("${bank.branch}, ${bank.city}", color = VaultColors.TextSecondary, fontSize = 11.sp)
                        }
                    }
                }

                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    OutlinedButton(onClick = onDismiss, modifier = Modifier.weight(1f), shape = RoundedCornerShape(12.dp)) {
                        Text("Cancel")
                    }
                    Button(
                        onClick = { onSave(holder, acc, confirmAcc, ifsc) },
                        modifier = Modifier.weight(1f),
                        shape = RoundedCornerShape(12.dp),
                        colors = ButtonDefaults.buttonColors(containerColor = VaultColors.Emerald, contentColor = VaultColors.ObsidianBg)
                    ) {
                        Text("Link Bank", fontWeight = FontWeight.Bold)
                    }
                }
            }
        }
    }
}
