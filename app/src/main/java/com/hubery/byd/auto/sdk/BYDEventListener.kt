package com.hubery.byd.auto.sdk

import android.content.Context
import android.util.Log
import java.lang.reflect.InvocationHandler
import java.lang.reflect.Method
import java.lang.reflect.Proxy
import java.util.concurrent.ConcurrentHashMap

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

            val accessors = accessorsFor(ec)
            val deviceType = invokeIntGetter(accessors.deviceType, event)
            val eventType = invokeIntGetter(accessors.eventType, event)
            val value = invokeIntGetter(accessors.value, event)
            val doubleValue = invokeDblGetter(accessors.doubleValue, event)
            val bufData = invokeBufGetter(accessors.bufferData, event)
            val data = invokeObjGetter(accessors.data, event)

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

        private data class EventAccessors(
            val deviceType: Method?,
            val eventType: Method?,
            val value: Method?,
            val doubleValue: Method?,
            val bufferData: Method?,
            val data: Method?
        )

        private val eventAccessors = ConcurrentHashMap<Class<*>, EventAccessors>()

        private fun accessorsFor(clazz: Class<*>): EventAccessors {
            eventAccessors[clazz]?.let { return it }
            val created = EventAccessors(
                deviceType = findGetter(clazz, "getDeviceType"),
                eventType = findGetter(clazz, "getEventType"),
                value = findGetter(clazz, "getValue"),
                doubleValue = findGetter(clazz, "getDoubleValue"),
                bufferData = findGetter(clazz, "getBufferData"),
                data = findGetter(clazz, "getData")
            )
            return eventAccessors.putIfAbsent(clazz, created) ?: created
        }

        private fun findGetter(clazz: Class<*>, name: String): Method? {
            return try {
                clazz.getMethod(name)
            } catch (_: NoSuchMethodException) {
                null
            }
        }

        private fun invokeIntGetter(method: Method?, obj: Any): Int {
            return try {
                val value = method?.invoke(obj)
                if (value is Int) value else -1
            } catch (_: Exception) {
                -1
            }
        }

        private fun invokeDblGetter(method: Method?, obj: Any): Double {
            return try {
                val value = method?.invoke(obj)
                if (value is Double) value else 0.0
            } catch (_: Exception) {
                0.0
            }
        }

        private fun invokeBufGetter(method: Method?, obj: Any): ByteArray? {
            return try {
                method?.invoke(obj) as? ByteArray
            } catch (_: Exception) {
                null
            }
        }

        private fun invokeObjGetter(method: Method?, obj: Any): Any? {
            return try {
                method?.invoke(obj)
            } catch (_: Exception) {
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
