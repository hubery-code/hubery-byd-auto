package com.hubery.byd.auto.ui;

import android.os.Bundle;
import android.util.Log;
import com.hubery.byd.auto.util.FileLogger;
import android.widget.Button;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;

import androidx.appcompat.app.AppCompatActivity;

import com.hubery.byd.auto.sdk.BYDAutoAcDevice;
import com.hubery.byd.auto.service.BYDCoreService;

public class AcControlActivity extends BaseActivity {
    private static final String TAG = "AcControlActivity";
    private BYDAutoAcDevice mAc;
    private TextView mStatus;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        mAc = BYDCoreService.acDevice;

        ScrollView scroll = new ScrollView(this);
        LinearLayout layout = new LinearLayout(this);
        layout.setOrientation(LinearLayout.VERTICAL);
        layout.setPadding(32, 32, 32, 32);
        scroll.addView(layout);
        setContentView(scroll);

        mStatus = new TextView(this);
        mStatus.setTextSize(16);
        layout.addView(mStatus);
        refreshStatus();

        addButton(layout, "开启空调", () -> {
            int ret = mAc != null ? mAc.start() : -999;
            String msg = "AC start => " + ret;
            FileLogger.d(TAG, "[AC_ACTION] " + msg);
            Toast.makeText(this, msg, Toast.LENGTH_SHORT).show();
            refreshStatus();
        });
        addButton(layout, "关闭空调", () -> {
            int ret = mAc != null ? mAc.stop() : -999;
            String msg = "AC stop => " + ret;
            FileLogger.d(TAG, "[AC_ACTION] " + msg);
            Toast.makeText(this, msg, Toast.LENGTH_SHORT).show();
            refreshStatus();
        });
        addButton(layout, "内循环", () -> {
            int ret = mAc != null ? mAc.setAcCycleMode(BYDAutoAcDevice.AC_CYCLEMODE_INLOOP) : -999;
            String msg = "AC inloop => " + ret;
            FileLogger.d(TAG, "[AC_ACTION] " + msg);
            Toast.makeText(this, msg, Toast.LENGTH_SHORT).show();
        });
        addButton(layout, "外循环", () -> {
            int ret = mAc != null ? mAc.setAcCycleMode(BYDAutoAcDevice.AC_CYCLEMODE_OUTLOOP) : -999;
            String msg = "AC outloop => " + ret;
            FileLogger.d(TAG, "[AC_ACTION] " + msg);
            Toast.makeText(this, msg, Toast.LENGTH_SHORT).show();
        });
        addButton(layout, "吹面", () -> {
            int ret = mAc != null ? mAc.setAcWindMode(BYDAutoAcDevice.AC_WINDMODE_FACE) : -999;
            String msg = "AC face => " + ret;
            FileLogger.d(TAG, "[AC_ACTION] " + msg);
            Toast.makeText(this, msg, Toast.LENGTH_SHORT).show();
        });
        addButton(layout, "吹脚", () -> {
            int ret = mAc != null ? mAc.setAcWindMode(BYDAutoAcDevice.AC_WINDMODE_FOOT) : -999;
            String msg = "AC foot => " + ret;
            FileLogger.d(TAG, "[AC_ACTION] " + msg);
            Toast.makeText(this, msg, Toast.LENGTH_SHORT).show();
        });
        addButton(layout, "吹面吹脚", () -> {
            int ret = mAc != null ? mAc.setAcWindMode(BYDAutoAcDevice.AC_WINDMODE_FACE_FOOT) : -999;
            String msg = "AC face_foot => " + ret;
            FileLogger.d(TAG, "[AC_ACTION] " + msg);
            Toast.makeText(this, msg, Toast.LENGTH_SHORT).show();
        });
        addButton(layout, "风量+1", () -> {
            int level = mAc != null ? mAc.getAcWindLevel() : 0;
            int ret = mAc != null ? mAc.setAcWindLevel(level + 1) : -999;
            String msg = "AC wind level=" + level + " set=" + ret;
            FileLogger.d(TAG, "[AC_ACTION] " + msg);
            Toast.makeText(this, msg, Toast.LENGTH_SHORT).show();
        });
        addButton(layout, "温度设为24度", () -> {
            int ret = mAc != null ? mAc.setAcTemperature(BYDAutoAcDevice.AREA_DRIVER, 240, 0, 0) : -999;
            String msg = "AC temp 24C => " + ret;
            FileLogger.d(TAG, "[AC_ACTION] " + msg);
            Toast.makeText(this, msg, Toast.LENGTH_SHORT).show();
        });
        addButton(layout, "刷新状态", this::refreshStatus);
    }

    private void refreshStatus() {
        if (mAc == null || !mAc.isAvailable()) {
            mStatus.setText("BYD AC 不可用（非车机环境）");
            return;
        }
        StringBuilder sb = new StringBuilder();
        sb.append("AC状态: ").append(mAc.getAcStartState() == BYDAutoAcDevice.AC_POWER_ON ? "开" : "关").append("\n");
        sb.append("压缩机: ").append(mAc.getAcCompressorMode()).append("\n");
        sb.append("循环: ").append(mAc.getAcCycleMode() == BYDAutoAcDevice.AC_CYCLEMODE_INLOOP ? "内" : "外").append("\n");
        sb.append("出风: ").append(mAc.getAcWindMode()).append("\n");
        sb.append("风量: ").append(mAc.getAcWindLevel()).append("\n");
        sb.append("主驾温度: ").append(mAc.getTemprature(BYDAutoAcDevice.AREA_DRIVER)).append("\n");
        sb.append("副驾温度: ").append(mAc.getTemprature(BYDAutoAcDevice.AREA_PASSENGER));
        mStatus.setText(sb.toString());
    }

    private void addButton(LinearLayout layout, String text, Runnable action) {
        Button btn = new Button(this);
        btn.setText(text);
        btn.setOnClickListener(v -> action.run());
        layout.addView(btn);
    }
}
