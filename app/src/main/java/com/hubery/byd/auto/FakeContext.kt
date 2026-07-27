package com.hubery.byd.auto

import android.content.Context
import android.content.ContextWrapper
import android.content.pm.PackageManager
import android.util.Log

class FakeContext(base: Context) : ContextWrapper(base) {

    override fun enforceCallingOrSelfPermission(permission: String, message: String?) {
        Log.i("FakeContext", "Bypassed enforceCallingOrSelfPermission for $permission")
    }

    override fun enforceCallingPermission(permission: String, message: String?) {
        Log.i("FakeContext", "Bypassed enforceCallingPermission for $permission")
    }

    override fun enforcePermission(permission: String, pid: Int, uid: Int, message: String?) {
        Log.i("FakeContext", "Bypassed enforcePermission for $permission")
    }

    override fun checkCallingOrSelfPermission(permission: String): Int {
        Log.i("FakeContext", "Bypassed checkCallingOrSelfPermission for $permission")
        return PackageManager.PERMISSION_GRANTED
    }

    override fun checkCallingPermission(permission: String): Int {
        Log.i("FakeContext", "Bypassed checkCallingPermission for $permission")
        return PackageManager.PERMISSION_GRANTED
    }

    override fun checkPermission(permission: String, pid: Int, uid: Int): Int {
        Log.i("FakeContext", "Bypassed checkPermission for $permission")
        return PackageManager.PERMISSION_GRANTED
    }
}
