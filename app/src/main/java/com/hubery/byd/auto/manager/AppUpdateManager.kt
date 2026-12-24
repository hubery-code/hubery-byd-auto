package com.hubery.byd.auto.manager

import android.content.Context
import android.content.pm.PackageManager
import android.os.Build
import android.os.Environment
import com.hubery.byd.auto.BuildConfig
import com.hubery.byd.auto.util.FileLogger
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.io.File
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder
import java.security.MessageDigest
import kotlin.coroutines.coroutineContext

data class AppRelease(
    val versionCode: Int,
    val versionName: String,
    val changelog: String,
    val force: Boolean,
    val apkUrl: String,
    val sha256: String,
    val sizeBytes: Long,
    val publishedAt: String
)

sealed interface UpdateCheckResult {
    data class Available(val release: AppRelease) : UpdateCheckResult
    data object UpToDate : UpdateCheckResult
    data class Failed(val message: String, val cause: Throwable? = null) : UpdateCheckResult
}

object AppUpdateManager {
    private const val TAG = "AppUpdateManager"
    private val UPDATE_BASE_URL = BuildConfig.UPDATE_BASE_URL.trimEnd('/')
    private val UPDATE_HOST: String = runCatching { URL(UPDATE_BASE_URL).host }.getOrDefault("")
    private const val CONNECT_TIMEOUT_MS = 10_000
    private const val READ_TIMEOUT_MS = 20_000
    private const val DOWNLOAD_READ_TIMEOUT_MS = 60_000
    private const val MAX_APK_BYTES = 350L * 1024L * 1024L

    suspend fun checkForUpdate(): UpdateCheckResult = withContext(Dispatchers.IO) {
        if (UPDATE_BASE_URL.isBlank()) {
            return@withContext UpdateCheckResult.Failed("未配置升级服务器")
        }
        val endpoint = URL(
            "$UPDATE_BASE_URL/api/v1/releases/latest" +
                "?packageName=${BuildConfig.APPLICATION_ID}" +
                "&versionCode=${BuildConfig.VERSION_CODE}" +
                "&versionName=${URLEncoder.encode(BuildConfig.VERSION_NAME, "UTF-8")}" +
                "&channel=${URLEncoder.encode(BuildConfig.CHANNEL, "UTF-8")}"
        )

        try {
            val connection = openConnection(endpoint, READ_TIMEOUT_MS)
            try {
                val responseCode = connection.responseCode
                if (responseCode != HttpURLConnection.HTTP_OK) {
                    return@withContext UpdateCheckResult.Failed(
                        "服务器返回 $responseCode"
                    )
                }

                val body = connection.inputStream.bufferedReader(Charsets.UTF_8).use {
                    it.readText()
                }
                val root = JSONObject(body)
                if (root.optInt("code", -1) != 0) {
                    return@withContext UpdateCheckResult.Failed(
                        root.optString("message", "版本接口返回异常")
                    )
                }
                if (!root.optBoolean("updateAvailable", false)) {
                    return@withContext UpdateCheckResult.UpToDate
                }

                val releaseJson = root.optJSONObject("release")
                    ?: return@withContext UpdateCheckResult.Failed("版本信息缺失")
                val release = parseRelease(releaseJson)
                if (release.versionCode <= BuildConfig.VERSION_CODE) {
                    UpdateCheckResult.UpToDate
                } else {
                    UpdateCheckResult.Available(release)
                }
            } finally {
                connection.disconnect()
            }
        } catch (e: Exception) {
            FileLogger.e(TAG, "Failed to check app update", e)
            UpdateCheckResult.Failed(e.message ?: "无法连接升级服务器", e)
        }
    }

    suspend fun downloadUpdate(
        context: Context,
        release: AppRelease,
        onProgress: (downloadedBytes: Long, totalBytes: Long) -> Unit
    ): Result<File> = withContext(Dispatchers.IO) {
        try {
            val downloadUrl = validateDownloadUrl(release.apkUrl)
            val directory = context.getExternalFilesDir(Environment.DIRECTORY_DOWNLOADS)
                ?: File(context.filesDir, "updates")
            if (!directory.exists() && !directory.mkdirs()) {
                throw IOException("无法创建升级文件目录")
            }

            val target = File(directory, "hubery-update-${release.versionCode}.apk")
            val partial = File(directory, "${target.name}.part")
            partial.delete()

            val connection = openConnection(downloadUrl, DOWNLOAD_READ_TIMEOUT_MS)
            try {
                if (connection.responseCode != HttpURLConnection.HTTP_OK) {
                    throw IOException("APK 下载失败：${connection.responseCode}")
                }
                val responseLength = connection.contentLengthLong
                val expectedLength = when {
                    release.sizeBytes > 0 -> release.sizeBytes
                    responseLength > 0 -> responseLength
                    else -> -1L
                }
                if (expectedLength > MAX_APK_BYTES) {
                    throw IOException("APK 文件超过允许大小")
                }

                val digest = MessageDigest.getInstance("SHA-256")
                var downloaded = 0L
                connection.inputStream.buffered(128 * 1024).use { input ->
                    partial.outputStream().buffered(128 * 1024).use { output ->
                        val buffer = ByteArray(128 * 1024)
                        while (true) {
                            coroutineContext.ensureActive()
                            val count = input.read(buffer)
                            if (count < 0) break
                            downloaded += count
                            if (downloaded > MAX_APK_BYTES) {
                                throw IOException("APK 文件超过允许大小")
                            }
                            digest.update(buffer, 0, count)
                            output.write(buffer, 0, count)
                            onProgress(downloaded, expectedLength)
                        }
                    }
                }

                if (release.sizeBytes > 0 && downloaded != release.sizeBytes) {
                    throw IOException("APK 大小不一致，请重新下载")
                }
                val actualSha256 = digest.digest().joinToString("") {
                    "%02x".format(it.toInt() and 0xff)
                }
                if (!actualSha256.equals(release.sha256, ignoreCase = true)) {
                    throw IOException("APK 校验失败，请重新下载")
                }
                if (!verifyApkSignature(context, partial)) {
                    throw IOException("APK 签名校验失败，请重新下载")
                }

                target.delete()
                if (!partial.renameTo(target)) {
                    throw IOException("无法保存下载完成的 APK")
                }
            } catch (e: Exception) {
                partial.delete()
                throw e
            } finally {
                connection.disconnect()
            }
            Result.success(target)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            FileLogger.e(TAG, "Failed to download app update", e)
            Result.failure(e)
        }
    }

    fun downloadedApk(context: Context, versionCode: Int): File {
        val directory = context.getExternalFilesDir(Environment.DIRECTORY_DOWNLOADS)
            ?: File(context.filesDir, "updates")
        return File(directory, "hubery-update-$versionCode.apk")
    }

    private fun parseRelease(json: JSONObject): AppRelease {
        val versionCode = json.getInt("versionCode")
        val versionName = json.getString("versionName").trim()
        val changelog = json.getString("changelog").trim()
        val apkUrl = json.getString("apkUrl").trim()
        val sha256 = json.getString("sha256").trim()
        val sizeBytes = json.optLong("sizeBytes", -1L)

        require(versionCode > 0) { "versionCode 无效" }
        require(versionName.isNotEmpty()) { "versionName 为空" }
        require(changelog.isNotEmpty()) { "更新说明为空" }
        require(sha256.matches(Regex("^[0-9a-fA-F]{64}$"))) { "SHA-256 无效" }
        require(sizeBytes in 1..MAX_APK_BYTES) { "APK 大小无效" }
        validateDownloadUrl(apkUrl)

        return AppRelease(
            versionCode = versionCode,
            versionName = versionName,
            changelog = changelog,
            force = json.optBoolean("force", false),
            apkUrl = apkUrl,
            sha256 = sha256.lowercase(),
            sizeBytes = sizeBytes,
            publishedAt = json.optString("publishedAt", "")
        )
    }

    private fun validateDownloadUrl(value: String): URL {
        val url = URL(value)
        val baseUsesHttps = UPDATE_BASE_URL.startsWith("https://", ignoreCase = true)
        val protocolAllowed = url.protocol == "https" || (url.protocol == "http" && !baseUsesHttps)
        require(protocolAllowed) { "APK 下载协议无效" }
        require(url.host == UPDATE_HOST) { "APK 下载地址无效" }
        val defaultPort = if (url.protocol == "https") 443 else 80
        require(url.port == -1 || url.port == defaultPort) { "APK 下载端口无效" }
        return url
    }

    private fun verifyApkSignature(context: Context, apkFile: File): Boolean {
        val expected = BuildConfig.UPDATE_SIGNING_CERT_SHA256
            .replace(":", "")
            .replace(" ", "")
            .lowercase()
        if (expected.isEmpty()) return true

        val packageManager = context.packageManager
        val archiveInfo = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            packageManager.getPackageArchiveInfo(
                apkFile.absolutePath,
                PackageManager.GET_SIGNING_CERTIFICATES
            )
        } else {
            @Suppress("DEPRECATION")
            packageManager.getPackageArchiveInfo(
                apkFile.absolutePath,
                PackageManager.GET_SIGNATURES
            )
        } ?: return false
        if (archiveInfo.packageName != context.packageName) return false

        val signatures = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            archiveInfo.signingInfo?.apkContentsSigners
        } else {
            @Suppress("DEPRECATION")
            archiveInfo.signatures
        } ?: return false
        return signatures.any { signature ->
            MessageDigest.getInstance("SHA-256")
                .digest(signature.toByteArray())
                .joinToString("") { "%02x".format(it.toInt() and 0xff) } == expected
        }
    }

    private fun openConnection(url: URL, readTimeout: Int): HttpURLConnection {
        return (url.openConnection() as HttpURLConnection).apply {
            connectTimeout = CONNECT_TIMEOUT_MS
            this.readTimeout = readTimeout
            requestMethod = "GET"
            instanceFollowRedirects = false
            useCaches = false
            setRequestProperty("Accept", "application/json")
            setRequestProperty(
                "User-Agent",
                "HuberyBYDAuto/${BuildConfig.VERSION_NAME} (${BuildConfig.VERSION_CODE})"
            )
        }
    }
}
