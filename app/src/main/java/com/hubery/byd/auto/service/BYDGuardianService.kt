package com.hubery.byd.auto.service

import android.app.Service
import android.content.Intent
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import com.hubery.byd.auto.manager.NavBarRecoveryManager
import com.hubery.byd.auto.util.FileLogger
import java.util.concurrent.Executors
import java.util.concurrent.atomic.AtomicBoolean

class BYDGuardianService : Service() {

    private val mainHandler = Handler(Looper.getMainLooper())
    private val executor = Executors.newSingleThreadExecutor()
    private val checkInProgress = AtomicBoolean(false)

    // 恢复失败后的退避时长：具体 force-toggle 与重启预算仍由 RecoveryManager 统一控制。
    private var recoveryRetryBackoffMs = MIN_BACKOFF_MS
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
            recoveryRetryBackoffMs = MIN_BACKOFF_MS
            return CHECK_INTERVAL_MS
        }

        if (NavBarRecoveryManager.isRecoveryActive()) {
            FileLogger.d(TAG, "NavBarRecoveryManager recovery active; skipping guardian check")
            return MIN_BACKOFF_MS
        }

        if (NavBarRecoveryManager.isInGiveUpWindow(applicationContext)) {
            FileLogger.d(TAG, "NavBarRecoveryManager in give-up window; pausing guardian toggles")
            return MIN_BACKOFF_MS
        }

        FileLogger.w(TAG, "Accessibility not running; requesting unified service recovery")
        NavBarRecoveryManager.ensureAccessibilityService(applicationContext)
        val delayMs = recoveryRetryBackoffMs
        recoveryRetryBackoffMs = minOf(delayMs * 2, MAX_BACKOFF_MS)
        return delayMs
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
        private const val INITIAL_DELAY_MS = 15_000L
        private const val CHECK_INTERVAL_MS = 3_000L
        private const val MIN_BACKOFF_MS = 30_000L
        private const val MAX_BACKOFF_MS = 300_000L
    }
}
