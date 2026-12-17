package com.example.data

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.provider.Settings
import androidx.core.content.FileProvider
import com.example.model.GitHubReleaseInfo
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.io.FileOutputStream
import java.io.IOException
import java.util.concurrent.TimeUnit
import kotlin.coroutines.coroutineContext

class AppUpdateManager(
    private val context: Context
) {
    companion object {
        const val GITHUB_OWNER = "pdcHelloWorld"
        const val GITHUB_REPO = "jixin"
        const val GITHUB_REPO_SLUG = "$GITHUB_OWNER/$GITHUB_REPO"
        const val GITHUB_RELEASES_PAGE_URL = "https://github.com/$GITHUB_OWNER/$GITHUB_REPO/releases"

        private const val LATEST_RELEASE_API =
            "https://api.github.com/repos/$GITHUB_OWNER/$GITHUB_REPO/releases/latest"
        private const val RELEASES_LIST_API =
            "https://api.github.com/repos/$GITHUB_OWNER/$GITHUB_REPO/releases?per_page=5"

        private val CHINA_MIRROR_PREFIXES = listOf(
            "https://ghfast.top/",
            "https://gh-proxy.com/"
        )

        /**
         * Compares two semantic-like version strings (e.g. "v1.0.2" vs "1.0").
         * Returns > 0 if [remoteVersion] is newer than [localVersion].
         */
        fun compareVersions(remoteVersion: String, localVersion: String): Int {
            val remoteParts = parseVersionParts(remoteVersion)
            val localParts = parseVersionParts(localVersion)
            val maxLen = maxOf(remoteParts.size, localParts.size)
            for (i in 0 until maxLen) {
                val r = remoteParts.getOrElse(i) { 0 }
                val l = localParts.getOrElse(i) { 0 }
                if (r != l) return r.compareTo(l)
            }
            return 0
        }

        private fun parseVersionParts(raw: String): List<Int> {
            val cleaned = raw.trim()
                .removePrefix("v")
                .removePrefix("V")
                .substringBefore('-')
                .substringBefore('+')
            return cleaned.split('.')
                .map { segment ->
                    segment.takeWhile { it.isDigit() }.toIntOrNull() ?: 0
                }
                .ifEmpty { listOf(0) }
        }

        fun formatBytes(bytes: Long): String {
            if (bytes <= 0L) return "0 B"
            val kb = bytes / 1024.0
            if (kb < 1024.0) return String.format("%.0f KB", kb)
            val mb = kb / 1024.0
            return String.format("%.2f MB", mb)
        }
    }

    private val apiClient = OkHttpClient.Builder()
        .connectTimeout(12, TimeUnit.SECONDS)
        .readTimeout(15, TimeUnit.SECONDS)
        .followRedirects(true)
        .followSslRedirects(true)
        .build()

    private val downloadClient = OkHttpClient.Builder()
        .connectTimeout(15, TimeUnit.SECONDS)
        .readTimeout(35, TimeUnit.SECONDS)
        .followRedirects(true)
        .followSslRedirects(true)
        .build()

    sealed interface CheckOutcome {
        data class UpdateAvailable(val release: GitHubReleaseInfo) : CheckOutcome
        data class AlreadyLatest(val latestTag: String) : CheckOutcome
        data class NoReleasesYet(val message: String) : CheckOutcome
    }

    enum class InstallLaunchStatus {
        LAUNCHED,
        NEEDS_UNKNOWN_SOURCES_PERMISSION,
        FILE_MISSING,
        FAILED
    }

    suspend fun checkLatestRelease(currentVersionName: String): Result<CheckOutcome> =
        withContext(Dispatchers.IO) {
            runCatching {
                val releaseJson = fetchLatestReleaseJson()
                    ?: return@runCatching CheckOutcome.NoReleasesYet("GitHub 仓库尚未发布任何版本包")

                val release = parseReleaseJson(releaseJson)
                    ?: return@runCatching CheckOutcome.NoReleasesYet("最新 Release 中未找到可安装的 APK 文件")

                if (compareVersions(release.versionName, currentVersionName) > 0) {
                    CheckOutcome.UpdateAvailable(release)
                } else {
                    CheckOutcome.AlreadyLatest(release.tagName.ifBlank { "v${release.versionName}" })
                }
            }
        }

    private fun fetchLatestReleaseJson(): JSONObject? {
        val latestReq = Request.Builder()
            .url(LATEST_RELEASE_API)
            .header("Accept", "application/vnd.github+json")
            .header("User-Agent", "YouxinOrders-Android")
            .build()

        apiClient.newCall(latestReq).execute().use { resp ->
            if (resp.isSuccessful) {
                val text = resp.body?.string().orEmpty()
                if (text.isNotBlank()) {
                    return JSONObject(text)
                }
            } else if (resp.code == 403) {
                throw IOException("GitHub 接口访问频次受限，请稍后再试")
            } else if (resp.code != 404) {
                throw IOException("检查更新失败 (HTTP ${resp.code})")
            }
        }

        // Fallback to releases list (covers prereleases or newly created releases)
        val listReq = Request.Builder()
            .url(RELEASES_LIST_API)
            .header("Accept", "application/vnd.github+json")
            .header("User-Agent", "YouxinOrders-Android")
            .build()

        apiClient.newCall(listReq).execute().use { resp ->
            if (!resp.isSuccessful) {
                if (resp.code == 404) return null
                throw IOException("读取 GitHub 发布列表失败 (HTTP ${resp.code})")
            }
            val text = resp.body?.string().orEmpty()
            if (text.isBlank()) return null
            val array = JSONArray(text)
            for (i in 0 until array.length()) {
                val obj = array.optJSONObject(i) ?: continue
                if (!obj.optBoolean("draft", false)) {
                    return obj
                }
            }
            return null
        }
    }

    private fun parseReleaseJson(obj: JSONObject): GitHubReleaseInfo? {
        val tagName = obj.optString("tag_name", "").trim()
        val versionName = tagName.removePrefix("v").removePrefix("V").ifBlank { "0.0.0" }
        val releaseName = obj.optString("name", "").trim().ifBlank { tagName }
        val body = obj.optString("body", "").trim()
        val htmlUrl = obj.optString("html_url", "").trim().ifBlank { GITHUB_RELEASES_PAGE_URL }
        val publishedAt = obj.optString("published_at", "").trim()

        val assets = obj.optJSONArray("assets") ?: JSONArray()
        var bestApk: JSONObject? = null
        for (i in 0 until assets.length()) {
            val asset = assets.optJSONObject(i) ?: continue
            val name = asset.optString("name", "").trim()
            if (!name.endsWith(".apk", ignoreCase = true)) continue
            if (bestApk == null) {
                bestApk = asset
            } else if (name.contains("release", ignoreCase = true) &&
                !bestApk.optString("name", "").contains("release", ignoreCase = true)
            ) {
                bestApk = asset
            }
        }
        val apkObj = bestApk ?: return null
        val downloadUrl = apkObj.optString("browser_download_url", "").trim()
        if (downloadUrl.isBlank()) return null

        return GitHubReleaseInfo(
            tagName = tagName.ifBlank { "v$versionName" },
            versionName = versionName,
            releaseName = releaseName,
            body = body,
            htmlUrl = htmlUrl,
            publishedAt = publishedAt,
            apkName = apkObj.optString("name", "update.apk").trim(),
            apkDownloadUrl = downloadUrl,
            apkSizeBytes = apkObj.optLong("size", 0L).coerceAtLeast(0L)
        )
    }

    /**
     * Streams the APK into cache/updates/ with real-time progress callbacks.
     * Supports automatic mirror acceleration or direct GitHub fallback.
     */
    suspend fun downloadApk(
        release: GitHubReleaseInfo,
        preferMirror: Boolean,
        onProgress: (downloadedBytes: Long, totalBytes: Long, progress: Float, viaMirror: Boolean) -> Unit
    ): Result<File> = withContext(Dispatchers.IO) {
        val updatesDir = File(context.cacheDir, "updates").apply { mkdirs() }
        // Clean up old APK files before downloading a fresh package
        updatesDir.listFiles()?.forEach { existing ->
            if (existing.isFile && existing.name.endsWith(".apk", ignoreCase = true)) {
                runCatching { existing.delete() }
            }
        }

        val safeName = release.apkName
            .replace(Regex("""[^A-Za-z0-9._-]"""), "_")
            .ifBlank { "youxin_${release.versionName}.apk" }
        val targetFile = File(updatesDir, safeName)
        val tempFile = File(updatesDir, "$safeName.part")

        val candidates: List<Pair<String, Boolean>> = if (preferMirror) {
            CHINA_MIRROR_PREFIXES.map { "${it}${release.apkDownloadUrl}" to true } +
                (release.apkDownloadUrl to false)
        } else {
            listOf(release.apkDownloadUrl to false) +
                CHINA_MIRROR_PREFIXES.map { "${it}${release.apkDownloadUrl}" to true }
        }

        var lastError: Throwable? = null
        for ((url, viaMirror) in candidates) {
            coroutineContext.ensureActive()
            if (tempFile.exists()) runCatching { tempFile.delete() }
            try {
                streamDownloadSingle(
                    url = url,
                    expectedTotalBytes = release.apkSizeBytes,
                    tempFile = tempFile,
                    viaMirror = viaMirror,
                    onProgress = onProgress
                )
                if (targetFile.exists()) targetFile.delete()
                if (!tempFile.renameTo(targetFile)) {
                    tempFile.copyTo(targetFile, overwrite = true)
                    tempFile.delete()
                }
                return@withContext Result.success(targetFile)
            } catch (ce: CancellationException) {
                runCatching { tempFile.delete() }
                throw ce
            } catch (t: Throwable) {
                runCatching { tempFile.delete() }
                lastError = t
            }
        }

        Result.failure(
            lastError ?: IOException("下载安装包失败，请检查网络连接后重试")
        )
    }

    private suspend fun streamDownloadSingle(
        url: String,
        expectedTotalBytes: Long,
        tempFile: File,
        viaMirror: Boolean,
        onProgress: (downloadedBytes: Long, totalBytes: Long, progress: Float, viaMirror: Boolean) -> Unit
    ) {
        val req = Request.Builder()
            .url(url)
            .header("User-Agent", "YouxinOrders-Android")
            .build()

        downloadClient.newCall(req).execute().use { resp ->
            if (!resp.isSuccessful) {
                throw IOException("下载失败 (HTTP ${resp.code})")
            }
            val body = resp.body ?: throw IOException("下载响应体为空")
            val contentLength = body.contentLength()
            val totalBytes = when {
                contentLength > 0L -> contentLength
                expectedTotalBytes > 0L -> expectedTotalBytes
                else -> -1L
            }

            onProgress(0L, totalBytes.coerceAtLeast(0L), 0f, viaMirror)

            body.byteStream().use { input ->
                FileOutputStream(tempFile).use { output ->
                    val buffer = ByteArray(16 * 1024)
                    var downloaded = 0L
                    var lastEmitMs = 0L
                    while (true) {
                        coroutineContext.ensureActive()
                        val read = input.read(buffer)
                        if (read == -1) break
                        output.write(buffer, 0, read)
                        downloaded += read

                        val now = System.currentTimeMillis()
                        if (now - lastEmitMs >= 100L) {
                            lastEmitMs = now
                            val frac = if (totalBytes > 0L) {
                                (downloaded.toFloat() / totalBytes.toFloat()).coerceIn(0f, 1f)
                            } else {
                                0f
                            }
                            onProgress(downloaded, totalBytes.coerceAtLeast(0L), frac, viaMirror)
                        }
                    }
                    output.flush()
                    if (downloaded <= 1024L) {
                        throw IOException("下载的安装包数据异常，请重试")
                    }
                    val finalTotal = if (totalBytes > 0L) totalBytes else downloaded
                    onProgress(downloaded, finalTotal, 1f, viaMirror)
                }
            }
        }
    }

    fun canRequestPackageInstalls(): Boolean {
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            context.packageManager.canRequestPackageInstalls()
        } else {
            true
        }
    }

    fun buildUnknownSourcesSettingsIntent(): Intent {
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            Intent(
                Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES,
                Uri.parse("package:${context.packageName}")
            ).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        } else {
            Intent(Settings.ACTION_SECURITY_SETTINGS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
    }

    fun launchApkInstaller(apkPath: String): InstallLaunchStatus {
        val file = File(apkPath)
        if (!file.exists() || file.length() <= 1024L) {
            return InstallLaunchStatus.FILE_MISSING
        }
        if (!canRequestPackageInstalls()) {
            return InstallLaunchStatus.NEEDS_UNKNOWN_SOURCES_PERMISSION
        }
        return runCatching {
            val contentUri = FileProvider.getUriForFile(
                context,
                "${context.packageName}.fileprovider",
                file
            )
            val installIntent = Intent(Intent.ACTION_VIEW).apply {
                setDataAndType(contentUri, "application/vnd.android.package-archive")
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            }
            context.startActivity(installIntent)
            InstallLaunchStatus.LAUNCHED
        }.getOrElse {
            InstallLaunchStatus.FAILED
        }
    }
}
