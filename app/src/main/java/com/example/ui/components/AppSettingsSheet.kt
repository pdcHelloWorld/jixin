package com.example.ui.components

import android.content.Intent
import android.net.Uri
import android.widget.Toast
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AccountCircle
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Info
import androidx.compose.material.icons.rounded.Phone
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.BuildConfig
import com.example.R
import com.example.data.AppUpdateManager
import com.example.model.AppUpdateState
import com.example.model.AuthStatus
import com.example.model.GitHubReleaseInfo
import com.example.ui.theme.AppIcons
import com.example.ui.theme.LocalYouxinColors
import com.example.ui.theme.MonoCodeFontFamily
import kotlin.math.roundToInt

/**
 * Unified top-right Settings modal bottom sheet consolidating:
 * 1. App Version & GitHub Releases Update (in-app download progress + system APK installer)
 * 2. China Post Logistics Tracking Phone Tail Setting
 * 3. Backend Admin Account Management
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AppSettingsSheet(
    account: String,
    password: String,
    authStatus: AuthStatus,
    trackingPhoneTail: String,
    appUpdateState: AppUpdateState,
    preferUpdateMirror: Boolean,
    onSavePhoneTail: (String) -> Unit,
    onTogglePreferMirror: (Boolean) -> Unit,
    onCheckUpdate: () -> Unit,
    onDownloadUpdate: (GitHubReleaseInfo) -> Unit,
    onCancelDownload: () -> Unit,
    onInstallUpdate: () -> AppUpdateManager.InstallLaunchStatus,
    onOpenUnknownSourcesSettings: () -> Unit,
    onSaveAndRelogin: (account: String, password: String) -> Unit,
    onOpenWebLogin: () -> Unit,
    onDismiss: () -> Unit
) {
    val extColors = LocalYouxinColors.current
    val context = LocalContext.current
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)

    var phoneTailDraft by remember(trackingPhoneTail) { mutableStateOf(trackingPhoneTail) }
    var tailSavedBanner by remember { mutableStateOf(false) }

    var accountDraft by remember(account) { mutableStateOf(account) }
    var passwordDraft by remember(password) { mutableStateOf(password) }
    var showPassword by remember { mutableStateOf(false) }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        shape = RoundedCornerShape(topStart = 24.dp, topEnd = 24.dp),
        containerColor = MaterialTheme.colorScheme.surface
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .navigationBarsPadding()
                .padding(horizontal = 16.dp)
                .padding(bottom = 24.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            // Sheet Header
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
                modifier = Modifier.fillMaxWidth()
            ) {
                Text(
                    text = stringResource(R.string.title_app_settings),
                    style = MaterialTheme.typography.titleLarge.copy(fontWeight = FontWeight.Bold),
                    color = MaterialTheme.colorScheme.onSurface
                )
                AuthStatusChip(authStatus = authStatus)
            }

            // Section 1: App Version & GitHub Releases Auto-Update
            SettingsSectionCard(
                icon = Icons.Rounded.Info,
                title = stringResource(R.string.settings_section_update),
                trailingBadge = "v${BuildConfig.VERSION_NAME}"
            ) {
                VersionAndUpdateSectionContent(
                    appUpdateState = appUpdateState,
                    preferUpdateMirror = preferUpdateMirror,
                    onTogglePreferMirror = onTogglePreferMirror,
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
                    }
                )
            }

            // Section 2: Logistics Query Phone Tail
            SettingsSectionCard(
                icon = Icons.Rounded.Phone,
                title = stringResource(R.string.settings_section_tracking_tail),
                trailingBadge = "当前 $trackingPhoneTail"
            ) {
                Text(
                    text = stringResource(R.string.settings_tracking_tail_hint),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )

                Spacer(modifier = Modifier.height(10.dp))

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
                            text = "已保存尾号 $trackingPhoneTail，单条与批量查物流均立即生效",
                            style = MaterialTheme.typography.labelSmall,
                            color = extColors.shippedText
                        )
                    }
                }
            }

            // Section 3: Backend Account Management
            SettingsSectionCard(
                icon = Icons.Rounded.AccountCircle,
                title = stringResource(R.string.label_account_title)
            ) {
                Text(
                    text = "已接入后台：yzwadmin.youjixin.asia",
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
        }
    }
}

@Composable
private fun AuthStatusChip(authStatus: AuthStatus) {
    val extColors = LocalYouxinColors.current
    val (badgeBg, badgeText, statusLabel) = when (authStatus) {
        AuthStatus.AUTHENTICATED -> Triple(
            extColors.shippedBg,
            extColors.shippedText,
            stringResource(R.string.label_session_active)
        )
        AuthStatus.LOGGING_IN, AuthStatus.CHECKING -> Triple(
            extColors.pendingBg,
            extColors.pendingText,
            stringResource(R.string.label_session_connecting)
        )
        AuthStatus.NEEDS_MANUAL_LOGIN -> Triple(
            MaterialTheme.colorScheme.error.copy(alpha = 0.12f),
            MaterialTheme.colorScheme.error,
            stringResource(R.string.label_session_needs_login)
        )
    }
    Surface(shape = RoundedCornerShape(999.dp), color = badgeBg) {
        Text(
            text = statusLabel,
            style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.SemiBold),
            color = badgeText,
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp)
        )
    }
}

@Composable
private fun SettingsSectionCard(
    icon: ImageVector,
    title: String,
    trailingBadge: String? = null,
    content: @Composable () -> Unit
) {
    val extColors = LocalYouxinColors.current
    // Exact concentric geometry: R_outer (20dp) - inset (14dp) = R_inner (6dp..10dp)
    Surface(
        shape = RoundedCornerShape(20.dp),
        color = extColors.routeSurface,
        border = BorderStroke(1.dp, extColors.cardBorder),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(14.dp)
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier.fillMaxWidth()
            ) {
                Box(
                    contentAlignment = Alignment.Center,
                    modifier = Modifier
                        .size(30.dp)
                        .clip(CircleShape)
                        .background(MaterialTheme.colorScheme.primary.copy(alpha = 0.12f))
                ) {
                    Icon(
                        imageVector = icon,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.size(17.dp)
                    )
                }
                Spacer(modifier = Modifier.width(8.dp))
                Text(
                    text = title,
                    style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold),
                    color = MaterialTheme.colorScheme.onSurface,
                    modifier = Modifier.weight(1f)
                )
                if (!trailingBadge.isNullOrBlank()) {
                    Surface(
                        shape = RoundedCornerShape(999.dp),
                        color = MaterialTheme.colorScheme.surface,
                        border = BorderStroke(0.5.dp, extColors.cardBorder)
                    ) {
                        Text(
                            text = trailingBadge,
                            style = MaterialTheme.typography.labelSmall.copy(
                                fontFamily = MonoCodeFontFamily,
                                fontWeight = FontWeight.SemiBold
                            ),
                            color = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp)
                        )
                    }
                }
            }
            Spacer(modifier = Modifier.height(10.dp))
            content()
        }
    }
}

@Composable
private fun VersionAndUpdateSectionContent(
    appUpdateState: AppUpdateState,
    preferUpdateMirror: Boolean,
    onTogglePreferMirror: (Boolean) -> Unit,
    onCheckUpdate: () -> Unit,
    onDownloadUpdate: (GitHubReleaseInfo) -> Unit,
    onCancelDownload: () -> Unit,
    onInstallUpdate: () -> Unit,
    onOpenUnknownSourcesSettings: () -> Unit,
    onOpenReleasePage: (String) -> Unit
) {
    val extColors = LocalYouxinColors.current

    // Version info row
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween,
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = "当前版本 v${BuildConfig.VERSION_NAME} (Build ${BuildConfig.VERSION_CODE})",
                style = MaterialTheme.typography.bodyMedium.copy(
                    fontWeight = FontWeight.SemiBold,
                    fontFeatureSettings = "tnum"
                ),
                color = MaterialTheme.colorScheme.onSurface
            )
            Spacer(modifier = Modifier.height(2.dp))
            Text(
                text = "更新源：GitHub · ${AppUpdateManager.GITHUB_REPO_SLUG}",
                style = MaterialTheme.typography.labelSmall.copy(fontFamily = MonoCodeFontFamily),
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
        IconButton(
            onClick = { onOpenReleasePage(AppUpdateManager.GITHUB_RELEASES_PAGE_URL) },
            modifier = Modifier.testTag("settings_open_github_releases")
        ) {
            Icon(
                imageVector = AppIcons.OpenInNew,
                contentDescription = "打开 GitHub Releases",
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.size(18.dp)
            )
        }
    }

    Spacer(modifier = Modifier.height(8.dp))

    // Domestic mirror acceleration switch
    Surface(
        shape = RoundedCornerShape(10.dp),
        color = MaterialTheme.colorScheme.surface,
        border = BorderStroke(0.5.dp, extColors.cardBorder),
        modifier = Modifier.fillMaxWidth()
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 12.dp, vertical = 4.dp)
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = "优先国内加速线路下载",
                    style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.SemiBold),
                    color = MaterialTheme.colorScheme.onSurface
                )
                Text(
                    text = "加速失败时自动回退 GitHub 直连",
                    style = MaterialTheme.typography.labelSmall,
                    color = extColors.mutedText
                )
            }
            Switch(
                checked = preferUpdateMirror,
                onCheckedChange = onTogglePreferMirror,
                enabled = appUpdateState !is AppUpdateState.Downloading,
                modifier = Modifier.testTag("settings_mirror_switch")
            )
        }
    }

    Spacer(modifier = Modifier.height(10.dp))

    when (appUpdateState) {
        AppUpdateState.Idle -> {
            Button(
                onClick = onCheckUpdate,
                shape = RoundedCornerShape(10.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .height(48.dp)
                    .testTag("settings_check_update_button")
            ) {
                Icon(
                    imageVector = Icons.Rounded.Refresh,
                    contentDescription = null,
                    modifier = Modifier.size(18.dp)
                )
                Spacer(modifier = Modifier.width(6.dp))
                Text(text = stringResource(R.string.action_check_update))
            }
        }

        AppUpdateState.Checking -> {
            Surface(
                shape = RoundedCornerShape(10.dp),
                color = MaterialTheme.colorScheme.surface,
                border = BorderStroke(0.5.dp, extColors.cardBorder),
                modifier = Modifier.fillMaxWidth()
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.Center,
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(48.dp)
                ) {
                    CircularProgressIndicator(
                        strokeWidth = 2.dp,
                        modifier = Modifier.size(18.dp)
                    )
                    Spacer(modifier = Modifier.width(10.dp))
                    Text(
                        text = "正在连接 GitHub 检查最新版本…",
                        style = MaterialTheme.typography.bodySmall.copy(fontWeight = FontWeight.Medium),
                        color = MaterialTheme.colorScheme.primary
                    )
                }
            }
        }

        is AppUpdateState.UpToDate -> {
            Surface(
                shape = RoundedCornerShape(10.dp),
                color = extColors.shippedBg.copy(alpha = 0.7f),
                modifier = Modifier.fillMaxWidth()
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp)
                ) {
                    Icon(
                        imageVector = Icons.Rounded.CheckCircle,
                        contentDescription = null,
                        tint = extColors.shippedText,
                        modifier = Modifier.size(17.dp)
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                    Text(
                        text = "已是最新版本 (${appUpdateState.latestTag})",
                        style = MaterialTheme.typography.bodySmall.copy(fontWeight = FontWeight.SemiBold),
                        color = extColors.shippedText,
                        modifier = Modifier.weight(1f)
                    )
                    TextButton(
                        onClick = onCheckUpdate,
                        modifier = Modifier.testTag("settings_recheck_update_button")
                    ) {
                        Text(text = "再查一次")
                    }
                }
            }
        }

        is AppUpdateState.Available -> {
            val rel = appUpdateState.release
            ReleaseDetailsCard(release = rel)
            Spacer(modifier = Modifier.height(10.dp))
            Button(
                onClick = { onDownloadUpdate(rel) },
                shape = RoundedCornerShape(10.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .height(48.dp)
                    .testTag("settings_download_update_button")
            ) {
                Text(
                    text = if (rel.apkSizeBytes > 0L) {
                        "立即下载更新 (${AppUpdateManager.formatBytes(rel.apkSizeBytes)})"
                    } else {
                        "立即下载更新 (${rel.tagName})"
                    }
                )
            }
        }

        is AppUpdateState.Downloading -> {
            val pct = (appUpdateState.progress * 100f).roundToInt().coerceIn(0, 100)
            Surface(
                shape = RoundedCornerShape(10.dp),
                color = MaterialTheme.colorScheme.surface,
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.35f)),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(modifier = Modifier.padding(12.dp)) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text(
                            text = "正在下载 ${appUpdateState.release.tagName}" +
                                if (appUpdateState.viaMirror) " · 加速线路" else " · 直连",
                            style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.Bold),
                            color = MaterialTheme.colorScheme.primary
                        )
                        Text(
                            text = "$pct%",
                            style = MaterialTheme.typography.labelMedium.copy(
                                fontFamily = MonoCodeFontFamily,
                                fontWeight = FontWeight.Bold
                            ),
                            color = MaterialTheme.colorScheme.primary
                        )
                    }
                    Spacer(modifier = Modifier.height(8.dp))
                    if (appUpdateState.totalBytes > 0L) {
                        LinearProgressIndicator(
                            progress = { appUpdateState.progress.coerceIn(0f, 1f) },
                            strokeCap = StrokeCap.Round,
                            trackColor = MaterialTheme.colorScheme.primary.copy(alpha = 0.14f),
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(6.dp)
                                .clip(RoundedCornerShape(999.dp))
                        )
                    } else {
                        LinearProgressIndicator(
                            strokeCap = StrokeCap.Round,
                            trackColor = MaterialTheme.colorScheme.primary.copy(alpha = 0.14f),
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(6.dp)
                                .clip(RoundedCornerShape(999.dp))
                        )
                    }
                    Spacer(modifier = Modifier.height(8.dp))
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        val sizeText = if (appUpdateState.totalBytes > 0L) {
                            "${AppUpdateManager.formatBytes(appUpdateState.downloadedBytes)} / ${AppUpdateManager.formatBytes(appUpdateState.totalBytes)}"
                        } else {
                            "已下载 ${AppUpdateManager.formatBytes(appUpdateState.downloadedBytes)}"
                        }
                        Text(
                            text = sizeText,
                            style = MaterialTheme.typography.labelSmall.copy(fontFamily = MonoCodeFontFamily),
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        TextButton(
                            onClick = onCancelDownload,
                            modifier = Modifier.testTag("settings_cancel_download_button")
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Close,
                                contentDescription = null,
                                modifier = Modifier.size(15.dp)
                            )
                            Spacer(modifier = Modifier.width(3.dp))
                            Text(text = "取消下载")
                        }
                    }
                }
            }
        }

        is AppUpdateState.ReadyToInstall -> {
            Surface(
                shape = RoundedCornerShape(10.dp),
                color = if (appUpdateState.needsUnknownSourcesPermission) {
                    extColors.pendingBg
                } else {
                    extColors.shippedBg.copy(alpha = 0.7f)
                },
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(modifier = Modifier.padding(12.dp)) {
                    Text(
                        text = if (appUpdateState.needsUnknownSourcesPermission) {
                            "安装包 ${appUpdateState.release.tagName} 已下载完成，请先允许「安装未知应用」权限"
                        } else {
                            "安装包 ${appUpdateState.release.tagName} 已下载就绪，可立即安装更新"
                        },
                        style = MaterialTheme.typography.bodySmall.copy(fontWeight = FontWeight.SemiBold),
                        color = if (appUpdateState.needsUnknownSourcesPermission) {
                            extColors.pendingText
                        } else {
                            extColors.shippedText
                        }
                    )
                    Spacer(modifier = Modifier.height(10.dp))
                    if (appUpdateState.needsUnknownSourcesPermission) {
                        Button(
                            onClick = onOpenUnknownSourcesSettings,
                            shape = RoundedCornerShape(10.dp),
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(48.dp)
                                .testTag("settings_grant_install_permission_button")
                        ) {
                            Text(text = "前往授权并安装")
                        }
                    } else {
                        Button(
                            onClick = onInstallUpdate,
                            shape = RoundedCornerShape(10.dp),
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(48.dp)
                                .testTag("settings_install_apk_button")
                        ) {
                            Text(text = "立即拉起系统安装器")
                        }
                    }
                }
            }
        }

        is AppUpdateState.Error -> {
            Surface(
                shape = RoundedCornerShape(10.dp),
                color = MaterialTheme.colorScheme.error.copy(alpha = 0.08f),
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.error.copy(alpha = 0.22f)),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(modifier = Modifier.padding(12.dp)) {
                    Text(
                        text = appUpdateState.message,
                        style = MaterialTheme.typography.bodySmall.copy(fontWeight = FontWeight.Medium),
                        color = MaterialTheme.colorScheme.error
                    )
                    Spacer(modifier = Modifier.height(10.dp))
                    Row(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Button(
                            onClick = {
                                val rel = appUpdateState.release
                                if (rel != null) onDownloadUpdate(rel) else onCheckUpdate()
                            },
                            shape = RoundedCornerShape(10.dp),
                            modifier = Modifier
                                .weight(1f)
                                .height(48.dp)
                                .testTag("settings_retry_update_button")
                        ) {
                            Text(text = if (appUpdateState.release != null) "重新下载" else "重新检查")
                        }
                        OutlinedButton(
                            onClick = {
                                onOpenReleasePage(
                                    appUpdateState.release?.htmlUrl ?: AppUpdateManager.GITHUB_RELEASES_PAGE_URL
                                )
                            },
                            shape = RoundedCornerShape(10.dp),
                            border = BorderStroke(1.dp, extColors.cardBorder),
                            modifier = Modifier
                                .height(48.dp)
                                .testTag("settings_browser_release_button")
                        ) {
                            Text(text = "浏览器打开")
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun ReleaseDetailsCard(release: GitHubReleaseInfo) {
    val extColors = LocalYouxinColors.current
    Surface(
        shape = RoundedCornerShape(10.dp),
        color = MaterialTheme.colorScheme.surface,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.30f)),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(modifier = Modifier.padding(12.dp)) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
                modifier = Modifier.fillMaxWidth()
            ) {
                Text(
                    text = "发现新版本 ${release.tagName}",
                    style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.Bold),
                    color = MaterialTheme.colorScheme.primary
                )
                if (release.apkSizeBytes > 0L) {
                    Text(
                        text = AppUpdateManager.formatBytes(release.apkSizeBytes),
                        style = MaterialTheme.typography.labelSmall.copy(fontFamily = MonoCodeFontFamily),
                        color = extColors.mutedText
                    )
                }
            }
            if (release.body.isNotBlank()) {
                Spacer(modifier = Modifier.height(6.dp))
                Text(
                    text = release.body,
                    style = MaterialTheme.typography.bodySmall.copy(lineHeight = 18.sp),
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 6,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }
    }
}
