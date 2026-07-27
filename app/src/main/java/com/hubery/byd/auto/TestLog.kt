package com.hubery.byd.auto
import android.util.Log
import com.hubery.byd.auto.util.FileLogger
object TestLog {
    fun dumpMethods(target: Any?) {
        if (target == null) return
        target.javaClass.methods.forEach {
            if (it.name == "registerListener") {
                FileLogger.i("TestLog", "Method: " + it.toString())
            }
        }
    }
}
