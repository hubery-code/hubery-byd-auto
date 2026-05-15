package com.hubery.byd.auto.sdk;

import android.content.Context;

import com.hubery.byd.auto.util.FileLogger;

/**
 * BYD SDK 完整诊断工具
 * 一次性测试所有已知 API 的可用性，详细记录每一步结果
 * 目的：车机只需运行一次，即可暴露所有问题，避免反复调试
 */
public class BYDDiagnostic {
    private static final String TAG = "BYDDiagnostic";

    private static final String[] ALL_DEVICE_CLASSES = {
            // === 核心设备（我们已包装）===
            "android.hardware.bydauto.ac.BYDAutoAcDevice",
            "android.hardware.bydauto.bodywork.BYDAutoBodyworkDevice",
            "android.hardware.bydauto.doorlock.BYDAutoDoorLockDevice",
            "android.hardware.bydauto.setting.BYDAutoSettingDevice",

            // === 其他主要设备 ===
            "android.hardware.bydauto.instrument.BYDAutoInstrumentDevice",
            "android.hardware.bydauto.speed.BYDAutoSpeedDevice",
            "android.hardware.bydauto.energy.BYDAutoEnergyDevice",
            "android.hardware.bydauto.gearbox.BYDAutoGearboxDevice",
            "android.hardware.bydauto.location.BYDAutoLocationDevice",
            "android.hardware.bydauto.pm2p5.BYDAutoPM2p5Device",
            "android.hardware.bydauto.power.BYDAutoPowerDevice",
            "android.hardware.bydauto.radio.BYDAutoRadioDevice",
            "android.hardware.bydauto.doormirror.BYDAutoRearViewMirrorDevice",
            "android.hardware.bydauto.rescue.BYDAutoRescueDevice",
            "android.hardware.bydauto.safetybelt.BYDAutoSafetyBeltDevice",
            "android.hardware.bydauto.security.BYDAutoSecurityDevice",
            "android.hardware.bydauto.test.BYDAutoTestDevice",
            "android.hardware.bydauto.vehicledata.BYDAutoVehicleDataDevice",
            "android.hardware.bydauto.yun.BYDAutoYunDevice",

            // === 管理类 ===
            "android.hardware.bydauto.BYDAutoManager",

            // === 基类/接口 ===
            "android.hardware.bydauto.AbsBYDAutoDevice",
            "android.hardware.bydauto.AbsBYDAutoListener",
    };

    private static final String[] LISTENER_CLASSES = {
            "android.hardware.bydauto.AbsBYDAutoListener",
            "bydservice.android.hardware.bydauto.AbsBYDAutoListener",
    };

    /**
     * 执行完整诊断并记录到日志文件
     * 调用时机：MainActivity 的 TEST_API 按钮
     */
    public static void runFullDiagnostic(Context context) {
        sContext = context.getApplicationContext();
        FileLogger.i(TAG, "╔══════════════════════════════════════════════════════════════╗");
        FileLogger.i(TAG, "║           BYD SDK 完整诊断报告 START                         ║");
        FileLogger.i(TAG, "╚══════════════════════════════════════════════════════════════╝");

        // 1. 系统信息
        logSystemInfo();

        // 2. 类存在性检查（两种路径）
        checkAllClasses(context);

        // 3. 核心设备实例化测试
        testCoreDevices(context);

        // 4. 核心设备方法调用测试（只读方法，不会改变车机状态）
        testCoreDeviceMethods(context);

        // 5. 监听器基类检查
        checkListenerClasses();

        FileLogger.i(TAG, "╔══════════════════════════════════════════════════════════════╗");
        FileLogger.i(TAG, "║           BYD SDK 完整诊断报告 END                           ║");
        FileLogger.i(TAG, "╚══════════════════════════════════════════════════════════════╝");
    }

    private static Context sContext;

    private static void logSystemInfo() {
        FileLogger.i(TAG, "[SYS] ===== 系统信息 =====");
        FileLogger.i(TAG, "[SYS] OS Version: " + android.os.Build.VERSION.RELEASE + " (API " + android.os.Build.VERSION.SDK_INT + ")");
        FileLogger.i(TAG, "[SYS] Device: " + android.os.Build.BRAND + " " + android.os.Build.MODEL);
        FileLogger.i(TAG, "[SYS] Package: " + (sContext != null ? sContext.getPackageName() : "N/A"));
        FileLogger.i(TAG, "[SYS] ===== 系统信息 END =====");
    }

    private static void checkAllClasses(Context context) {
        FileLogger.i(TAG, "[CLASS_CHECK] ===== 类存在性检查 =====");
        int foundNew = 0, foundOld = 0, notFound = 0;

        for (String className : ALL_DEVICE_CLASSES) {
            String newPath = className; // 默认已经是 android.hardware.bydauto.*
            String oldPath = className.replace("android.hardware.bydauto.", "bydservice.android.hardware.bydauto.");

            String newResult = BYDReflectUtil.checkClassExists(newPath);
            String oldResult = BYDReflectUtil.checkClassExists(oldPath);

            boolean newOk = newResult.startsWith("EXISTS");
            boolean oldOk = oldResult.startsWith("EXISTS");

            if (newOk) foundNew++;
            if (oldOk) foundOld++;
            if (!newOk && !oldOk) notFound++;

            // 只记录失败的或部分成功的，减少日志量；但首次运行时全记录
            FileLogger.i(TAG, "[CLASS_CHECK] " + className.substring(className.lastIndexOf('.') + 1) + ":");
            FileLogger.i(TAG, "[CLASS_CHECK]   NEW (" + newPath + "): " + newResult);
            FileLogger.i(TAG, "[CLASS_CHECK]   OLD (" + oldPath + "): " + oldResult);
        }

        FileLogger.i(TAG, "[CLASS_CHECK] 统计: NEW路径找到=" + foundNew + ", OLD路径找到=" + foundOld + ", 均未找到=" + notFound);
        FileLogger.i(TAG, "[CLASS_CHECK] ===== 类存在性检查 END =====");
    }

    private static void testCoreDevices(Context context) {
        FileLogger.i(TAG, "[DEVICE_TEST] ===== 核心设备实例化测试 =====");

        String[][] devices = {
                {"AC", "android.hardware.bydauto.ac.BYDAutoAcDevice"},
                {"Bodywork", "android.hardware.bydauto.bodywork.BYDAutoBodyworkDevice"},
                {"DoorLock", "android.hardware.bydauto.doorlock.BYDAutoDoorLockDevice"},
                {"Setting", "android.hardware.bydauto.setting.BYDAutoSettingDevice"},
                {"Instrument", "android.hardware.bydauto.instrument.BYDAutoInstrumentDevice"},
                {"Speed", "android.hardware.bydauto.speed.BYDAutoSpeedDevice"},
                {"Energy", "android.hardware.bydauto.energy.BYDAutoEnergyDevice"},
                {"Gearbox", "android.hardware.bydauto.gearbox.BYDAutoGearboxDevice"},
                {"Location", "android.hardware.bydauto.location.BYDAutoLocationDevice"},
                {"PM2p5", "android.hardware.bydauto.pm2p5.BYDAutoPM2p5Device"},
                {"Power", "android.hardware.bydauto.power.BYDAutoPowerDevice"},
                {"Radio", "android.hardware.bydauto.radio.BYDAutoRadioDevice"},
        };

        for (String[] dev : devices) {
            String name = dev[0];
            String className = dev[1];
            FileLogger.i(TAG, "[DEVICE_TEST] Testing " + name + " ...");
            Object instance = BYDReflectUtil.getDeviceInstance(context, className);
            FileLogger.i(TAG, "[DEVICE_TEST]   -> " + name + " instance=" + (instance != null ? "SUCCESS" : "FAILED"));
        }

        FileLogger.i(TAG, "[DEVICE_TEST] ===== 核心设备实例化测试 END =====");
    }

    private static void testCoreDeviceMethods(Context context) {
        FileLogger.i(TAG, "[METHOD_TEST] ===== 核心设备方法调用测试（只读） =====");

        // AC 设备 - 尝试调用只读 getter
        FileLogger.i(TAG, "[METHOD_TEST] --- AC Device Getters ---");
        try {
            Object ac = BYDReflectUtil.getDeviceInstance(context, "android.hardware.bydauto.ac.BYDAutoAcDevice");
            if (ac != null) {
                BYDReflectUtil.callIntMethod(ac, "getAcStartState");
                BYDReflectUtil.callIntMethod(ac, "getAcCompressorMode");
                BYDReflectUtil.callIntMethod(ac, "getAcCycleMode");
                BYDReflectUtil.callIntMethod(ac, "getAcWindMode");
                BYDReflectUtil.callIntMethod(ac, "getAcWindLevel");
                BYDReflectUtil.callIntMethod(ac, "getTemprature", 0); // driver area
                BYDReflectUtil.callIntMethod(ac, "getRearAcStartState");
            } else {
                FileLogger.w(TAG, "[METHOD_TEST] AC instance is null, skipping method tests");
            }
        } catch (Exception e) {
            FileLogger.e(TAG, "[METHOD_TEST] AC method test exception", e);
        }

        // Bodywork 设备
        FileLogger.i(TAG, "[METHOD_TEST] --- Bodywork Device Getters ---");
        try {
            Object body = BYDReflectUtil.getDeviceInstance(context, "android.hardware.bydauto.bodywork.BYDAutoBodyworkDevice");
            if (body != null) {
                BYDReflectUtil.callIntMethod(body, "getTrunkState");
                BYDReflectUtil.callIntMethod(body, "getHoodState");
                BYDReflectUtil.callIntMethod(body, "getSunroofState");
            } else {
                FileLogger.w(TAG, "[METHOD_TEST] Bodywork instance is null, skipping");
            }
        } catch (Exception e) {
            FileLogger.e(TAG, "[METHOD_TEST] Bodywork method test exception", e);
        }

        // DoorLock 设备
        FileLogger.i(TAG, "[METHOD_TEST] --- DoorLock Device Getters ---");
        try {
            Object door = BYDReflectUtil.getDeviceInstance(context, "android.hardware.bydauto.doorlock.BYDAutoDoorLockDevice");
            if (door != null) {
                BYDReflectUtil.callIntMethod(door, "getDoorLockState");
                BYDReflectUtil.callIntMethod(door, "getWindowState", 0); // driver
            } else {
                FileLogger.w(TAG, "[METHOD_TEST] DoorLock instance is null, skipping");
            }
        } catch (Exception e) {
            FileLogger.e(TAG, "[METHOD_TEST] DoorLock method test exception", e);
        }

        // Setting 设备
        FileLogger.i(TAG, "[METHOD_TEST] --- Setting Device Getters ---");
        try {
            Object setting = BYDReflectUtil.getDeviceInstance(context, "android.hardware.bydauto.setting.BYDAutoSettingDevice");
            if (setting != null) {
                BYDReflectUtil.callIntMethod(setting, "getBrightness");
                BYDReflectUtil.callIntMethod(setting, "getVolume");
            } else {
                FileLogger.w(TAG, "[METHOD_TEST] Setting instance is null, skipping");
            }
        } catch (Exception e) {
            FileLogger.e(TAG, "[METHOD_TEST] Setting method test exception", e);
        }

        // Instrument 设备
        FileLogger.i(TAG, "[METHOD_TEST] --- Instrument Device Getters ---");
        try {
            Object inst = BYDReflectUtil.getDeviceInstance(context, "android.hardware.bydauto.instrument.BYDAutoInstrumentDevice");
            if (inst != null) {
                BYDReflectUtil.callIntMethod(inst, "getCurrentTheme");
            } else {
                FileLogger.w(TAG, "[METHOD_TEST] Instrument instance is null, skipping");
            }
        } catch (Exception e) {
            FileLogger.e(TAG, "[METHOD_TEST] Instrument method test exception", e);
        }

        // Speed 设备
        FileLogger.i(TAG, "[METHOD_TEST] --- Speed Device Getters ---");
        try {
            Object speed = BYDReflectUtil.getDeviceInstance(context, "android.hardware.bydauto.speed.BYDAutoSpeedDevice");
            if (speed != null) {
                BYDReflectUtil.callIntMethod(speed, "getCurrentSpeed");
            } else {
                FileLogger.w(TAG, "[METHOD_TEST] Speed instance is null, skipping");
            }
        } catch (Exception e) {
            FileLogger.e(TAG, "[METHOD_TEST] Speed method test exception", e);
        }

        // Energy 设备
        FileLogger.i(TAG, "[METHOD_TEST] --- Energy Device Getters ---");
        try {
            Object energy = BYDReflectUtil.getDeviceInstance(context, "android.hardware.bydauto.energy.BYDAutoEnergyDevice");
            if (energy != null) {
                BYDReflectUtil.callIntMethod(energy, "getBatteryLevel");
                BYDReflectUtil.callIntMethod(energy, "getRemainingMileage");
            } else {
                FileLogger.w(TAG, "[METHOD_TEST] Energy instance is null, skipping");
            }
        } catch (Exception e) {
            FileLogger.e(TAG, "[METHOD_TEST] Energy method test exception", e);
        }

        FileLogger.i(TAG, "[METHOD_TEST] ===== 核心设备方法调用测试 END =====");
    }

    private static void checkListenerClasses() {
        FileLogger.i(TAG, "[LISTENER_CHECK] ===== 监听器基类检查 =====");
        for (String cls : LISTENER_CLASSES) {
            String result = BYDReflectUtil.checkClassExists(cls);
            FileLogger.i(TAG, "[LISTENER_CHECK] " + cls + " -> " + result);
        }
        FileLogger.i(TAG, "[LISTENER_CHECK] ===== 监听器基类检查 END =====");
    }
}
