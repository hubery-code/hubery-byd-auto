package com.hubery.byd.auto.ui

import android.os.Bundle
import android.widget.Button
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import android.widget.Toast
import com.hubery.byd.auto.sdk.BYDAutoAcDevice
import com.hubery.byd.auto.sdk.BYDEventListener
import com.hubery.byd.auto.util.FileLogger

class AcControlActivity : BaseActivity() {
    private var ac: BYDAutoAcDevice? = null
    private lateinit var mStatus: TextView

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        ac = BYDAutoAcDevice(this)

        val scroll = ScrollView(this)
        val layout = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(32, 32, 32, 32)
        }
        scroll.addView(layout)
        setContentView(scroll)

        mStatus = TextView(this).apply {
            textSize = 16f
        }
        layout.addView(mStatus)

        updateAcStatus("初始化完成。API是否可用: ${ac?.isAvailable}")

        // 注册监听器
        ac?.registerListener(this, object : BYDEventListener.OnBYDEventCallback {
            override fun onDataChanged(
                deviceType: Int,
                eventType: Int,
                value: Int,
                doubleValue: Double,
                bufData: ByteArray?,
                data: Any?
            ) {
                runOnUiThread {
                    updateAcStatus(
                        """
                        AC 状态更新:
                        - 开关状态: ${ac?.getAcStartState()}
                        - 压缩机模式: ${ac?.getAcCompressorMode()}
                        - 循环模式: ${ac?.getAcCycleMode()}
                        - 风向模式: ${ac?.getAcWindMode()}
                        - 风量等级: ${ac?.getAcWindLevel()}
                        """.trimIndent()
                    )
                }
            }
            override fun onError(code: Int, msg: String) {
            }
        })


        addButton(layout, "开启空调") {
            val ret = ac?.start() ?: -999
            val msg = "AC start => $ret"
            FileLogger.d(TAG, "[AC_ACTION] $msg")
            Toast.makeText(this, msg, Toast.LENGTH_SHORT).show()
        }
        addButton(layout, "关闭空调") {
            val ret = ac?.stop() ?: -999
            val msg = "AC stop => $ret"
            FileLogger.d(TAG, "[AC_ACTION] $msg")
            Toast.makeText(this, msg, Toast.LENGTH_SHORT).show()
        }
        addButton(layout, "内循环") {
            val ret = ac?.setAcCycleMode(1) ?: -999
            val msg = "AC inloop => $ret"
            FileLogger.d(TAG, "[AC_ACTION] $msg")
            Toast.makeText(this, msg, Toast.LENGTH_SHORT).show()
        }
        addButton(layout, "外循环") {
            val ret = ac?.setAcCycleMode(0) ?: -999
            val msg = "AC outloop => $ret"
            FileLogger.d(TAG, "[AC_ACTION] $msg")
            Toast.makeText(this, msg, Toast.LENGTH_SHORT).show()
        }
        addButton(layout, "吹面") {
            val ret = ac?.setAcWindMode(1) ?: -999
            val msg = "AC face => $ret"
            FileLogger.d(TAG, "[AC_ACTION] $msg")
            Toast.makeText(this, msg, Toast.LENGTH_SHORT).show()
        }
        addButton(layout, "吹脚") {
            val ret = ac?.setAcWindMode(3) ?: -999
            val msg = "AC foot => $ret"
            FileLogger.d(TAG, "[AC_ACTION] $msg")
            Toast.makeText(this, msg, Toast.LENGTH_SHORT).show()
        }
        addButton(layout, "风量+1") {
            val level = ac?.getAcWindLevel() ?: 0
            val ret = ac?.setAcWindLevel(level + 1) ?: -999
            val msg = "AC wind level=$level set=$ret"
            FileLogger.d(TAG, "[AC_ACTION] $msg")
            Toast.makeText(this, msg, Toast.LENGTH_SHORT).show()
        }
        addButton(layout, "刷新状态") { refreshStatus() }
    }

    private fun updateAcStatus(statusText: String) {
        mStatus.text = statusText
    }

    private fun refreshStatus() {
        val currAc = ac
        if (currAc == null || !currAc.isAvailable) {
            mStatus.text = "BYD AC 不可用（非车机环境）"
            return
        }
        val sb = StringBuilder()
        sb.append("AC状态: ").append(if (currAc.getAcStartState() == 1) "开" else "关").append("\n")
        sb.append("压缩机: ").append(currAc.getAcCompressorMode()).append("\n")
        sb.append("循环: ").append(if (currAc.getAcCycleMode() == 1) "内" else "外").append("\n")
        sb.append("出风: ").append(currAc.getAcWindMode()).append("\n")
        sb.append("风量: ").append(currAc.getAcWindLevel()).append("\n")
        sb.append("主驾温度: ").append(currAc.getTemprature(0)).append("\n")
        sb.append("副驾温度: ").append(currAc.getTemprature(1))
        mStatus.text = sb.toString()
    }

    private fun addButton(layout: LinearLayout, text: String, action: Runnable) {
        val btn = Button(this).apply {
            this.text = text
            setOnClickListener { action.run() }
        }
        layout.addView(btn)
    }

    companion object {
        private const val TAG = "AcControlActivity"
    }
}
