package com.hubery.byd.auto.manager

import android.content.Context
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import com.hubery.byd.auto.sdk.BYDAutoAcDevice
import com.hubery.byd.auto.sdk.BYDAutoBodyworkDevice
import com.hubery.byd.auto.sdk.BYDAutoSettingDevice
import com.hubery.byd.auto.sdk.BYDEventListener
import com.hubery.byd.auto.sdk.BYDPermissionState
import com.hubery.byd.auto.util.FileLogger
import java.util.concurrent.Executors

/**
 * 车辆状态管理器（单例）。
 *
 * SDK 回调只负责合并刷新请求，真正的 Binder 读取在单线程后台执行；导航栏与浮层共享
 * 同一份设备实例和状态快照，避免重复反射初始化与并发读取。
 */
class VehicleStateManager private constructor() {

    companion object {
        private const val TAG = "VehicleStateManager"

        @Volatile
        private var sInstance: VehicleStateManager? = null

        @JvmStatic
        fun getInstance(): VehicleStateManager {
            return sInstance ?: synchronized(this) {
                sInstance ?: VehicleStateManager().also { sInstance = it }
            }
        }
    }

    @Volatile
    private var mContext: Context? = null

    @Volatile
    private var mListener: OnStateUpdateListener? = null

    @Volatile
    private var acDeviceInstance: BYDAutoAcDevice? = null

    @Volatile
    private var bodyworkDeviceInstance: BYDAutoBodyworkDevice? = null

    @Volatile
    private var acListenerRegistered = false

    @Volatile
    private var bodyworkListenerRegistered = false

    @Volatile
    private var destroyed = false

    private var nextAcReconnectAt = 0L
    private var nextBodyworkReconnectAt = 0L
    private var acReconnectAttempts = 0
    private var bodyworkReconnectAttempts = 0

    val acDevice: BYDAutoAcDevice? get() = acDeviceInstance

    @Volatile var acStartState: Int = -1
    @Volatile var acCycleMode: Int = -1
    @Volatile var acWindMode: Int = -1
    @Volatile var acWindLevel: Int = -1
    @Volatile var acDriverTemp: Int = -1
    @Volatile var acPassengerTemp: Int = -1
    @Volatile var acDefrostFront: Int = -1
    @Volatile var acDefrostRear: Int = -1
    @Volatile var acVentilationState: Int = -1
    @Volatile var acCompressorMode: Int = -1
    @Volatile var acControlMode: Int = -1
    @Volatile var acMaxCooling: Int = -1
    @Volatile var acTempControlMode: Int = -1
    @Volatile var acOutTemp: Int = -1

    @Volatile var rearAcStartState: Int = -1
    @Volatile var rearAcTemp: Int = -1
    @Volatile var rearAcWindLevel: Int = -1
    @Volatile var rearAcWindMode: Int = -1
    @Volatile var rearAcControlMode: Int = -1
    @Volatile var rearAcLockState: Int = -1

    @Volatile var seatVentDriver: Int = -1
    @Volatile var seatVentPassenger: Int = -1
    @Volatile var seatVentRearLeft: Int = -1
    @Volatile var seatVentRearRight: Int = -1

    @Volatile var seatHeatDriver: Int = -1
    @Volatile var seatHeatPassenger: Int = -1
    @Volatile var seatHeatRearLeft: Int = -1
    @Volatile var seatHeatRearRight: Int = -1

    @Volatile var doorLockMain: Int = -1
    @Volatile var doorLockPassenger: Int = -1
    @Volatile var vin: String = ""
    @Volatile var batteryLevel: Int = -1
    @Volatile var energyType: Int = -1

    fun getSeatHeat(area: Int): Int = when (area) {
        BYDAutoSettingDevice.SEAT_DRIVER -> seatHeatDriver
        BYDAutoSettingDevice.SEAT_PASSENGER -> seatHeatPassenger
        BYDAutoSettingDevice.SEAT_REAR_LEFT -> seatHeatRearLeft
        BYDAutoSettingDevice.SEAT_REAR_RIGHT -> seatHeatRearRight
        else -> -1
    }

    fun setSeatHeat(area: Int, state: Int) {
        when (area) {
            BYDAutoSettingDevice.SEAT_DRIVER -> seatHeatDriver = state
            BYDAutoSettingDevice.SEAT_PASSENGER -> seatHeatPassenger = state
            BYDAutoSettingDevice.SEAT_REAR_LEFT -> seatHeatRearLeft = state
            BYDAutoSettingDevice.SEAT_REAR_RIGHT -> seatHeatRearRight = state
        }
    }

    fun getSeatVent(area: Int): Int = when (area) {
        BYDAutoSettingDevice.SEAT_DRIVER -> seatVentDriver
        BYDAutoSettingDevice.SEAT_PASSENGER -> seatVentPassenger
        BYDAutoSettingDevice.SEAT_REAR_LEFT -> seatVentRearLeft
        BYDAutoSettingDevice.SEAT_REAR_RIGHT -> seatVentRearRight
        else -> -1
    }

    fun setSeatVent(area: Int, state: Int) {
        when (area) {
            BYDAutoSettingDevice.SEAT_DRIVER -> seatVentDriver = state
            BYDAutoSettingDevice.SEAT_PASSENGER -> seatVentPassenger = state
            BYDAutoSettingDevice.SEAT_REAR_LEFT -> seatVentRearLeft = state
            BYDAutoSettingDevice.SEAT_REAR_RIGHT -> seatVentRearRight = state
        }
    }

    interface OnStateUpdateListener {
        fun onAcStateUpdated(state: VehicleStateManager)
        fun onBodyworkUpdated(state: VehicleStateManager)
    }

    private val handler = Handler(Looper.getMainLooper())
    private val refreshExecutor = Executors.newSingleThreadExecutor { runnable ->
        Thread(runnable, "VehicleStateRefresh").apply { isDaemon = true }
    }

    private val acCallback = object : BYDEventListener.OnBYDEventCallback {
        override fun onDataChanged(
            deviceType: Int,
            eventType: Int,
            value: Int,
            doubleValue: Double,
            bufData: ByteArray?,
            data: Any?
        ) {
            scheduleAcRefresh()
        }

        override fun onError(code: Int, msg: String) {
            FileLogger.e(TAG, "AC error: $code $msg")
        }
    }

    private val bodyworkCallback = object : BYDEventListener.OnBYDEventCallback {
        override fun onDataChanged(
            deviceType: Int,
            eventType: Int,
            value: Int,
            doubleValue: Double,
            bufData: ByteArray?,
            data: Any?
        ) {
            scheduleBodyworkRefresh()
        }

        override fun onError(code: Int, msg: String) {
            FileLogger.e(TAG, "Bodywork error: $code $msg")
        }
    }

    private val acRefreshRunnable = Runnable {
        val ac = acDeviceInstance ?: return@Runnable
        refreshExecutor.execute {
            if (destroyed) return@execute
            try {
                refreshAcState(ac)
                val listener = mListener
                handler.post {
                    if (!destroyed) listener?.onAcStateUpdated(this)
                }
            } catch (error: Exception) {
                FileLogger.e(TAG, "Failed to refresh AC state", error)
            }
        }
    }

    private val bodyworkRefreshRunnable = Runnable {
        val body = bodyworkDeviceInstance ?: return@Runnable
        refreshExecutor.execute {
            if (destroyed) return@execute
            try {
                refreshBodyworkState(body)
                val listener = mListener
                handler.post {
                    if (!destroyed) listener?.onBodyworkUpdated(this)
                }
            } catch (error: Exception) {
                FileLogger.e(TAG, "Failed to refresh bodywork state", error)
            }
        }
    }

    private val healthCheckRunnable = object : Runnable {
        override fun run() {
            refreshExecutor.execute {
                try {
                    checkAndHealDevices()
                } catch (error: Exception) {
                    FileLogger.e(TAG, "Vehicle health check failed", error)
                } finally {
                    if (!destroyed) {
                        val delayMs = if (BYDPermissionState.isDenied) 60_000L else 5_000L
                        handler.postDelayed(this, delayMs)
                    }
                }
            }
        }
    }

    fun init(
        context: Context,
        listener: OnStateUpdateListener?,
        acDevice: BYDAutoAcDevice? = null,
        bodyworkDevice: BYDAutoBodyworkDevice? = null
    ) {
        if (destroyed) return
        mContext = context.applicationContext
        mListener = listener

        if (acDevice != null && acDeviceInstance !== acDevice) {
            acDeviceInstance = acDevice
            acListenerRegistered = false
        }
        if (bodyworkDevice != null && bodyworkDeviceInstance !== bodyworkDevice) {
            bodyworkDeviceInstance = bodyworkDevice
            bodyworkListenerRegistered = false
        }

        if (BYDPermissionState.isDenied) {
            handler.removeCallbacks(healthCheckRunnable)
            handler.postDelayed(healthCheckRunnable, 60_000L)
            return
        }

        if (!acListenerRegistered) setupAcListener()
        if (!bodyworkListenerRegistered) setupBodyworkListener()

        handler.removeCallbacks(healthCheckRunnable)
        handler.postDelayed(healthCheckRunnable, 5_000L)
    }

    private fun scheduleAcRefresh() {
        if (destroyed) return
        handler.removeCallbacks(acRefreshRunnable)
        handler.post(acRefreshRunnable)
    }

    private fun scheduleBodyworkRefresh() {
        if (destroyed) return
        handler.removeCallbacks(bodyworkRefreshRunnable)
        handler.post(bodyworkRefreshRunnable)
    }

    private fun checkAndHealDevices() {
        if (BYDPermissionState.isDenied) return
        val context = mContext ?: return
        val now = SystemClock.elapsedRealtime()

        if (acDeviceInstance == null) setupAcListener()
        acDeviceInstance?.let { ac ->
            val driverTemp = ac.getTemprature(BYDAutoAcDevice.AREA_DRIVER)
            val fan = ac.getAcWindLevel()
            if (BYDPermissionState.isDenied) return
            if (driverTemp != -1 && fan != -1 && ac.isAvailable) {
                acReconnectAttempts = 0
                nextAcReconnectAt = 0L
                return@let
            }
            if ((driverTemp == -1 && fan == -1 || !ac.isAvailable) && now >= nextAcReconnectAt) {
                acReconnectAttempts++
                nextAcReconnectAt = now + reconnectDelayMs(acReconnectAttempts)
                if (acReconnectAttempts == 1) {
                    FileLogger.w(TAG, "AC device unavailable; reconnecting with backoff")
                }
                ac.reconnect(context)
                if (BYDPermissionState.isDenied) return
                acListenerRegistered = false
                setupAcListener()
            }
        }

        if (bodyworkDeviceInstance == null) setupBodyworkListener()
        bodyworkDeviceInstance?.let { body ->
            val battery = body.getBatteryCapacity()
            if (BYDPermissionState.isDenied) return
            if (battery != -1 && body.isAvailable) {
                bodyworkReconnectAttempts = 0
                nextBodyworkReconnectAt = 0L
                return@let
            }
            if ((battery == -1 || !body.isAvailable) && now >= nextBodyworkReconnectAt) {
                bodyworkReconnectAttempts++
                nextBodyworkReconnectAt = now + reconnectDelayMs(bodyworkReconnectAttempts)
                if (bodyworkReconnectAttempts == 1) {
                    FileLogger.w(TAG, "Bodywork device unavailable; reconnecting with backoff")
                }
                body.reconnect(context)
                if (BYDPermissionState.isDenied) return
                bodyworkListenerRegistered = false
                setupBodyworkListener()
            }
        }
    }

    private fun reconnectDelayMs(attempt: Int): Long {
        val shift = (attempt - 1).coerceIn(0, 6)
        return (5_000L shl shift).coerceAtMost(300_000L)
    }

    private fun setupAcListener() {
        val context = mContext ?: return
        val ac = acDeviceInstance ?: BYDAutoAcDevice(context).also { acDeviceInstance = it }
        if (!ac.isAvailable) {
            FileLogger.e(TAG, "AC device not available")
            return
        }
        if (acListenerRegistered) return

        if (ac.registerListener(context, acCallback)) {
            acListenerRegistered = true
            acReconnectAttempts = 0
            nextAcReconnectAt = 0L
            scheduleAcRefresh()
            refreshExecutor.execute {
                if (!destroyed) ac.getAllStatus()
            }
        } else {
            FileLogger.e(TAG, "AC listener registration failed")
        }
    }

    private fun setupBodyworkListener() {
        val context = mContext ?: return
        val body = bodyworkDeviceInstance
            ?: BYDAutoBodyworkDevice(context).also { bodyworkDeviceInstance = it }
        if (!body.isAvailable) {
            FileLogger.e(TAG, "Bodywork device not available")
            return
        }
        if (bodyworkListenerRegistered) return

        if (body.registerListener(bodyworkCallback, context)) {
            bodyworkListenerRegistered = true
            bodyworkReconnectAttempts = 0
            nextBodyworkReconnectAt = 0L
            scheduleBodyworkRefresh()
            refreshExecutor.execute {
                if (!destroyed) body.getAllStatus()
            }
        } else {
            FileLogger.e(TAG, "Bodywork listener registration failed")
        }
    }

    private fun refreshAcState(ac: BYDAutoAcDevice) {
        acStartState = ac.getAcStartState()
        acCycleMode = ac.getAcCycleMode()
        acWindMode = ac.getAcWindMode()
        acWindLevel = ac.getAcWindLevel()
        acDriverTemp = ac.getTemprature(BYDAutoAcDevice.AREA_DRIVER)
        acPassengerTemp = ac.getTemprature(BYDAutoAcDevice.AREA_PASSENGER)
        acDefrostFront = ac.getAcDefrostState(BYDAutoAcDevice.AC_DEFROST_FRONT)
        acDefrostRear = ac.getAcDefrostState(BYDAutoAcDevice.AC_DEFROST_REAR)
        acVentilationState = ac.getAcVentilationState()
        acCompressorMode = ac.getAcCompressorMode()
        acControlMode = ac.getAcControlMode()
        acMaxCooling = ac.getAcMaxCoolingState()
        acTempControlMode = ac.getAcTemperatureControlMode()
        acOutTemp = ac.getTemprature(BYDAutoAcDevice.AREA_OUT)
        rearAcStartState = ac.getRearAcStartState()
        rearAcTemp = ac.getTemprature(BYDAutoAcDevice.AREA_REAR)
        rearAcWindLevel = ac.getRearAcWindLevel()
        rearAcWindMode = ac.getRearAcWindMode()
        rearAcControlMode = ac.getRearAcControlMode()
        rearAcLockState = ac.getRearAcLockState()
    }

    private fun refreshBodyworkState(body: BYDAutoBodyworkDevice) {
        vin = body.getAutoVIN()
        batteryLevel = body.getBatteryCapacity()
        energyType = body.getEnergyType()
        doorLockMain = body.getDoorState(BYDAutoBodyworkDevice.DRIVER_DOOR)
        doorLockPassenger = body.getDoorState(BYDAutoBodyworkDevice.PASSENGER_DOOR)
    }

    fun destroy() {
        destroyed = true
        handler.removeCallbacks(acRefreshRunnable)
        handler.removeCallbacks(bodyworkRefreshRunnable)
        handler.removeCallbacks(healthCheckRunnable)
        mListener = null
        mContext = null
        acDeviceInstance = null
        bodyworkDeviceInstance = null
        refreshExecutor.shutdownNow()
        sInstance = null
    }
}
