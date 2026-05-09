package com.hubery.byd.auto.receiver;

import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.util.Log;

import com.hubery.byd.auto.service.BYDCoreService;
import com.hubery.byd.auto.service.BleDeviceService;
import com.hubery.byd.auto.service.FloatViewService;

public class CoreBootReceiver extends BroadcastReceiver {
    private static final String TAG = "CoreBootReceiver";

    @Override
    public void onReceive(Context context, Intent intent) {
        if (Intent.ACTION_BOOT_COMPLETED.equals(intent.getAction())) {
            Log.d(TAG, "Boot completed, starting services");
            context.startService(new Intent(context, BYDCoreService.class));
            context.startService(new Intent(context, FloatViewService.class));
            context.startService(new Intent(context, BleDeviceService.class));
        }
    }
}
