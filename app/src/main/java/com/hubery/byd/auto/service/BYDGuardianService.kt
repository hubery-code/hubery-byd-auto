package com.hubery.byd.auto.service

import android.app.Service
import android.content.Intent
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import com.hubery.byd.auto.manager.NavBarRecoveryManager
import com.hubery.byd.auto.manager.PermissionAutoGrantManager
import com.hubery.byd.auto.util.FileLogger
import com.hubery.byd.auto.adb.LocalAdbClient
import java.util.concurrent.Executors
import java.util.concurrent.atomic.AtomicBoolean

class BYDGuardianService : Service() {

    private val mainHandler = Handler(Looper.getMainLooper())
    private val executor = Executors.newSingleThreadExecutor()
    private val checkInProgress = AtomicBoolean(false)
    private var currentRetryCount = 0

    // force-toggle 失败后的退避时长：避免对处于 Binding 卡死状态的服务持续搅动设置
    private var forceToggleBackoffMs = MIN_BACKOFF_MS
    // 本地 ADB 不可用时的退避：避免在未开启 ADB 的车机上每 3 秒重试连接
    private var adbUnavailableBackoffMs = MIN_ADB_BACKOFF_MS
    private var destroyed = false

    private val checkRunnable = Runnable { runGuardianCheck() }

    override fun onCreate() {
        super.onCreate()
        FileLogger.i(TAG, "Guardian service created")

        startForegroundService()

        // 延迟一段时间后开始周期性检查（避免开机刚开始阶段与常规的 recovery 冲突）
        mainHandler.postDelayed(checkRunnable, INITIAL_DELAY_MS)
    }

    private fun runGuardianCheck() {
        if (destroyed) return
        if (!checkInProgress.compareAndSet(false, true)) {
            scheduleNext(CHECK_INTERVAL_MS)
            return
        }
        try {
            executor.execute {
                val nextDelay = try {
                    performPeriodicTaskBlocking()
                } catch (e: Exception) {
                    FileLogger.e(TAG, "Guardian periodic task failed", e)
                    CHECK_INTERVAL_MS
                }
                mainHandler.post {
                    checkInProgress.set(false)
                    if (!destroyed) {
                        scheduleNext(nextDelay)
                    }
                }
            }
        } catch (e: Exception) {
            checkInProgress.set(false)
            FileLogger.e(TAG, "Failed to submit guardian task", e)
        }
    }

    private fun scheduleNext(delayMs: Long) {
        mainHandler.removeCallbacks(checkRunnable)
        if (!destroyed) {
            mainHandler.postDelayed(checkRunnable, delayMs)
        }
    }

    /**
     * 在 IO 线程执行 ADB 连接/命令，避免主线程 NetworkOnMainThreadException。
     * @return 下一次检查的延迟毫秒数
     */
    private fun performPeriodicTaskBlocking(): Long {
        if (NavBarAccessibilityService.isRunning) {
            if (currentRetryCount > 0) {
                FileLogger.i(TAG, "Accessibility is running normally. Resetting retry count.")
                currentRetryCount = 0
            }
            adbUnavailableBackoffMs = MIN_ADB_BACKOFF_MS
            forceToggleBackoffMs = MIN_BACKOFF_MS
            return CHECK_INTERVAL_MS
        }

        val adbCmd = LocalAdbClient.getInstance(applicationContext)
        val isAdbReady = try {
            adbCmd.generateConnection()
        } catch (e: Exception) {
            FileLogger.e(TAG, "Local ADB connection check failed", e)
            false
        }

        if (!isAdbReady) {
            adbUnavailableBackoffMs = minOf(adbUnavailableBackoffMs * 2, MAX_ADB_BACKOFF_MS)
            FileLogger.w(
                TAG,
                "Local ADB unavailable; accessibility recovery paused for ${adbUnavailableBackoffMs}ms"
            )
            return adbUnavailableBackoffMs
        }
        adbUnavailableBackoffMs = MIN_ADB_BACKOFF_MS

        currentRetryCount++
        FileLogger.w(TAG, "Accessibility not running! Retry count: $currentRetryCount")

        if (currentRetryCount >= 3) {
            // 原先这里执行 "am force-stop com.hubery.byd.auto; am start-foreground-service ..."，
            // 但 force-stop 会连当前进程一起杀掉，后面的拉起命令永远执行不到，
            // 表现为 App 每 3 秒自检三次后必定“自动崩溃”并被系统延迟重启（日志中可见
            // "Scheduling restart of crashed service ... in 11000ms"）。
            // 改为：force-toggle 无障碍服务，并挂回退悬浮窗，不再自杀。
            FileLogger.e(TAG, "Accessibility failed 3 times, recovering via force toggle (no self-kill)")
            try {
                // 先移除再写回，逼系统重新分配无障碍句柄
                PermissionAutoGrantManager.startAutoGrantProcess(
                    this.applicationContext,
                    forceToggle = true,
                    callback = object : PermissionAutoGrantManager.Callback {
                        override fun onGrantFinished(result: PermissionAutoGrantManager.GrantResult) {
                            FileLogger.i(
                                TAG,
                                "Force-toggle grant finished, adb=${result.adbConnected}, " +
                                    "inSettings=${result.accessibilityInSettings}"
                            )
                            if (!NavBarAccessibilityService.isRunning) {
                                NavBarRecoveryManager.ensureNavBarShown(applicationContext)
                            }
                        }
                    },
                    adbWaitAttempts = 3
                )
            } catch (e: Exception) {
                FileLogger.e(TAG, "Accessibility recovery failed", e)
            }
            // 不要立刻把计数清零再从头累积，否则等于每 9 秒就 force-toggle 一轮，
            // 会让处于 Binding 卡死状态的服务永远起不来。改为退避后再试。
            currentRetryCount = 0
            forceToggleBackoffMs = minOf(
                (forceToggleBackoffMs * 2).coerceAtLeast(MIN_BACKOFF_MS),
                MAX_BACKOFF_MS
            )
            return forceToggleBackoffMs
        }

        FileLogger.d(TAG, "Attempting normal accessibility toggle via ADB...")
        try {
            adbCmd.exec("settings put secure accessibility_enabled 0")
            Thread.sleep(200)
            adbCmd.exec("settings put secure accessibility_enabled 1")
        } catch (e: Exception) {
            FileLogger.e(TAG, "Accessibility toggle failed", e)
        }
        return CHECK_INTERVAL_MS
    }

    private fun startForegroundService() {
        try {
            if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.O) {
                val channelId = "byd_core_channel"
                val channelName = "Hubery 核心服务"
                val channel = android.app.NotificationChannel(
                    channelId,
                    channelName,
                    android.app.NotificationManager.IMPORTANCE_MIN
                )
                val manager = getSystemService(android.app.NotificationManager::class.java)
                manager?.createNotificationChannel(channel)

                val notification = androidx.core.app.NotificationCompat.Builder(this, channelId)
                    .setContentTitle("Hubery 车机助手")
                    .setContentText("核心保活服务正在运行...")
                    .setSmallIcon(com.hubery.byd.auto.R.drawable.ic_launcher)
                    .setPriority(androidx.core.app.NotificationCompat.PRIORITY_MIN)
                    .build()

                if (android.os.Build.VERSION.SDK_INT >= 34) {
                    startForeground(
                        1111,
                        notification,
                        android.content.pm.ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE
                    )
                } else {
                    startForeground(1111, notification)
                }
                FileLogger.i(TAG, "Guardian Foreground service started successfully")
            }
        } catch (e: Exception) {
            FileLogger.e(TAG, "Failed to start guardian foreground service", e)
        }
    }

    override fun onDestroy() {
        destroyed = true
        mainHandler.removeCallbacks(checkRunnable)
        executor.shutdownNow()
        super.onDestroy()
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        return START_STICKY
    }

    override fun onBind(intent: Intent?): IBinder? {
        return null
    }

    companion object {
        private const val TAG = "BYDGuardianService"
        private const val INITIAL_DELAY_MS = 10_000L
        private const val CHECK_INTERVAL_MS = 3_000L
        private const val MIN_ADB_BACKOFF_MS = 15_000L
        private const val MAX_ADB_BACKOFF_MS = 120_000L
        private const val MIN_BACKOFF_MS = 30_000L
        private const val MAX_BACKOFF_MS = 300_000L
    }
}
