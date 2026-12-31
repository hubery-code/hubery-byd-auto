package com.hubery.byd.auto

import android.app.Application
import android.content.Context
import com.hubery.byd.auto.util.AppDiagnostics
import com.hubery.byd.auto.util.FileLogger
import com.hubery.byd.auto.util.HiddenApiCompat

class DiagnosticApplication : Application() {

    override fun attachBaseContext(base: Context) {
        super.attachBaseContext(base)
        HiddenApiCompat.ensureInitialized(this)
    }

    override fun onCreate() {
        super.onCreate()
        FileLogger.init(this)
        HiddenApiCompat.logStatus()
        AppDiagnostics.initialize(this)
        com.hubery.byd.auto.voice.VoiceEngineManager.prepareEnvironment(this)
    }

    override fun onTrimMemory(level: Int) {
        FileLogger.w(TAG, "onTrimMemory level=$level")
        super.onTrimMemory(level)
    }

    override fun onLowMemory() {
        FileLogger.w(TAG, "onLowMemory")
        super.onLowMemory()
    }

    companion object {
        private const val TAG = "DiagnosticApplication"
    }
}
