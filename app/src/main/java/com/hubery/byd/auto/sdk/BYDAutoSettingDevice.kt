package com.hubery.byd.auto.sdk

import android.content.Context
import com.hubery.byd.auto.util.FileLogger

/**
 * BYD 车辆设置设备封装
 * 对应 bydservice.android.hardware.bydauto.setting.BYDAutoSettingDevice
 */
class BYDAutoSettingDevice(context: Context) {

    private val appContext = context.applicationContext
    private var mDevice: Any? = BYDReflectUtil.getDeviceInstance(context, CLASS_NAME)
    val isAvailable: Boolean
        get() = mDevice != null || BYDAutoManagerCompat.isAvailable(appContext)

    @Volatile
    private var massageCapabilitiesLogged = false

    init {
        FileLogger.d(TAG, "BYDAutoSettingDevice available=$isAvailable")
    }

    private fun callPrimary(method: String, vararg args: Int): Int? {
        val device = mDevice ?: return null
        return BYDReflectUtil.callIntMethod(device, method, *args).takeIf { it >= 0 }
    }

    private fun callWithFallback(method: String, vararg args: Int, fallback: () -> Int): Int {
        callPrimary(method, *args)?.let { return it }
        return fallback()
    }

    /** 重新获取实例（在底层服务断开时调用） */
    fun reconnect(context: Context) {
        FileLogger.i(TAG, "Reconnecting to BYDAutoSettingDevice...")
        mDevice = BYDReflectUtil.getDeviceInstance(context, CLASS_NAME)
    }

    // ==================== 已知设置项 ====================

    fun getACBTWind(): Int {
        return if (isAvailable) BYDReflectUtil.callIntMethod(mDevice, "getACBTWind") else -1
    }

    fun setACBTWind(v: Int): Int {
        return if (isAvailable) BYDReflectUtil.callIntMethod(mDevice, "setACBTWind", v) else -1
    }

    fun getACAutoAir(): Int {
        return if (isAvailable) BYDReflectUtil.callIntMethod(mDevice, "getACAutoAir") else -1
    }

    fun setACAutoAir(v: Int): Int {
        return if (isAvailable) BYDReflectUtil.callIntMethod(mDevice, "setACAutoAir", v) else -1
    }

    fun getACAutoWindLevel(): Int {
        return if (isAvailable) BYDReflectUtil.callIntMethod(mDevice, "getACAutoWindLevel") else -1
    }

    fun setACAutoWindLevel(v: Int): Int {
        return if (isAvailable) BYDReflectUtil.callIntMethod(mDevice, "setACAutoWindLevel", v) else -1
    }

    fun getACPauseCycle(): Int {
        return if (isAvailable) BYDReflectUtil.callIntMethod(mDevice, "getACPauseCycle") else -1
    }

    fun setACPauseCycle(v: Int): Int {
        return if (isAvailable) BYDReflectUtil.callIntMethod(mDevice, "setACPauseCycle", v) else -1
    }

    fun getACTunnelCycle(): Int {
        return if (isAvailable) BYDReflectUtil.callIntMethod(mDevice, "getACTunnelCycle") else -1
    }

    fun setACTunnelCycle(v: Int): Int {
        return if (isAvailable) BYDReflectUtil.callIntMethod(mDevice, "setACTunnelCycle", v) else -1
    }

    fun getRearAcPanelAutoLockTime(): Int {
        return if (isAvailable) BYDReflectUtil.callIntMethod(mDevice, "getRearAcPanelAutoLockTime") else -1
    }

    fun setRearAcPanelAutoLockTime(v: Int): Int {
        return if (isAvailable) BYDReflectUtil.callIntMethod(mDevice, "setRearAcPanelAutoLockTime", v) else -1
    }

    fun getSteeringWheelHeatingState(): Int {
        return callWithFallback("getSteeringWheelHeatingState") {
            BYDAutoManagerCompat.getInt(appContext, BYDAutoManagerCompat.DEVICE_SETTING, "SET_STEERING_WHEEL_HEAT_STATE", 1116733454)
        }
    }

    fun setSteeringWheelHeatingState(v: Int): Int {
        return callWithFallback("setSteeringWheelHeatingState", v) {
            BYDAutoManagerCompat.setInt(appContext, BYDAutoManagerCompat.DEVICE_SETTING, "SET_STEERING_WHEEL_HEAT_STATE_SET", BYDAutoManagerCompat.SET_STEERING_WHEEL_HEAT_STATE_SET, v)
        }
    }

    fun getPM25Power(): Int {
        return if (isAvailable) BYDReflectUtil.callIntMethod(mDevice, "getPM25Power") else -1
    }

    fun setPM25Power(v: Int): Int {
        return if (isAvailable) BYDReflectUtil.callIntMethod(mDevice, "setPM25Power", v) else -1
    }

    fun getPM25SwitchCheck(): Int {
        return if (isAvailable) BYDReflectUtil.callIntMethod(mDevice, "getPM25SwitchCheck") else -1
    }

    fun setPM25SwitchCheck(v: Int): Int {
        return if (isAvailable) BYDReflectUtil.callIntMethod(mDevice, "setPM25SwitchCheck", v) else -1
    }

    fun getPM25TimeCheck(): Int {
        return if (isAvailable) BYDReflectUtil.callIntMethod(mDevice, "getPM25TimeCheck") else -1
    }

    fun setPM25TimeCheck(v: Int): Int {
        return if (isAvailable) BYDReflectUtil.callIntMethod(mDevice, "setPM25TimeCheck", v) else -1
    }

    fun getRearAcOnlineState(): Int {
        return if (isAvailable) BYDReflectUtil.callIntMethod(mDevice, "getRearAcOnlineState") else -1
    }

    fun getDualTempAreaAcOnlineState(): Int {
        return if (isAvailable) BYDReflectUtil.callIntMethod(mDevice, "getDualTempAreaAcOnlineState") else -1
    }

    fun getEnergyFeedback(): Int {
        return callWithFallback("getEnergyFeedback") {
            BYDAutoManagerCompat.getInt(appContext, BYDAutoManagerCompat.DEVICE_SETTING, "SET_DR_ENERGY_FB", 873463842)
        }
    }

    fun setEnergyFeedback(v: Int): Int {
        return callWithFallback("setEnergyFeedback", v) {
            BYDAutoManagerCompat.setInt(appContext, BYDAutoManagerCompat.DEVICE_SETTING, "SET_DR_ENERGY_FB_SET", BYDAutoManagerCompat.SET_DR_ENERGY_FB_SET, v)
        }
    }

    fun getSOCTarget(): Int {
        return callWithFallback("getSOCTarget") {
            BYDAutoManagerCompat.getInt(appContext, BYDAutoManagerCompat.DEVICE_SETTING, "SET_DR_SOC_TARGET", 873463848)
        }
    }

    fun setSOCTarget(value: Int): Int {
        return callWithFallback("setSOCTarget", value) {
            BYDAutoManagerCompat.setInt(appContext, BYDAutoManagerCompat.DEVICE_SETTING, "SET_DR_SOC_TARGET_SET", BYDAutoManagerCompat.SET_DR_SOC_TARGET_SET, value)
        }
    }

    fun setPadRotation(value: Int): Int {
        return callWithFallback("setPadRotation", value) {
            BYDAutoManagerCompat.setInt(appContext, BYDAutoManagerCompat.DEVICE_SETTING, "SET_PAD_ROTATION_SET", BYDAutoManagerCompat.SET_PAD_ROTATION_SET, value)
        }
    }

    fun turnOffInsideLight(): Int {
        return callWithFallback("turnOffInsideLight") {
            BYDAutoManagerCompat.setInt(appContext, BYDAutoManagerCompat.DEVICE_SETTING, "SET_INSIDE_LIGHT_STATE_SET", BYDAutoManagerCompat.SET_INSIDE_LIGHT_STATE_SET, 1)
        }
    }

    fun voiceCtlBackDoor(value: Int): Int {
        return callWithFallback("voiceCtlBackDoor", value) {
            BYDAutoManagerCompat.setInt(appContext, BYDAutoManagerCompat.DEVICE_SETTING, "SET_VOICE_CTRL_BACK_DOOR_SET", BYDAutoManagerCompat.SET_VOICE_CTRL_BACK_DOOR_SET, value)
        }
    }

    fun getChargingPort(): Int {
        return if (isAvailable) BYDReflectUtil.callIntMethod(mDevice, "getChargingPort") else -1
    }

    fun setChargingPort(v: Int): Int {
        return if (isAvailable) BYDReflectUtil.callIntMethod(mDevice, "setChargingPort", v) else -1
    }

    fun getSeatHeatingState(area: Int): Int {
        return callWithFallback("getSeatHeatingState", area) {
            val name = when (area) {
                SEAT_DRIVER -> "SET_DRIVER_SEAT_HEATING_STATE"
                SEAT_PASSENGER -> "SET_PASSENGER_SEAT_HEATING_STATE"
                SEAT_REAR_LEFT -> "SET_REAR_LEFT_SEAT_HEATING_STATE"
                SEAT_REAR_RIGHT -> "SET_REAR_RIGHT_SEAT_HEATING_STATE"
                else -> return@callWithFallback -1
            }
            BYDAutoManagerCompat.getInt(appContext, BYDAutoManagerCompat.DEVICE_SETTING, name, 0)
        }
    }

    fun setSeatHeatingState(area: Int, state: Int): Int {
        return callWithFallback("setSeatHeatingState", area, state) {
            val (name, fallback) = when (area) {
                SEAT_DRIVER -> "SET_DRIVER_SEAT_HEATING_STATE_SET" to BYDAutoManagerCompat.SET_DRIVER_SEAT_HEATING_STATE_SET
                SEAT_PASSENGER -> "SET_PASSENGER_SEAT_HEATING_STATE_SET" to BYDAutoManagerCompat.SET_PASSENGER_SEAT_HEATING_STATE_SET
                SEAT_REAR_LEFT -> "SET_REAR_LEFT_SEAT_HEATING_STATE_SET" to BYDAutoManagerCompat.SET_REAR_LEFT_SEAT_HEATING_STATE_SET
                SEAT_REAR_RIGHT -> "SET_REAR_RIGHT_SEAT_HEATING_STATE_SET" to BYDAutoManagerCompat.SET_REAR_RIGHT_SEAT_HEATING_STATE_SET
                else -> return@callWithFallback -1
            }
            BYDAutoManagerCompat.setInt(appContext, BYDAutoManagerCompat.DEVICE_SETTING, name, fallback, state)
        }
    }

    fun getSeatVentilatingState(area: Int): Int {
        return callWithFallback("getSeatVentilatingState", area) {
            val name = when (area) {
                SEAT_DRIVER -> "SET_DRIVER_SEAT_VENTILATING_STATE"
                SEAT_PASSENGER -> "SET_PASSENGER_SEAT_VENTILATING_STATE"
                SEAT_REAR_LEFT -> "SET_REAR_LEFT_SEAT_VENTILATING_STATE"
                SEAT_REAR_RIGHT -> "SET_REAR_RIGHT_SEAT_VENTILATING_STATE"
                else -> return@callWithFallback -1
            }
            BYDAutoManagerCompat.getInt(appContext, BYDAutoManagerCompat.DEVICE_SETTING, name, 0)
        }
    }

    fun setSeatVentilatingState(area: Int, state: Int): Int {
        return callWithFallback("setSeatVentilatingState", area, state) {
            val (name, fallback) = when (area) {
                SEAT_DRIVER -> "SET_DRIVER_SEAT_VENTILATING_STATE_SET" to BYDAutoManagerCompat.SET_DRIVER_SEAT_VENTILATING_STATE_SET
                SEAT_PASSENGER -> "SET_PASSENGER_SEAT_VENTILATING_STATE_SET" to BYDAutoManagerCompat.SET_PASSENGER_SEAT_VENTILATING_STATE_SET
                SEAT_REAR_LEFT -> "SET_REAR_LEFT_SEAT_VENTILATING_STATE_SET" to BYDAutoManagerCompat.SET_REAR_LEFT_SEAT_VENTILATING_STATE_SET
                SEAT_REAR_RIGHT -> "SET_REAR_RIGHT_SEAT_VENTILATING_STATE_SET" to BYDAutoManagerCompat.SET_REAR_RIGHT_SEAT_VENTILATING_STATE_SET
                else -> return@callWithFallback -1
            }
            BYDAutoManagerCompat.setInt(appContext, BYDAutoManagerCompat.DEVICE_SETTING, name, fallback, state)
        }
    }

    // ==================== 座椅按摩（兼容新旧 DiLink 编码） ====================

    fun getMassageLevel(seatArea: Int): Int {
        if (!isAvailable) return -1
        logMassageCapabilitiesOnce()
        val dev = mDevice ?: return -1
        if (seatArea == SEAT_DRIVER || seatArea == SEAT_PASSENGER) {
            val dedicated = invokeFirstAvailableIntGetter(
                dev,
                if (seatArea == SEAT_DRIVER) FRONT_LEFT_LEVEL_GETTERS else FRONT_RIGHT_LEVEL_GETTERS
            )
            if (dedicated.isValidMassageResult()) return dedicated!!
        }
        val code = resolveMassageSeatCode(dev, seatArea)
        val generic = BYDReflectUtil.callIntMethod(dev, "getMassageLevel", code)
        if (generic.isValidMassageResult()) return generic

        val feature = SeatMassageFeatureMap.levelRead(seatArea) ?: return -1
        val direct = getMassageFeature(dev, feature)
        if (direct.isValidMassageResult()) {
            FileLogger.i(TAG, "getMassageLevel via feature=$feature seatArea=$seatArea value=$direct")
            return direct!!
        }
        val fallback = BYDAutoManagerCompat.getInt(
            appContext,
            BYDAutoManagerCompat.DEVICE_SETTING,
            feature,
            0
        )
        FileLogger.i(TAG, "getMassageLevel manager fallback feature=$feature seatArea=$seatArea value=$fallback")
        return fallback.takeIf { it.isValidMassageResult() } ?: -1
    }

    fun setMassageLevel(seatArea: Int, level: Int): Int {
        if (!isAvailable) return -1
        logMassageCapabilitiesOnce()
        val dev = mDevice ?: return -1
        if (seatArea == SEAT_DRIVER || seatArea == SEAT_PASSENGER) {
            val dedicated = invokeFirstAvailableIntSetter(
                dev,
                if (seatArea == SEAT_DRIVER) FRONT_LEFT_LEVEL_SETTERS else FRONT_RIGHT_LEVEL_SETTERS,
                level
            )
            if (dedicated.isValidMassageResult()) return dedicated!!
        }
        val code = resolveMassageSeatCode(dev, seatArea)
        val generic = BYDReflectUtil.callIntMethod(dev, "setMassageLevel", code, level)
        if (generic.isValidMassageResult()) return generic

        val feature = SeatMassageFeatureMap.levelWrite(seatArea) ?: return -1
        val direct = setMassageFeature(dev, feature, level)
        if (direct.isValidMassageResult()) {
            FileLogger.i(TAG, "setMassageLevel via feature=$feature seatArea=$seatArea level=$level ret=$direct")
            return direct!!
        }
        val fallback = BYDAutoManagerCompat.setInt(
            appContext,
            BYDAutoManagerCompat.DEVICE_SETTING,
            feature,
            0,
            level
        )
        FileLogger.i(TAG, "setMassageLevel manager fallback feature=$feature seatArea=$seatArea level=$level ret=$fallback")
        return fallback.takeIf { it.isValidMassageResult() } ?: generic
    }

    fun getMassageMode(seatArea: Int): Int {
        if (!isAvailable) return -1
        logMassageCapabilitiesOnce()
        val dev = mDevice ?: return -1
        if (seatArea == SEAT_DRIVER || seatArea == SEAT_PASSENGER) {
            val dedicated = invokeFirstAvailableIntGetter(
                dev,
                if (seatArea == SEAT_DRIVER) FRONT_LEFT_MODE_GETTERS else FRONT_RIGHT_MODE_GETTERS
            )
            if (dedicated.isValidMassageResult()) return dedicated!!
        }
        val code = resolveMassageSeatCode(dev, seatArea)
        val generic = BYDReflectUtil.callIntMethod(dev, "getMassageMode", code)
        if (generic.isValidMassageResult()) return generic

        val feature = SeatMassageFeatureMap.modeRead(seatArea) ?: return -1
        val direct = getMassageFeature(dev, feature)
        if (direct.isValidMassageResult()) {
            FileLogger.i(TAG, "getMassageMode via feature=$feature seatArea=$seatArea value=$direct")
            return direct!!
        }
        val fallback = BYDAutoManagerCompat.getInt(
            appContext,
            BYDAutoManagerCompat.DEVICE_SETTING,
            feature,
            0
        )
        FileLogger.i(TAG, "getMassageMode manager fallback feature=$feature seatArea=$seatArea value=$fallback")
        return fallback.takeIf { it.isValidMassageResult() } ?: -1
    }

    fun setMassageMode(seatArea: Int, mode: Int): Int {
        if (!isAvailable) return -1
        logMassageCapabilitiesOnce()
        val dev = mDevice ?: return -1
        if (seatArea == SEAT_DRIVER || seatArea == SEAT_PASSENGER) {
            val dedicated = invokeFirstAvailableIntSetter(
                dev,
                if (seatArea == SEAT_DRIVER) FRONT_LEFT_MODE_SETTERS else FRONT_RIGHT_MODE_SETTERS,
                mode
            )
            if (dedicated.isValidMassageResult()) return dedicated!!
        }
        val code = resolveMassageSeatCode(dev, seatArea)
        val generic = BYDReflectUtil.callIntMethod(dev, "setMassageMode", code, mode)
        if (generic.isValidMassageResult()) return generic

        val feature = SeatMassageFeatureMap.modeWrite(seatArea) ?: return -1
        val direct = setMassageFeature(dev, feature, mode)
        if (direct.isValidMassageResult()) {
            FileLogger.i(TAG, "setMassageMode via feature=$feature seatArea=$seatArea mode=$mode ret=$direct")
            return direct!!
        }
        val fallback = BYDAutoManagerCompat.setInt(
            appContext,
            BYDAutoManagerCompat.DEVICE_SETTING,
            feature,
            0,
            mode
        )
        FileLogger.i(TAG, "setMassageMode manager fallback feature=$feature seatArea=$seatArea mode=$mode ret=$fallback")
        return fallback.takeIf { it.isValidMassageResult() } ?: generic
    }

    private fun Int?.isValidMassageResult(): Boolean {
        return this != null && this >= 0 && !BYDAutoManagerCompat.isSdkErrorCode(this)
    }

    private fun getMassageFeature(dev: Any, featureName: String): Int? {
        val featureId = BYDAutoManagerCompat.resolveFeatureId(featureName)
        if (featureId == 0) return null
        val event = BYDAutoManagerCompat.invoke(
            dev,
            "get",
            intArrayOf(featureId),
            Int::class.javaPrimitiveType!!
        )
        return readMassageEventInt(event)
    }

    private fun setMassageFeature(dev: Any, featureName: String, value: Int): Int? {
        val featureId = BYDAutoManagerCompat.resolveFeatureId(featureName)
        if (featureId == 0) return null
        val event = createMassageEventValue(value) ?: return null
        return (BYDAutoManagerCompat.invoke(dev, "set", intArrayOf(featureId), event) as? Number)?.toInt()
    }

    private fun createMassageEventValue(value: Int): Any? {
        return runCatching {
            val clazz = Class.forName("android.hardware.bydauto.BYDAutoEventValue")
            val event = clazz.getDeclaredConstructor().newInstance()
            clazz.getField("intValue").setInt(event, value)
            event
        }.getOrNull()
    }

    private fun readMassageEventInt(event: Any?): Int? {
        return runCatching {
            event?.javaClass?.getField("intValue")?.getInt(event)
        }.getOrNull()
    }

    private fun logMassageCapabilitiesOnce() {
        if (massageCapabilitiesLogged) return
        massageCapabilitiesLogged = true
        val dev = mDevice ?: return
        try {
            val cls = dev.javaClass
            val methods = cls.methods
                .filter { it.name.contains("Massage", ignoreCase = true) }
                .joinToString(", ") { m -> "${m.name}(${m.parameterTypes.joinToString(",") { it.simpleName }})" }
            val fields = cls.fields
                .filter { it.name.contains("MASSAGE", ignoreCase = true) }
                .joinToString(", ") { f ->
                    val v = runCatching { f.get(null) }.getOrNull()
                    "${f.name}=$v"
                }
            FileLogger.i(TAG, "Massage capability scan: methods=[$methods] fields=[$fields]")
        } catch (e: Exception) {
            FileLogger.w(TAG, "Failed to scan massage capabilities: ${e.message}")
        }
    }

    private fun resolveMassageSeatCode(dev: Any, seatArea: Int): Int {
        val cls = dev.javaClass
        return when (seatArea) {
            SEAT_REAR_LEFT -> readStaticIntField(cls, "SETTING_CMD_MASSAGE_LB") ?: 1
            SEAT_REAR_RIGHT -> readStaticIntField(cls, "SETTING_CMD_MASSAGE_RB") ?: 2
            SEAT_DRIVER -> {
                readStaticIntField(cls, "SETTING_CMD_MASSAGE_LF")
                    ?: readStaticIntField(cls, "SETTING_CMD_MASSAGE_FL")
                    ?: readStaticIntField(cls, "SETTING_CMD_MASSAGE_DRIVER")
                    ?: 3
            }
            SEAT_PASSENGER -> {
                readStaticIntField(cls, "SETTING_CMD_MASSAGE_RF")
                    ?: readStaticIntField(cls, "SETTING_CMD_MASSAGE_FR")
                    ?: readStaticIntField(cls, "SETTING_CMD_MASSAGE_PASSENGER")
                    ?: 4
            }
            else -> seatArea
        }
    }

    private fun readStaticIntField(cls: Class<*>, fieldName: String): Int? {
        return try {
            cls.getField(fieldName).getInt(null)
        } catch (_: Exception) {
            null
        }
    }

    private fun invokeFirstAvailableIntGetter(dev: Any, names: Array<String>): Int? {
        for (name in names) {
            try {
                val m = dev.javaClass.getMethod(name)
                return m.invoke(dev) as? Int
            } catch (_: NoSuchMethodException) {
            } catch (e: Exception) {
                FileLogger.w(TAG, "Invoke $name() failed: ${e.message}")
            }
        }
        return null
    }

    private fun invokeFirstAvailableIntSetter(dev: Any, names: Array<String>, value: Int): Int? {
        for (name in names) {
            try {
                val m = dev.javaClass.getMethod(name, Int::class.javaPrimitiveType)
                return m.invoke(dev, value) as? Int
            } catch (_: NoSuchMethodException) {
            } catch (e: Exception) {
                FileLogger.w(TAG, "Invoke $name($value) failed: ${e.message}")
            }
        }
        return null
    }

    // ==================== 全量刷新 ====================

    /**
     * 请求 SDK 主动推送所有设置状态（触发 onDataChanged 回调）
     */
    fun getAllStatus() {
        if (!isAvailable) return
        BYDReflectUtil.callVoidMethod(mDevice, "getAllStatus")
    }

    companion object {
        private const val TAG = "BYDAutoSettingDevice"
        private const val CLASS_NAME = "bydservice.android.hardware.bydauto.setting.BYDAutoSettingDevice"

        private val FRONT_LEFT_LEVEL_GETTERS = arrayOf(
            "getFrontLeftSeatMassageLevel",
            "getDriverSeatMassageLevel",
            "getFrontMassageLevel"
        )
        private val FRONT_RIGHT_LEVEL_GETTERS = arrayOf(
            "getFrontRightSeatMassageLevel",
            "getPassengerSeatMassageLevel"
        )
        private val FRONT_LEFT_LEVEL_SETTERS = arrayOf(
            "setFrontLeftSeatMassageLevel",
            "setDriverSeatMassageLevel",
            "setFrontMassageLevel"
        )
        private val FRONT_RIGHT_LEVEL_SETTERS = arrayOf(
            "setFrontRightSeatMassageLevel",
            "setPassengerSeatMassageLevel"
        )
        private val FRONT_LEFT_MODE_GETTERS = arrayOf(
            "getFrontLeftSeatMassageMode",
            "getDriverSeatMassageMode",
            "getFrontMassageMode"
        )
        private val FRONT_RIGHT_MODE_GETTERS = arrayOf(
            "getFrontRightSeatMassageMode",
            "getPassengerSeatMassageMode"
        )
        private val FRONT_LEFT_MODE_SETTERS = arrayOf(
            "setFrontLeftSeatMassageMode",
            "setDriverSeatMassageMode",
            "setFrontMassageMode"
        )
        private val FRONT_RIGHT_MODE_SETTERS = arrayOf(
            "setFrontRightSeatMassageMode",
            "setPassengerSeatMassageMode"
        )

        // ==================== 座椅通风/加热 ====================
        const val SEAT_DRIVER = 1
        const val SEAT_PASSENGER = 2
        const val SEAT_REAR_LEFT = 3
        const val SEAT_REAR_RIGHT = 4

        const val SEAT_STATE_OFF = 1
        const val SEAT_STATE_LOW = 2
        const val SEAT_STATE_HIGH = 3

        // ==================== 座椅按摩 ====================
        const val MASSAGE_LEVEL_OFF = 0
        const val MASSAGE_LEVEL_1 = 1
        const val MASSAGE_LEVEL_2 = 2
        const val MASSAGE_LEVEL_3 = 3

        const val MASSAGE_MODE_CLOSE = 1
        const val MASSAGE_MODE_WAVE = 2
        const val MASSAGE_MODE_PULSE = 3
        const val MASSAGE_MODE_STRETCH = 4
        const val MASSAGE_MODE_WAIST = 5
        const val MASSAGE_MODE_SHOULDER = 6

        // ==================== 空调设置 ====================
        const val AC_AUTO_AIR_ECONOMY = 1
        const val AC_AUTO_AIR_COMFORT = 2

        const val AC_AUTO_WIND_SMALL = 1
        const val AC_AUTO_WIND_MEDIUM = 2
        const val AC_AUTO_WIND_LARGE = 3

        const val STEERING_HEAT_OFF = 1
        const val STEERING_HEAT_ON = 2

        const val REAR_AC_LOCK_TIME_0S = 1
        const val REAR_AC_LOCK_TIME_5S = 2
        const val REAR_AC_LOCK_TIME_8S = 3
        const val REAR_AC_LOCK_TIME_15S = 4
    }
}
