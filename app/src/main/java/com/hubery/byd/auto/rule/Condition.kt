package com.hubery.byd.auto.rule

data class Condition(
    var field: String,    // "acTemp", "speed", "powerLevel", "doorState"
    var operator: String, // ">", "<", "==", "!="
    var value: String     // 目标值
) {
    fun evaluate(actualValue: String): Boolean {
        return try {
            val actual = actualValue.toInt()
            val target = value.toInt()
            when (operator) {
                ">" -> actual > target
                "<" -> actual < target
                "==" -> actual == target
                "!=" -> actual != target
                ">=" -> actual >= target
                "<=" -> actual <= target
                else -> false
            }
        } catch (e: NumberFormatException) {
            when (operator) {
                "==" -> actualValue == value
                "!=" -> actualValue != value
                else -> false
            }
        }
    }
}
