package com.hubery.byd.auto.sdk

import com.hubery.byd.auto.util.FileLogger
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/** 记录 native BYD 服务是否因系统权限策略拒绝车控调用。 */
object BYDPermissionState {
    private const val TAG = "BYDPermissionState"

    private val deniedState = MutableStateFlow(false)
    val denied: StateFlow<Boolean> = deniedState.asStateFlow()

    val isDenied: Boolean
        get() = deniedState.value

    @Synchronized
    fun markDenied(source: String) {
        if (deniedState.value) return
        deniedState.value = true
        FileLogger.w(
            TAG,
            "BYD vehicle control permission denied by system; source=$source"
        )
    }

    @Synchronized
    fun clear() {
        if (!deniedState.value) return
        deniedState.value = false
        FileLogger.i(TAG, "BYD permission denial state cleared after grant")
    }
}
