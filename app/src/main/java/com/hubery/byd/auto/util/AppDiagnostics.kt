package com.hubery.byd.auto.util

import android.Manifest
import android.app.Activity
import android.app.Application
import android.bluetooth.BluetoothManager
import android.content.Context
import android.content.pm.PackageManager
import android.os.Build
import android.os.Bundle
import android.os.Process
import android.provider.Settings
import androidx.core.content.ContextCompat
import com.hubery.byd.auto.BuildConfig
import com.hubery.byd.auto.manager.BluetoothKeyManager
import java.io.File
import java.io.FileWriter
import java.io.PrintWriter
import java.security.MessageDigest
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.UUID
import java.util.concurrent.Executors
import java.util.concurrent.atomic.AtomicBoolean

object AppDiagnostics {
    private const val TAG = "AppDiagnostics"
    private const val PREFS_NAME = "diagnostics"
    private const val KEY_INSTALL_ID = "install_id"
    private const val CRASH_DIR_NAME = "crashes"
    private const val MAX_CRASH_FILES = 10

    private val initialized = AtomicBoolean(false)
    private val maintenanceExecutor = Executors.newSingleThreadExecutor { runnable ->
        Thread(runnable, "AppDiagnosticsIo").apply { isDaemon = true }
    }

    @Volatile
    private var appContext: Context? = null

    fun initialize(application: Application) {
        if (!initialized.compareAndSet(false, true)) return
        appContext = application.applicationContext
        installCrashHandler(application)
        registerActivityLifecycleLogging(application)

        FileLogger.i(
            TAG,
            "Process started version=${BuildConfig.VERSION_NAME}" +
                "(${BuildConfig.VERSION_CODE}) pid=${Process.myPid()}"
        )
        maintenanceExecutor.execute {
            try {
                cleanupCrashFiles(application)
                FileLogger.i(
                    TAG,
                    "Process diagnostics ready previousCrashFiles=${getCrashFiles(application).size}"
                )
                FileLogger.i(TAG, "Compatibility snapshot:\n${buildCompatibilitySummary(application)}")
            } catch (error: Exception) {
                FileLogger.e(TAG, "Background diagnostics failed", error)
            }
        }
    }

    fun installId(context: Context): String {
        val preferences = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        val existing = preferences.getString(KEY_INSTALL_ID, null)
        if (!existing.isNullOrBlank()) return existing
        val created = UUID.randomUUID().toString()
        preferences.edit().putString(KEY_INSTALL_ID, created).apply()
        return created
    }

    fun getCrashFiles(context: Context): List<File> {
        return crashDirectory(context).listFiles()
            ?.filter { it.isFile && it.extension == "log" }
            ?.sortedBy { it.lastModified() }
            .orEmpty()
    }

    fun buildCompatibilitySummary(context: Context): String {
        return try {
            buildCompatibilitySummaryInternal(context)
        } catch (error: Exception) {
            FileLogger.e(TAG, "Compatibility snapshot failed", error)
            buildString {
                appendLine("capturedAt=${isoTimestamp()}")
                appendLine("app.package=${BuildConfig.APPLICATION_ID}")
                appendLine("app.versionName=${BuildConfig.VERSION_NAME}")
                appendLine("app.versionCode=${BuildConfig.VERSION_CODE}")
                appendLine("device.manufacturer=${Build.MANUFACTURER}")
                appendLine("device.model=${Build.MODEL}")
                appendLine("device.sdk=${Build.VERSION.SDK_INT}")
                appendLine(
                    "compatibility.error=${error.javaClass.simpleName}:${error.message}"
                )
            }
        }
    }

    private fun buildCompatibilitySummaryInternal(context: Context): String {
        val packageManager = context.packageManager
        val display = context.resources.displayMetrics
        val configuration = context.resources.configuration
        val runtime = Runtime.getRuntime()
        val permissions = listOf(
            Manifest.permission.BLUETOOTH_CONNECT,
            Manifest.permission.BLUETOOTH_SCAN,
            Manifest.permission.BLUETOOTH_ADVERTISE,
            Manifest.permission.ACCESS_FINE_LOCATION,
            Manifest.permission.SYSTEM_ALERT_WINDOW,
            Manifest.permission.WRITE_SECURE_SETTINGS,
            Manifest.permission.REQUEST_INSTALL_PACKAGES,
            Manifest.permission.READ_LOGS
        ).joinToString("\n") { permission ->
            val granted = ContextCompat.checkSelfPermission(
                context,
                permission
            ) == PackageManager.PERMISSION_GRANTED
            "permission.$permission=$granted"
        }

        val bluetoothSummary = try {
            val adapter = context.getSystemService(BluetoothManager::class.java)?.adapter
            listOf(
                "bluetooth.adapterPresent=${adapter != null}",
                "bluetooth.enabled=${adapter?.isEnabled}",
                "bluetooth.multipleAdvertisement=${adapter?.isMultipleAdvertisementSupported}"
            ).joinToString("\n")
        } catch (error: Exception) {
            "bluetooth.error=${error.javaClass.simpleName}:${error.message}"
        }

        val accessibilityServices = try {
            Settings.Secure.getString(
                context.contentResolver,
                Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES
            ).orEmpty()
        } catch (_: Exception) {
            ""
        }

        val unknownSources = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            packageManager.canRequestPackageInstalls()
        } else {
            true
        }
        val fingerprintHash = sha256(Build.FINGERPRINT).take(16)

        return buildString {
            appendLine("capturedAt=${isoTimestamp()}")
            appendLine("installId=${installId(context)}")
            appendLine("app.package=${BuildConfig.APPLICATION_ID}")
            appendLine("app.versionName=${BuildConfig.VERSION_NAME}")
            appendLine("app.versionCode=${BuildConfig.VERSION_CODE}")
            appendLine("process.pid=${Process.myPid()}")
            appendLine("device.manufacturer=${Build.MANUFACTURER}")
            appendLine("device.brand=${Build.BRAND}")
            appendLine("device.model=${Build.MODEL}")
            appendLine("device.device=${Build.DEVICE}")
            appendLine("device.product=${Build.PRODUCT}")
            appendLine("device.sdk=${Build.VERSION.SDK_INT}")
            appendLine("device.release=${Build.VERSION.RELEASE}")
            appendLine("device.securityPatch=${Build.VERSION.SECURITY_PATCH}")
            appendLine("device.fingerprintHash=$fingerprintHash")
            appendLine("device.abis=${Build.SUPPORTED_ABIS.joinToString(",")}")
            appendLine(
                "feature.automotive=" +
                    packageManager.hasSystemFeature(PackageManager.FEATURE_AUTOMOTIVE)
            )
            appendLine(
                "feature.bluetoothLe=" +
                    packageManager.hasSystemFeature(PackageManager.FEATURE_BLUETOOTH_LE)
            )
            appendLine("display.widthPixels=${display.widthPixels}")
            appendLine("display.heightPixels=${display.heightPixels}")
            appendLine("display.densityDpi=${display.densityDpi}")
            appendLine("display.orientation=${configuration.orientation}")
            appendLine("locale=${configuration.locales.toLanguageTags()}")
            appendLine("runtime.maxMemory=${runtime.maxMemory()}")
            appendLine("runtime.totalMemory=${runtime.totalMemory()}")
            appendLine("runtime.freeMemory=${runtime.freeMemory()}")
            appendLine("storage.filesFree=${context.filesDir.freeSpace}")
            appendLine("storage.cacheFree=${context.cacheDir.freeSpace}")
            appendLine("settings.canDrawOverlays=${Settings.canDrawOverlays(context)}")
            appendLine("settings.canInstallUnknownSources=$unknownSources")
            appendLine(
                "settings.accessibilityServiceEnabled=" +
                    accessibilityServices.contains(BuildConfig.APPLICATION_ID)
            )
            appendLine("binding.mappingCount=${BluetoothKeyManager.getMappingCount()}")
            appendLine(bluetoothSummary)
            VehicleSystemInfo.capture().toDiagnosticLines().forEach { line ->
                appendLine(line)
            }
            append(permissions)
        }
    }

    private fun installCrashHandler(context: Context) {
        val previous = Thread.getDefaultUncaughtExceptionHandler()
        Thread.setDefaultUncaughtExceptionHandler { thread, throwable ->
            try {
                val message = "Uncaught exception thread=${thread.name}(${thread.id})"
                FileLogger.e(TAG, message, throwable)
                writeCrashFile(context, thread, throwable)
            } catch (handlerError: Throwable) {
                android.util.Log.e(TAG, "Failed to persist crash report", handlerError)
            } finally {
                if (previous != null) {
                    previous.uncaughtException(thread, throwable)
                } else {
                    Process.killProcess(Process.myPid())
                }
            }
        }
    }

    private fun writeCrashFile(context: Context, thread: Thread, throwable: Throwable) {
        val stamp = SimpleDateFormat("yyyyMMdd-HHmmss-SSS", Locale.US).format(Date())
        val file = File(crashDirectory(context), "crash-$stamp-${Process.myPid()}.log")
        FileWriter(file, false).use { writer ->
            writer.write("crashAt=${isoTimestamp()}\n")
            writer.write("thread=${thread.name}(${thread.id})\n")
            writer.write(buildCompatibilitySummary(context))
            writer.write("\n\nstacktrace:\n")
            PrintWriter(writer).use { throwable.printStackTrace(it) }
        }
        cleanupCrashFiles(context)
    }

    private fun registerActivityLifecycleLogging(application: Application) {
        application.registerActivityLifecycleCallbacks(
            object : Application.ActivityLifecycleCallbacks {
                override fun onActivityCreated(activity: Activity, state: Bundle?) {
                    FileLogger.i(TAG, "Activity created=${activity.javaClass.simpleName}")
                }

                override fun onActivityResumed(activity: Activity) {
                    FileLogger.i(TAG, "Activity resumed=${activity.javaClass.simpleName}")
                }

                override fun onActivityPaused(activity: Activity) {
                    FileLogger.i(TAG, "Activity paused=${activity.javaClass.simpleName}")
                }

                override fun onActivityDestroyed(activity: Activity) {
                    FileLogger.i(TAG, "Activity destroyed=${activity.javaClass.simpleName}")
                }

                override fun onActivityStarted(activity: Activity) = Unit
                override fun onActivityStopped(activity: Activity) = Unit
                override fun onActivitySaveInstanceState(activity: Activity, state: Bundle) = Unit
            }
        )
    }

    private fun cleanupCrashFiles(context: Context) {
        getCrashFiles(context)
            .sortedByDescending { it.lastModified() }
            .drop(MAX_CRASH_FILES)
            .forEach { it.delete() }
    }

    private fun crashDirectory(context: Context): File {
        val root = context.getExternalFilesDir(null) ?: context.filesDir
        return File(root, CRASH_DIR_NAME).also { it.mkdirs() }
    }

    private fun isoTimestamp(): String {
        return SimpleDateFormat("yyyy-MM-dd'T'HH:mm:ss.SSSZ", Locale.US).format(Date())
    }

    private fun sha256(value: String): String {
        return MessageDigest.getInstance("SHA-256")
            .digest(value.toByteArray(Charsets.UTF_8))
            .joinToString("") { "%02x".format(it.toInt() and 0xff) }
    }
}
