package com.hubery.byd.auto.sdk

import android.content.Context
import android.util.Log
import java.lang.reflect.InvocationHandler
import java.lang.reflect.Method
import java.lang.reflect.Proxy

/**
 * 基于动态代理的 BYD SDK 事件监听器
 */
class BYDEventListener(private val callback: OnBYDEventCallback?) : InvocationHandler {

    interface OnBYDEventCallback {
        fun onDataChanged(
            deviceType: Int,
            eventType: Int,
            value: Int,
            doubleValue: Double,
            bufData: ByteArray?,
            data: Any?
        )

        fun onError(code: Int, msg: String)
    }

    override fun invoke(proxy: Any, method: Method, args: Array<out Any>?): Any? {
        val methodName = method.name
        try {
            when (methodName) {
                "onDataChanged" -> handleOnDataChanged(args)
                "onError" -> handleOnError(args)
                "onDataEventChanged" -> {
                    // 暂不处理，忽略即可
                }
                "hashCode" -> return System.identityHashCode(proxy)
                "equals" -> return proxy === args?.get(0)
                "toString" -> return "BYDEventListener@${Integer.toHexString(System.identityHashCode(proxy))}"
                else -> Log.d(TAG, "invoke: unhandled method $methodName")
            }
        } catch (e: Exception) {
            Log.e(TAG, "invoke error in $methodName", e)
        }
        return null
    }

    private fun handleOnDataChanged(args: Array<out Any>?) {
        if (callback == null || args.isNullOrEmpty() || args[0] == null) return
        try {
            val event = args[0]
            val ec = event.javaClass

            val deviceType = invokeIntGetter(ec, event, "getDeviceType")
            val eventType = invokeIntGetter(ec, event, "getEventType")
            val value = invokeIntGetter(ec, event, "getValue")
            val doubleValue = invokeDblGetter(ec, event, "getDoubleValue")
            val bufData = invokeBufGetter(ec, event, "getBufferData")
            val data = invokeObjGetter(ec, event, "getData")

            callback.onDataChanged(deviceType, eventType, value, doubleValue, bufData, data)
        } catch (e: Exception) {
            Log.e(TAG, "handleOnDataChanged error", e)
        }
    }

    private fun handleOnError(args: Array<out Any>?) {
        if (callback == null || args == null || args.size < 2) return
        try {
            val code = args[0] as Int
            val msg = args[1] as String
            callback.onError(code, msg)
        } catch (e: Exception) {
            Log.e(TAG, "handleOnError error", e)
        }
    }

    companion object {
        private const val TAG = "BYDEventListener"

        private fun invokeIntGetter(clazz: Class<*>, obj: Any, name: String): Int {
            return try {
                val r = clazz.getMethod(name).invoke(obj)
                if (r is Int) r else -1
            } catch (e: Exception) {
                Log.w(TAG, "invokeIntGetter $name failed: ${e.message}")
                -1
            }
        }

        private fun invokeDblGetter(clazz: Class<*>, obj: Any, name: String): Double {
            return try {
                val r = clazz.getMethod(name).invoke(obj)
                if (r is Double) r else 0.0
            } catch (e: Exception) {
                Log.w(TAG, "invokeDblGetter $name failed: ${e.message}")
                0.0
            }
        }

        private fun invokeBufGetter(clazz: Class<*>, obj: Any, name: String): ByteArray? {
            return try {
                val r = clazz.getMethod(name).invoke(obj)
                if (r is ByteArray) r else null
            } catch (e: Exception) {
                null
            }
        }

        private fun invokeObjGetter(clazz: Class<*>, obj: Any, name: String): Any? {
            return try {
                clazz.getMethod(name).invoke(obj)
            } catch (e: Exception) {
                null
            }
        }

        @JvmStatic
        fun createProxy(
            context: Context,
            listenerClassName: String,
            callback: OnBYDEventCallback
        ): Any? {
            return try {
                val cl = context.javaClass.classLoader
                val listenerClass = Class.forName(listenerClassName, true, cl)
                if (!listenerClass.isInterface) {
                    Log.w(TAG, "createProxy: $listenerClassName is not an interface, trying as interface anyway")
                }
                Proxy.newProxyInstance(
                    cl,
                    arrayOf(listenerClass),
                    BYDEventListener(callback)
                )
            } catch (e: ClassNotFoundException) {
                Log.d(TAG, "createProxy: class not found: $listenerClassName")
                null
            } catch (e: Exception) {
                Log.e(TAG, "createProxy failed for $listenerClassName", e)
                null
            }
        }
    }
}
