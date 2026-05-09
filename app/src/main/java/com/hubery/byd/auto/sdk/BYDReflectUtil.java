package com.hubery.byd.auto.sdk;

import android.content.Context;
import android.util.Log;
import com.hubery.byd.auto.util.FileLogger;

/**
 * BYD SDK 反射工具类
 * 比亚迪车机系统类不在标准 Android SDK 中，需通过反射获取
 */
public class BYDReflectUtil {
    private static final String TAG = "BYDReflectUtil";

    /**
     * 获取 BYDAutoDevice 实例（通过反射调用 getInstance）
     */
    @SuppressWarnings("unchecked")
    public static Object getDeviceInstance(Context context, String className) {
        try {
            Class<?> clazz = Class.forName(className);
            Object instance = clazz.getMethod("getInstance", Context.class).invoke(null, context);
            return instance;
        } catch (Exception e) {
            FileLogger.e(TAG, "Failed to get instance of " + className + ": " + e.getMessage());
            return null;
        }
    }

    /**
     * 调用 int 返回值的 getter 方法
     */
    public static int callIntMethod(Object target, String methodName) {
        try {
            return (int) target.getClass().getMethod(methodName).invoke(target);
        } catch (Exception e) {
            FileLogger.e(TAG, "Failed to call " + methodName + ": " + e.getMessage());
            return -1;
        }
    }

    /**
     * 调用 int 返回值、带 int 参数的 setter 方法
     */
    public static int callIntMethod(Object target, String methodName, int arg1) {
        try {
            return (int) target.getClass().getMethod(methodName, int.class).invoke(target, arg1);
        } catch (Exception e) {
            FileLogger.e(TAG, "Failed to call " + methodName + "(int): " + e.getMessage());
            return -1;
        }
    }

    /**
     * 调用 int 返回值、带两个 int 参数的 setter 方法
     */
    public static int callIntMethod(Object target, String methodName, int arg1, int arg2) {
        try {
            return (int) target.getClass().getMethod(methodName, int.class, int.class).invoke(target, arg1, arg2);
        } catch (Exception e) {
            FileLogger.e(TAG, "Failed to call " + methodName + "(int,int): " + e.getMessage());
            return -1;
        }
    }

    /**
     * 调用 int 返回值、带三个 int 参数的 setter 方法
     */
    public static int callIntMethod(Object target, String methodName, int arg1, int arg2, int arg3) {
        try {
            return (int) target.getClass().getMethod(methodName, int.class, int.class, int.class)
                    .invoke(target, arg1, arg2, arg3);
        } catch (Exception e) {
            FileLogger.e(TAG, "Failed to call " + methodName + "(int,int,int): " + e.getMessage());
            return -1;
        }
    }

    /**
     * 调用 int 返回值、带四个 int 参数的 setter 方法
     */
    public static int callIntMethod(Object target, String methodName, int arg1, int arg2, int arg3, int arg4) {
        try {
            return (int) target.getClass().getMethod(methodName, int.class, int.class, int.class, int.class)
                    .invoke(target, arg1, arg2, arg3, arg4);
        } catch (Exception e) {
            FileLogger.e(TAG, "Failed to call " + methodName + "(intx4): " + e.getMessage());
            return -1;
        }
    }

    /**
     * 注册监听器
     */
    public static void registerListener(Object target, Object listener) {
        try {
            target.getClass().getMethod("registerListener", Class.forName(
                    "bydservice.android.hardware.bydauto.AbsBYDAutoListener"))
                    .invoke(target, listener);
        } catch (Exception e) {
            FileLogger.e(TAG, "Failed to register listener: " + e.getMessage());
        }
    }
}
