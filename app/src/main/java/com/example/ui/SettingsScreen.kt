package com.example.ui

import android.content.Intent
import android.net.Uri
import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowRight
import androidx.compose.material.icons.rounded.AccountCircle
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Info
import androidx.compose.material.icons.rounded.Phone
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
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
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.BuildConfig
import com.example.R
import com.example.data.AppUpdateManager
import com.example.model.AiProvider
import com.example.model.AiSettingsState
import com.example.model.AppUpdateState
import com.example.model.AuthStatus
import com.example.model.GitHubReleaseInfo
import com.example.ui.components.AiAssistantSettingsCard
import com.example.ui.components.SettingsAuthStatusChip
import com.example.ui.components.SettingsSectionCard
import com.example.ui.components.VersionAndUpdateSectionContent
import com.example.ui.theme.AppIcons
import com.example.ui.theme.LocalYouxinColors
import com.example.ui.theme.MonoCodeFontFamily

/**
 * Full-screen secondary Settings page (consistent with BatchTrackingScreen):
 * 1. Featured Entry: 「数据分析」 (Data Analytics)
 * 2. App Version & GitHub Releases Auto-Update
 * 3. China Post Logistics Query Phone Tail
 * 4. Backend Admin Account Management
 */
@Composable
fun SettingsScreen(
    account: String,
    password: String,
    authStatus: AuthStatus,
    trackingPhoneTail: String,
    appUpdateState: AppUpdateState,
    preferUpdateMirror: Boolean,
    checkBetaUpdates: Boolean = false,
    aiSettingsState: AiSettingsState,
    onBack: () -> Unit,
    onOpenAnalytics: () -> Unit,
    onOpenChangelog: () -> Unit,
    onSavePhoneTail: (String) -> Unit,
    onTogglePreferMirror: (Boolean) -> Unit,
    onToggleCheckBetaUpdates: (Boolean) -> Unit = {},
    onCheckUpdate: () -> Unit,
    onDownloadUpdate: (GitHubReleaseInfo) -> Unit,
    onCancelDownload: () -> Unit,
    onInstallUpdate: () -> AppUpdateManager.InstallLaunchStatus,
    onOpenUnknownSourcesSettings: () -> Unit,
    onToggleAiEnabled: (Boolean) -> Unit,
    onSaveAiApiKey: (String) -> Unit,
    onClearAiApiKey: () -> Unit,
    onTestAiConnection: () -> Unit,
    onResetAiUsageStats: () -> Unit,
    onSelectAiProvider: (AiProvider) -> Unit = {},
    onSaveAndRelogin: (account: String, password: String) -> Unit,
    onOpenWebLogin: () -> Unit
) {
    val extColors = LocalYouxinColors.current
    val context = LocalContext.current
    val statusBarTop = WindowInsets.statusBars.asPaddingValues().calculateTopPadding()

    var phoneTailDraft by remember(trackingPhoneTail) { mutableStateOf(trackingPhoneTail) }
    var tailSavedBanner by remember { mutableStateOf(false) }

    var accountDraft by remember(account) { mutableStateOf(account) }
    var passwordDraft by remember(password) { mutableStateOf(password) }
    var showPassword by remember { mutableStateOf(false) }

    BackHandler(onBack = onBack)

    Scaffold(
        containerColor = MaterialTheme.colorScheme.background,
        contentWindowInsets = WindowInsets(0, 0, 0, 0)
    ) { innerPadding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            // Branded Maritime/Indigo Secondary App Bar (matching BatchTrackingScreen)
            Surface(
                shadowElevation = 3.dp,
                color = Color.Transparent,
                modifier = Modifier.fillMaxWidth()
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .background(
                            Brush.linearGradient(
                                colors = listOf(extColors.headerStart, extColors.headerMid, extColors.headerEnd),
                                start = Offset(0f, 0f),
                                end = Offset(900f, 500f)
                            )
                        )
                        .padding(top = statusBarTop + 6.dp, bottom = 10.dp, start = 6.dp, end = 14.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    IconButton(
                        onClick = onBack,
                        modifier = Modifier.testTag("settings_back_button")
                    ) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Rounded.ArrowBack,
                            contentDescription = stringResource(R.string.action_back),
                            tint = Color.White
                        )
                    }
                    Text(
                        text = stringResource(R.string.title_app_settings),
                        style = MaterialTheme.typography.titleLarge.copy(
                            fontWeight = FontWeight.Bold,
                            fontSize = 19.sp
                        ),
                        color = Color.White,
                        modifier = Modifier.weight(1f)
                    )
                    SettingsAuthStatusChip(authStatus = authStatus, onDarkHeader = true)
                }
            }

            // Scrollable Settings Body
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f)
                    .widthIn(max = 640.dp)
                    .verticalScroll(rememberScrollState())
                    .navigationBarsPadding()
                    .padding(horizontal = 16.dp, vertical = 16.dp),
                verticalArrangement = Arrangement.spacedBy(14.dp)
            ) {
                // Module 1: Featured 「数据分析」 Entry Card
                AnalyticsEntryCard(onClick = onOpenAnalytics)

                // Module 2: App Version & GitHub Releases Auto-Update
                SettingsSectionCard(
                    icon = Icons.Rounded.Info,
                    title = stringResource(R.string.settings_section_update),
                    trailingBadge = "v${BuildConfig.VERSION_NAME}"
                ) {
                    VersionAndUpdateSectionContent(
                        appUpdateState = appUpdateState,
                        preferUpdateMirror = preferUpdateMirror,
                        checkBetaUpdates = checkBetaUpdates,
                        onTogglePreferMirror = onTogglePreferMirror,
                        onToggleCheckBetaUpdates = onToggleCheckBetaUpdates,
                        onCheckUpdate = onCheckUpdate,
                        onDownloadUpdate = onDownloadUpdate,
                        onCancelDownload = onCancelDownload,
                        onInstallUpdate = {
                            val status = onInstallUpdate()
                            if (status == AppUpdateManager.InstallLaunchStatus.NEEDS_UNKNOWN_SOURCES_PERMISSION) {
                                onOpenUnknownSourcesSettings()
                            }
                        },
                        onOpenUnknownSourcesSettings = onOpenUnknownSourcesSettings,
                        onOpenReleasePage = { url ->
                            runCatching {
                                val intent = Intent(Intent.ACTION_VIEW, Uri.parse(url))
                                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                                context.startActivity(intent)
                            }
                        },
                        onOpenChangelog = onOpenChangelog
                    )
                }

                // Module 3: Logistics Query Phone Tail
                SettingsSectionCard(
                    icon = Icons.Rounded.Phone,
                    title = stringResource(R.string.settings_section_tracking_tail),
                    trailingBadge = "当前 $trackingPhoneTail"
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        OutlinedTextField(
                            value = phoneTailDraft,
                            onValueChange = { input ->
                                val filtered = input.filter { it.isDigit() }.take(4)
                                phoneTailDraft = filtered
                                tailSavedBanner = false
                            },
                            label = { Text(stringResource(R.string.label_phone_tail_input)) },
                            placeholder = { Text("例如 3796") },
                            singleLine = true,
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                            shape = RoundedCornerShape(10.dp),
                            textStyle = MaterialTheme.typography.bodyLarge.copy(
                                fontFamily = MonoCodeFontFamily,
                                fontWeight = FontWeight.SemiBold,
                                letterSpacing = 2.sp
                            ),
                            modifier = Modifier
                                .weight(1f)
                                .testTag("settings_phone_tail_input")
                        )

                        val isTailValid = phoneTailDraft.length == 4
                        val isTailChanged = phoneTailDraft != trackingPhoneTail
                        Button(
                            onClick = {
                                onSavePhoneTail(phoneTailDraft)
                                tailSavedBanner = true
                                Toast.makeText(
                                    context,
                                    "查询尾号已更新为 $phoneTailDraft",
                                    Toast.LENGTH_SHORT
                                ).show()
                            },
                            enabled = isTailValid && isTailChanged,
                            shape = RoundedCornerShape(10.dp),
                            contentPadding = PaddingValues(horizontal = 16.dp),
                            modifier = Modifier
                                .height(52.dp)
                                .testTag("settings_save_phone_tail_button")
                        ) {
                            Text(
                                text = stringResource(R.string.action_save_tail),
                                style = MaterialTheme.typography.labelLarge
                            )
                        }
                    }

                    if (tailSavedBanner) {
                        Spacer(modifier = Modifier.height(8.dp))
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Icon(
                                imageVector = Icons.Rounded.CheckCircle,
                                contentDescription = null,
                                tint = extColors.shippedText,
                                modifier = Modifier.size(15.dp)
                            )
                            Spacer(modifier = Modifier.width(5.dp))
                            Text(
                                text = "已保存 $trackingPhoneTail",
                                style = MaterialTheme.typography.labelSmall,
                                color = extColors.shippedText
                            )
                        }
                    }
                }

                // Module 4: Backend Account Management
                SettingsSectionCard(
                    icon = Icons.Rounded.AccountCircle,
                    title = stringResource(R.string.label_account_title)
                ) {
                    Text(
                        text = "yzwadmin.youjixin.asia",
                        style = MaterialTheme.typography.bodySmall.copy(fontFamily = MonoCodeFontFamily),
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )

                    Spacer(modifier = Modifier.height(12.dp))

                    OutlinedTextField(
                        value = accountDraft,
                        onValueChange = { accountDraft = it },
                        label = { Text(stringResource(R.string.label_account_input)) },
                        singleLine = true,
                        shape = RoundedCornerShape(10.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("account_username_input")
                    )

                    Spacer(modifier = Modifier.height(10.dp))

                    OutlinedTextField(
                        value = passwordDraft,
                        onValueChange = { passwordDraft = it },
                        label = { Text(stringResource(R.string.label_password_input)) },
                        singleLine = true,
                        shape = RoundedCornerShape(10.dp),
                        visualTransformation = if (showPassword) VisualTransformation.None else PasswordVisualTransformation(),
                        trailingIcon = {
                            IconButton(onClick = { showPassword = !showPassword }) {
                                Icon(
                                    imageVector = if (showPassword) AppIcons.VisibilityOff else AppIcons.Visibility,
                                    contentDescription = if (showPassword) "隐藏密码" else "显示密码"
                                )
                            }
                        },
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("account_password_input")
                    )

                    Spacer(modifier = Modifier.height(14.dp))

                    Button(
                        onClick = { onSaveAndRelogin(accountDraft, passwordDraft) },
                        enabled = accountDraft.isNotBlank() && passwordDraft.isNotBlank(),
                        shape = RoundedCornerShape(10.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(48.dp)
                            .testTag("save_and_relogin_button")
                    ) {
                        Text(text = stringResource(R.string.action_save_and_login))
                    }

                    Spacer(modifier = Modifier.height(8.dp))

                    OutlinedButton(
                        onClick = onOpenWebLogin,
                        shape = RoundedCornerShape(10.dp),
                        border = BorderStroke(1.dp, extColors.cardBorder),
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(48.dp)
                            .testTag("open_web_login_button")
                    ) {
                        Icon(
                            imageVector = AppIcons.Language,
                            contentDescription = null,
                            modifier = Modifier.size(18.dp)
                        )
                        Spacer(modifier = Modifier.width(8.dp))
                        Text(text = stringResource(R.string.action_web_login))
                    }
                }

                // Module 5 (Bottom): Collapsible Multi-Provider AI Assistant (Default OFF)
                AiAssistantSettingsCard(
                    state = aiSettingsState,
                    onToggleEnabled = onToggleAiEnabled,
                    onSelectProvider = onSelectAiProvider,
                    onSaveApiKey = onSaveAiApiKey,
                    onClearApiKey = onClearAiApiKey,
                    onTestConnection = onTestAiConnection,
                    onResetUsageStats = onResetAiUsageStats
                )
            }
        }
    }
}

@Composable
private fun AnalyticsEntryCard(onClick: () -> Unit) {
    val extColors = LocalYouxinColors.current
    Surface(
        shape = RoundedCornerShape(20.dp),
        color = Color.Transparent,
        shadowElevation = 2.dp,
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(20.dp))
            .clickable(onClick = onClick)
            .testTag("settings_open_analytics_card")
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier
                .fillMaxWidth()
                .background(
                    Brush.linearGradient(
                        colors = listOf(extColors.headerStart, extColors.headerMid, extColors.headerEnd),
                        start = Offset(0f, 0f),
                        end = Offset(900f, 320f)
                    )
                )
                .padding(horizontal = 16.dp, vertical = 16.dp)
        ) {
            Box(
                contentAlignment = Alignment.Center,
                modifier = Modifier
                    .size(44.dp)
                    .clip(CircleShape)
                    .background(Color.White.copy(alpha = 0.16f))
            ) {
                Icon(
                    imageVector = AppIcons.BarChart,
                    contentDescription = null,
                    tint = Color.White,
                    modifier = Modifier.size(24.dp)
                )
            }
            Spacer(modifier = Modifier.width(12.dp))
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier.weight(1f)
            ) {
                Text(
                    text = stringResource(R.string.title_data_analytics),
                    style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
                    color = Color.White
                )
                Spacer(modifier = Modifier.width(8.dp))
                Surface(
                    shape = RoundedCornerShape(999.dp),
                    color = Color.White.copy(alpha = 0.18f)
                ) {
                    Text(
                        text = "全状态统计",
                        style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.SemiBold),
                        color = Color.White,
                        modifier = Modifier.padding(horizontal = 7.dp, vertical = 2.dp)
                    )
                }
            }
            Spacer(modifier = Modifier.width(6.dp))
            Icon(
                imageVector = Icons.AutoMirrored.Rounded.KeyboardArrowRight,
                contentDescription = stringResource(R.string.title_data_analytics),
                tint = Color.White.copy(alpha = 0.90f),
                modifier = Modifier.size(24.dp)
            )
        }
    }
}
