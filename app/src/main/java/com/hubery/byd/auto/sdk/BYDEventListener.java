package com.hubery.byd.auto.sdk;

import android.content.Context;
import android.util.Log;

import java.lang.reflect.InvocationHandler;
import java.lang.reflect.Method;
import java.lang.reflect.Proxy;

/**
 * 基于动态代理的 BYD SDK 事件监听器
 *
 * 由于 IBYDAutoListener / AbsBYDAutoAcListener 等接口/抽象类存在于 bydservice.jar 中，
 * 编译期无法直接 implements，因此使用 {@link Proxy} 在运行时动态实现。
 *
 * 使用方式：
 * <pre>
 *   Object proxy = BYDEventListener.createProxy(context,
 *       "bydservice.android.hardware.bydauto.ac.AbsBYDAutoAcListener",
 *       new BYDEventListener.OnBYDEventCallback() { ... });
 *   BYDReflectUtil.registerListener(mDevice, proxy);
 * </pre>
 */
public class BYDEventListener implements InvocationHandler {

    private static final String TAG = "BYDEventListener";

    // ==================== 回调接口 ====================

    /**
     * 统一事件回调，由调用方实现。
     */
    public interface OnBYDEventCallback {
        /**
         * 数据变化回调
         *
         * @param deviceType  设备类型（对应 IBYDAutoEvent.getDeviceType()）
         * @param eventType   事件类型（对应 IBYDAutoEvent.getEventType()）
         * @param value       整数值（对应 IBYDAutoEvent.getValue()）
         * @param doubleValue 浮点值（对应 IBYDAutoEvent.getDoubleValue()）
         * @param bufData     字节数组（对应 IBYDAutoEvent.getBufferData()，可能为 null）
         * @param data        其他对象（对应 IBYDAutoEvent.getData()，可能为 null）
         */
        void onDataChanged(int deviceType, int eventType, int value,
                           double doubleValue, byte[] bufData, Object data);

        /**
         * 错误回调
         *
         * @param code 错误码
         * @param msg  错误描述
         */
        void onError(int code, String msg);
    }

    // ==================== 字段 ====================

    private final OnBYDEventCallback mCallback;

    // ==================== 构造 ====================

    public BYDEventListener(OnBYDEventCallback callback) {
        this.mCallback = callback;
    }

    // ==================== InvocationHandler ====================

    @Override
    public Object invoke(Object proxy, Method method, Object[] args) throws Throwable {
        final String methodName = method.getName();
        try {
            switch (methodName) {
                case "onDataChanged":
                    handleOnDataChanged(args);
                    break;
                case "onError":
                    handleOnError(args);
                    break;
                case "onDataEventChanged":
                    // 暂不处理，忽略即可
                    break;
                // Object 基础方法直接转发，避免代理崩溃
                case "hashCode":
                    return System.identityHashCode(proxy);
                case "equals":
                    return (proxy == args[0]);
                case "toString":
                    return "BYDEventListener@" + Integer.toHexString(System.identityHashCode(proxy));
                default:
                    Log.d(TAG, "invoke: unhandled method " + methodName);
                    break;
            }
        } catch (Exception e) {
            Log.e(TAG, "invoke error in " + methodName, e);
        }
        return null;
    }

    // ==================== 私有解析方法 ====================

    private void handleOnDataChanged(Object[] args) {
        if (mCallback == null || args == null || args.length == 0 || args[0] == null) return;
        try {
            Object event = args[0];
            Class<?> ec = event.getClass();

            int    deviceType  = invokeIntGetter(ec, event, "getDeviceType");
            int    eventType   = invokeIntGetter(ec, event, "getEventType");
            int    value       = invokeIntGetter(ec, event, "getValue");
            double doubleValue = invokeDblGetter(ec, event, "getDoubleValue");
            byte[] bufData     = invokeBufGetter(ec, event, "getBufferData");
            Object data        = invokeObjGetter(ec, event, "getData");

            mCallback.onDataChanged(deviceType, eventType, value, doubleValue, bufData, data);
        } catch (Exception e) {
            Log.e(TAG, "handleOnDataChanged error", e);
        }
    }

    private void handleOnError(Object[] args) {
        if (mCallback == null || args == null || args.length < 2) return;
        try {
            int    code = (Integer) args[0];
            String msg  = (String)  args[1];
            mCallback.onError(code, msg);
        } catch (Exception e) {
            Log.e(TAG, "handleOnError error", e);
        }
    }

    // ==================== 反射辅助 ====================

    private static int invokeIntGetter(Class<?> clazz, Object obj, String name) {
        try {
            Object r = clazz.getMethod(name).invoke(obj);
            return r instanceof Integer ? (Integer) r : -1;
        } catch (Exception e) {
            Log.w(TAG, "invokeIntGetter " + name + " failed: " + e.getMessage());
            return -1;
        }
    }

    private static double invokeDblGetter(Class<?> clazz, Object obj, String name) {
        try {
            Object r = clazz.getMethod(name).invoke(obj);
            return r instanceof Double ? (Double) r : 0.0;
        } catch (Exception e) {
            Log.w(TAG, "invokeDblGetter " + name + " failed: " + e.getMessage());
            return 0.0;
        }
    }

    private static byte[] invokeBufGetter(Class<?> clazz, Object obj, String name) {
        try {
            Object r = clazz.getMethod(name).invoke(obj);
            return r instanceof byte[] ? (byte[]) r : null;
        } catch (Exception e) {
            // getBufferData 不一定存在，静默忽略
            return null;
        }
    }

    private static Object invokeObjGetter(Class<?> clazz, Object obj, String name) {
        try {
            return clazz.getMethod(name).invoke(obj);
        } catch (Exception e) {
            return null;
        }
    }

    // ==================== 工厂方法 ====================

    /**
     * 创建动态代理对象，可直接传给真实 SDK 的 registerListener。
     *
     * @param context           Context（用于 ClassLoader）
     * @param listenerClassName bydservice.jar 中监听器接口/抽象类的全类名
     * @param callback          应用层回调
     * @return 代理对象，失败时返回 null
     */
    public static Object createProxy(Context context,
                                     String listenerClassName,
                                     OnBYDEventCallback callback) {
        try {
            ClassLoader cl = context.getClass().getClassLoader();
            Class<?> listenerClass = Class.forName(listenerClassName, true, cl);
            // 如果是抽象类而非接口，动态代理无法直接使用；此处先尝试接口
            if (!listenerClass.isInterface()) {
                Log.w(TAG, "createProxy: " + listenerClassName + " is not an interface, trying as interface anyway");
            }
            return Proxy.newProxyInstance(
                    cl,
                    new Class<?>[]{listenerClass},
                    new BYDEventListener(callback)
            );
        } catch (ClassNotFoundException e) {
            Log.d(TAG, "createProxy: class not found: " + listenerClassName);
            return null;
        } catch (Exception e) {
            Log.e(TAG, "createProxy failed for " + listenerClassName, e);
            return null;
        }
    }
}
