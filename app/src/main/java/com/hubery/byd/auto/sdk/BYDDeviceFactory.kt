package com.hubery.byd.auto.sdk

import android.content.Context

object BYDDeviceFactory {
    @JvmStatic
    fun <T> create(cls: Class<T>, context: Context): T? {
        return try {
            val constructor = cls.getDeclaredConstructor(Context::class.java).apply {
                isAccessible = true
            }
            constructor.newInstance(context)
        } catch (e: Exception) {
            e.printStackTrace()
            null
        }
    }
}
