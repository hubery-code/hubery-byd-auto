package com.hubery.byd.auto

import android.app.Application
import com.hubery.byd.auto.util.AppDiagnostics
import com.hubery.byd.auto.util.FileLogger

class DiagnosticApplication : Application() {

    override fun onCreate() {
        super.onCreate()
        FileLogger.init(this)
        AppDiagnostics.initialize(this)
        com.hubery.byd.auto.voice.DoubaoVoiceEngineManager.prepareEnvironment(this)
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
