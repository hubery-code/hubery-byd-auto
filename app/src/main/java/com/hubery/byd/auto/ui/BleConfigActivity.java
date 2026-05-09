package com.hubery.byd.auto.ui;

import android.os.Bundle;
import android.widget.Button;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;

import androidx.appcompat.app.AppCompatActivity;

import com.hubery.byd.auto.service.BleDeviceService;

public class BleConfigActivity extends BaseActivity {

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        ScrollView scroll = new ScrollView(this);
        LinearLayout layout = new LinearLayout(this);
        layout.setOrientation(LinearLayout.VERTICAL);
        layout.setPadding(32, 32, 32, 32);
        scroll.addView(layout);
        setContentView(scroll);

        TextView title = new TextView(this);
        title.setText("蓝牙设备配置");
        title.setTextSize(20);
        layout.addView(title);

        TextView info = new TextView(this);
        info.setText("蓝牙 HID 遥控器：系统会自动将按键识别为 KeyEvent，在无障碍服务中拦截并映射。\n\n自定义 BLE 设备：输入 MAC 地址后连接。");
        layout.addView(info);

        EditText macInput = new EditText(this);
        macInput.setHint("BLE MAC 地址 (如 AA:BB:CC:DD:EE:FF)");
        layout.addView(macInput);

        addButton(layout, "连接 BLE 设备", () -> {
            String mac = macInput.getText().toString().trim();
            if (mac.isEmpty()) {
                Toast.makeText(this, "请输入 MAC", Toast.LENGTH_SHORT).show();
                return;
            }
            // BleDeviceService 连接逻辑
            Toast.makeText(this, "尝试连接: " + mac, Toast.LENGTH_SHORT).show();
        });

        addButton(layout, "启动蓝牙服务", () -> {
            startService(new android.content.Intent(this, BleDeviceService.class));
            Toast.makeText(this, "蓝牙服务已启动", Toast.LENGTH_SHORT).show();
        });
    }

    private void addButton(LinearLayout layout, String text, Runnable action) {
        Button btn = new Button(this);
        btn.setText(text);
        btn.setOnClickListener(v -> action.run());
        layout.addView(btn);
    }
}
