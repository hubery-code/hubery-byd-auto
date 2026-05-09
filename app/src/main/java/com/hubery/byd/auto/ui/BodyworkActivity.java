package com.hubery.byd.auto.ui;

import android.os.Bundle;
import android.widget.Button;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;

import androidx.appcompat.app.AppCompatActivity;

import com.hubery.byd.auto.sdk.BYDAutoBodyworkDevice;
import com.hubery.byd.auto.service.BYDCoreService;

public class BodyworkActivity extends BaseActivity {
    private BYDAutoBodyworkDevice mBody;
    private TextView mStatus;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        mBody = BYDCoreService.bodyworkDevice;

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

        addButton(layout, "刷新车身状态", this::refreshStatus);
    }

    private void refreshStatus() {
        if (mBody == null || !mBody.isAvailable()) {
            mStatus.setText("BYD Bodywork 不可用（非车机环境）");
            return;
        }
        StringBuilder sb = new StringBuilder();
        sb.append("VIN: ").append(mBody.getAutoVIN()).append("\n");
        sb.append("车型: ").append(mBody.getAutoModelName()).append("\n");
        sb.append("整车状态: ").append(mBody.getAutoSystemState()).append("\n");
        sb.append("电源档位: ").append(mBody.getPowerLevel()).append("\n");
        sb.append("主驾门: ").append(mBody.getDoorState(BYDAutoBodyworkDevice.AREA_DRIVER_DOOR)).append("\n");
        sb.append("副驾门: ").append(mBody.getDoorState(BYDAutoBodyworkDevice.AREA_PASSENGER_DOOR)).append("\n");
        sb.append("左后门: ").append(mBody.getDoorState(BYDAutoBodyworkDevice.AREA_REAR_LEFT_DOOR)).append("\n");
        sb.append("右后门: ").append(mBody.getDoorState(BYDAutoBodyworkDevice.AREA_REAR_RIGHT_DOOR)).append("\n");
        sb.append("后备箱: ").append(mBody.getDoorState(BYDAutoBodyworkDevice.AREA_TRUNK)).append("\n");
        sb.append("引擎盖: ").append(mBody.getDoorState(BYDAutoBodyworkDevice.AREA_ENGINE_HOOD)).append("\n");
        sb.append("车窗位置: ").append(mBody.getWindowOpenPercent()).append("\n");
        sb.append("方向盘: ").append(mBody.getSteeringWheelValue(0)).append("\n");
        sb.append("蓄电池电压: ").append(mBody.getBatteryVoltageLevel()).append("\n");
        sb.append("油量电量低: ").append(mBody.getFuelElecLowPower()).append("\n");
        sb.append("报警器: ").append(mBody.getAlarmState());
        mStatus.setText(sb.toString());
    }

    private void addButton(LinearLayout layout, String text, Runnable action) {
        Button btn = new Button(this);
        btn.setText(text);
        btn.setOnClickListener(v -> action.run());
        layout.addView(btn);
    }
}
