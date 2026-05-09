package com.hubery.byd.auto.service;

import android.app.Service;
import android.content.Intent;
import android.graphics.PixelFormat;
import android.os.IBinder;
import android.view.Gravity;
import android.view.LayoutInflater;
import android.view.View;
import android.view.WindowManager;
import android.widget.Button;
import android.widget.LinearLayout;
import android.widget.Toast;

import com.hubery.byd.auto.R;
import com.hubery.byd.auto.sdk.BYDAutoAcDevice;

public class FloatViewService extends Service {
    private WindowManager mWindowManager;
    private View mFloatView;
    private BYDAutoAcDevice mAcDevice;

    @Override
    public void onCreate() {
        super.onCreate();
        mAcDevice = new BYDAutoAcDevice(this);
        showFloatWindow();
    }

    @Override
    public IBinder onBind(Intent intent) { return null; }

    private void showFloatWindow() {
        mWindowManager = (WindowManager) getSystemService(WINDOW_SERVICE);
        WindowManager.LayoutParams params = new WindowManager.LayoutParams(
                WindowManager.LayoutParams.WRAP_CONTENT,
                WindowManager.LayoutParams.WRAP_CONTENT,
                WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
                WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE,
                PixelFormat.TRANSLUCENT);
        params.gravity = Gravity.TOP | Gravity.START;
        params.x = 100;
        params.y = 100;

        LinearLayout layout = new LinearLayout(this);
        layout.setOrientation(LinearLayout.VERTICAL);
        layout.setBackgroundColor(0xCC000000);

        Button btnAcOn = new Button(this);
        btnAcOn.setText("开空调");
        btnAcOn.setOnClickListener(v -> {
            int ret = mAcDevice.start();
            Toast.makeText(this, "AC start=" + ret, Toast.LENGTH_SHORT).show();
        });

        Button btnAcOff = new Button(this);
        btnAcOff.setText("关空调");
        btnAcOff.setOnClickListener(v -> {
            int ret = mAcDevice.stop();
            Toast.makeText(this, "AC stop=" + ret, Toast.LENGTH_SHORT).show();
        });

        layout.addView(btnAcOn);
        layout.addView(btnAcOff);
        mFloatView = layout;
        mWindowManager.addView(mFloatView, params);
    }

    @Override
    public void onDestroy() {
        super.onDestroy();
        if (mFloatView != null) mWindowManager.removeView(mFloatView);
    }
}
