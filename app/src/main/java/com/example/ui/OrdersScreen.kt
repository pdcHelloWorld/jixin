package com.example.ui

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.CloudOff
import androidx.compose.material.icons.rounded.Inbox
import androidx.compose.material.icons.rounded.Language
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.R
import com.example.data.InteractiveWebLoginDialog
import com.example.data.SilentWebViewAutoLogin
import com.example.model.AuthStatus
import com.example.model.OrderItem
import com.example.model.OrderTab
import com.example.ui.components.AccountSettingsSheet
import com.example.ui.components.CustomTimeRangeSheet
import com.example.ui.components.LogisticsBottomSheet
import com.example.ui.components.OrderCard
import com.example.ui.components.OrderCardSkeleton
import com.example.ui.components.OrdersHeroHeader
import com.example.ui.components.TimeFilterBar
import com.example.ui.theme.LocalYouxinColors
import com.example.viewmodel.OrderViewModel
import kotlinx.coroutines.launch

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun OrdersScreen(
    viewModel: OrderViewModel
) {
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    val snackbarHostState = remember { SnackbarHostState() }
    val scope = rememberCoroutineScope()
    val context = LocalContext.current

    fun copyToClipboard(text: String) {
        val clipboard = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
        clipboard?.setPrimaryClip(ClipData.newPlainText("tracking_number", text))
        scope.launch {
            snackbarHostState.showSnackbar("已复制物流号：$text")
        }
    }

    Scaffold(
        containerColor = MaterialTheme.colorScheme.background,
        contentWindowInsets = WindowInsets(0, 0, 0, 0),
        snackbarHost = {
            SnackbarHost(
                hostState = snackbarHostState,
                modifier = Modifier.navigationBarsPadding()
            )
        }
    ) { innerPadding ->
        Box(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
        ) {
            Column(
                modifier = Modifier.fillMaxSize(),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                OrdersHeroHeader(
                    selectedTab = uiState.selectedTab,
                    tabCounts = uiState.tabCounts,
                    filteredCount = uiState.filteredOrders.size,
                    totalAmount = uiState.totalFilteredAmount,
                    authStatus = uiState.authStatus,
                    isLoadingOrRefreshing = uiState.isLoading || uiState.isRefreshing,
                    scanProgress = uiState.scanProgress,
                    lastSyncMs = uiState.lastSyncMs,
                    onSelectTab = viewModel::selectTab,
                    onRefreshClick = viewModel::refreshCurrentTab,
                    onAccountClick = viewModel::openAccountSheet
                )

                TimeFilterBar(
                    selectedTab = uiState.selectedTab,
                    filterState = uiState.activeTimeFilter,
                    onSelectPreset = viewModel::selectTimePreset,
                    onResetTimeFilter = viewModel::resetTimeFilter
                )

                // Adaptive Content Body
                BoxWithConstraints(
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxWidth()
                ) {
                    val isWideScreen = maxWidth >= 600.dp
                    val navBarBottom = WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding()
                    val listBottomPadding = navBarBottom + 24.dp

                    PullToRefreshBox(
                        isRefreshing = uiState.isRefreshing,
                        onRefresh = viewModel::refreshCurrentTab,
                        modifier = Modifier.fillMaxSize()
                    ) {
                        when {
                            uiState.isLoading && uiState.filteredOrders.isEmpty() -> {
                                LazyColumn(
                                    contentPadding = PaddingValues(
                                        start = 16.dp,
                                        end = 16.dp,
                                        top = 2.dp,
                                        bottom = listBottomPadding
                                    ),
                                    verticalArrangement = Arrangement.spacedBy(12.dp),
                                    modifier = Modifier
                                        .fillMaxSize()
                                        .widthIn(max = 720.dp)
                                        .align(Alignment.TopCenter)
                                ) {
                                    items(5) {
                                        OrderCardSkeleton()
                                    }
                                }
                            }

                            uiState.errorMessage != null && uiState.filteredOrders.isEmpty() -> {
                                ErrorStateCard(
                                    message = uiState.errorMessage.orEmpty(),
                                    showWebLoginButton = uiState.authStatus == AuthStatus.NEEDS_MANUAL_LOGIN,
                                    onRetry = viewModel::retryAfterError,
                                    onOpenWebLogin = viewModel::openInteractiveWebLogin,
                                    modifier = Modifier
                                        .align(Alignment.TopCenter)
                                        .padding(horizontal = 20.dp, vertical = 28.dp)
                                )
                            }

                            uiState.filteredOrders.isEmpty() -> {
                                EmptyStateCard(
                                    tab = uiState.selectedTab,
                                    isTimeFiltered = uiState.activeTimeFilter.isActive,
                                    onResetTimeFilter = viewModel::resetTimeFilter,
                                    onRefresh = viewModel::refreshCurrentTab,
                                    modifier = Modifier
                                        .align(Alignment.TopCenter)
                                        .padding(horizontal = 20.dp, vertical = 28.dp)
                                )
                            }

                            isWideScreen -> {
                                LazyVerticalGrid(
                                    columns = GridCells.Fixed(2),
                                    contentPadding = PaddingValues(
                                        start = 20.dp,
                                        end = 20.dp,
                                        top = 2.dp,
                                        bottom = listBottomPadding
                                    ),
                                    horizontalArrangement = Arrangement.spacedBy(14.dp),
                                    verticalArrangement = Arrangement.spacedBy(14.dp),
                                    modifier = Modifier
                                        .fillMaxSize()
                                        .widthIn(max = 1040.dp)
                                        .align(Alignment.TopCenter)
                                ) {
                                    items(
                                        items = uiState.filteredOrders,
                                        key = { itemKey(it) }
                                    ) { order ->
                                        OrderCard(
                                            order = order,
                                            onViewLogisticsClick = viewModel::viewLogistics
                                        )
                                    }
                                }
                            }

                            else -> {
                                LazyColumn(
                                    contentPadding = PaddingValues(
                                        start = 16.dp,
                                        end = 16.dp,
                                        top = 2.dp,
                                        bottom = listBottomPadding
                                    ),
                                    verticalArrangement = Arrangement.spacedBy(11.dp),
                                    modifier = Modifier.fillMaxSize()
                                ) {
                                    items(
                                        items = uiState.filteredOrders,
                                        key = { itemKey(it) }
                                    ) { order ->
                                        OrderCard(
                                            order = order,
                                            onViewLogisticsClick = viewModel::viewLogistics
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            }

            // Silent offscreen WebView fallback for automatic portal login
            if (uiState.runSilentWebAuth) {
                SilentWebViewAutoLogin(
                    account = uiState.account,
                    password = uiState.password,
                    onTokenCaptured = viewModel::onWebViewTokenCaptured,
                    onRendererCrash = viewModel::onSilentWebViewCrash
                )
            }
        }
    }

    // Interactive WebView Login Modal (if manual captcha/verification needed)
    if (uiState.showInteractiveWebLogin) {
        InteractiveWebLoginDialog(
            account = uiState.account,
            password = uiState.password,
            onTokenCaptured = viewModel::onWebViewTokenCaptured,
            onRendererCrash = viewModel::onInteractiveWebViewCrash,
            onDismiss = viewModel::dismissInteractiveWebLogin
        )
    }

    // Logistics Modal Sheet
    LogisticsBottomSheet(
        state = uiState.logisticsState,
        onCopyTracking = ::copyToClipboard,
        onRetry = viewModel::viewLogistics,
        onDismiss = viewModel::dismissLogisticsSheet
    )

    // Custom Time Range Modal Sheet
    if (uiState.showCustomTimeSheet) {
        CustomTimeRangeSheet(
            currentFilter = uiState.activeTimeFilter,
            onApply = viewModel::applyCustomTimeRange,
            onReset = viewModel::resetTimeFilter,
            onDismiss = viewModel::dismissCustomTimeSheet
        )
    }

    // Account & Login Settings Modal Sheet
    if (uiState.showAccountSheet) {
        AccountSettingsSheet(
            account = uiState.account,
            password = uiState.password,
            authStatus = uiState.authStatus,
            onSaveAndRelogin = viewModel::updateCredentialsAndRelogin,
            onOpenWebLogin = viewModel::openInteractiveWebLogin,
            onDismiss = viewModel::dismissAccountSheet
        )
    }
}

private fun itemKey(order: OrderItem): String {
    return if (order.id.isNotBlank()) order.id else "${order.orderNo}_${order.createTimeText}_${order.senderName}"
}

@Composable
private fun EmptyStateCard(
    tab: OrderTab,
    isTimeFiltered: Boolean,
    onResetTimeFilter: () -> Unit,
    onRefresh: () -> Unit,
    modifier: Modifier = Modifier
) {
    val extColors = LocalYouxinColors.current
    Surface(
        shape = RoundedCornerShape(20.dp),
        color = MaterialTheme.colorScheme.surface,
        border = BorderStroke(1.dp, extColors.cardBorder),
        modifier = modifier
            .fillMaxWidth()
            .widthIn(max = 420.dp)
    ) {
        Column(
            modifier = Modifier.padding(horizontal = 24.dp, vertical = 32.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Box(
                modifier = Modifier
                    .size(56.dp)
                    .clip(CircleShape)
                    .background(MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.7f)),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = Icons.Rounded.Inbox,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.size(28.dp)
                )
            }
            Spacer(modifier = Modifier.height(14.dp))
            Text(
                text = if (tab == OrderTab.PENDING_SHIPMENT) {
                    stringResource(R.string.empty_pending_title)
                } else {
                    stringResource(R.string.empty_shipped_title)
                },
                style = MaterialTheme.typography.titleMedium,
                color = MaterialTheme.colorScheme.onSurface,
                textAlign = TextAlign.Center
            )
            Spacer(modifier = Modifier.height(6.dp))
            Text(
                text = if (isTimeFiltered) {
                    stringResource(R.string.empty_time_filtered_hint)
                } else {
                    stringResource(R.string.empty_default_hint)
                },
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                textAlign = TextAlign.Center
            )
            Spacer(modifier = Modifier.height(18.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                if (isTimeFiltered) {
                    OutlinedButton(
                        onClick = onResetTimeFilter,
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier.testTag("empty_reset_time_button")
                    ) {
                        Text(text = stringResource(R.string.action_reset_time))
                    }
                }
                Button(
                    onClick = onRefresh,
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier.testTag("empty_refresh_button")
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Refresh,
                        contentDescription = null,
                        modifier = Modifier.size(16.dp)
                    )
                    Spacer(modifier = Modifier.width(6.dp))
                    Text(text = stringResource(R.string.action_refresh))
                }
            }
        }
    }
}

@Composable
private fun ErrorStateCard(
    message: String,
    showWebLoginButton: Boolean,
    onRetry: () -> Unit,
    onOpenWebLogin: () -> Unit,
    modifier: Modifier = Modifier
) {
    val extColors = LocalYouxinColors.current
    Surface(
        shape = RoundedCornerShape(20.dp),
        color = MaterialTheme.colorScheme.surface,
        border = BorderStroke(1.dp, extColors.cardBorder),
        modifier = modifier
            .fillMaxWidth()
            .widthIn(max = 420.dp)
    ) {
        Column(
            modifier = Modifier.padding(horizontal = 24.dp, vertical = 28.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Box(
                modifier = Modifier
                    .size(56.dp)
                    .clip(CircleShape)
                    .background(MaterialTheme.colorScheme.error.copy(alpha = 0.12f)),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = Icons.Rounded.CloudOff,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.error,
                    modifier = Modifier.size(28.dp)
                )
            }
            Spacer(modifier = Modifier.height(14.dp))
            Text(
                text = "连接遇到问题",
                style = MaterialTheme.typography.titleMedium,
                color = MaterialTheme.colorScheme.onSurface
            )
            Spacer(modifier = Modifier.height(6.dp))
            Text(
                text = message,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                textAlign = TextAlign.Center
            )
            Spacer(modifier = Modifier.height(18.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                Button(
                    onClick = onRetry,
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier.testTag("error_retry_button")
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Refresh,
                        contentDescription = null,
                        modifier = Modifier.size(16.dp)
                    )
                    Spacer(modifier = Modifier.width(6.dp))
                    Text(text = stringResource(R.string.action_retry))
                }
                if (showWebLoginButton) {
                    OutlinedButton(
                        onClick = onOpenWebLogin,
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier.testTag("error_web_login_button")
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Language,
                            contentDescription = null,
                            modifier = Modifier.size(16.dp)
                        )
                        Spacer(modifier = Modifier.width(6.dp))
                        Text(text = stringResource(R.string.action_web_login))
                    }
                }
            }
        }
    }
}
