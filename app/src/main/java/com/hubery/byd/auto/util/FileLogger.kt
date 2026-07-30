package com.hubery.byd.auto.util

import android.content.Context
import android.content.pm.PackageManager
import android.os.Build
import android.os.Environment
import android.os.Process
import android.util.Log
import java.io.File
import java.io.FileWriter
import java.io.IOException
import java.io.PrintWriter
import java.io.StringWriter
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * 同时写入 Logcat 和文本文件的应用日志。
 *
 * 私有日志无需存储权限，是诊断包的可靠数据源；公共目录副本仅用于人工拷贝。
 * 日志按日期和大小轮转，并自动清理过期文件，避免车机长期运行占满存储空间。
 */
object FileLogger {
    private const val TAG = "FileLogger"
    private const val LOG_DIR_NAME = "logs"
    private const val PUBLIC_DIR = "Download/HuberyBYDAuto/logs"
    private const val MAX_LOG_FILE_BYTES = 4L * 1024L * 1024L
    private const val MAX_LOG_DIRECTORY_BYTES = 24L * 1024L * 1024L
    private const val MAX_LOG_AGE_MS = 10L * 24L * 60L * 60L * 1000L

    private val writeLock = Any()

    @Volatile
    private var appContext: Context? = null

    @JvmStatic
    fun init(context: Context) {
        appContext = context.applicationContext
        synchronized(writeLock) {
            try {
                cleanupDirectory(getPrivateLogDir())
                if (hasStoragePermission()) {
                    cleanupDirectory(getPublicLogDir())
                }
            } catch (error: Exception) {
                Log.e(TAG, "Log initialization failed", error)
            }
            Unit
        }
    }

    @JvmStatic
    fun d(tag: String, msg: String) {
        Log.d(tag, msg)
        writeToFile("D", tag, msg, null)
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

    private fun writeToFile(level: String, tag: String, msg: String, tr: Throwable?) {
        synchronized(writeLock) {
            try {
                writeToPath(getPrivateLogDir(), level, tag, msg, tr)
                if (hasStoragePermission()) {
                    writeToPath(getPublicLogDir(), level, tag, msg, tr)
                }
            } catch (error: Exception) {
                Log.e(TAG, "Persist log failed", error)
            }
            Unit
        }
    }

    private fun hasStoragePermission(): Boolean {
        val context = appContext ?: return false
        return try {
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
    }

    private fun getPrivateLogDir(): File {
        val context = appContext
        val root = context?.getExternalFilesDir(null) ?: context?.filesDir
        val directory = if (root != null) {
            File(root, LOG_DIR_NAME)
        } else {
            File("/tmp", LOG_DIR_NAME)
        }
        return directory
    }

    private fun getPublicLogDir(): File {
        return File(Environment.getExternalStorageDirectory(), PUBLIC_DIR)
    }

    private fun writeToPath(
        directory: File,
        level: String,
        tag: String,
        message: String,
        throwable: Throwable?
    ) {
        try {
            directory.mkdirs()
            val logFile = resolveActiveLogFile(directory)
            FileWriter(logFile, true).use { writer ->
                val now = Date()
                val time = SimpleDateFormat("HH:mm:ss.SSS", Locale.US).format(now)
                val thread = Thread.currentThread()
                writer.write(
                    "$time $level/$tag " +
                        "[${Process.myPid()}:${thread.id}:${thread.name}]: $message\n"
                )
                throwable?.let {
                    val stack = StringWriter()
                    it.printStackTrace(PrintWriter(stack))
                    writer.write(stack.toString())
                    writer.write("\n")
                }
            }
        } catch (error: IOException) {
            Log.e(TAG, "Write log failed to $directory: ${error.message}")
        } catch (error: SecurityException) {
            Log.e(TAG, "No permission to write log to $directory", error)
        }
    }

    private fun resolveActiveLogFile(directory: File): File {
        val date = SimpleDateFormat("yyyy-MM-dd", Locale.US).format(Date())
        var index = 0
        while (true) {
            val suffix = if (index == 0) "" else "-$index"
            val candidate = File(directory, "$date$suffix.log")
            if (!candidate.exists() || candidate.length() < MAX_LOG_FILE_BYTES) {
                return candidate
            }
            index++
        }
    }

    private fun cleanupDirectory(directory: File) {
        if (!directory.exists() && !directory.mkdirs()) return
        val now = System.currentTimeMillis()
        val files = directory.listFiles()
            ?.filter { it.isFile && it.extension == "log" }
            ?.sortedByDescending { it.lastModified() }
            .orEmpty()

        files.filter { now - it.lastModified() > MAX_LOG_AGE_MS }.forEach {
            it.delete()
        }

        var totalBytes = directory.listFiles()
            ?.filter { it.isFile && it.extension == "log" }
            ?.sumOf { it.length() }
            ?: 0L
        directory.listFiles()
            ?.filter { it.isFile && it.extension == "log" }
            ?.sortedBy { it.lastModified() }
            ?.forEach { file ->
                val fileBytes = file.length()
                if (totalBytes > MAX_LOG_DIRECTORY_BYTES && file.delete()) {
                    totalBytes -= fileBytes
                }
            }
    }

    @JvmStatic
    fun getPrivateLogFiles(): List<File> {
        return synchronized(writeLock) {
            getPrivateLogDir().listFiles()
                ?.filter { it.isFile && it.extension == "log" }
                ?.sortedBy { it.lastModified() }
                .orEmpty()
        }
    }

    @JvmStatic
    fun getPrivateLogPath(): String {
        return synchronized(writeLock) {
            resolveActiveLogFile(getPrivateLogDir()).absolutePath
        }
    }

    @JvmStatic
    fun getPublicLogPath(): String {
        return synchronized(writeLock) {
            resolveActiveLogFile(getPublicLogDir()).absolutePath
        }
    }
}
