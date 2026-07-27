package com.hubery.byd.auto.rule

data class Event(
    var type: String,      // "temperature", "speed", "power", "time"
    var condition: String, // ">", "<", "==", "changed"
    var value: Int,
    var actionId: String   // 触发后执行的动作ID
)
