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
     * 优先尝试新版路径 android.hardware.bydauto.*，失败后尝试旧版路径
     */
    @SuppressWarnings("unchecked")
    public static Object getDeviceInstance(Context context, String className) {
        // 先尝试传入的路径
        Object instance = tryGetInstance(context, className);
        if (instance != null) return instance;

        // 如果是旧版路径，尝试新版
        if (className.startsWith("bydservice.android.hardware.bydauto.")) {
            String newPath = className.replace("bydservice.android.hardware.bydauto.", "android.hardware.bydauto.");
            instance = tryGetInstance(context, newPath);
            if (instance != null) {
                FileLogger.i(TAG, "Found device via new path: " + newPath);
                return instance;
            }
        }

        FileLogger.e(TAG, "Failed to get instance of " + className + " (tried both old and new paths)");
        return null;
    }

    private static Object tryGetInstance(Context context, String className) {
        try {
            Class<?> clazz = Class.forName(className);
            Object instance = clazz.getMethod("getInstance", Context.class).invoke(null, context);
            FileLogger.i(TAG, "Successfully loaded: " + className);
            return instance;
        } catch (Exception e) {
            FileLogger.d(TAG, "Path not found: " + className + " - " + e.getClass().getSimpleName());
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
        String[] listenerClasses = {
                "android.hardware.bydauto.AbsBYDAutoListener",
                "bydservice.android.hardware.bydauto.AbsBYDAutoListener"
        };
        for (String listenerClass : listenerClasses) {
            try {
                target.getClass().getMethod("registerListener", Class.forName(listenerClass))
                        .invoke(target, listener);
                FileLogger.i(TAG, "Registered listener via: " + listenerClass);
                return;
            } catch (Exception ignored) {
            }
        }
        FileLogger.e(TAG, "Failed to register listener on all paths");
    }
}
