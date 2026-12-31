package com.hubery.byd.auto.util

import android.content.Context
import android.os.Build
import android.util.Log
import com.hubery.byd.auto.adb.ReflectionHelper

object HiddenApiCompat {
    private const val TAG = "HiddenApiCompat"

    @Volatile
    private var attempted = false

    @Volatile
    private var lastResult: Int = Int.MIN_VALUE

    @Volatile
    private var lastStrategy: String = "not_initialized"

    @Volatile
    private var lastError: String? = null

    @JvmStatic
    fun ensureInitialized(context: Context) {
        if (attempted) return
        synchronized(this) {
            if (attempted) return
            attempted = true

            if (Build.VERSION.SDK_INT < Build.VERSION_CODES.P) {
                lastResult = 0
                lastStrategy = "not_required"
                lastError = null
                FileLogger.i(TAG, "Hidden API exemption not required (sdk=${Build.VERSION.SDK_INT})")
                return
            }

            // 13/18 控制器会限制反射访问 BYD 隐藏接口，必须在任何 SDK 类加载前通过双重反射豁免。
            val metaError = exemptViaVmruntimeMetaReflection()
            if (metaError == null) {
                lastResult = 0
                lastStrategy = "meta_reflection"
                lastError = null
                FileLogger.i(TAG, "Hidden API exemption result=0 strategy=meta_reflection")
                return
            }

            val safeContext = context.applicationContext ?: context
            var fallbackError: String? = null
            val fallbackResult = try {
                ReflectionHelper.unseal(safeContext)
            } catch (error: Throwable) {
                fallbackError = "${error.javaClass.simpleName}: ${error.message}"
                Log.e(TAG, "Failed to exempt hidden APIs via ReflectionHelper", error)
                -1
            }

            lastResult = fallbackResult
            lastStrategy = "reflection_helper"
            lastError = listOfNotNull("meta=$metaError", fallbackError?.let { "fallback=$it" }).joinToString("; ")
            Log.i(TAG, "Hidden API exemption result=$lastResult strategy=$lastStrategy error=$lastError")
            FileLogger.i(TAG, "Hidden API exemption result=$lastResult strategy=$lastStrategy error=$lastError")
        }
    }

    /**
     * 在 FileLogger 初始化后补记启动期豁免结果，便于诊断日志定位 13/18 控制器问题。
     */
    @JvmStatic
    fun logStatus() {
        val errorSuffix = lastError?.let { " error=$it" } ?: ""
        val message = "Hidden API status sdk=${Build.VERSION.SDK_INT} result=$lastResult strategy=$lastStrategy$errorSuffix"
        if (lastResult == 0) {
            FileLogger.i(TAG, message)
        } else {
            FileLogger.w(TAG, message)
        }
    }

    private fun exemptViaVmruntimeMetaReflection(): String? {
        return try {
            val forName = Class::class.java.getDeclaredMethod("forName", String::class.java)
            val getDeclaredMethod = Class::class.java.getDeclaredMethod(
                "getDeclaredMethod",
                String::class.java,
                arrayOf<Class<*>>().javaClass
            )
            val vmRuntimeClass = forName.invoke(null, "dalvik.system.VMRuntime") as Class<*>
            val getRuntime = getDeclaredMethod.invoke(vmRuntimeClass, "getRuntime", null) as java.lang.reflect.Method
            val setHiddenApiExemptions = getDeclaredMethod.invoke(
                vmRuntimeClass,
                "setHiddenApiExemptions",
                arrayOf<Class<*>>(Array<String>::class.java)
            ) as java.lang.reflect.Method
            val runtime = getRuntime.invoke(null)
            setHiddenApiExemptions.invoke(runtime, arrayOf("L"))
            null
        } catch (error: Throwable) {
            val cause = generateSequence(error) { it.cause }.lastOrNull() ?: error
            "${cause.javaClass.simpleName}: ${cause.message}"
        }
    }
}
