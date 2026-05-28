package com.hubery.byd.auto.util;

import android.content.Context;
import android.os.Environment;
import android.util.Log;

import java.io.File;
import java.io.FileWriter;
import java.io.IOException;
import java.io.PrintWriter;
import java.io.StringWriter;
import java.text.SimpleDateFormat;
import java.util.Date;
import java.util.Locale;

/**
 * 文件日志工具：同时输出到 Logcat 和本地文件
 * 优先写入应用专属外部存储（无需权限），如有存储权限则同时写入 /sdcard/Download/HuberyBYDAuto/logs/
 */
public class FileLogger {
    private static final String TAG = "FileLogger";
    private static final String LOG_DIR_NAME = "logs";
    private static final String PUBLIC_DIR = "Download/HuberyBYDAuto/logs";
    private static final SimpleDateFormat TIME_FMT = new SimpleDateFormat("HH:mm:ss.SSS", Locale.getDefault());
    private static final SimpleDateFormat DATE_FMT = new SimpleDateFormat("yyyy-MM-dd", Locale.getDefault());

    private static Context sContext;

    public static void init(Context context) {
        sContext = context.getApplicationContext();
    }

    public static void d(String tag, String msg) {
        Log.d(tag, msg);
        writeToFile("D", tag, msg, null);
    }

    public static void i(String tag, String msg) {
        Log.i(tag, msg);
        writeToFile("I", tag, msg, null);
    }

    public static void w(String tag, String msg) {
        Log.w(tag, msg);
        writeToFile("W", tag, msg, null);
    }

    public static void e(String tag, String msg) {
        Log.e(tag, msg);
        writeToFile("E", tag, msg, null);
    }

    public static void e(String tag, String msg, Throwable tr) {
        Log.e(tag, msg, tr);
        writeToFile("E", tag, msg, tr);
    }

    private static synchronized void writeToFile(String level, String tag, String msg, Throwable tr) {
        // 优先写入应用专属目录（无需任何权限，Android 4.4+ 都支持）
        writeToPath(getPrivateLogDir(), level, tag, msg, tr);

        // 如有存储权限，额外写入公共目录方便拷贝
        if (sContext != null && hasStoragePermission()) {
            writeToPath(new File(Environment.getExternalStorageDirectory(), PUBLIC_DIR), level, tag, msg, tr);
        }
    }

    private static boolean hasStoragePermission() {
        if (sContext == null) return false;
        if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.R) {
            return android.os.Environment.isExternalStorageManager();
        }
        return sContext.checkSelfPermission(android.Manifest.permission.WRITE_EXTERNAL_STORAGE)
                == android.content.pm.PackageManager.PERMISSION_GRANTED;
    }

    private static File getPrivateLogDir() {
        if (sContext != null) {
            File dir = new File(sContext.getExternalFilesDir(null), LOG_DIR_NAME);
            dir.mkdirs();
            return dir;
        }
        // fallback
        return new File("/tmp");
    }

    private static void writeToPath(File dir, String level, String tag, String msg, Throwable tr) {
        try {
            if (!dir.exists()) {
                dir.mkdirs();
            }
            String fileName = DATE_FMT.format(new Date()) + ".log";
            File logFile = new File(dir, fileName);

            FileWriter writer = new FileWriter(logFile, true);
            String time = TIME_FMT.format(new Date());
            writer.write(String.format("%s %s/%s: %s\n", time, level, tag, msg));

            if (tr != null) {
                StringWriter sw = new StringWriter();
                PrintWriter pw = new PrintWriter(sw);
                tr.printStackTrace(pw);
                writer.write(sw.toString());
                writer.write("\n");
            }

            writer.flush();
            writer.close();
        } catch (IOException e) {
            Log.e(TAG, "Write log failed to " + dir + ": " + e.getMessage());
        }
    }

    /**
     * 获取私有日志目录路径（无需权限，一定可写）
     */
    public static String getPrivateLogPath() {
        return new File(getPrivateLogDir(), DATE_FMT.format(new Date()) + ".log").getAbsolutePath();
    }

    /**
     * 获取公共日志目录路径（需要存储权限）
     */
    public static String getPublicLogPath() {
        File dir = new File(Environment.getExternalStorageDirectory(), PUBLIC_DIR);
        return new File(dir, DATE_FMT.format(new Date()) + ".log").getAbsolutePath();
    }
}
