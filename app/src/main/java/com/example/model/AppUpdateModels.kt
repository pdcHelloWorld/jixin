package com.example.model

import androidx.compose.runtime.Immutable

@Immutable
data class GitHubReleaseInfo(
    val tagName: String,
    val versionName: String,
    val releaseName: String,
    val body: String,
    val htmlUrl: String,
    val publishedAt: String,
    val apkName: String,
    val apkDownloadUrl: String,
    val apkSizeBytes: Long,
    val isBeta: Boolean = false
)

@Immutable
sealed interface AppUpdateState {
    data object Idle : AppUpdateState

    data object Checking : AppUpdateState

    data class UpToDate(
        val currentVersion: String,
        val latestTag: String,
        val includeBeta: Boolean = false
    ) : AppUpdateState

    data class Available(
        val release: GitHubReleaseInfo
    ) : AppUpdateState

    data class Downloading(
        val release: GitHubReleaseInfo,
        val downloadedBytes: Long,
        val totalBytes: Long,
        val progress: Float,
        val viaMirror: Boolean
    ) : AppUpdateState

    data class ReadyToInstall(
        val release: GitHubReleaseInfo,
        val apkPath: String,
        val needsUnknownSourcesPermission: Boolean = false
    ) : AppUpdateState

    data class Error(
        val message: String,
        val release: GitHubReleaseInfo? = null
    ) : AppUpdateState
}
