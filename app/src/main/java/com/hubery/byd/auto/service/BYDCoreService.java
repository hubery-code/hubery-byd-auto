package com.hubery.byd.auto.service;

import android.app.Service;
import android.content.Intent;
import android.os.IBinder;
import android.util.Log;

import com.hubery.byd.auto.sdk.BYDAutoAcDevice;
import com.hubery.byd.auto.sdk.BYDAutoBodyworkDevice;
import com.hubery.byd.auto.sdk.BYDAutoDoorLockDevice;
import com.hubery.byd.auto.sdk.BYDAutoSettingDevice;

public class BYDCoreService extends Service {
    private static final String TAG = "BYDCoreService";
    public static BYDAutoAcDevice acDevice;
    public static BYDAutoBodyworkDevice bodyworkDevice;
    public static BYDAutoDoorLockDevice doorLockDevice;
    public static BYDAutoSettingDevice settingDevice;

    @Override
    public void onCreate() {
        super.onCreate();
        Log.d(TAG, "BYDCoreService created");
        acDevice = new BYDAutoAcDevice(this);
        bodyworkDevice = new BYDAutoBodyworkDevice(this);
        doorLockDevice = new BYDAutoDoorLockDevice(this);
        settingDevice = new BYDAutoSettingDevice(this);
    }

    @Override
    public int onStartCommand(Intent intent, int flags, int startId) {
        return START_STICKY;
    }

    @Override
    public IBinder onBind(Intent intent) { return null; }
}
