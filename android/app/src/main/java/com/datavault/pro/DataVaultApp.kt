package com.datavault.pro

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AccountBalanceWallet
import androidx.compose.material.icons.rounded.Bolt
import androidx.compose.material.icons.rounded.Dashboard
import androidx.compose.material.icons.rounded.ManageAccounts
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationBarItemDefaults
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.viewmodel.compose.viewModel
import com.datavault.pro.ui.components.StatusPill
import com.datavault.pro.ui.components.TransactionReceiptDialog
import com.datavault.pro.ui.screens.AccountScreen
import com.datavault.pro.ui.screens.AuthScreen
import com.datavault.pro.ui.screens.DashboardScreen
import com.datavault.pro.ui.screens.EarnPlusScreen
import com.datavault.pro.ui.screens.WalletScreen
import com.datavault.pro.ui.theme.VaultColors
import com.datavault.pro.viewmodel.MainViewModel

private enum class AppTab(val label: String, val icon: ImageVector) {
    NODE("Node", Icons.Rounded.Dashboard),
    EARN("Earn+", Icons.Rounded.Bolt),
    WALLET("Wallet", Icons.Rounded.AccountBalanceWallet),
    ACCOUNT("Account", Icons.Rounded.ManageAccounts)
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun DataVaultApp(vm: MainViewModel = viewModel()) {
    val uiState by vm.uiState.collectAsState()
    var activeTab by remember { mutableStateOf(AppTab.NODE) }
    val snackbarHostState = remember { SnackbarHostState() }

    LaunchedEffect(uiState.toastMessage) {
        val msg = uiState.toastMessage
        if (!msg.isNullOrBlank()) {
            snackbarHostState.showSnackbar(msg)
            vm.dismissToast()
        }
    }

    uiState.activeReceipt?.let { receipt ->
        TransactionReceiptDialog(
            receipt = receipt,
            onDismiss = vm::closeReceipt
        )
    }

    if (!uiState.isAuthenticated) {
        Scaffold(
            containerColor = VaultColors.ObsidianBg,
            snackbarHost = { SnackbarHost(snackbarHostState) }
        ) { innerPadding ->
            Box(modifier = Modifier.padding(innerPadding)) {
                AuthScreen(
                    uiState = uiState,
                    onTestServer = vm::testServerConnection,
                    onLogin = vm::login,
                    onRegister = vm::register
                )
            }
        }
        return
    }

    Scaffold(
        containerColor = VaultColors.ObsidianBg,
        snackbarHost = { SnackbarHost(snackbarHostState) },
        topBar = {
            TopAppBar(
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = VaultColors.SurfaceDark
                ),
                title = {
                    Text(
                        text = "DataVault Pro",
                        color = VaultColors.TextPrimary,
                        fontWeight = FontWeight.ExtraBold,
                        fontSize = 18.sp
                    )
                },
                actions = {
                    Box(modifier = Modifier.padding(end = 12.dp)) {
                        StatusPill(
                            text = "₹${"%.2f".format(uiState.user.balanceInr)}",
                            color = VaultColors.Emerald,
                            showDot = uiState.nodeConfig.isSellingActive
                        )
                    }
                }
            )
        },
        bottomBar = {
            NavigationBar(containerColor = VaultColors.SurfaceDark) {
                AppTab.entries.forEach { tab ->
                    NavigationBarItem(
                        selected = activeTab == tab,
                        onClick = { activeTab = tab },
                        icon = { Icon(tab.icon, contentDescription = tab.label) },
                        label = { Text(tab.label, fontSize = 11.sp) },
                        colors = NavigationBarItemDefaults.colors(
                            selectedIconColor = VaultColors.Emerald,
                            selectedTextColor = VaultColors.Emerald,
                            unselectedIconColor = VaultColors.TextSecondary,
                            unselectedTextColor = VaultColors.TextSecondary,
                            indicatorColor = VaultColors.Emerald.copy(alpha = 0.14f)
                        )
                    )
                }
            }
        }
    ) { innerPadding ->
        Box(modifier = Modifier.padding(innerPadding)) {
            when (activeTab) {
                AppTab.NODE -> DashboardScreen(
                    uiState = uiState,
                    onToggleSelling = vm::toggleSelling,
                    onUpdateConfig = vm::updateNodeConfig,
                    onNavigateWallet = { activeTab = AppTab.WALLET },
                    onNavigateEarnPlus = { activeTab = AppTab.EARN }
                )
                AppTab.EARN -> EarnPlusScreen(
                    uiState = uiState,
                    onClaimStreak = vm::claimDailyStreak,
                    onShowToast = vm::showToast
                )
                AppTab.WALLET -> WalletScreen(
                    uiState = uiState,
                    onVerifyUpi = vm::verifyUpi,
                    onClearUpiVerify = vm::clearUpiVerification,
                    onLookupIfsc = vm::lookupIfsc,
                    onAddUpiMethod = vm::addUpiMethod,
                    onAddBankMethod = vm::addBankMethod,
                    onDeleteMethod = vm::deletePayoutMethod,
                    getQuote = vm::getWithdrawalQuote,
                    onExecuteWithdraw = vm::executeWithdrawal,
                    onOpenReceipt = vm::openReceipt
                )
                AppTab.ACCOUNT -> AccountScreen(
                    uiState = uiState,
                    onSubmitKyc = vm::submitKyc,
                    onChangePin = vm::changePin,
                    onSyncServer = { url ->
                        vm.updateServerUrl(url)
                        vm.refreshAllData()
                        vm.testServerConnection(url)
                    },
                    onLogout = vm::logout
                )
            }
        }
    }
}
