package com.hubery.byd.auto.ui;

import android.accessibilityservice.AccessibilityServiceInfo;
import android.content.Context;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.provider.Settings;
import android.util.Log;
import android.view.accessibility.AccessibilityManager;
import android.widget.Button;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;

import androidx.annotation.NonNull;
import androidx.core.app.ActivityCompat;
import androidx.core.content.ContextCompat;

import com.hubery.byd.auto.sdk.BYDAutoAcDevice;
import com.hubery.byd.auto.service.BYDCoreService;
import com.hubery.byd.auto.service.FloatViewService;
import com.hubery.byd.auto.util.FileLogger;

import java.util.ArrayList;
import java.util.List;

public class MainActivity extends BaseActivity {
    private static final String TAG = "MainActivity";
    private static final int REQ_PERMISSIONS = 1001;

    private TextView mPermissionStatus;
    private TextView mLogPathView;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        FileLogger.init(this);
        startService(new Intent(this, BYDCoreService.class));

        ScrollView scroll = new ScrollView(this);
        LinearLayout layout = new LinearLayout(this);
        layout.setOrientation(LinearLayout.VERTICAL);
        layout.setPadding(32, 32, 32, 32);
        scroll.addView(layout);
        setContentView(scroll);

        TextView title = new TextView(this);
        title.setText("Hubery BYD Auto 控制面板");
        title.setTextSize(24);
        layout.addView(title);

        mPermissionStatus = new TextView(this);
        mPermissionStatus.setTextSize(14);
        mPermissionStatus.setPadding(0, 16, 0, 16);
        layout.addView(mPermissionStatus);

        mLogPathView = new TextView(this);
        mLogPathView.setTextSize(12);
        mLogPathView.setPadding(0, 8, 0, 16);
        layout.addView(mLogPathView);

        addButton(layout, "【权限】申请所有动态权限", this::requestAllRuntimePermissions);
        addButton(layout, "【权限】开启无障碍服务", this::openAccessibilitySettings);
        addButton(layout, "【权限】开启悬浮窗", this::requestOverlayPermission);
        addButton(layout, "【权限】开启所有文件访问", this::requestAllFilesAccess);

        addButton(layout, "空调控制", () -> startActivity(new Intent(this, AcControlActivity.class)));
        addButton(layout, "车身状态", () -> startActivity(new Intent(this, BodyworkActivity.class)));
        addButton(layout, "规则配置", () -> startActivity(new Intent(this, RuleConfigActivity.class)));
        addButton(layout, "蓝牙配置", () -> startActivity(new Intent(this, BleConfigActivity.class)));
        addButton(layout, "显示悬浮窗", () -> {
            if (!Settings.canDrawOverlays(this)) {
                Toast.makeText(this, "请先开启悬浮窗权限", Toast.LENGTH_SHORT).show();
                requestOverlayPermission();
            } else {
                startService(new Intent(this, FloatViewService.class));
                Toast.makeText(this, "悬浮窗已启动", Toast.LENGTH_SHORT).show();
            }
        });

        addButton(layout, "测试 BYD API 可用性", () -> {
            BYDAutoAcDevice ac = BYDCoreService.acDevice;
            boolean acOk = ac != null && ac.isAvailable();
            boolean bodyOk = BYDCoreService.bodyworkDevice != null && BYDCoreService.bodyworkDevice.isAvailable();
            boolean doorOk = BYDCoreService.doorLockDevice != null && BYDCoreService.doorLockDevice.isAvailable();
            boolean setOk = BYDCoreService.settingDevice != null && BYDCoreService.settingDevice.isAvailable();
            String msg = "AC=" + acOk + " Body=" + bodyOk + " Door=" + doorOk + " Setting=" + setOk;
            FileLogger.d(TAG, "[TEST_API] " + msg);
            Toast.makeText(this, msg, Toast.LENGTH_LONG).show();
        });

        refreshPermissionStatus();
        // 启动时自动检查并申请一次
        requestAllRuntimePermissions();
    }

    // ==================== 权限管理 ====================

    private void requestAllRuntimePermissions() {
        List<String> needed = new ArrayList<>();

        if (ContextCompat.checkSelfPermission(this, android.Manifest.permission.ACCESS_FINE_LOCATION)
                != PackageManager.PERMISSION_GRANTED) {
            needed.add(android.Manifest.permission.ACCESS_FINE_LOCATION);
        }

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            if (ContextCompat.checkSelfPermission(this, android.Manifest.permission.BLUETOOTH_SCAN)
                    != PackageManager.PERMISSION_GRANTED) {
                needed.add(android.Manifest.permission.BLUETOOTH_SCAN);
            }
            if (ContextCompat.checkSelfPermission(this, android.Manifest.permission.BLUETOOTH_CONNECT)
                    != PackageManager.PERMISSION_GRANTED) {
                needed.add(android.Manifest.permission.BLUETOOTH_CONNECT);
            }
        }

        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.R) {
            if (ContextCompat.checkSelfPermission(this, android.Manifest.permission.WRITE_EXTERNAL_STORAGE)
                    != PackageManager.PERMISSION_GRANTED) {
                needed.add(android.Manifest.permission.WRITE_EXTERNAL_STORAGE);
            }
            if (ContextCompat.checkSelfPermission(this, android.Manifest.permission.READ_EXTERNAL_STORAGE)
                    != PackageManager.PERMISSION_GRANTED) {
                needed.add(android.Manifest.permission.READ_EXTERNAL_STORAGE);
            }
        }

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            if (ContextCompat.checkSelfPermission(this, android.Manifest.permission.POST_NOTIFICATIONS)
                    != PackageManager.PERMISSION_GRANTED) {
                needed.add(android.Manifest.permission.POST_NOTIFICATIONS);
            }
        }

        if (!needed.isEmpty()) {
            ActivityCompat.requestPermissions(this, needed.toArray(new String[0]), REQ_PERMISSIONS);
        } else {
            Toast.makeText(this, "所有动态权限已授权", Toast.LENGTH_SHORT).show();
        }
    }

    @Override
    public void onRequestPermissionsResult(int requestCode, @NonNull String[] permissions, @NonNull int[] grantResults) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults);
        if (requestCode == REQ_PERMISSIONS) {
            StringBuilder sb = new StringBuilder("权限申请结果:\n");
            for (int i = 0; i < permissions.length; i++) {
                String name = permissions[i].substring(permissions[i].lastIndexOf('.') + 1);
                sb.append(name).append("=").append(grantResults[i] == PackageManager.PERMISSION_GRANTED ? "OK" : "DENIED").append("\n");
            }
            FileLogger.d(TAG, sb.toString().trim());
            Toast.makeText(this, sb.toString(), Toast.LENGTH_LONG).show();
            refreshPermissionStatus();
        }
    }

    private void openAccessibilitySettings() {
        if (isAccessibilityEnabled()) {
            Toast.makeText(this, "无障碍服务已开启", Toast.LENGTH_SHORT).show();
            return;
        }
        Intent intent = new Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS);
        startActivity(intent);
        Toast.makeText(this, "请找到 Hubery BYD Auto 并开启", Toast.LENGTH_LONG).show();
    }

    private void requestOverlayPermission() {
        if (Settings.canDrawOverlays(this)) {
            Toast.makeText(this, "悬浮窗权限已开启", Toast.LENGTH_SHORT).show();
            return;
        }
        Intent intent = new Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION,
                Uri.parse("package:" + getPackageName()));
        startActivity(intent);
    }

    private void requestAllFilesAccess() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            if (!android.os.Environment.isExternalStorageManager()) {
                Intent intent = new Intent(Settings.ACTION_MANAGE_ALL_FILES_ACCESS_PERMISSION);
                startActivity(intent);
            } else {
                Toast.makeText(this, "所有文件访问已开启", Toast.LENGTH_SHORT).show();
            }
        } else {
            Toast.makeText(this, "Android 11 以下无需此权限", Toast.LENGTH_SHORT).show();
        }
    }

    // ==================== 权限状态检测 ====================

    private void refreshPermissionStatus() {
        StringBuilder sb = new StringBuilder();
        sb.append("=== 权限状态 ===\n");
        sb.append("无障碍: ").append(isAccessibilityEnabled() ? "✅" : "❌").append("\n");
        sb.append("悬浮窗: ").append(Settings.canDrawOverlays(this) ? "✅" : "❌").append("\n");
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            sb.append("所有文件访问: ").append(android.os.Environment.isExternalStorageManager() ? "✅" : "❌").append("\n");
        }
        sb.append("位置: ").append(check(android.Manifest.permission.ACCESS_FINE_LOCATION) ? "✅" : "❌").append("\n");
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            sb.append("蓝牙扫描: ").append(check(android.Manifest.permission.BLUETOOTH_SCAN) ? "✅" : "❌").append("\n");
            sb.append("蓝牙连接: ").append(check(android.Manifest.permission.BLUETOOTH_CONNECT) ? "✅" : "❌").append("\n");
        }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            sb.append("通知: ").append(check(android.Manifest.permission.POST_NOTIFICATIONS) ? "✅" : "❌").append("\n");
        }
        sb.append("=== BYD SDK ===\n");
        BYDAutoAcDevice ac = BYDCoreService.acDevice;
        sb.append("AC: ").append(ac != null && ac.isAvailable() ? "✅" : "❌").append("\n");
        sb.append("Body: ").append(BYDCoreService.bodyworkDevice != null && BYDCoreService.bodyworkDevice.isAvailable() ? "✅" : "❌").append("\n");
        sb.append("Door: ").append(BYDCoreService.doorLockDevice != null && BYDCoreService.doorLockDevice.isAvailable() ? "✅" : "❌").append("\n");
        sb.append("Setting: ").append(BYDCoreService.settingDevice != null && BYDCoreService.settingDevice.isAvailable() ? "✅" : "❌");
        mPermissionStatus.setText(sb.toString());

        mLogPathView.setText("日志路径(私有,无需权限):\n" + FileLogger.getPrivateLogPath()
                + "\n\n日志路径(公共,需存储权限):\n" + FileLogger.getPublicLogPath());
    }

    private boolean check(String permission) {
        return ContextCompat.checkSelfPermission(this, permission) == PackageManager.PERMISSION_GRANTED;
    }

    private boolean isAccessibilityEnabled() {
        AccessibilityManager am = (AccessibilityManager) getSystemService(Context.ACCESSIBILITY_SERVICE);
        if (am == null) return false;
        List<AccessibilityServiceInfo> services = am.getEnabledAccessibilityServiceList(AccessibilityServiceInfo.FEEDBACK_GENERIC);
        for (AccessibilityServiceInfo info : services) {
            if (info.getId().contains(getPackageName())) {
                return true;
            }
        }
        return false;
    }

    @Override
    protected void onResume() {
        super.onResume();
        refreshPermissionStatus();
    }

    private void addButton(LinearLayout layout, String text, Runnable action) {
        Button btn = new Button(this);
        btn.setText(text);
        btn.setOnClickListener(v -> action.run());
        layout.addView(btn);
    }
}
