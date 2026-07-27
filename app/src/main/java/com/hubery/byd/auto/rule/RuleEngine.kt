package com.hubery.byd.auto.rule

import android.content.Context
import android.util.Log
import com.hubery.byd.auto.sdk.BYDAutoAcDevice
import com.hubery.byd.auto.service.BYDCoreService
import org.json.JSONException
import org.json.JSONObject

class RuleEngine {

    val rules: MutableList<Rule> = mutableListOf()

    data class Rule(
        var id: String = "",
        var name: String = "",
        var enabled: Boolean = false,
        var conditions: MutableList<Condition> = mutableListOf(),
        var actions: MutableList<Action> = mutableListOf()
    )

    fun addRule(rule: Rule) {
        rules.add(rule)
    }

    fun checkAndExecute(context: Context, field: String, actualValue: String) {
        for (rule in rules) {
            if (!rule.enabled) continue
            var allMatch = true
            for (c in rule.conditions) {
                if (c.field == field) {
                    if (!c.evaluate(actualValue)) {
                        allMatch = false
                        break
                    }
                }
            }
            if (allMatch) {
                executeActions(context, rule.actions)
            }
        }
    }

    private fun executeActions(context: Context, actions: List<Action>) {
        val ac = BYDCoreService.acDevice
        for (action in actions) {
            Log.d(TAG, "Executing action: ${action.type}")
            when (action.type) {
                "ac_start" -> ac?.start()
                "ac_stop" -> ac?.stop()
                "ac_set_temp" -> try {
                    val obj = JSONObject(action.params)
                    val type = obj.optInt("type", 0)
                    val value = obj.optInt("value", 240)
                    ac?.setAcTemperature(type, value, 0, 0)
                } catch (e: JSONException) {
                }
                "ac_set_cycle" -> try {
                    val obj = JSONObject(action.params)
                    val mode = obj.optInt("mode", BYDAutoAcDevice.AC_CYCLEMODE_INLOOP)
                    ac?.setAcCycleMode(mode)
                } catch (e: JSONException) {
                }
            }
        }
    }

    companion object {
        private const val TAG = "RuleEngine"
    }
}
