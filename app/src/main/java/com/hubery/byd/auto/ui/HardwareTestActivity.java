package com.hubery.byd.auto.ui;

import android.os.Bundle;
import android.widget.Button;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;

import androidx.appcompat.app.AppCompatActivity;

import com.hubery.byd.auto.sdk.BYDAutoAcDevice;
import com.hubery.byd.auto.sdk.BYDAutoDoorLockDevice;
import com.hubery.byd.auto.sdk.BYDAutoLightDevice;
import com.hubery.byd.auto.sdk.BYDAutoSettingDevice;
import com.hubery.byd.auto.sdk.BYDAutoTyreDevice;

public class HardwareTestActivity extends AppCompatActivity {
    private BYDAutoAcDevice ac;
    private BYDAutoDoorLockDevice door;
    private BYDAutoLightDevice light;
    private BYDAutoSettingDevice setting;
    private BYDAutoTyreDevice tyre;

    private TextView statusText;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);

        ac = new BYDAutoAcDevice(this);
        door = new BYDAutoDoorLockDevice(this);
        light = new BYDAutoLightDevice(this);
        setting = new BYDAutoSettingDevice(this);
        tyre = new BYDAutoTyreDevice(this);

        ScrollView scroll = new ScrollView(this);
        LinearLayout layout = new LinearLayout(this);
        layout.setOrientation(LinearLayout.VERTICAL);
        layout.setPadding(32, 32, 32, 32);
        scroll.addView(layout);
        setContentView(scroll);

        statusText = new TextView(this);
        statusText.setTextSize(14);
        statusText.setPadding(0, 0, 0, 32);
        layout.addView(statusText);

        status("初始化完成。API是否可用:\nAC=" + ac.isAvailable() + "\nDoor=" + door.isAvailable() 
                + "\nSetting=" + setting.isAvailable() + "\nTyre=" + tyre.isAvailable() + "\nLight=" + light.isAvailable());

        addButton(layout, "【空调】打开空调", () -> {
            int ret = ac.start();
            status("空调打开结果: " + ret);
        });
        addButton(layout, "【空调】关闭空调", () -> {
            int ret = ac.stop();
            status("空调关闭结果: " + ret);
        });

        addButton(layout, "【车门】锁车门 (整车)", () -> {
            door.lockDoors();
            status("发送了锁门指令");
        });
        addButton(layout, "【车门】解锁门 (整车)", () -> {
            door.unlockDoors();
            status("发送了解锁指令");
        });

        addButton(layout, "【胎压】读取左前轮(0)胎压", () -> {
            int p = tyre.getTyrePressureValue(0);
            status("左前轮胎压: " + p);
        });

        addButton(layout, "【座椅】打开主驾座椅通风 (1档)", () -> {
            int ret = setting.setSeatVentilatingState(BYDAutoSettingDevice.SEAT_DRIVER, 1);
            status("主驾通风1档: " + ret);
        });
        addButton(layout, "【座椅】关闭主驾座椅通风", () -> {
            int ret = setting.setSeatVentilatingState(BYDAutoSettingDevice.SEAT_DRIVER, 0);
            status("主驾通风关闭: " + ret);
        });

        addButton(layout, "【座椅】打开主驾座椅加热 (1档)", () -> {
            int ret = setting.setSeatHeatingState(BYDAutoSettingDevice.SEAT_DRIVER, 1);
            status("主驾加热1档: " + ret);
        });
        addButton(layout, "【座椅】关闭主驾座椅加热", () -> {
            int ret = setting.setSeatHeatingState(BYDAutoSettingDevice.SEAT_DRIVER, 0);
            status("主驾加热关闭: " + ret);
        });

        addButton(layout, "【车灯】打开日行灯", () -> {
            int ret = light.setDayTimeLightState(1);
            status("打开日行灯结果: " + ret);
        });
        addButton(layout, "【车灯】关闭日行灯", () -> {
            int ret = light.setDayTimeLightState(0);
            status("关闭日行灯结果: " + ret);
        });
    }

    private void status(String msg) {
        statusText.setText(msg);
        com.hubery.byd.auto.util.FileLogger.i("HardwareTest", "[用户操作] " + msg);
        Toast.makeText(this, msg, Toast.LENGTH_SHORT).show();
    }

    private void addButton(LinearLayout layout, String text, Runnable action) {
        Button btn = new Button(this);
        btn.setText(text);
        btn.setOnClickListener(v -> action.run());
        layout.addView(btn);
    }
}
