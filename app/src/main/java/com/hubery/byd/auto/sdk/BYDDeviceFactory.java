package com.hubery.byd.auto.sdk;

import android.content.Context;
import java.lang.reflect.Constructor;

public class BYDDeviceFactory {
    public static <T> T create(Class<T> cls, Context context) {
        try {
            Constructor<T> constructor = cls.getDeclaredConstructor(Context.class);
            constructor.setAccessible(true);
            return constructor.newInstance(context);
        } catch (Exception e) {
            e.printStackTrace();
            return null;
        }
    }
}
