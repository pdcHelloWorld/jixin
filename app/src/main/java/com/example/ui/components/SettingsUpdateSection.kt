package com.example.ui.components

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
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowRight
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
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

@Composable
fun SettingsAuthStatusChip(
    authStatus: AuthStatus,
    onDarkHeader: Boolean = false
) {
    val extColors = LocalYouxinColors.current
    val (badgeBg, badgeText, statusLabel) = when (authStatus) {
        AuthStatus.AUTHENTICATED -> if (onDarkHeader) {
            Triple(
                androidx.compose.ui.graphics.Color(0xFF10B981).copy(alpha = 0.24f),
                androidx.compose.ui.graphics.Color(0xFFA7F3D0),
                stringResource(R.string.label_session_active)
            )
        } else {
            Triple(
                extColors.shippedBg,
                extColors.shippedText,
                stringResource(R.string.label_session_active)
            )
        }
        AuthStatus.LOGGING_IN, AuthStatus.CHECKING -> if (onDarkHeader) {
            Triple(
                androidx.compose.ui.graphics.Color(0xFFF59E0B).copy(alpha = 0.24f),
                androidx.compose.ui.graphics.Color(0xFFFDE68A),
                stringResource(R.string.label_session_connecting)
            )
        } else {
            Triple(
                extColors.pendingBg,
                extColors.pendingText,
                stringResource(R.string.label_session_connecting)
            )
        }
        AuthStatus.NEEDS_MANUAL_LOGIN -> if (onDarkHeader) {
            Triple(
                androidx.compose.ui.graphics.Color(0xFFEF4444).copy(alpha = 0.28f),
                androidx.compose.ui.graphics.Color(0xFFFECACA),
                stringResource(R.string.label_session_needs_login)
            )
        } else {
            Triple(
                MaterialTheme.colorScheme.error.copy(alpha = 0.12f),
                MaterialTheme.colorScheme.error,
                stringResource(R.string.label_session_needs_login)
            )
        }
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
fun SettingsSectionCard(
    icon: ImageVector,
    title: String,
    trailingBadge: String? = null,
    content: @Composable () -> Unit
) {
    val extColors = LocalYouxinColors.current
    Surface(
        shape = RoundedCornerShape(20.dp),
        color = MaterialTheme.colorScheme.surface,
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
                        color = extColors.routeSurface,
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
fun VersionAndUpdateSectionContent(
    appUpdateState: AppUpdateState,
    preferUpdateMirror: Boolean,
    checkBetaUpdates: Boolean = false,
    onTogglePreferMirror: (Boolean) -> Unit,
    onToggleCheckBetaUpdates: (Boolean) -> Unit = {},
    onCheckUpdate: () -> Unit,
    onDownloadUpdate: (GitHubReleaseInfo) -> Unit,
    onCancelDownload: () -> Unit,
    onInstallUpdate: () -> Unit,
    onOpenUnknownSourcesSettings: () -> Unit,
    onOpenReleasePage: (String) -> Unit,
    onOpenChangelog: () -> Unit = {}
) {
    val extColors = LocalYouxinColors.current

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
                text = "GitHub · ${AppUpdateManager.GITHUB_REPO_SLUG}",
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

    Surface(
        shape = RoundedCornerShape(10.dp),
        color = extColors.routeSurface,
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
            Text(
                text = "优先国内加速线路下载",
                style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.SemiBold),
                color = MaterialTheme.colorScheme.onSurface,
                modifier = Modifier.weight(1f)
            )
            Switch(
                checked = preferUpdateMirror,
                onCheckedChange = onTogglePreferMirror,
                enabled = appUpdateState !is AppUpdateState.Downloading,
                modifier = Modifier.testTag("settings_mirror_switch")
            )
        }
    }

    Spacer(modifier = Modifier.height(8.dp))

    Surface(
        shape = RoundedCornerShape(10.dp),
        color = extColors.routeSurface,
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
                    text = stringResource(R.string.settings_update_check_beta_title),
                    style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.SemiBold),
                    color = MaterialTheme.colorScheme.onSurface
                )
                Text(
                    text = stringResource(R.string.settings_update_check_beta_hint),
                    style = MaterialTheme.typography.labelSmall.copy(fontSize = 11.sp),
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
            Spacer(modifier = Modifier.width(8.dp))
            Switch(
                checked = checkBetaUpdates,
                onCheckedChange = onToggleCheckBetaUpdates,
                enabled = appUpdateState !is AppUpdateState.Downloading,
                modifier = Modifier.testTag("settings_beta_switch")
            )
        }
    }

    Spacer(modifier = Modifier.height(8.dp))

    Surface(
        shape = RoundedCornerShape(10.dp),
        color = extColors.routeSurface,
        border = BorderStroke(0.5.dp, extColors.cardBorder),
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(10.dp))
            .clickable(onClick = onOpenChangelog)
            .testTag("settings_open_changelog_row")
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier
                .fillMaxWidth()
                .height(48.dp)
                .padding(horizontal = 12.dp)
        ) {
            Icon(
                imageVector = AppIcons.Description,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.primary,
                modifier = Modifier.size(17.dp)
            )
            Spacer(modifier = Modifier.width(8.dp))
            Text(
                text = stringResource(R.string.title_changelog),
                style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.SemiBold),
                color = MaterialTheme.colorScheme.onSurface,
                modifier = Modifier.weight(1f)
            )
            Icon(
                imageVector = Icons.AutoMirrored.Rounded.KeyboardArrowRight,
                contentDescription = stringResource(R.string.action_open_changelog),
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.size(19.dp)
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
                color = extColors.routeSurface,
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
                    val channelSuffix = if (appUpdateState.includeBeta) " · 已含 Beta" else " · 仅正式版"
                    Text(
                        text = "已是最新版本 (${appUpdateState.latestTag})$channelSuffix",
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
                color = extColors.routeSurface,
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
        color = extColors.routeSurface,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.30f)),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(modifier = Modifier.padding(12.dp)) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
                modifier = Modifier.fillMaxWidth()
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Text(
                        text = "发现新版本 ${release.tagName}",
                        style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.Bold),
                        color = MaterialTheme.colorScheme.primary
                    )
                    if (release.isBeta) {
                        Surface(
                            shape = RoundedCornerShape(999.dp),
                            color = extColors.pendingBg,
                            border = BorderStroke(0.5.dp, extColors.pendingText.copy(alpha = 0.25f))
                        ) {
                            Text(
                                text = "Beta",
                                style = MaterialTheme.typography.labelSmall.copy(
                                    fontSize = 10.sp,
                                    fontWeight = FontWeight.Bold
                                ),
                                color = extColors.pendingText,
                                modifier = Modifier.padding(horizontal = 6.dp, vertical = 1.dp)
                            )
                        }
                    }
                }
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
