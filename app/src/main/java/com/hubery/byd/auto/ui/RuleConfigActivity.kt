package com.hubery.byd.auto.ui

import android.os.Bundle
import android.widget.Button
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import android.widget.Toast
import com.hubery.byd.auto.rule.Action
import com.hubery.byd.auto.rule.Condition
import com.hubery.byd.auto.rule.RuleEngine

class RuleConfigActivity : BaseActivity() {
    private val mEngine = RuleEngine()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val scroll = ScrollView(this)
        val layout = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(32, 32, 32, 32)
        }
        scroll.addView(layout)
        setContentView(scroll)

        val title = TextView(this).apply {
            text = "规则引擎（示例）"
            textSize = 20f
        }
        layout.addView(title)

        addButton(layout, "添加示例规则: 温度>30度→开空调") {
            val rule = RuleEngine.Rule().apply {
                id = "rule_1"
                name = "高温自动开空调"
                enabled = true
                conditions.add(Condition("acTemp", ">", "300"))
                actions.add(Action("act_1", "ac_start", "", "{}"))
            }
            mEngine.addRule(rule)
            Toast.makeText(this, "规则已添加", Toast.LENGTH_SHORT).show()
        }

        addButton(layout, "手动触发检测") {
            mEngine.checkAndExecute(this, "acTemp", "350")
            Toast.makeText(this, "检测完成", Toast.LENGTH_SHORT).show()
        }
    }

    private fun addButton(layout: LinearLayout, text: String, action: Runnable) {
        val btn = Button(this).apply {
            this.text = text
            setOnClickListener { action.run() }
        }
        layout.addView(btn)
    }
}
