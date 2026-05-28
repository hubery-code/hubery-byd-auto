package com.hubery.byd.auto.sdk;

import android.content.Context;
import android.util.Log;

import com.hubery.byd.auto.util.FileLogger;

/**
 * BYD SDK 反射工具类
 * 比亚迪车机系统类不在标准 Android SDK 中，需通过反射获取
 *
 * 日志策略：所有操作（成功/失败）都记录完整信息，方便车机调试时一次暴露所有问题
 */
public class BYDReflectUtil {
    private static final String TAG = "BYDReflectUtil";

    /**
     * 获取 BYDAutoDevice 实例（通过反射调用 getInstance）
     * 优先尝试传入路径，失败后尝试另一版本路径
     */
    @SuppressWarnings("unchecked")
    public static Object getDeviceInstance(Context context, String className) {
        FileLogger.i(TAG, "========================================");
        FileLogger.i(TAG, "[getDeviceInstance] Trying class: " + className);

        // 先尝试传入的路径
        Object instance = tryGetInstance(context, className);
        if (instance != null) {
            FileLogger.i(TAG, "[getDeviceInstance] SUCCESS with path: " + className);
            FileLogger.i(TAG, "========================================");
            return instance;
        }

        // 路径自动转换：旧版 -> 新版 或 新版 -> 旧版
        String altPath = null;
        if (className.startsWith("bydservice.android.hardware.bydauto.")) {
            altPath = className.replace("bydservice.android.hardware.bydauto.", "android.hardware.bydauto.");
        } else if (className.startsWith("android.hardware.bydauto.")) {
            altPath = className.replace("android.hardware.bydauto.", "bydservice.android.hardware.bydauto.");
        }

        if (altPath != null) {
            FileLogger.i(TAG, "[getDeviceInstance] Primary path failed, trying alt: " + altPath);
            instance = tryGetInstance(context, altPath);
            if (instance != null) {
                FileLogger.i(TAG, "[getDeviceInstance] SUCCESS with alt path: " + altPath);
                FileLogger.i(TAG, "========================================");
                return instance;
            }
        }

        FileLogger.e(TAG, "[getDeviceInstance] FAILED for: " + className);
        FileLogger.e(TAG, "  Tried paths:");
        FileLogger.e(TAG, "    1. " + className + " -> FAILED");
        if (altPath != null) {
            FileLogger.e(TAG, "    2. " + altPath + " -> FAILED");
        } else {
            FileLogger.e(TAG, "    2. (no alt path, prefix not recognized)");
        }
        FileLogger.e(TAG, "========================================");
        return null;
    }

    private static Object tryGetInstance(Context context, String className) {
        try {
            FileLogger.d(TAG, "  [tryGetInstance] Class.forName(" + className + ") ...");
            Class<?> clazz = Class.forName(className);
            FileLogger.d(TAG, "  [tryGetInstance]   -> class loaded OK: " + clazz.getName());

            FileLogger.d(TAG, "  [tryGetInstance] Getting getInstance(Context) static method ...");
            java.lang.reflect.Method method = clazz.getDeclaredMethod("getInstance", Context.class);
            method.setAccessible(true);

            FileLogger.d(TAG, "  [tryGetInstance] Invoking getInstance(context) ...");
            Object instance = method.invoke(null, context);
            FileLogger.d(TAG, "  [tryGetInstance]   -> instance=" + instance + " class=" +
                    (instance != null ? instance.getClass().getName() : "null"));
            return instance;
        } catch (ClassNotFoundException e) {
            FileLogger.d(TAG, "  [tryGetInstance]   -> ClassNotFoundException: " + e.getMessage());
            return null;
        } catch (Exception e) {
            FileLogger.e(TAG, "  [tryGetInstance]   -> Unexpected " + e.getClass().getSimpleName() + ": " + e.getMessage(), e);
            return null;
        }
    }

    /**
     * 调用 int 返回值的 getter 方法（无参数）
     */
    public static int callIntMethod(Object target, String methodName) {
        if (target == null) {
            FileLogger.w(TAG, "[callIntMethod] target is null, skipping " + methodName + "()");
            return -1;
        }
        try {
            FileLogger.d(TAG, "[callIntMethod] " + target.getClass().getSimpleName() + "." + methodName + "() ...");
            int result = (int) target.getClass().getMethod(methodName).invoke(target);
            FileLogger.d(TAG, "[callIntMethod]   -> result=" + result);
            return result;
        } catch (NoSuchMethodException e) {
            FileLogger.e(TAG, "[callIntMethod]   -> NoSuchMethodException: " + methodName + "() not found in " + target.getClass().getName(), e);
            return -1;
        } catch (java.lang.reflect.InvocationTargetException e) {
            FileLogger.e(TAG, "[callIntMethod]   -> InvocationTargetException: " + methodName + "() threw exception", e.getCause());
            return -1;
        } catch (Exception e) {
            FileLogger.e(TAG, "[callIntMethod]   -> Failed: " + e.getClass().getSimpleName() + ": " + e.getMessage(), e);
            return -1;
        }
    }

    /**
     * 调用 int 返回值、带1个 int 参数的方法
     */
    public static int callIntMethod(Object target, String methodName, int arg1) {
        if (target == null) {
            FileLogger.w(TAG, "[callIntMethod] target is null, skipping " + methodName + "(int)");
            return -1;
        }
        try {
            FileLogger.d(TAG, "[callIntMethod] " + target.getClass().getSimpleName() + "." + methodName + "(" + arg1 + ") ...");
            int result = (int) target.getClass().getMethod(methodName, int.class).invoke(target, arg1);
            FileLogger.d(TAG, "[callIntMethod]   -> result=" + result);
            return result;
        } catch (NoSuchMethodException e) {
            FileLogger.e(TAG, "[callIntMethod]   -> NoSuchMethodException: " + methodName + "(int) not found in " + target.getClass().getName(), e);
            return -1;
        } catch (java.lang.reflect.InvocationTargetException e) {
            FileLogger.e(TAG, "[callIntMethod]   -> InvocationTargetException: " + methodName + "() threw exception", e.getCause());
            return -1;
        } catch (Exception e) {
            FileLogger.e(TAG, "[callIntMethod]   -> Failed: " + e.getClass().getSimpleName() + ": " + e.getMessage(), e);
            return -1;
        }
    }

    /**
     * 调用 int 返回值、带2个 int 参数的方法
     */
    public static int callIntMethod(Object target, String methodName, int arg1, int arg2) {
        if (target == null) {
            FileLogger.w(TAG, "[callIntMethod] target is null, skipping " + methodName + "(int,int)");
            return -1;
        }
        try {
            FileLogger.d(TAG, "[callIntMethod] " + target.getClass().getSimpleName() + "." + methodName + "(" + arg1 + ", " + arg2 + ") ...");
            int result = (int) target.getClass().getMethod(methodName, int.class, int.class).invoke(target, arg1, arg2);
            FileLogger.d(TAG, "[callIntMethod]   -> result=" + result);
            return result;
        } catch (NoSuchMethodException e) {
            FileLogger.e(TAG, "[callIntMethod]   -> NoSuchMethodException: " + methodName + "(int,int) not found in " + target.getClass().getName(), e);
            return -1;
        } catch (java.lang.reflect.InvocationTargetException e) {
            FileLogger.e(TAG, "[callIntMethod]   -> InvocationTargetException: " + methodName + "() threw exception", e.getCause());
            return -1;
        } catch (Exception e) {
            FileLogger.e(TAG, "[callIntMethod]   -> Failed: " + e.getClass().getSimpleName() + ": " + e.getMessage(), e);
            return -1;
        }
    }

    /**
     * 调用 int 返回值、带3个 int 参数的方法
     */
    public static int callIntMethod(Object target, String methodName, int arg1, int arg2, int arg3) {
        if (target == null) {
            FileLogger.w(TAG, "[callIntMethod] target is null, skipping " + methodName + "(int,int,int)");
            return -1;
        }
        try {
            FileLogger.d(TAG, "[callIntMethod] " + target.getClass().getSimpleName() + "." + methodName + "(" + arg1 + ", " + arg2 + ", " + arg3 + ") ...");
            int result = (int) target.getClass().getMethod(methodName, int.class, int.class, int.class)
                    .invoke(target, arg1, arg2, arg3);
            FileLogger.d(TAG, "[callIntMethod]   -> result=" + result);
            return result;
        } catch (NoSuchMethodException e) {
            FileLogger.e(TAG, "[callIntMethod]   -> NoSuchMethodException: " + methodName + "(int,int,int) not found in " + target.getClass().getName(), e);
            return -1;
        } catch (java.lang.reflect.InvocationTargetException e) {
            FileLogger.e(TAG, "[callIntMethod]   -> InvocationTargetException: " + methodName + "() threw exception", e.getCause());
            return -1;
        } catch (Exception e) {
            FileLogger.e(TAG, "[callIntMethod]   -> Failed: " + e.getClass().getSimpleName() + ": " + e.getMessage(), e);
            return -1;
        }
    }

    /**
     * 调用 int 返回值、带4个 int 参数的方法
     */
    public static int callIntMethod(Object target, String methodName, int arg1, int arg2, int arg3, int arg4) {
        if (target == null) {
            FileLogger.w(TAG, "[callIntMethod] target is null, skipping " + methodName + "(intx4)");
            return -1;
        }
        try {
            FileLogger.d(TAG, "[callIntMethod] " + target.getClass().getSimpleName() + "." + methodName +
                    "(" + arg1 + ", " + arg2 + ", " + arg3 + ", " + arg4 + ") ...");
            int result = (int) target.getClass().getMethod(methodName, int.class, int.class, int.class, int.class)
                    .invoke(target, arg1, arg2, arg3, arg4);
            FileLogger.d(TAG, "[callIntMethod]   -> result=" + result);
            return result;
        } catch (NoSuchMethodException e) {
            FileLogger.e(TAG, "[callIntMethod]   -> NoSuchMethodException: " + methodName + "(intx4) not found in " + target.getClass().getName(), e);
            return -1;
        } catch (java.lang.reflect.InvocationTargetException e) {
            FileLogger.e(TAG, "[callIntMethod]   -> InvocationTargetException: " + methodName + "() threw exception", e.getCause());
            return -1;
        } catch (Exception e) {
            FileLogger.e(TAG, "[callIntMethod]   -> Failed: " + e.getClass().getSimpleName() + ": " + e.getMessage(), e);
            return -1;
        }
    }

    /**
     * 注册监听器（尝试多个可能的监听器基类路径）
     */
    public static void registerListener(Object target, Object listener) {
        if (target == null) {
            FileLogger.w(TAG, "[registerListener] target is null, skipping");
            return;
        }
        String[] listenerClasses = {
                "bydservice.android.hardware.bydauto.ac.AbsBYDAutoAcListener",
                "bydservice.android.hardware.IBYDAutoListener",
                "android.hardware.bydauto.AbsBYDAutoListener",
                "bydservice.android.hardware.bydauto.AbsBYDAutoListener"
        };
        for (String listenerClass : listenerClasses) {
            try {
                FileLogger.d(TAG, "[registerListener] Trying listener class: " + listenerClass);
                Class<?> lc = Class.forName(listenerClass);
                target.getClass().getMethod("registerListener", lc).invoke(target, listener);
                FileLogger.i(TAG, "[registerListener] SUCCESS via: " + listenerClass);
                return;
            } catch (ClassNotFoundException e) {
                FileLogger.d(TAG, "[registerListener]   -> Listener class not found: " + listenerClass);
            } catch (NoSuchMethodException e) {
                FileLogger.e(TAG, "[registerListener]   -> NoSuchMethodException for registerListener(" + listenerClass + ")", e);
            } catch (java.lang.reflect.InvocationTargetException e) {
                FileLogger.e(TAG, "[registerListener]   -> InvocationTargetException", e.getCause());
            } catch (Exception e) {
                FileLogger.e(TAG, "[registerListener]   -> Failed: " + e.getMessage(), e);
            }
        }
        FileLogger.e(TAG, "[registerListener] FAILED on all paths for target=" + target.getClass().getName());
    }

    /**
     * 调用无返回值的无参方法
     */
    public static void callVoidMethod(Object target, String methodName) {
        if (target == null) {
            FileLogger.w(TAG, "[callVoidMethod] target is null, skipping " + methodName + "()");
            return;
        }
        try {
            FileLogger.d(TAG, "[callVoidMethod] " + target.getClass().getSimpleName() + "." + methodName + "() ...");
            target.getClass().getMethod(methodName).invoke(target);
            FileLogger.d(TAG, "[callVoidMethod]   -> done");
        } catch (Exception e) {
            FileLogger.e(TAG, "[callVoidMethod]   -> Failed: " + e.getClass().getSimpleName() + ": " + e.getMessage(), e);
        }
    }

    /**
     * 安全调用 Object 返回值的无参方法
     */
    public static Object callObjectMethod(Object target, String methodName) {
        if (target == null) {
            FileLogger.w(TAG, "[callObjectMethod] target is null, skipping " + methodName + "()");
            return null;
        }
        try {
            FileLogger.d(TAG, "[callObjectMethod] " + target.getClass().getSimpleName() + "." + methodName + "() ...");
            Object result = target.getClass().getMethod(methodName).invoke(target);
            FileLogger.d(TAG, "[callObjectMethod]   -> result=" + result);
            return result;
        } catch (Exception e) {
            FileLogger.e(TAG, "[callObjectMethod]   -> Failed: " + e.getClass().getSimpleName() + ": " + e.getMessage(), e);
            return null;
        }
    }

    /**
     * 诊断辅助：尝试直接 Class.forName，不调用 getInstance，只检查类是否存在
     */
    public static String checkClassExists(String className) {
        try {
            Class<?> clazz = Class.forName(className);
            return "EXISTS:" + clazz.getName();
        } catch (ClassNotFoundException e) {
            return "NOT_FOUND";
        } catch (Exception e) {
            return "ERROR:" + e.getClass().getSimpleName() + ":" + e.getMessage();
        }
    }
}
