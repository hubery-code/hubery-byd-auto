package com.hubery.byd.auto.sdk

import android.content.Context
import android.util.Log
import com.hubery.byd.auto.FakeContext
import com.hubery.byd.auto.util.FileLogger
import java.lang.reflect.InvocationTargetException
import java.lang.reflect.Method
import java.util.concurrent.ConcurrentHashMap

/**
 * BYD SDK 反射工具类
 * 比亚迪车机系统类不在标准 Android SDK 中，需通过反射获取
 *
 * 日志策略：所有操作（成功/失败）都记录完整信息，方便车机调试时一次暴露所有问题
 */
object BYDReflectUtil {
    private const val TAG = "BYDReflectUtil"

    private data class MethodKey(
        val clazz: Class<*>,
        val name: String,
        val paramCount: Int,
        val isIntParams: Boolean
    )

    private val methodCache = ConcurrentHashMap<MethodKey, Method>()

    private fun resolveIntMethod(clazz: Class<*>, methodName: String, paramCount: Int): Method {
        val key = MethodKey(clazz, methodName, paramCount, isIntParams = true)
        return methodCache.getOrPut(key) {
            val intType = Int::class.javaPrimitiveType!!
            val paramTypes = Array<Class<*>>(paramCount) { intType }
            clazz.getMethod(methodName, *paramTypes)
        }
    }

    private fun resolveZeroArgMethod(clazz: Class<*>, methodName: String): Method {
        val key = MethodKey(clazz, methodName, paramCount = 0, isIntParams = false)
        return methodCache.getOrPut(key) {
            clazz.getMethod(methodName)
        }
    }

    /**
     * 获取 BYDAutoDevice 实例（通过反射调用 getInstance）
     * 优先尝试传入路径，失败后尝试另一版本路径
     */
    @JvmStatic
    fun getDeviceInstance(context: Context, className: String): Any? {
        FileLogger.i(TAG, "========================================")
        FileLogger.i(TAG, "[getDeviceInstance] Trying class: $className")

        // 先尝试传入的路径
        var instance = tryGetInstance(context, className)
        if (instance != null) {
            FileLogger.i(TAG, "[getDeviceInstance] SUCCESS with path: $className")
            FileLogger.i(TAG, "========================================")
            return instance
        }

        // 路径自动转换：旧版 -> 新版 或 新版 -> 旧版
        var altPath: String? = null
        if (className.startsWith("bydservice.android.hardware.bydauto.")) {
            altPath = className.replace("bydservice.android.hardware.bydauto.", "android.hardware.bydauto.")
        } else if (className.startsWith("android.hardware.bydauto.")) {
            altPath = className.replace("android.hardware.bydauto.", "bydservice.android.hardware.bydauto.")
        }

        if (altPath != null) {
            FileLogger.i(TAG, "[getDeviceInstance] Primary path failed, trying alt: $altPath")
            instance = tryGetInstance(context, altPath)
            if (instance != null) {
                FileLogger.i(TAG, "[getDeviceInstance] SUCCESS with alt path: $altPath")
                FileLogger.i(TAG, "========================================")
                return instance
            }
        }

        FileLogger.e(TAG, "[getDeviceInstance] FAILED for: $className")
        FileLogger.e(TAG, "  Tried paths:")
        FileLogger.e(TAG, "    1. $className -> FAILED")
        if (altPath != null) {
            FileLogger.e(TAG, "    2. $altPath -> FAILED")
        } else {
            FileLogger.e(TAG, "    2. (no alt path, prefix not recognized)")
        }
        FileLogger.e(TAG, "========================================")
        return null
    }

    private fun tryGetInstance(context: Context, className: String): Any? {
        return try {
            FileLogger.d(TAG, "  [tryGetInstance] Class.forName($className) ...")
            val clazz = Class.forName(className)
            FileLogger.d(TAG, "  [tryGetInstance]   -> class loaded OK: ${clazz.name}")

            FileLogger.d(TAG, "  [tryGetInstance] Getting getInstance(Context) static method ...")
            val method: Method = clazz.getDeclaredMethod("getInstance", Context::class.java)
            method.isAccessible = true

            // HACK: Bypass BYD's enforceCallingOrSelfPermission by passing a FakeContext!
            val fakeContext = FakeContext(context)

            FileLogger.d(TAG, "  [tryGetInstance] Invoking getInstance(fakeContext) ...")
            val instance = method.invoke(null, fakeContext)
            FileLogger.d(
                TAG, "  [tryGetInstance]   -> instance=$instance class=${instance?.javaClass?.name ?: "null"}"
            )
            instance
        } catch (e: ClassNotFoundException) {
            FileLogger.d(TAG, "  [tryGetInstance]   -> ClassNotFoundException: ${e.message}")
            null
        } catch (e: Exception) {
            FileLogger.e(
                TAG,
                "  [tryGetInstance]   -> Unexpected ${e.javaClass.simpleName}: ${e.message}",
                e
            )
            null
        }
    }

    /**
     * 调用 int 返回值的 getter 方法（无参数）
     */
    @JvmStatic
    fun callIntMethod(target: Any?, methodName: String): Int {
        if (target == null) {
            FileLogger.w(TAG, "[callIntMethod] target is null, skipping $methodName()")
            return -1
        }
        return try {
            Log.d(TAG, "[callIntMethod] ${target.javaClass.simpleName}.$methodName() ...")
            val result = resolveIntMethod(target.javaClass, methodName, 0).invoke(target) as Int
            Log.d(TAG, "[callIntMethod]   -> result=$result")
            result
        } catch (e: NoSuchMethodException) {
            FileLogger.e(
                TAG,
                "[callIntMethod]   -> NoSuchMethodException: $methodName() not found in ${target.javaClass.name}",
                e
            )
            -1
        } catch (e: InvocationTargetException) {
            FileLogger.e(
                TAG,
                "[callIntMethod]   -> InvocationTargetException: $methodName() threw exception",
                e.cause
            )
            -1
        } catch (e: Exception) {
            FileLogger.e(
                TAG,
                "[callIntMethod]   -> Failed: ${e.javaClass.simpleName}: ${e.message}",
                e
            )
            -1
        }
    }

    /**
     * 调用 int 返回值、带1个 int 参数的方法
     */
    @JvmStatic
    fun callIntMethod(target: Any?, methodName: String, arg1: Int): Int {
        if (target == null) {
            FileLogger.w(TAG, "[callIntMethod] target is null, skipping $methodName(int)")
            return -1
        }
        return try {
            Log.d(TAG, "[callIntMethod] ${target.javaClass.simpleName}.$methodName($arg1) ...")
            val result = resolveIntMethod(target.javaClass, methodName, 1).invoke(target, arg1) as Int
            Log.d(TAG, "[callIntMethod]   -> result=$result")
            result
        } catch (e: NoSuchMethodException) {
            FileLogger.e(
                TAG,
                "[callIntMethod]   -> NoSuchMethodException: $methodName(int) not found in ${target.javaClass.name}",
                e
            )
            -1
        } catch (e: InvocationTargetException) {
            FileLogger.e(
                TAG,
                "[callIntMethod]   -> InvocationTargetException: $methodName() threw exception",
                e.cause
            )
            -1
        } catch (e: Exception) {
            FileLogger.e(
                TAG,
                "[callIntMethod]   -> Failed: ${e.javaClass.simpleName}: ${e.message}",
                e
            )
            -1
        }
    }

    /**
     * 调用 int 返回值、带2个 int 参数的方法
     */
    @JvmStatic
    fun callIntMethod(target: Any?, methodName: String, arg1: Int, arg2: Int): Int {
        if (target == null) {
            FileLogger.w(TAG, "[callIntMethod] target is null, skipping $methodName(int,int)")
            return -1
        }
        return try {
            Log.d(TAG, "[callIntMethod] ${target.javaClass.simpleName}.$methodName($arg1, $arg2) ...")
            val result = resolveIntMethod(target.javaClass, methodName, 2).invoke(target, arg1, arg2) as Int
            Log.d(TAG, "[callIntMethod]   -> result=$result")
            result
        } catch (e: NoSuchMethodException) {
            FileLogger.e(
                TAG,
                "[callIntMethod]   -> NoSuchMethodException: $methodName(int,int) not found in ${target.javaClass.name}",
                e
            )
            -1
        } catch (e: InvocationTargetException) {
            FileLogger.e(
                TAG,
                "[callIntMethod]   -> InvocationTargetException: $methodName() threw exception",
                e.cause
            )
            -1
        } catch (e: Exception) {
            FileLogger.e(
                TAG,
                "[callIntMethod]   -> Failed: ${e.javaClass.simpleName}: ${e.message}",
                e
            )
            -1
        }
    }

    /**
     * 调用 int 返回值、带3个 int 参数的方法
     */
    @JvmStatic
    fun callIntMethod(target: Any?, methodName: String, arg1: Int, arg2: Int, arg3: Int): Int {
        if (target == null) {
            FileLogger.w(TAG, "[callIntMethod] target is null, skipping $methodName(int,int,int)")
            return -1
        }
        return try {
            Log.d(TAG, "[callIntMethod] ${target.javaClass.simpleName}.$methodName($arg1, $arg2, $arg3) ...")
            val result = resolveIntMethod(target.javaClass, methodName, 3).invoke(target, arg1, arg2, arg3) as Int
            Log.d(TAG, "[callIntMethod]   -> result=$result")
            result
        } catch (e: NoSuchMethodException) {
            FileLogger.e(
                TAG,
                "[callIntMethod]   -> NoSuchMethodException: $methodName(int,int,int) not found in ${target.javaClass.name}",
                e
            )
            -1
        } catch (e: InvocationTargetException) {
            FileLogger.e(
                TAG,
                "[callIntMethod]   -> InvocationTargetException: $methodName() threw exception",
                e.cause
            )
            -1
        } catch (e: Exception) {
            FileLogger.e(
                TAG,
                "[callIntMethod]   -> Failed: ${e.javaClass.simpleName}: ${e.message}",
                e
            )
            -1
        }
    }

    /**
     * 调用 int 返回值、带4个 int 参数的方法
     */
    @JvmStatic
    fun callIntMethod(target: Any?, methodName: String, arg1: Int, arg2: Int, arg3: Int, arg4: Int): Int {
        if (target == null) {
            FileLogger.w(TAG, "[callIntMethod] target is null, skipping $methodName(intx4)")
            return -1
        }
        return try {
            Log.d(TAG, "[callIntMethod] ${target.javaClass.simpleName}.$methodName($arg1, $arg2, $arg3, $arg4) ...")
            val result = resolveIntMethod(target.javaClass, methodName, 4).invoke(target, arg1, arg2, arg3, arg4) as Int
            Log.d(TAG, "[callIntMethod]   -> result=$result")
            result
        } catch (e: NoSuchMethodException) {
            FileLogger.e(
                TAG,
                "[callIntMethod]   -> NoSuchMethodException: $methodName(intx4) not found in ${target.javaClass.name}",
                e
            )
            -1
        } catch (e: InvocationTargetException) {
            FileLogger.e(
                TAG,
                "[callIntMethod]   -> InvocationTargetException: $methodName() threw exception",
                e.cause
            )
            -1
        } catch (e: Exception) {
            FileLogger.e(
                TAG,
                "[callIntMethod]   -> Failed: ${e.javaClass.simpleName}: ${e.message}",
                e
            )
            -1
        }
    }

    /**
     * 注册监听器（尝试多个可能的监听器基类路径）
     */
    @JvmStatic
    fun registerListener(target: Any?, listener: Any?) {
        if (target == null) {
            FileLogger.w(TAG, "[registerListener] target is null, skipping")
            return
        }
        val listenerClasses = arrayOf(
            "bydservice.android.hardware.bydauto.ac.AbsBYDAutoAcListener",
            "bydservice.android.hardware.IBYDAutoListener",
            "android.hardware.bydauto.AbsBYDAutoListener",
            "bydservice.android.hardware.bydauto.AbsBYDAutoListener"
        )
        for (listenerClassStr in listenerClasses) {
            try {
                FileLogger.d(TAG, "[registerListener] Trying listener class: $listenerClassStr")
                val lc = Class.forName(listenerClassStr)
                target.javaClass.getMethod("registerListener", lc).invoke(target, listener)
                FileLogger.i(TAG, "[registerListener] SUCCESS via: $listenerClassStr")
                return
            } catch (e: ClassNotFoundException) {
                FileLogger.d(TAG, "[registerListener]   -> Listener class not found: $listenerClassStr")
            } catch (e: NoSuchMethodException) {
                FileLogger.e(TAG, "[registerListener]   -> NoSuchMethodException for registerListener($listenerClassStr)", e)
            } catch (e: InvocationTargetException) {
                FileLogger.e(TAG, "[registerListener]   -> InvocationTargetException", e.cause)
            } catch (e: Exception) {
                FileLogger.e(TAG, "[registerListener]   -> Failed: ${e.message}", e)
            }
        }
        FileLogger.e(TAG, "[registerListener] FAILED on all paths for target=${target.javaClass.name}")
    }

    /**
     * 调用无返回值的无参方法
     */
    @JvmStatic
    fun callVoidMethod(target: Any?, methodName: String) {
        if (target == null) {
            FileLogger.w(TAG, "[callVoidMethod] target is null, skipping $methodName()")
            return
        }
        try {
            Log.d(TAG, "[callVoidMethod] ${target.javaClass.simpleName}.$methodName() ...")
            resolveZeroArgMethod(target.javaClass, methodName).invoke(target)
            Log.d(TAG, "[callVoidMethod]   -> done")
        } catch (e: Exception) {
            FileLogger.e(TAG, "[callVoidMethod]   -> Failed: ${e.javaClass.simpleName}: ${e.message}", e)
        }
    }

    /**
     * 安全调用 Object 返回值的无参方法
     */
    @JvmStatic
    fun callObjectMethod(target: Any?, methodName: String): Any? {
        if (target == null) {
            FileLogger.w(TAG, "[callObjectMethod] target is null, skipping $methodName()")
            return null
        }
        return try {
            Log.d(TAG, "[callObjectMethod] ${target.javaClass.simpleName}.$methodName() ...")
            val result = resolveZeroArgMethod(target.javaClass, methodName).invoke(target)
            Log.d(TAG, "[callObjectMethod]   -> result=$result")
            result
        } catch (e: Exception) {
            FileLogger.e(TAG, "[callObjectMethod]   -> Failed: ${e.javaClass.simpleName}: ${e.message}", e)
            null
        }
    }

    /**
     * 诊断辅助：尝试直接 Class.forName，不调用 getInstance，只检查类是否存在
     */
    @JvmStatic
    fun checkClassExists(className: String): String {
        return try {
            val clazz = Class.forName(className)
            "EXISTS:${clazz.name}"
        } catch (e: ClassNotFoundException) {
            "NOT_FOUND"
        } catch (e: Exception) {
            "ERROR:${e.javaClass.simpleName}:${e.message}"
        }
    }
}
