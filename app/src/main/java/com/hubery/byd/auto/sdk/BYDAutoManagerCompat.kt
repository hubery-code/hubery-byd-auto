package com.hubery.byd.auto.sdk

import android.content.Context
import com.hubery.byd.auto.FakeContext
import com.hubery.byd.auto.util.FileLogger
import com.hubery.byd.auto.util.HiddenApiCompat
import java.lang.reflect.Method
import java.util.concurrent.ConcurrentHashMap

/**
 * 部分 DiLink 控制器只暴露底层 BYDAutoManager，或高层 Device 方法缺失。
 * 这里保留一层 feature-id 直通回退，避免把接口差异误判为车辆硬件不支持。
 */
object BYDAutoManagerCompat {
    private const val TAG = "BYDAutoManagerCompat"
    private const val SDK_ERROR_THRESHOLD = -2147482000

    const val DEVICE_AC = 1000
    const val DEVICE_BODYWORK = 1001
    const val DEVICE_LIGHT = 1004
    const val DEVICE_INSTRUMENT = 1007
    const val DEVICE_PM2P5 = 1008
    const val DEVICE_CHARGING = 1009
    const val DEVICE_ENGINE = 1012
    const val DEVICE_STATISTIC = 1014
    const val DEVICE_TYRE = 1016
    const val DEVICE_SETTING = 1023
    const val DEVICE_DOORLOCK = 1041
    const val DEVICE_SENSOR = 1043

    private data class MethodKey(val clazz: Class<*>, val name: String, val signature: String)
    private data class FeatureKey(val clazz: Class<*>, val name: String)

    private val methods = ConcurrentHashMap<MethodKey, Method>()
    private val missingMethods = ConcurrentHashMap.newKeySet<MethodKey>()
    private val featureIds = ConcurrentHashMap<FeatureKey, Int>()
    private val missingFeatures = ConcurrentHashMap.newKeySet<FeatureKey>()
    private val featureClasses = ConcurrentHashMap<String, Class<*>>()
    private val reportedFailures = ConcurrentHashMap.newKeySet<String>()

    @Volatile
    private var cachedManager: Any? = null

    @Volatile
    private var managerResolved = false

    @Volatile
    private var managerUnavailableLogged = false

    internal fun isSdkErrorCode(value: Int): Boolean = value <= SDK_ERROR_THRESHOLD

    internal fun resetCacheForTest() {
        cachedManager = null
        managerResolved = false
        managerUnavailableLogged = false
        methods.clear()
        missingMethods.clear()
        featureIds.clear()
        missingFeatures.clear()
        featureClasses.clear()
        reportedFailures.clear()
    }

    fun isAvailable(context: Context): Boolean = getManager(context) != null

    internal fun resolveFeatureId(name: String, fallbackId: Int = 0): Int {
        return featureId(name, fallbackId)
    }

    fun getInt(context: Context, deviceType: Int, featureName: String, fallbackId: Int): Int {
        val manager = getManager(context) ?: return -1
        return getIntWithId(manager, deviceType, featureId(featureName, fallbackId))
    }

    internal fun getIntWithId(manager: Any, deviceType: Int, id: Int): Int {
        if (id == 0) return -1
        return (invoke(manager, "getInt", deviceType, id) as? Number)?.toInt() ?: -1
    }

    fun setInt(
        context: Context,
        deviceType: Int,
        featureName: String,
        fallbackId: Int,
        value: Int
    ): Int {
        val manager = getManager(context) ?: return -1
        return setIntWithId(manager, deviceType, featureId(featureName, fallbackId), value)
    }

    internal fun setIntWithId(manager: Any, deviceType: Int, id: Int, value: Int): Int {
        if (id == 0) return -1
        return invokeSetter(manager, "setInt", deviceType, id, value)
    }

    fun getDouble(context: Context, deviceType: Int, featureName: String, fallbackId: Int): Double {
        val manager = getManager(context) ?: return Double.NaN
        val id = featureId(featureName, fallbackId)
        if (id == 0) return Double.NaN
        val result = invoke(manager, "getDouble", deviceType, id)
        return (result as? Number)?.toDouble() ?: Double.NaN
    }

    fun setDouble(
        context: Context,
        deviceType: Int,
        featureName: String,
        fallbackId: Int,
        value: Double
    ): Int {
        val manager = getManager(context) ?: return -1
        val id = featureId(featureName, fallbackId)
        if (id == 0) return -1
        return invokeSetter(manager, "setDouble", deviceType, id, value)
    }

    fun getIntArray(
        context: Context,
        deviceType: Int,
        featureNames: List<String>,
        fallbackIds: IntArray
    ): IntArray? {
        val manager = getManager(context) ?: return null
        val ids = IntArray(featureNames.size) { index ->
            val id = featureId(featureNames[index], fallbackIds[index])
            if (id == 0) return null
            id
        }
        return invoke(manager, "getIntArray", deviceType, ids) as? IntArray
    }

    fun setIntArray(
        context: Context,
        deviceType: Int,
        featureNames: List<String>,
        fallbackIds: IntArray,
        values: IntArray
    ): Int {
        val manager = getManager(context) ?: return -1
        val ids = IntArray(featureNames.size) { index ->
            val id = featureId(featureNames[index], fallbackIds[index])
            if (id == 0) return -1
            id
        }
        return invokeSetter(manager, "setIntArray", deviceType, ids, values)
    }

    private fun resolveMethod(clazz: Class<*>, methodName: String, args: Array<out Any?>): Method? {
        val signature = args.joinToString(",") { it?.javaClass?.name ?: "null" }
        val key = MethodKey(clazz, methodName, signature)
        methods[key]?.let { return it }
        if (missingMethods.contains(key)) return null

        val method = BYDReflectUtil.findMethod(clazz, methodName, args)
        if (method != null) {
            methods.putIfAbsent(key, method)
            return method
        }
        missingMethods.add(key)
        return null
    }

    internal fun invokeSetter(target: Any, methodName: String, vararg args: Any?): Int {
        val clazz = if (target is Class<*>) target else target.javaClass
        val method = resolveMethod(clazz, methodName, args) ?: return -1
        return try {
            when (val result = method.invoke(if (target is Class<*>) null else target, *args)) {
                is Number -> result.toInt()
                is Boolean -> if (result) 0 else -1
                null -> 0
                else -> -1
            }
        } catch (error: Throwable) {
            reportFailure(method, error)
            -1
        }
    }

    internal fun invoke(target: Any, methodName: String, vararg args: Any?): Any? {
        val clazz = if (target is Class<*>) target else target.javaClass
        val method = resolveMethod(clazz, methodName, args) ?: return null
        return try {
            method.invoke(if (target is Class<*>) null else target, *args)
        } catch (error: Throwable) {
            reportFailure(method, error)
            null
        }
    }

    private fun reportFailure(method: Method, error: Throwable) {
        val cause = generateSequence(error) { it.cause }.lastOrNull() ?: error
        if (cause is SecurityException) {
            BYDPermissionState.markDenied("${method.declaringClass.name}.${method.name}")
            return
        }
        val key = "${method.declaringClass.name}.${method.name}:${cause.javaClass.simpleName}"
        if (reportedFailures.add(key)) {
            FileLogger.e(TAG, "BYDAutoManager call failed: $key", cause)
        }
    }

    private fun getManager(context: Context): Any? {
        if (managerResolved) return cachedManager
        synchronized(this) {
            if (managerResolved) return cachedManager
            HiddenApiCompat.ensureInitialized(context)
            val resolved = resolveManager(context)
            cachedManager = resolved
            managerResolved = true
            return resolved
        }
    }

    private fun resolveManager(context: Context): Any? {
        val safeContext = context.applicationContext ?: context
        runCatching { safeContext.getSystemService("auto") }.getOrNull()?.let { return it }
        for (className in arrayOf("android.hardware.BYDAutoManager", "bydservice.android.hardware.BYDAutoManager")) {
            val clazz = runCatching { Class.forName(className) }.getOrNull() ?: continue
            // 1. 部分固件暴露 getInstance(Context)
            runCatching {
                val method = clazz.getDeclaredMethod("getInstance", Context::class.java).apply {
                    isAccessible = true
                }
                method.invoke(null, FakeContext(safeContext))
            }.getOrNull()?.let { return it }
            // 2. 复用已初始化的静态 mInstance 字段
            runCatching {
                val field = clazz.getDeclaredField("mInstance").apply { isAccessible = true }
                field.get(null)
            }.getOrNull()?.let { return it }
            // 3. 回退到 BYDAutoManager(Context) 构造函数
            runCatching {
                val ctor = clazz.getDeclaredConstructor(Context::class.java).apply {
                    isAccessible = true
                }
                ctor.newInstance(FakeContext(safeContext))
            }.getOrNull()?.let { return it }
        }
        if (!managerUnavailableLogged) {
            managerUnavailableLogged = true
            FileLogger.w(TAG, "BYDAutoManager service unavailable")
        }
        return null
    }

    private fun featureId(name: String, fallback: Int): Int {
        for (className in arrayOf(
            "android.hardware.bydauto.BYDAutoFeatureIds",
            "bydservice.android.hardware.bydauto.BYDAutoFeatureIds"
        )) {
            val clazz = featureClasses[className] ?: runCatching { Class.forName(className) }
                .getOrNull()
                ?.also { featureClasses[className] = it }
                ?: continue
            val key = FeatureKey(clazz, name)
            featureIds[key]?.let { return it }
            if (missingFeatures.contains(key)) continue
            val value = runCatching { clazz.getField(name).getInt(null) }.getOrNull()
            if (value != null && value != 0) {
                featureIds[key] = value
                return value
            }
            missingFeatures.add(key)
        }
        return fallback
    }

    // 常用 feature id 兜底常量。
    const val AC_POWER_STATE_SET = 501219364
    const val AC_REAR_POWER_STATE = 1218445324
    const val AC_REAR_POWER_STATE_SET = 1337982988
    const val AC_CTRL_MODE_SET = 501219352
    const val AC_CTRL_SOURCE_SET = 501219349
    const val AC_CYCLE_MODE_SET = 501219355
    const val AC_WIND_MODE_SET = 501219336
    const val AC_WIND_LEVEL_SET = 501219340
    const val AC_TEMPERATURE_UNIT_SET = 501219392
    const val AC_TEMP_MAIN_SET = 501219368
    const val AC_TEMP_DEPUTY_SET = 501219376
    const val AC_TEMP_REAR = 1218445328
    const val AC_TEMP_REAR_SET = 501219384
    const val AC_TEMPCTRL_SEPARATE_STATE_SET = 501219346
    const val AC_VENTILATION_STATE_SET = 501219394
    const val AC_DEFROST_FRONT_STATE_SET = 501219362
    const val AC_DEFROST_REAR_STATE_SET = 501219357
    const val AC_COMPRESSOR_MODE_SET = 501219344
    const val AC_MAX_COOLING_STATE_SET = 1337983004
    const val AC_REAR_CTRL_MODE = 1218445326
    const val AC_REAR_CTRL_MODE_SET = 1337982990
    const val AC_REAR_WIND_LEVEL = 1218445320
    const val AC_REAR_WIND_LEVEL_SET = 1337982984
    const val AC_REAR_WIND_MODE = 1218445336
    const val AC_REAR_WIND_MODE_SET = 1337983000
    const val AC_REAR_MAX_WIND_LEVEL = 1127219220
    const val AC_REAR_LOCK_STATE_SET = 1337983006
    const val AC_REAR_PANEL_LOCK = 1058013193
    const val AC_REAR_PANEL_LOCK_SET = 1337983020
    const val AC_QUICK_CLEAN_AIR = 1033895944
    const val AC_QUICK_CLEAN_AIR_SET = 1330642960
    const val AC_AUTO_CLEAN_AIR = 1301291046
    const val AC_AUTO_CLEAN_AIR_SET = 1337982992

    const val BODYWORK_LF_WINDOW_CTRL_SET = 1125122104
    const val BODYWORK_RF_WINDOW_CTRL_SET = 1125122107
    const val BODYWORK_LR_WINDOW_CTRL_SET = 1125122112
    const val BODYWORK_RR_WINDOW_CTRL_SET = 1125122115
    const val BODYWORK_MOON_ROOF_CTL_SET = 1125122056
    const val BODYWORK_SUNSHADE_PANEL_CTL_SET = 1125122060
    const val BODYWORK_MOON_ROOF_OPEN_PERCENT_SET = 1330642976
    const val BODYWORK_SUNSHADE_PANEL_PERCENT_SET = 1330642984

    const val SET_DRIVER_SEAT_HEATING_STATE_SET = 1125122068
    const val SET_PASSENGER_SEAT_HEATING_STATE_SET = 1125122076
    const val SET_REAR_LEFT_SEAT_HEATING_STATE_SET = 1125122091
    const val SET_REAR_RIGHT_SEAT_HEATING_STATE_SET = 1125122099
    const val SET_DRIVER_SEAT_VENTILATING_STATE_SET = 1125122064
    const val SET_PASSENGER_SEAT_VENTILATING_STATE_SET = 1125122072
    const val SET_REAR_LEFT_SEAT_VENTILATING_STATE_SET = 1125122088
    const val SET_REAR_RIGHT_SEAT_VENTILATING_STATE_SET = 1125122096
    const val SET_STEERING_WHEEL_HEAT_STATE_SET = 944767029
    const val SET_DR_ENERGY_FB_SET = 1311768613
    const val SET_DR_SOC_TARGET_SET = 1311768632
    const val SET_PAD_ROTATION_SET = 1330643005
    const val SET_INSIDE_LIGHT_STATE_SET = 1330643002
    const val SET_VOICE_CTRL_BACK_DOOR_SET = 1125122080
    const val SET_DOOR_LOCK_SET = 1967
    const val SET_CAR_DOOR_LOCK_SET = 515647

    const val CHARGING_SOC_SAVE_SWITCH = 1186988086
    const val CHARGING_SOC_SAVE_SWITCH_SET = 782237704
    const val CHARGING_WIRELESS_CHARGING_SWITCH = 1105199120
    const val CHARGING_WIRELESS_CHARGING_SWITCH_SET = 1312817218

    const val INSTRUMENT_BACKLIGHT_BRIGHTNESS_SET = 1043333144

    const val LIGHT_DAY_RUNNING_LIGHT_AUTO_STATE = 985661476
    const val LIGHT_DAY_RUNNING_LIGHT_AUTO_STATE_SET = 1125122118
    const val ENGINE_VOICE_SIMULATOR_STATE_SET = 1043333152
    const val ENGINE_SIMULATOR_SOURCE_TYPE_SET = 1043333176

    const val TYRE_PRESSURE_VALUE_LEFT_FRONT = -1728052956
    const val TYRE_PRESSURE_VALUE_RIGHT_FRONT = -1728052952
    const val TYRE_PRESSURE_VALUE_LEFT_REAR = -1728052948
    const val TYRE_PRESSURE_VALUE_RIGHT_REAR = -1728052944

    const val PM2P5_VALUE_IN = 1331691536
    const val PM2P5_VALUE_OUT = 1331691548
    const val PM2P5_ONLINE_STATE = 1331691520
}
