package com.hubery.byd.auto.sdk

import android.content.Context
import com.hubery.byd.auto.FakeContext
import com.hubery.byd.auto.util.FileLogger
import com.hubery.byd.auto.util.HiddenApiCompat
import java.lang.reflect.Method
import java.util.concurrent.ConcurrentHashMap

/**
 * BYD SDK 反射工具类。
 *
 * 热路径只做一次 Map 查找，不为每次调用构造缓存键或日志字符串；缺失方法按类缓存，
 * 避免不同 DiLink 版本反复抛出相同异常。
 */
object BYDReflectUtil {
    private const val TAG = "BYDReflectUtil"

    private data class MethodKey(
        val clazz: Class<*>,
        val name: String,
        val paramCount: Int
    )

    private class MethodCache {
        val zeroArg = ConcurrentHashMap<String, Method>()
        val int1 = ConcurrentHashMap<String, Method>()
        val int2 = ConcurrentHashMap<String, Method>()
        val int3 = ConcurrentHashMap<String, Method>()
        val int4 = ConcurrentHashMap<String, Method>()
    }

    private val methodCaches = ConcurrentHashMap<Class<*>, MethodCache>()
    private val varargMethodCache = ConcurrentHashMap<MethodKey, Method>()
    private val missingMethods = ConcurrentHashMap.newKeySet<MethodKey>()
    private val listenerClasses = ConcurrentHashMap<String, Class<*>>()
    private val missingListenerClasses = ConcurrentHashMap.newKeySet<String>()
    private val listenerMethods = ConcurrentHashMap<Class<*>, ConcurrentHashMap<Class<*>, Method>>()
    private val reportedMethodFailures = ConcurrentHashMap.newKeySet<Method>()
    private val reportedDeviceFailures = ConcurrentHashMap.newKeySet<String>()

    private val listenerClassNames = arrayOf(
        "android.hardware.bydauto.ac.AbsBYDAutoAcListener",
        "android.hardware.IBYDAutoListener",
        "android.hardware.bydauto.AbsBYDAutoListener",
        "bydservice.android.hardware.bydauto.ac.AbsBYDAutoAcListener",
        "bydservice.android.hardware.IBYDAutoListener",
        "bydservice.android.hardware.bydauto.AbsBYDAutoListener"
    )

    private fun cacheFor(clazz: Class<*>): MethodCache {
        methodCaches[clazz]?.let { return it }
        val created = MethodCache()
        return methodCaches.putIfAbsent(clazz, created) ?: created
    }

    private fun methodsFor(cache: MethodCache, paramCount: Int): ConcurrentHashMap<String, Method> {
        return when (paramCount) {
            0 -> cache.zeroArg
            1 -> cache.int1
            2 -> cache.int2
            3 -> cache.int3
            4 -> cache.int4
            else -> error("Unsupported BYD method arity: $paramCount")
        }
    }

    private fun resolveMethod(clazz: Class<*>, methodName: String, paramCount: Int): Method? {
        val cache = cacheFor(clazz)
        val methods = methodsFor(cache, paramCount)
        methods[methodName]?.let { return it }

        synchronized(cache) {
            methods[methodName]?.let { return it }
            val key = MethodKey(clazz, methodName, paramCount)
            if (missingMethods.contains(key)) return null

            return try {
                val method = if (paramCount == 0) {
                    clazz.getMethod(methodName)
                } else {
                    val intType = Int::class.javaPrimitiveType!!
                    val paramTypes = Array(paramCount) { intType }
                    clazz.getMethod(methodName, *paramTypes)
                }
                methods.putIfAbsent(methodName, method) ?: method
            } catch (_: NoSuchMethodException) {
                missingMethods.add(key)
                FileLogger.e(
                    TAG,
                    "Method not found: ${clazz.name}.$methodName(int x $paramCount)"
                )
                null
            } catch (error: Exception) {
                missingMethods.add(key)
                FileLogger.e(
                    TAG,
                    "Method lookup failed: ${clazz.name}.$methodName(int x $paramCount)",
                    error
                )
                null
            }
        }
    }

    internal fun deviceClassCandidates(className: String): List<String> {
        val alternatePath = when {
            className.startsWith("bydservice.android.hardware.bydauto.") ->
                className.replace("bydservice.android.hardware.bydauto.", "android.hardware.bydauto.")
            className.startsWith("android.hardware.bydauto.") ->
                className.replace("android.hardware.bydauto.", "bydservice.android.hardware.bydauto.")
            else -> null
        }

        // 优先使用系统 android.hardware 路径，旧包名仅作为回退。
        return if (className.startsWith("bydservice.android.hardware.bydauto.") && alternatePath != null) {
            listOf(alternatePath, className)
        } else {
            listOfNotNull(className, alternatePath)
        }
    }

    internal fun findMethod(
        clazz: Class<*>,
        methodName: String,
        args: Array<out Any?>
    ): Method? {
        val candidates = clazz.methods.filter { it.name == methodName && it.parameterCount == args.size }
        candidates.firstOrNull { methodAccepts(it, args, exact = true) }?.let { return it }
        candidates.firstOrNull { methodAccepts(it, args, exact = false) }?.let { return it }
        return null
    }

    private fun methodAccepts(method: Method, args: Array<out Any?>, exact: Boolean): Boolean {
        val parameterTypes = method.parameterTypes
        for (index in args.indices) {
            val argument = args[index]
            val parameter = parameterTypes[index]
            if (argument == null) {
                if (parameter.isPrimitive) return false
                continue
            }
            val boxed = when (parameter) {
                Integer.TYPE -> Integer::class.java
                java.lang.Long.TYPE -> java.lang.Long::class.java
                java.lang.Boolean.TYPE -> java.lang.Boolean::class.java
                java.lang.Double.TYPE -> java.lang.Double::class.java
                java.lang.Float.TYPE -> java.lang.Float::class.java
                java.lang.Short.TYPE -> java.lang.Short::class.java
                java.lang.Byte.TYPE -> java.lang.Byte::class.java
                Character.TYPE -> Character::class.java
                else -> parameter
            }
            if (exact) {
                if (boxed != argument.javaClass && parameter != argument.javaClass) return false
            } else if (!boxed.isInstance(argument)) {
                return false
            }
        }
        return true
    }

    /** 获取 BYDAutoDevice 实例，优先系统包名并在新旧包名之间回退。 */
    @JvmStatic
    fun getDeviceInstance(context: Context, className: String): Any? {
        HiddenApiCompat.ensureInitialized(context)
        val attemptedPaths = deviceClassCandidates(className)
        for (path in attemptedPaths) {
            tryGetInstance(context, path)?.let { instance ->
                FileLogger.i(TAG, "BYD device ready via $path")
                return instance
            }
        }

        val failureKey = "unavailable:${attemptedPaths.joinToString()}"
        if (reportedDeviceFailures.add(failureKey)) {
            FileLogger.e(TAG, "BYD device unavailable; attempted=${attemptedPaths.joinToString()}")
        }
        return null
    }

    private fun tryGetInstance(context: Context, className: String): Any? {
        return try {
            val clazz = Class.forName(className)
            val method = clazz.getDeclaredMethod("getInstance", Context::class.java)
            method.isAccessible = true
            method.invoke(null, FakeContext(context))
        } catch (_: ClassNotFoundException) {
            null
        } catch (error: LinkageError) {
            val failureKey = "$className:${error.javaClass.simpleName}"
            if (reportedDeviceFailures.add(failureKey)) {
                FileLogger.e(TAG, "Failed to link BYD device class $className", error)
            }
            null
        } catch (error: Exception) {
            val cause = rootCause(error)
            if (cause is SecurityException) {
                BYDPermissionState.markDenied("$className.getInstance")
            } else {
                val failureKey = "$className:${cause.javaClass.simpleName}"
                if (reportedDeviceFailures.add(failureKey)) {
                    FileLogger.e(TAG, "Failed to create BYD device from $className", cause)
                }
            }
            null
        }
    }

    @JvmStatic
    fun callIntMethod(target: Any?, methodName: String): Int {
        if (target == null) return -1
        val method = resolveMethod(target.javaClass, methodName, 0) ?: return -1
        return try {
            method.invoke(target) as Int
        } catch (error: Exception) {
            reportMethodFailure(method, error)
        }
    }

    @JvmStatic
    fun callIntMethod(target: Any?, methodName: String, arg1: Int): Int {
        if (target == null) return -1
        val method = resolveMethod(target.javaClass, methodName, 1) ?: return -1
        return try {
            method.invoke(target, arg1) as Int
        } catch (error: Exception) {
            reportMethodFailure(method, error)
        }
    }

    @JvmStatic
    fun callIntMethod(target: Any?, methodName: String, arg1: Int, arg2: Int): Int {
        if (target == null) return -1
        val method = resolveMethod(target.javaClass, methodName, 2) ?: return -1
        return try {
            method.invoke(target, arg1, arg2) as Int
        } catch (error: Exception) {
            reportMethodFailure(method, error)
        }
    }

    @JvmStatic
    fun callIntMethod(target: Any?, methodName: String, arg1: Int, arg2: Int, arg3: Int): Int {
        if (target == null) return -1
        val method = resolveMethod(target.javaClass, methodName, 3) ?: return -1
        return try {
            method.invoke(target, arg1, arg2, arg3) as Int
        } catch (error: Exception) {
            reportMethodFailure(method, error)
        }
    }

    @JvmStatic
    fun callIntMethod(target: Any?, methodName: String, arg1: Int, arg2: Int, arg3: Int, arg4: Int): Int {
        if (target == null) return -1
        val method = resolveMethod(target.javaClass, methodName, 4) ?: return -1
        return try {
            method.invoke(target, arg1, arg2, arg3, arg4) as Int
        } catch (error: Exception) {
            reportMethodFailure(method, error)
        }
    }

    private fun resolveVarargIntMethod(clazz: Class<*>, methodName: String, args: IntArray): Method? {
        val key = MethodKey(clazz, methodName, args.size)
        varargMethodCache[key]?.let { return it }
        if (missingMethods.contains(key)) return null

        synchronized(varargMethodCache) {
            varargMethodCache[key]?.let { return it }
            if (missingMethods.contains(key)) return null
            val intType = Int::class.javaPrimitiveType!!
            val exact = runCatching {
                val paramTypes = Array(args.size) { intType }
                clazz.getMethod(methodName, *paramTypes)
            }.getOrNull()
            val resolved = exact ?: findMethod(clazz, methodName, Array<Any?>(args.size) { args[it] })
            if (resolved != null) {
                varargMethodCache.putIfAbsent(key, resolved)
                return resolved
            }
            missingMethods.add(key)
            FileLogger.e(
                TAG,
                "Method not found: ${clazz.name}.$methodName(int x ${args.size})"
            )
            return null
        }
    }

    @JvmStatic
    fun callIntMethodOrNull(target: Any?, methodName: String, vararg args: Int): Int? {
        if (target == null) return null
        val clazz = target.javaClass
        val method = if (args.size in 0..4) {
            resolveMethod(clazz, methodName, args.size)
        } else {
            resolveVarargIntMethod(clazz, methodName, args)
        } ?: return null
        return try {
            val result = when (args.size) {
                0 -> method.invoke(target)
                1 -> method.invoke(target, args[0])
                2 -> method.invoke(target, args[0], args[1])
                3 -> method.invoke(target, args[0], args[1], args[2])
                4 -> method.invoke(target, args[0], args[1], args[2], args[3])
                else -> {
                    val boxedArgs = Array<Any?>(args.size) { args[it] }
                    method.invoke(target, *boxedArgs)
                }
            }
            (result as? Number)?.toInt()
        } catch (error: Exception) {
            reportMethodFailure(method, error)
            null
        }
    }

    @JvmStatic
    fun callIntMethod(target: Any?, methodName: String, vararg args: Int): Int {
        return callIntMethodOrNull(target, methodName, *args) ?: -1
    }

    private fun reportMethodFailure(method: Method, error: Exception): Int {
        val cause = rootCause(error)
        if (cause is SecurityException) {
            BYDPermissionState.markDenied("${method.declaringClass.name}.${method.name}")
        } else if (reportedMethodFailures.add(method)) {
            FileLogger.e(TAG, "BYD method failed: ${method.declaringClass.name}.${method.name}", cause)
        }
        return -1
    }

    private fun rootCause(error: Throwable): Throwable {
        var current = error
        while (current.cause != null && current.cause !== current) {
            current = current.cause!!
        }
        return current
    }

    /** 注册监听器，返回是否确实注册成功。 */
    @JvmStatic
    fun registerListener(target: Any?, listener: Any?): Boolean {
        if (target == null || listener == null) return false
        for (listenerClassName in listenerClassNames) {
            if (registerListener(target, listener, listenerClassName)) return true
        }
        FileLogger.e(TAG, "Listener registration failed for ${target.javaClass.name}")
        return false
    }

    /** 使用与动态代理一致的监听器类型注册，避免注册到错误的方法签名。 */
    @JvmStatic
    fun registerListener(target: Any?, listener: Any?, listenerClassName: String): Boolean {
        if (target == null || listener == null) return false
        return try {
            val listenerClass = resolveListenerClass(listenerClassName) ?: return false
            val methods = listenerMethods[target.javaClass]
                ?: ConcurrentHashMap<Class<*>, Method>().also {
                    listenerMethods.putIfAbsent(target.javaClass, it)
                }
            val method = methods[listenerClass] ?: target.javaClass
                .getMethod("registerListener", listenerClass)
                .also { methods.putIfAbsent(listenerClass, it) }
            method.invoke(target, listener)
            true
        } catch (error: Exception) {
            if (rootCause(error) is SecurityException) {
                BYDPermissionState.markDenied("${target.javaClass.name}.registerListener")
            } else {
                FileLogger.d(TAG, "Listener registration rejected: $listenerClassName (${error.javaClass.simpleName})")
            }
            false
        }
    }

    private fun resolveListenerClass(className: String): Class<*>? {
        listenerClasses[className]?.let { return it }
        synchronized(missingListenerClasses) {
            listenerClasses[className]?.let { return it }
            if (missingListenerClasses.contains(className)) return null
            return try {
                Class.forName(className).also { listenerClasses[className] = it }
            } catch (_: ClassNotFoundException) {
                missingListenerClasses.add(className)
                null
            }
        }
    }

    @JvmStatic
    fun callVoidMethod(target: Any?, methodName: String) {
        if (target == null) return
        val method = resolveMethod(target.javaClass, methodName, 0) ?: return
        try {
            method.invoke(target)
        } catch (error: Exception) {
            reportMethodFailure(method, error)
        }
    }

    @JvmStatic
    fun callObjectMethod(target: Any?, methodName: String): Any? {
        if (target == null) return null
        val method = resolveMethod(target.javaClass, methodName, 0) ?: return null
        return try {
            method.invoke(target)
        } catch (error: Exception) {
            reportMethodFailure(method, error)
            null
        }
    }

    @JvmStatic
    fun checkClassExists(className: String): String {
        return try {
            val clazz = Class.forName(className)
            "EXISTS:${clazz.name}"
        } catch (_: ClassNotFoundException) {
            "NOT_FOUND"
        } catch (error: Exception) {
            "ERROR:${error.javaClass.simpleName}:${error.message}"
        }
    }
}
