package com.hubery.byd.auto.sdk

import android.content.Context
import com.hubery.byd.auto.util.FileLogger

/**
 * BYD 引擎设备封装 (包含模拟音)
 * 对应 bydservice.android.hardware.bydauto.engine.BYDAutoEngineDevice
 */
class BYDAutoEngineDevice(context: Context) {

    private val appContext = context.applicationContext
    private val mDevice: Any? = BYDReflectUtil.getDeviceInstance(context, CLASS_NAME)
    val isAvailable: Boolean
        get() = mDevice != null || BYDAutoManagerCompat.isAvailable(appContext)

    init {
        FileLogger.d(TAG, "BYDAutoEngineDevice available=$isAvailable")
    }

    private fun callWithFallback(method: String, vararg args: Int, fallback: () -> Int): Int {
        mDevice?.let {
            val result = BYDReflectUtil.callIntMethod(it, method, *args)
            if (result >= 0) return result
        }
        return fallback()
    }

    // ==================== 引擎模拟音 ====================

    /**
     * 获取引擎模拟音状态
     * @return 0=关, 1=开, -1=不可用
     */
    fun getEngineVoiceSimulatorState(): Int {
        return callWithFallback("getEngineVoiceSimulatorState") {
            BYDAutoManagerCompat.getInt(appContext, BYDAutoManagerCompat.DEVICE_ENGINE, "ENGINE_VOICE_SIMULATOR_STATE", 1223688202)
        }
    }

    /**
     * 设置引擎模拟音状态
     * @param state 0=关, 1=开
     * @return 执行结果 0 为成功
     */
    fun setEngineVoiceSimulatorState(state: Int): Int {
        return callWithFallback("setEngineVoiceSimulatorState", state) {
            BYDAutoManagerCompat.setInt(appContext, BYDAutoManagerCompat.DEVICE_ENGINE, "ENGINE_VOICE_SIMULATOR_STATE_SET", BYDAutoManagerCompat.ENGINE_VOICE_SIMULATOR_STATE_SET, state)
        }
    }
    
    /**
     * 获取引擎模拟音音源
     */
    fun getEngineSimulatorVoiceSource(): Int {
        return callWithFallback("getEngineSimulatorVoiceSource") {
            BYDAutoManagerCompat.getInt(appContext, BYDAutoManagerCompat.DEVICE_ENGINE, "ENGINE_SIMULATOR_SOURCE_TYPE", 1223688208)
        }
    }

    /**
     * 设置引擎模拟音音源
     * @param source 1, 2, 3 等
     */
    fun setEngineSimulatorVoiceSource(source: Int): Int {
        return callWithFallback("setEngineSimulatorVoiceSource", source) {
            BYDAutoManagerCompat.setInt(appContext, BYDAutoManagerCompat.DEVICE_ENGINE, "ENGINE_SIMULATOR_SOURCE_TYPE_SET", BYDAutoManagerCompat.ENGINE_SIMULATOR_SOURCE_TYPE_SET, source)
        }
    }

    companion object {
        private const val TAG = "BYDAutoEngineDevice"
        private const val CLASS_NAME = "bydservice.android.hardware.bydauto.engine.BYDAutoEngineDevice"

        const val ENGINE_VOICE_SIMULATOR_OFF = 0
        const val ENGINE_VOICE_SIMULATOR_ON = 1
        
        const val ENGINE_SIMULATOR_VOICE_SOURCE_1 = 1
        const val ENGINE_SIMULATOR_VOICE_SOURCE_2 = 2
        const val ENGINE_SIMULATOR_VOICE_SOURCE_3 = 3
    }
}
