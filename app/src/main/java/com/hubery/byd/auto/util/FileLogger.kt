package com.hubery.byd.auto.util

import android.content.Context
import android.content.pm.PackageManager
import android.os.Build
import android.os.Environment
import android.os.Process
import android.util.Log
import java.io.BufferedWriter
import java.io.File
import java.io.FileWriter
import java.io.IOException
import java.io.PrintWriter
import java.io.StringWriter
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.concurrent.Executors

/**
 * 同时写入 Logcat 和文本文件的应用日志。
 *
 * DEBUG 只保留在 Logcat，避免高频 SDK 事件造成字符串分配和磁盘 IO；INFO 及以上日志
 * 通过复用 BufferedWriter 落盘。日志按日期和大小轮转，并自动清理过期文件。
 */
object FileLogger {
    private const val TAG = "FileLogger"
    private const val LOG_DIR_NAME = "logs"
    private const val PUBLIC_DIR = "Download/HuberyBYDAuto/logs"
    private const val MAX_LOG_FILE_BYTES = 4L * 1024L * 1024L
    private const val MAX_LOG_DIRECTORY_BYTES = 24L * 1024L * 1024L
    private const val MAX_LOG_AGE_MS = 10L * 24L * 60L * 60L * 1000L
    private const val PERMISSION_CACHE_MS = 30_000L

    private val writeLock = Any()
    private val timeFormat = SimpleDateFormat("HH:mm:ss.SSS", Locale.US)
    private val dateFormat = SimpleDateFormat("yyyy-MM-dd", Locale.US)
    private val maintenanceExecutor = Executors.newSingleThreadExecutor { runnable ->
        Thread(runnable, "FileLoggerMaintenance").apply { isDaemon = true }
    }

    @Volatile
    private var appContext: Context? = null
    @Volatile
    private var initialized = false
    @Volatile
    private var publicStorageAllowed: Boolean? = null
    @Volatile
    private var publicStorageCheckedAt = 0L

    private var privateSink: LogSink? = null
    private var publicSink: LogSink? = null

    @JvmStatic
    fun init(context: Context) {
        val applicationContext = context.applicationContext
        if (initialized && appContext === applicationContext) return

        synchronized(writeLock) {
            closeSinks()
            appContext = applicationContext
            publicStorageAllowed = null
            publicStorageCheckedAt = 0L
            initialized = true
        }
        maintenanceExecutor.execute {
            synchronized(writeLock) {
                try {
                    cleanupDirectory(getPrivateLogDir())
                    if (hasStoragePermission()) cleanupDirectory(getPublicLogDir())
                } catch (error: Exception) {
                    Log.e(TAG, "Log initialization failed", error)
                }
            }
        }
    }

    @JvmStatic
    fun d(tag: String, msg: String) {
        Log.d(tag, msg)
    }

    @JvmStatic
    fun i(tag: String, msg: String) {
        Log.i(tag, msg)
        writeToFile("I", tag, msg, null)
    }

    @JvmStatic
    fun w(tag: String, msg: String) {
        Log.w(tag, msg)
        writeToFile("W", tag, msg, null)
    }

    @JvmStatic
    fun e(tag: String, msg: String) {
        Log.e(tag, msg)
        writeToFile("E", tag, msg, null)
    }

    @JvmStatic
    fun e(tag: String, msg: String, tr: Throwable?) {
        Log.e(tag, msg, tr)
        writeToFile("E", tag, msg, tr)
    }

    @JvmStatic
    fun flush() {
        synchronized(writeLock) {
            privateSink?.flush()
            publicSink?.flush()
        }
    }

    private fun writeToFile(level: String, tag: String, msg: String, tr: Throwable?) {
        if (appContext == null) return
        synchronized(writeLock) {
            try {
                val now = Date()
                val thread = Thread.currentThread()
                val line = buildString {
                    append(timeFormat.format(now))
                    append(' ')
                    append(level)
                    append('/')
                    append(tag)
                    append(" [")
                    append(Process.myPid())
                    append(':')
                    append(thread.id)
                    append(':')
                    append(thread.name)
                    append("]: ")
                    append(msg)
                    append('\n')
                }
                val sink = privateSink ?: LogSink(getPrivateLogDir()).also { privateSink = it }
                sink.write(line)
                tr?.let { sink.write(stackTrace(it)) }

                if (hasStoragePermission()) {
                    val public = publicSink ?: LogSink(getPublicLogDir()).also { publicSink = it }
                    public.write(line)
                    tr?.let { public.write(stackTrace(it)) }
                }
            } catch (error: Exception) {
                Log.e(TAG, "Persist log failed", error)
            }
            Unit
        }
    }

    private fun stackTrace(throwable: Throwable): String {
        val stack = StringWriter()
        throwable.printStackTrace(PrintWriter(stack))
        return stack.toString() + "\n"
    }

    private fun hasStoragePermission(): Boolean {
        val context = appContext ?: return false
        val now = System.currentTimeMillis()
        val cached = publicStorageAllowed
        if (cached != null && now - publicStorageCheckedAt < PERMISSION_CACHE_MS) return cached

        val allowed = try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                Environment.isExternalStorageManager()
            } else {
                context.checkSelfPermission(
                    android.Manifest.permission.WRITE_EXTERNAL_STORAGE
                ) == PackageManager.PERMISSION_GRANTED
            }
        } catch (error: Exception) {
            Log.w(TAG, "Cannot inspect public storage permission", error)
            false
        }
        publicStorageAllowed = allowed
        publicStorageCheckedAt = now
        return allowed
    }

    private class LogSink(private val directory: File) {
        private var writer: BufferedWriter? = null
        var activeFile: File? = null
            private set
        private var activeDate: String? = null
        private var approximateBytes = 0L
        private var writesSinceSizeCheck = 0

        fun write(text: String) {
            val today = dateFormat.format(Date())
            if (activeDate != today || approximateBytes >= MAX_LOG_FILE_BYTES) {
                open(today)
            }
            val target = writer ?: open(today)
            target.write(text)
            approximateBytes += text.length
            if (++writesSinceSizeCheck >= 64) {
                approximateBytes = activeFile?.length() ?: approximateBytes
                writesSinceSizeCheck = 0
            }
            target.flush()
        }

        fun flush() {
            writer?.flush()
        }

        fun close() {
            try {
                writer?.close()
            } catch (_: IOException) {
                // Ignore close failures; the next write will reopen the file.
            } finally {
                writer = null
                activeFile = null
                activeDate = null
                approximateBytes = 0L
                writesSinceSizeCheck = 0
            }
        }

        private fun open(today: String): BufferedWriter {
            try {
                writer?.close()
            } catch (_: IOException) {
                // Reopen even if the previous writer failed to close.
            }
            val file = resolveActiveLogFile(directory, today)
            activeFile = file
            activeDate = today
            approximateBytes = if (file.exists()) file.length() else 0L
            writesSinceSizeCheck = 0
            return FileWriter(file, true).buffered().also { writer = it }
        }
    }

    private fun closeSinks() {
        privateSink?.close()
        publicSink?.close()
        privateSink = null
        publicSink = null
    }

    private fun getPrivateLogDir(): File {
        val context = appContext
        val root = context?.getExternalFilesDir(null) ?: context?.filesDir
        val directory = if (root != null) File(root, LOG_DIR_NAME) else File("/tmp", LOG_DIR_NAME)
        return directory
    }

    private fun getPublicLogDir(): File {
        return File(Environment.getExternalStorageDirectory(), PUBLIC_DIR)
    }

    private fun resolveActiveLogFile(directory: File, date: String = dateFormat.format(Date())): File {
        var index = 0
        while (true) {
            val suffix = if (index == 0) "" else "-$index"
            val candidate = File(directory, "$date$suffix.log")
            if (!candidate.exists() || candidate.length() < MAX_LOG_FILE_BYTES) return candidate
            index++
        }
    }

    private fun cleanupDirectory(directory: File) {
        if (!directory.exists() && !directory.mkdirs()) return
        val files = directory.listFiles()
            ?.filter { it.isFile && it.extension == "log" }
            ?: return
        val protectedFiles = setOfNotNull(privateSink?.activeFile, publicSink?.activeFile)
        val now = System.currentTimeMillis()

        files.forEach { file ->
            if (file !in protectedFiles && now - file.lastModified() > MAX_LOG_AGE_MS) {
                file.delete()
            }
        }

        val remaining = files.filter { it.exists() && it !in protectedFiles }
        var totalBytes = remaining.sumOf { it.length() }
        if (totalBytes <= MAX_LOG_DIRECTORY_BYTES) return

        remaining.sortedBy { it.lastModified() }.forEach { file ->
            if (totalBytes <= MAX_LOG_DIRECTORY_BYTES) return
            val fileBytes = file.length()
            if (file.delete()) totalBytes -= fileBytes
        }
    }

    @JvmStatic
    fun getPrivateLogFiles(): List<File> {
        return synchronized(writeLock) {
            privateSink?.flush()
            getPrivateLogDir().listFiles()
                ?.filter { it.isFile && it.extension == "log" }
                ?.sortedBy { it.lastModified() }
                .orEmpty()
        }
    }

    @JvmStatic
    fun getPrivateLogPath(): String {
        return synchronized(writeLock) {
            privateSink?.flush()
            resolveActiveLogFile(getPrivateLogDir()).absolutePath
        }
    }

    @JvmStatic
    fun getPublicLogPath(): String {
        return synchronized(writeLock) {
            publicSink?.flush()
            resolveActiveLogFile(getPublicLogDir()).absolutePath
        }
    }
}
