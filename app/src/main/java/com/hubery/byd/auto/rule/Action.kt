package com.hubery.byd.auto.rule

data class Action(
    var id: String,
    var type: String, // "ac_start", "ac_stop", "ac_set_temp", "window_open", "lock_door"
    var target: String, // 目标设备/区域
    var params: String // 参数（JSON格式）
)
