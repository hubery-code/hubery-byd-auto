package com.hubery.byd.auto.ui

import android.os.Bundle
import android.widget.Button
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import com.hubery.byd.auto.sdk.BYDAutoBodyworkDevice

class BodyworkActivity : BaseActivity() {
    private var bodyworkDevice: BYDAutoBodyworkDevice? = null
    private lateinit var mStatus: TextView

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        bodyworkDevice = BYDAutoBodyworkDevice(this)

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
        refreshStatus()

        addButton(layout, "刷新车身状态") { refreshStatus() }
    }

    private fun refreshStatus() {
        val body = bodyworkDevice
        if (body == null || !body.isAvailable) {
            mStatus.text = "BYD Bodywork 不可用（非车机环境）"
            return
        }
        val sb = java.lang.StringBuilder()
        sb.append("VIN: ").append(body.getAutoVIN()).append("\n")
        sb.append("车型: ").append(body.getAutoModelName()).append("\n")
        sb.append("整车状态: ").append(body.getAutoSystemState()).append("\n")
        sb.append("电源档位: ").append(body.getPowerLevel()).append("\n")
        sb.append("主驾门: ").append(body.getDoorState(BYDAutoBodyworkDevice.DRIVER_DOOR)).append("\n")
        sb.append("副驾门: ").append(body.getDoorState(BYDAutoBodyworkDevice.PASSENGER_DOOR)).append("\n")
        sb.append("左后门: ").append(body.getDoorState(BYDAutoBodyworkDevice.REAR_LEFT)).append("\n")
        sb.append("右后门: ").append(body.getDoorState(BYDAutoBodyworkDevice.REAR_RIGHT)).append("\n")
        sb.append("后备箱: ").append(body.getDoorState(BYDAutoBodyworkDevice.TRUNK)).append("\n")
        sb.append("引擎盖: ").append(body.getDoorState(BYDAutoBodyworkDevice.HOOD)).append("\n")
        sb.append("蓄电池电压: ").append(body.getBatteryVoltageLevel()).append("\n")
        sb.append("油量电量低: ").append(body.getFuelElecLowPower()).append("\n")
        sb.append("报警器: ").append(body.getAlarmState())
        mStatus.text = sb.toString()
    }

    private fun addButton(layout: LinearLayout, text: String, action: Runnable) {
        val btn = Button(this).apply {
            this.text = text
            setOnClickListener { action.run() }
        }
        layout.addView(btn)
    }
}
