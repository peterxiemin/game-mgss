package com.mgss.haunteddorm.update

import android.content.Context
import android.content.Intent
import android.provider.Settings
import androidx.core.content.FileProvider
import androidx.core.net.toUri
import com.mgss.haunteddorm.BuildConfig
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.net.HttpURLConnection
import java.net.URL
import java.security.MessageDigest

sealed interface UpdateCheckState {
    data object Idle : UpdateCheckState
    data object Checking : UpdateCheckState
    data class UpToDate(val currentVersion: String, val releaseUrl: String) : UpdateCheckState
    data class UpdateAvailable(val release: ReleaseInfo) : UpdateCheckState
    data class Downloading(
        val release: ReleaseInfo,
        val downloadedBytes: Long,
        val totalBytes: Long
    ) : UpdateCheckState
    data class ReadyToInstall(val release: ReleaseInfo, val apkFile: File) : UpdateCheckState
    data class Error(val message: String, val releaseUrl: String) : UpdateCheckState
}

enum class InstallLaunchResult {
    LAUNCHED,
    NEED_PERMISSION,
    FILE_MISSING
}

object AppUpdater {
    private const val CONNECT_TIMEOUT_MS = 10_000
    private const val READ_TIMEOUT_MS = 15_000
    private const val MAX_REDIRECTS = 5

    val releasesPageUrl: String =
        "https://github.com/${BuildConfig.GITHUB_OWNER}/${BuildConfig.GITHUB_REPO}/releases"

    val latestReleaseApiUrl: String =
        "https://api.github.com/repos/${BuildConfig.GITHUB_OWNER}/${BuildConfig.GITHUB_REPO}/releases/latest"

    suspend fun checkForUpdate(
        currentVersion: String = BuildConfig.VERSION_NAME
    ): UpdateCheckState = withContext(Dispatchers.IO) {
        var conn: HttpURLConnection? = null
        try {
            val url = URL(latestReleaseApiUrl)
            conn = (url.openConnection() as HttpURLConnection).apply {
                requestMethod = "GET"
                connectTimeout = CONNECT_TIMEOUT_MS
                readTimeout = READ_TIMEOUT_MS
                setRequestProperty("Accept", "application/vnd.github+json")
                setRequestProperty("User-Agent", "HauntedDorm-Android/$currentVersion")
            }

            val code = conn.responseCode
            when (code) {
                HttpURLConnection.HTTP_NOT_FOUND -> {
                    UpdateCheckState.UpToDate(currentVersion, releasesPageUrl)
                }
                HttpURLConnection.HTTP_FORBIDDEN -> {
                    UpdateCheckState.Error(
                        message = "GitHub 接口请求受限，请稍后重试或前往网页查看",
                        releaseUrl = releasesPageUrl
                    )
                }
                in 200..299 -> {
                    val body = conn.inputStream.bufferedReader(Charsets.UTF_8).use { it.readText() }
                    val release = ReleaseParser.parseLatestReleaseJson(body)
                        ?: return@withContext UpdateCheckState.Error(
                            message = "解析版本信息失败，请前往 Releases 页面查看",
                            releaseUrl = releasesPageUrl
                        )

                    if (AppVersionComparator.isNewerVersion(release.versionName, currentVersion)) {
                        UpdateCheckState.UpdateAvailable(release)
                    } else {
                        UpdateCheckState.UpToDate(
                            currentVersion = currentVersion,
                            releaseUrl = release.htmlUrl.ifBlank { releasesPageUrl }
                        )
                    }
                }
                else -> {
                    UpdateCheckState.Error(
                        message = "检查更新失败 (HTTP $code)",
                        releaseUrl = releasesPageUrl
                    )
                }
            }
        } catch (e: Exception) {
            UpdateCheckState.Error(
                message = "检查更新失败：${e.localizedMessage ?: "网络不可用"}",
                releaseUrl = releasesPageUrl
            )
        } finally {
            conn?.disconnect()
        }
    }

    suspend fun downloadApk(
        context: Context,
        release: ReleaseInfo,
        onProgress: (downloadedBytes: Long, totalBytes: Long) -> Unit
    ): Result<File> = withContext(Dispatchers.IO) {
        val downloadUrl = release.apkDownloadUrl
            ?: return@withContext Result.failure(IllegalStateException("该版本未提供 APK 安装包"))

        var conn: HttpURLConnection? = null
        try {
            val updatesDir = File(context.cacheDir, "updates").apply { mkdirs() }
            updatesDir.listFiles()?.forEach { old -> old.delete() }

            val safeVersion = release.versionName.replace(Regex("[^A-Za-z0-9._-]"), "_")
            val partFile = File(updatesDir, "haunted-dorm-$safeVersion.apk.part")
            val targetFile = File(updatesDir, "haunted-dorm-$safeVersion.apk")

            conn = openWithRedirects(downloadUrl, BuildConfig.VERSION_NAME)
            val code = conn.responseCode
            if (code !in 200..299) {
                return@withContext Result.failure(IllegalStateException("下载失败 (HTTP $code)"))
            }

            val totalBytes = conn.contentLengthLong.takeIf { it > 0L } ?: release.apkSizeBytes
            var downloadedBytes = 0L
            var lastReportedBytes = 0L
            var lastReportedAtMs = 0L

            conn.inputStream.use { input ->
                FileOutputStream(partFile).use { output ->
                    val buffer = ByteArray(16 * 1024)
                    while (true) {
                        val read = input.read(buffer)
                        if (read < 0) break
                        output.write(buffer, 0, read)
                        downloadedBytes += read

                        val now = System.currentTimeMillis()
                        if (downloadedBytes - lastReportedBytes >= 64 * 1024 ||
                            now - lastReportedAtMs >= 100L
                        ) {
                            lastReportedBytes = downloadedBytes
                            lastReportedAtMs = now
                            onProgress(downloadedBytes, totalBytes)
                        }
                    }
                    output.flush()
                }
            }

            onProgress(downloadedBytes, totalBytes)

            if (downloadedBytes <= 0L) {
                partFile.delete()
                return@withContext Result.failure(IllegalStateException("下载的安装包为空"))
            }
            val expectedLength = conn.contentLengthLong
            if (expectedLength > 0L && downloadedBytes != expectedLength) {
                partFile.delete()
                return@withContext Result.failure(
                    IllegalStateException("安装包下载不完整 ($downloadedBytes/$expectedLength)")
                )
            }

            val actualSha256 = computeSha256Hex(partFile)
            val shaUrl = release.sha256AssetUrl
            if (!shaUrl.isNullOrBlank()) {
                val checksumsText = fetchTextOverHttps(shaUrl, BuildConfig.VERSION_NAME)
                val expectedSha256 = parseExpectedSha256(checksumsText, release.apkFileName)
                if (expectedSha256 != null && !expectedSha256.equals(actualSha256, ignoreCase = true)) {
                    partFile.delete()
                    return@withContext Result.failure(
                        IllegalStateException("安装包 SHA-256 校验失败，已拒绝安装")
                    )
                }
            }

            if (targetFile.exists()) targetFile.delete()
            if (!partFile.renameTo(targetFile)) {
                partFile.copyTo(targetFile, overwrite = true)
                partFile.delete()
            }

            Result.success(targetFile)
        } catch (e: Exception) {
            Result.failure(e)
        } finally {
            conn?.disconnect()
        }
    }

    internal fun requireHttpsUrl(url: String): URL {
        val parsed = URL(url.trim())
        if (!parsed.protocol.equals("https", ignoreCase = true)) {
            throw IllegalArgumentException("仅允许通过 HTTPS 访问更新资源: ${parsed.protocol}")
        }
        return parsed
    }

    internal fun computeSha256Hex(file: File): String {
        val digest = MessageDigest.getInstance("SHA-256")
        FileInputStream(file).use { input ->
            val buf = ByteArray(16 * 1024)
            while (true) {
                val read = input.read(buf)
                if (read < 0) break
                digest.update(buf, 0, read)
            }
        }
        return digest.digest().joinToString("") { "%02x".format(it) }
    }

    internal fun parseExpectedSha256(checksumsText: String, targetFileName: String?): String? {
        val hashLineRe = Regex("""^\s*([A-Fa-f0-9]{64})\s+\*?(.+?)\s*$""")
        val bareHashRe = Regex("""^\s*([A-Fa-f0-9]{64})\s*$""")
        var singleBareHash: String? = null
        for (line in checksumsText.lineSequence()) {
            val match = hashLineRe.matchEntire(line)
            if (match != null) {
                val hash = match.groupValues[1].lowercase()
                val fileName = match.groupValues[2].trim().substringAfterLast('/')
                if (targetFileName.isNullOrBlank() || fileName.equals(targetFileName, ignoreCase = true)) {
                    return hash
                }
            } else {
                val bare = bareHashRe.matchEntire(line)
                if (bare != null && singleBareHash == null) {
                    singleBareHash = bare.groupValues[1].lowercase()
                }
            }
        }
        return singleBareHash
    }

    private fun fetchTextOverHttps(url: String, currentVersion: String): String {
        val conn = openWithRedirects(url, currentVersion)
        return try {
            val code = conn.responseCode
            if (code !in 200..299) {
                throw IllegalStateException("获取校验文件失败 (HTTP $code)")
            }
            conn.inputStream.bufferedReader(Charsets.UTF_8).use { it.readText() }
        } finally {
            conn.disconnect()
        }
    }

    private fun openWithRedirects(initialUrl: String, currentVersion: String): HttpURLConnection {
        var currentUrl = requireHttpsUrl(initialUrl).toString()
        for (hop in 0..MAX_REDIRECTS) {
            val validatedUrl = requireHttpsUrl(currentUrl)
            val conn = (validatedUrl.openConnection() as HttpURLConnection).apply {
                requestMethod = "GET"
                instanceFollowRedirects = false
                connectTimeout = CONNECT_TIMEOUT_MS
                readTimeout = 30_000
                setRequestProperty("Accept", "application/octet-stream")
                setRequestProperty("User-Agent", "HauntedDorm-Android/$currentVersion")
            }
            val code = conn.responseCode
            if (code == HttpURLConnection.HTTP_MOVED_PERM ||
                code == HttpURLConnection.HTTP_MOVED_TEMP ||
                code == HttpURLConnection.HTTP_SEE_OTHER ||
                code == 307 ||
                code == 308
            ) {
                val location = conn.getHeaderField("Location")
                conn.disconnect()
                if (location.isNullOrBlank()) {
                    throw IllegalStateException("重定向缺少 Location 头 (HTTP $code)")
                }
                currentUrl = requireHttpsUrl(URL(validatedUrl, location).toString()).toString()
                continue
            }
            return conn
        }
        throw IllegalStateException("下载重定向次数过多")
    }

    fun launchApkInstall(context: Context, apkFile: File): InstallLaunchResult {
        if (!apkFile.exists()) return InstallLaunchResult.FILE_MISSING
        if (!context.packageManager.canRequestPackageInstalls()) {
            return InstallLaunchResult.NEED_PERMISSION
        }

        val apkUri = FileProvider.getUriForFile(
            context,
            "${context.packageName}.fileprovider",
            apkFile
        )
        val intent = Intent(Intent.ACTION_VIEW).apply {
            setDataAndType(apkUri, "application/vnd.android.package-archive")
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
        context.startActivity(intent)
        return InstallLaunchResult.LAUNCHED
    }

    fun openUnknownSourcesSettings(context: Context) {
        val intent = Intent(
            Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES,
            "package:${context.packageName}".toUri()
        ).apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        context.startActivity(intent)
    }

    fun openUrlInBrowser(context: Context, url: String) {
        val target = requireHttpsUrl(url.ifBlank { releasesPageUrl }).toString()
        val intent = Intent(Intent.ACTION_VIEW, target.toUri()).apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        context.startActivity(intent)
    }
}
