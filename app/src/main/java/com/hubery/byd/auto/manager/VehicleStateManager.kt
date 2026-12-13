package com.hubery.byd.auto.manager

import android.content.Context
import com.hubery.byd.auto.sdk.BYDAutoAcDevice
import com.hubery.byd.auto.sdk.BYDAutoBodyworkDevice
import com.hubery.byd.auto.sdk.BYDAutoSettingDevice
import com.hubery.byd.auto.sdk.BYDEventListener
import com.hubery.byd.auto.util.FileLogger

/**
 * 车辆状态管理器（单例）
 *
 * 统一持有所有车辆设备状态，对外暴露状态快照和监听接口。
 * 通过调用 [init] 启动监听。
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

    private var mContext: Context? = null

    // ==================== 状态字段（volatile 保证多线程可见） ====================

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

    // ==================== 监听器接口 ====================
    
    interface OnStateUpdateListener {
        fun onAcStateUpdated(state: VehicleStateManager)
        fun onBodyworkUpdated(state: VehicleStateManager)
    }

    private var mListener: OnStateUpdateListener? = null
    private var acDevice: BYDAutoAcDevice? = null
    private var bodyworkDevice: BYDAutoBodyworkDevice? = null

    private val handler = android.os.Handler(android.os.Looper.getMainLooper())
    private val healthCheckRunnable = object : Runnable {
        override fun run() {
            checkAndHealDevices()
            handler.postDelayed(this, 5000)
        }
    }

    // ==================== 初始化 ====================

    /**
     * 初始化并启动各设备监听。
     *
     * @param context  Application Context
     * @param listener 状态更新回调，可传 null
     */
    fun init(context: Context, listener: OnStateUpdateListener?) {
        mContext = context.applicationContext
        mListener = listener
        setupAcListener()
        setupBodyworkListener()
        
        // Prevent multiple runnables from being posted
        handler.removeCallbacks(healthCheckRunnable)
        handler.postDelayed(healthCheckRunnable, 5000)
    }

    private fun checkAndHealDevices() {
        val context = mContext ?: return
        
        // Check AC device
        acDevice?.let { ac ->
            val dTemp = ac.getTemprature(BYDAutoAcDevice.AREA_DRIVER)
            val fan = ac.getAcWindLevel()
            if (dTemp == -1 && fan == -1) {
                FileLogger.w(TAG, "AC device seems dead. Reconnecting...")
                ac.reconnect(context)
                setupAcListener() // re-register listener
            }
        }
        
        // Check Bodywork device
        bodyworkDevice?.let { body ->
            val bat = body.getBatteryCapacity()
            if (bat == -1) {
                FileLogger.w(TAG, "Bodywork device seems dead. Reconnecting...")
                body.reconnect(context)
                setupBodyworkListener() // re-register listener
            }
        }
    }

    // ==================== 空调监听 ====================

    private fun setupAcListener() {
        val context = mContext ?: return
        if (acDevice == null) {
            acDevice = BYDAutoAcDevice(context)
        }
        val ac = acDevice!!
        if (!ac.isAvailable) {
            FileLogger.e(TAG, "AC device not available")
            return
        }

        val callback = object : BYDEventListener.OnBYDEventCallback {
            override fun onDataChanged(
                deviceType: Int, eventType: Int, value: Int,
                doubleValue: Double, bufData: ByteArray?, data: Any?
            ) {
                FileLogger.d(
                    TAG,
                    "AC event: deviceType=$deviceType eventType=$eventType value=$value"
                )
                refreshAcState(ac)
                mListener?.onAcStateUpdated(this@VehicleStateManager)
            }

            override fun onError(code: Int, msg: String) {
                FileLogger.e(TAG, "AC error: $code $msg")
            }
        }

        ac.registerListener(context, callback)
        refreshAcState(ac) // 强制同步获取一次初始值
        ac.getAllStatus()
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

    // ==================== 车身监听 ====================

    private fun setupBodyworkListener() {
        val context = mContext ?: return
        if (bodyworkDevice == null) {
            bodyworkDevice = BYDAutoBodyworkDevice(context)
        }
        val body = bodyworkDevice!!
        if (!body.isAvailable) {
            FileLogger.e(TAG, "Bodywork device not available")
            return
        }

        val callback = object : BYDEventListener.OnBYDEventCallback {
            override fun onDataChanged(
                deviceType: Int, eventType: Int, value: Int,
                doubleValue: Double, bufData: ByteArray?, data: Any?
            ) {
                refreshBodyworkState(body)
                mListener?.onBodyworkUpdated(this@VehicleStateManager)
            }

            override fun onError(code: Int, msg: String) {
                FileLogger.e(TAG, "Bodywork error: $code $msg")
            }
        }

        body.registerListener(callback, context)
        body.getAllStatus()
    }

    private fun refreshBodyworkState(body: BYDAutoBodyworkDevice) {
        vin = body.getAutoVIN() ?: ""
        batteryLevel = body.getBatteryCapacity()
        energyType = body.getEnergyType()
        doorLockMain = body.getDoorState(BYDAutoBodyworkDevice.DRIVER_DOOR)
        doorLockPassenger = body.getDoorState(BYDAutoBodyworkDevice.PASSENGER_DOOR)
    }

    // ==================== 销毁 ====================

    fun destroy() {
        handler.removeCallbacks(healthCheckRunnable)
        sInstance = null
    }
}
