package com.hubery.byd.auto.manager

import android.content.Context
import android.os.Build
import android.os.Process
import com.hubery.byd.auto.BuildConfig
import com.hubery.byd.auto.util.AppDiagnostics
import com.hubery.byd.auto.util.FileLogger
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.io.BufferedOutputStream
import java.io.File
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.UUID
import java.util.concurrent.TimeUnit
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream
import kotlin.coroutines.coroutineContext

sealed interface DiagnosticUploadResult {
    data class Success(val reportId: String, val uploadedAt: String) : DiagnosticUploadResult
    data class Failed(val message: String, val cause: Throwable? = null) : DiagnosticUploadResult
}

object DiagnosticReportManager {
    private const val TAG = "DiagnosticReportManager"
    private val UPLOAD_URL = BuildConfig.DIAGNOSTIC_UPLOAD_URL
    private const val CONNECT_TIMEOUT_MS = 10_000
    private const val READ_TIMEOUT_MS = 60_000
    private const val MAX_SOURCE_BYTES = 16L * 1024L * 1024L
    private const val MAX_SINGLE_TEXT_BYTES = 4L * 1024L * 1024L
    private const val RECENT_FILE_AGE_MS = 10L * 24L * 60L * 60L * 1000L

    suspend fun createAndUpload(
        context: Context,
        reason: String = "manual"
    ): DiagnosticUploadResult = withContext(Dispatchers.IO) {
        var archive: File? = null
        try {
            FileLogger.i(TAG, "Diagnostic collection started reason=$reason")
            archive = createArchive(context.applicationContext, reason)
            FileLogger.i(
                TAG,
                "Diagnostic archive ready name=${archive.name} size=${archive.length()}"
            )
            uploadArchive(context.applicationContext, archive, reason)
        } catch (error: CancellationException) {
            throw error
        } catch (error: Exception) {
            FileLogger.e(TAG, "Diagnostic upload failed", error)
            DiagnosticUploadResult.Failed(
                error.message ?: "诊断日志上传失败",
                error
            )
        } finally {
            archive?.delete()
        }
    }

    private suspend fun createArchive(context: Context, reason: String): File {
        val diagnosticsDirectory = File(context.cacheDir, "diagnostics").also {
            it.mkdirs()
        }
        diagnosticsDirectory.listFiles()?.forEach { stale ->
            if (System.currentTimeMillis() - stale.lastModified() > TimeUnit.DAYS.toMillis(1)) {
                stale.delete()
            }
        }

        val stamp = SimpleDateFormat("yyyyMMdd-HHmmss", Locale.US).format(Date())
        val archive = File(diagnosticsDirectory, "hubery-diagnostic-$stamp.zip")
        val sourceFiles = selectSourceFiles(
            FileLogger.getPrivateLogFiles() + AppDiagnostics.getCrashFiles(context)
        )
        ZipOutputStream(BufferedOutputStream(archive.outputStream(), 128 * 1024)).use { zip ->
            addTextEntry(zip, "diagnostic-manifest.json", buildManifest(context, reason))
            addTextEntry(
                zip,
                "compatibility/compatibility.txt",
                AppDiagnostics.buildCompatibilitySummary(context)
            )
            addTextEntry(zip, "binding/key-mappings.txt", buildBindingSummary(context))
            addTextEntry(zip, "runtime/logcat.txt", collectLogcat())

            sourceFiles.forEach { source ->
                coroutineContext.ensureActive()
                val type = if (source.name.startsWith("crash-")) "crashes" else "logs"
                addSanitizedFile(zip, "$type/${source.name}", source)
            }
        }
        return archive
    }

    private fun selectSourceFiles(files: List<File>): List<File> {
        val cutoff = System.currentTimeMillis() - RECENT_FILE_AGE_MS
        var selectedBytes = 0L
        val selected = mutableListOf<File>()
        files.filter { it.isFile && it.lastModified() >= cutoff }
            .sortedByDescending { it.lastModified() }
            .forEach { file ->
                val bytes = minOf(file.length(), MAX_SINGLE_TEXT_BYTES)
                if (selectedBytes + bytes <= MAX_SOURCE_BYTES) {
                    selected += file
                    selectedBytes += bytes
                }
            }
        return selected.sortedBy { it.lastModified() }
    }

    private fun buildManifest(context: Context, reason: String): String {
        return JSONObject()
            .put("schemaVersion", 1)
            .put("createdAt", isoTimestamp())
            .put("reason", reason)
            .put("installId", AppDiagnostics.installId(context))
            .put("packageName", BuildConfig.APPLICATION_ID)
            .put("versionCode", BuildConfig.VERSION_CODE)
            .put("versionName", BuildConfig.VERSION_NAME)
            .put("manufacturer", Build.MANUFACTURER)
            .put("model", Build.MODEL)
            .put("sdkInt", Build.VERSION.SDK_INT)
            .put("processId", Process.myPid())
            .toString(2)
    }

    private fun buildBindingSummary(context: Context): String {
        val mappings = BluetoothKeyManager.getMappings().toSortedMap()
        return buildString {
            appendLine("mappingCount=${mappings.size}")
            mappings.forEach { (mappingKey, commandId) ->
                val packageName = if (commandId == 100) {
                    BluetoothKeyManager.getMappedPackage(context, mappingKey)
                } else {
                    ""
                }
                append("mapping=")
                append(mappingKey)
                append(" commandId=")
                append(commandId)
                if (packageName.isNotBlank()) {
                    append(" package=")
                    append(packageName)
                }
                appendLine()
            }
        }
    }

    private fun collectLogcat(): String {
        return try {
            val process = ProcessBuilder(
                "logcat",
                "-d",
                "-v",
                "threadtime",
                "--pid=${Process.myPid()}",
                "-t",
                "2000"
            )
                .redirectErrorStream(true)
                .start()
            val output = process.inputStream.bufferedReader(Charsets.UTF_8).use { reader ->
                val result = StringBuilder()
                var totalBytes = 0L
                while (true) {
                    val line = reader.readLine() ?: break
                    val redacted = redact(line)
                    val lineBytes = redacted.toByteArray(Charsets.UTF_8).size + 1
                    if (totalBytes + lineBytes > MAX_SINGLE_TEXT_BYTES) break
                    result.appendLine(redacted)
                    totalBytes += lineBytes
                }
                result.toString()
            }
            if (!process.waitFor(3, TimeUnit.SECONDS)) {
                process.destroy()
            }
            output
        } catch (error: Exception) {
            "logcatUnavailable=${error.javaClass.simpleName}:${error.message}"
        }
    }

    private fun addTextEntry(zip: ZipOutputStream, name: String, content: String) {
        zip.putNextEntry(ZipEntry(name))
        val bytes = redact(content).toByteArray(Charsets.UTF_8)
        zip.write(bytes, 0, minOf(bytes.size, MAX_SINGLE_TEXT_BYTES.toInt()))
        zip.closeEntry()
    }

    private fun addSanitizedFile(zip: ZipOutputStream, name: String, source: File) {
        zip.putNextEntry(ZipEntry(name))
        var writtenBytes = 0L
        source.bufferedReader(Charsets.UTF_8).useLines { lines ->
            lines.forEach { line ->
                if (writtenBytes >= MAX_SINGLE_TEXT_BYTES) return@forEach
                val bytes = (redact(line) + "\n").toByteArray(Charsets.UTF_8)
                val remaining = MAX_SINGLE_TEXT_BYTES - writtenBytes
                val count = minOf(bytes.size.toLong(), remaining).toInt()
                zip.write(bytes, 0, count)
                writtenBytes += count
            }
        }
        zip.closeEntry()
    }

    private suspend fun uploadArchive(
        context: Context,
        archive: File,
        reason: String
    ): DiagnosticUploadResult {
        if (UPLOAD_URL.isBlank()) {
            throw IOException("未配置诊断上传地址")
        }
        val boundary = "----HuberyDiagnostic${UUID.randomUUID().toString().replace("-", "")}"
        val connection = (URL(UPLOAD_URL).openConnection() as HttpURLConnection).apply {
            connectTimeout = CONNECT_TIMEOUT_MS
            readTimeout = READ_TIMEOUT_MS
            requestMethod = "POST"
            doOutput = true
            useCaches = false
            instanceFollowRedirects = false
            setChunkedStreamingMode(128 * 1024)
            setRequestProperty("Content-Type", "multipart/form-data; boundary=$boundary")
            setRequestProperty("Accept", "application/json")
            if (BuildConfig.DIAGNOSTIC_UPLOAD_TOKEN.isNotBlank()) {
                setRequestProperty("X-Diagnostic-Token", BuildConfig.DIAGNOSTIC_UPLOAD_TOKEN)
            }
            setRequestProperty(
                "User-Agent",
                "HuberyBYDAuto/${BuildConfig.VERSION_NAME} (${BuildConfig.VERSION_CODE})"
            )
        }

        try {
            BufferedOutputStream(connection.outputStream, 128 * 1024).use { output ->
                fun writeText(value: String) {
                    output.write(value.toByteArray(Charsets.UTF_8))
                }

                val fields = linkedMapOf(
                    "packageName" to BuildConfig.APPLICATION_ID,
                    "installId" to AppDiagnostics.installId(context),
                    "versionCode" to BuildConfig.VERSION_CODE.toString(),
                    "versionName" to BuildConfig.VERSION_NAME,
                    "manufacturer" to Build.MANUFACTURER,
                    "model" to Build.MODEL,
                    "sdkInt" to Build.VERSION.SDK_INT.toString(),
                    "reason" to reason
                )
                fields.forEach { (name, value) ->
                    writeText("--$boundary\r\n")
                    writeText("Content-Disposition: form-data; name=\"$name\"\r\n\r\n")
                    writeText(value.replace("\r", " ").replace("\n", " "))
                    writeText("\r\n")
                }

                writeText("--$boundary\r\n")
                writeText(
                    "Content-Disposition: form-data; name=\"diagnostic\"; " +
                        "filename=\"${archive.name}\"\r\n"
                )
                writeText("Content-Type: application/zip\r\n\r\n")
                archive.inputStream().buffered(128 * 1024).use { input ->
                    val buffer = ByteArray(128 * 1024)
                    while (true) {
                        coroutineContext.ensureActive()
                        val count = input.read(buffer)
                        if (count < 0) break
                        output.write(buffer, 0, count)
                    }
                }
                writeText("\r\n--$boundary--\r\n")
            }

            val responseCode = connection.responseCode
            val stream = if (responseCode in 200..299) {
                connection.inputStream
            } else {
                connection.errorStream
            }
            val responseBody = stream?.bufferedReader(Charsets.UTF_8)?.use { it.readText() }
                .orEmpty()
            if (responseCode != HttpURLConnection.HTTP_CREATED) {
                val serverMessage = runCatching {
                    JSONObject(responseBody).optString("message")
                }.getOrNull()
                throw IOException(
                    serverMessage?.takeIf { it.isNotBlank() }
                        ?: "服务器返回 $responseCode"
                )
            }
            val payload = JSONObject(responseBody)
            if (payload.optInt("code", -1) != 0) {
                throw IOException(payload.optString("message", "服务器拒绝诊断日志"))
            }
            val reportId = payload.getString("reportId")
            FileLogger.i(TAG, "Diagnostic upload succeeded reportId=$reportId")
            return DiagnosticUploadResult.Success(
                reportId = reportId,
                uploadedAt = payload.optString("uploadedAt", isoTimestamp())
            )
        } finally {
            connection.disconnect()
        }
    }

    private fun redact(value: String): String {
        return value
            .replace(
                Regex("(?i)(password|passwd|token|authorization|secret)(\\s*[:=]\\s*)[^\\s,;]+"),
                "$1$2[REDACTED]"
            )
            .replace(
                Regex("(?i)\\b(?:[0-9A-F]{2}:){5}[0-9A-F]{2}\\b"),
                "[MAC]"
            )
            .replace(
                Regex("\\b(?:\\d{1,3}\\.){3}\\d{1,3}\\b"),
                "[IP]"
            )
    }

    private fun isoTimestamp(): String {
        return SimpleDateFormat("yyyy-MM-dd'T'HH:mm:ss.SSSZ", Locale.US).format(Date())
    }
}
