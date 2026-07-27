package com.hubery.byd.auto.util

import android.content.Context
import android.content.pm.PackageManager
import android.os.Build
import android.os.Environment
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
 * 文件日志工具：同时输出到 Logcat 和本地文件
 * 优先写入应用专属外部存储（无需权限），如有存储权限则同时写入 /sdcard/Download/HuberyBYDAuto/logs/
 */
object FileLogger {
    private const val TAG = "FileLogger"
    private const val LOG_DIR_NAME = "logs"
    private const val PUBLIC_DIR = "Download/HuberyBYDAuto/logs"
    private val TIME_FMT = SimpleDateFormat("HH:mm:ss.SSS", Locale.getDefault())
    private val DATE_FMT = SimpleDateFormat("yyyy-MM-dd", Locale.getDefault())

    private var sContext: Context? = null

    @JvmStatic
    fun init(context: Context) {
        sContext = context.applicationContext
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

    @Synchronized
    private fun writeToFile(level: String, tag: String, msg: String, tr: Throwable?) {
        // 优先写入应用专属目录（无需任何权限，Android 4.4+ 都支持）
        writeToPath(getPrivateLogDir(), level, tag, msg, tr)

        // 如有存储权限，额外写入公共目录方便拷贝
        if (sContext != null && hasStoragePermission()) {
            writeToPath(File(Environment.getExternalStorageDirectory(), PUBLIC_DIR), level, tag, msg, tr)
        }
    }

    private fun hasStoragePermission(): Boolean {
        val context = sContext ?: return false
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            return Environment.isExternalStorageManager()
        }
        return context.checkSelfPermission(android.Manifest.permission.WRITE_EXTERNAL_STORAGE) == PackageManager.PERMISSION_GRANTED
    }

    private fun getPrivateLogDir(): File {
        sContext?.let { context ->
            val dir = File(context.getExternalFilesDir(null), LOG_DIR_NAME)
            dir.mkdirs()
            return dir
        }
        // fallback
        return File("/tmp")
    }

    private fun writeToPath(dir: File, level: String, tag: String, msg: String, tr: Throwable?) {
        try {
            if (!dir.exists()) {
                dir.mkdirs()
            }
            val fileName = "${DATE_FMT.format(Date())}.log"
            val logFile = File(dir, fileName)

            FileWriter(logFile, true).use { writer ->
                val time = TIME_FMT.format(Date())
                writer.write(String.format("%s %s/%s: %s\n", time, level, tag, msg))

                tr?.let {
                    val sw = StringWriter()
                    val pw = PrintWriter(sw)
                    it.printStackTrace(pw)
                    writer.write(sw.toString())
                    writer.write("\n")
                }
                writer.flush()
            }
        } catch (e: IOException) {
            Log.e(TAG, "Write log failed to $dir: ${e.message}")
        }
    }

    /**
     * 获取私有日志目录路径（无需权限，一定可写）
     */
    @JvmStatic
    fun getPrivateLogPath(): String {
        return File(getPrivateLogDir(), "${DATE_FMT.format(Date())}.log").absolutePath
    }

    /**
     * 获取公共日志目录路径（需要存储权限）
     */
    @JvmStatic
    fun getPublicLogPath(): String {
        val dir = File(Environment.getExternalStorageDirectory(), PUBLIC_DIR)
        return File(dir, "${DATE_FMT.format(Date())}.log").absolutePath
    }
}
