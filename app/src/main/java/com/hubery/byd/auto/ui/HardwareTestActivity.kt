package com.hubery.byd.auto.ui

import android.os.Bundle
import android.widget.Button
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import android.widget.Toast
import androidx.appcompat.app.AppCompatActivity
import androidx.lifecycle.lifecycleScope
import com.hubery.byd.auto.R
import com.hubery.byd.auto.sdk.BYDPermissionState
import com.hubery.byd.auto.sdk.BYDAutoAcDevice
import com.hubery.byd.auto.sdk.BYDAutoDoorLockDevice
import com.hubery.byd.auto.sdk.BYDAutoLightDevice
import com.hubery.byd.auto.sdk.BYDAutoSettingDevice
import com.hubery.byd.auto.sdk.BYDAutoTyreDevice
import com.hubery.byd.auto.util.FileLogger
import kotlinx.coroutines.flow.collect
import kotlinx.coroutines.launch

class HardwareTestActivity : AppCompatActivity() {
    private lateinit var ac: BYDAutoAcDevice
    private lateinit var door: BYDAutoDoorLockDevice
    private lateinit var light: BYDAutoLightDevice
    private lateinit var setting: BYDAutoSettingDevice
    private lateinit var tyre: BYDAutoTyreDevice
    private lateinit var statusText: TextView
    private lateinit var permissionWarning: TextView

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        ac = BYDAutoAcDevice(this)
        door = BYDAutoDoorLockDevice(this)
        light = BYDAutoLightDevice(this)
        setting = BYDAutoSettingDevice(this)
        tyre = BYDAutoTyreDevice(this)

        val scroll = ScrollView(this)
        val layout = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(32, 32, 32, 32)
        }
        scroll.addView(layout)
        setContentView(scroll)

        permissionWarning = TextView(this).apply {
            text = getString(R.string.byd_permission_denied_warning)
            textSize = 14f
            setTextColor(0xFFFFC66D.toInt())
            setPadding(0, 0, 0, 24)
            visibility = android.view.View.GONE
        }
        layout.addView(permissionWarning)
        lifecycleScope.launch {
            BYDPermissionState.denied.collect { denied ->
                permissionWarning.visibility = if (denied) android.view.View.VISIBLE else android.view.View.GONE
            }
        }

        statusText = TextView(this).apply {
            textSize = 14f
            setPadding(0, 0, 0, 32)
        }
        layout.addView(statusText)

        status("初始化完成。API是否可用:\nAC=${ac.isAvailable}\nDoor=${door.isAvailable}\nSetting=${setting.isAvailable}\nTyre=${tyre.isAvailable}\nLight=${light.isAvailable}")

        addButton(layout, "【空调】打开空调") {
            val ret = ac.start()
            status("空调打开结果: $ret")
        }
        addButton(layout, "【空调】关闭空调") {
            val ret = ac.stop()
            status("空调关闭结果: $ret")
        }

        addButton(layout, "【车门】锁车门 (整车)") {
            door.lockDoors()
            status("发送了锁门指令")
        }
        addButton(layout, "【车门】解锁门 (整车)") {
            door.unlockDoors()
            status("发送了解锁指令")
        }

        addButton(layout, "【胎压】读取左前轮(0)胎压") {
            val p = tyre.getTyrePressureValue(0)
            status("左前轮胎压: $p")
        }

        addButton(layout, "【座椅】主驾通风 (发送状态1)") {
            val ret = setting.setSeatVentilatingState(BYDAutoSettingDevice.SEAT_DRIVER, 1)
            status("主驾通风状态1: $ret")
        }
        addButton(layout, "【座椅】主驾通风 (发送状态2)") {
            val ret = setting.setSeatVentilatingState(BYDAutoSettingDevice.SEAT_DRIVER, 2)
            status("主驾通风状态2: $ret")
        }
        addButton(layout, "【座椅】主驾通风 (发送状态3)") {
            val ret = setting.setSeatVentilatingState(BYDAutoSettingDevice.SEAT_DRIVER, 3)
            status("主驾通风状态3: $ret")
        }

        addButton(layout, "【座椅】主驾加热 (发送状态1)") {
            val ret = setting.setSeatHeatingState(BYDAutoSettingDevice.SEAT_DRIVER, 1)
            status("主驾加热状态1: $ret")
        }
        addButton(layout, "【座椅】主驾加热 (发送状态2)") {
            val ret = setting.setSeatHeatingState(BYDAutoSettingDevice.SEAT_DRIVER, 2)
            status("主驾加热状态2: $ret")
        }
        addButton(layout, "【座椅】主驾加热 (发送状态3)") {
            val ret = setting.setSeatHeatingState(BYDAutoSettingDevice.SEAT_DRIVER, 3)
            status("主驾加热状态3: $ret")
        }

        addButton(layout, "【车灯】打开日行灯") {
            val ret = light.setDayTimeLightState(1)
            status("打开日行灯结果: $ret")
        }
        addButton(layout, "【车灯】关闭日行灯") {
            val ret = light.setDayTimeLightState(0)
            status("关闭日行灯结果: $ret")
        }
    }

    private fun status(msg: String) {
        statusText.text = msg
        FileLogger.i("HardwareTest", "[用户操作] $msg")
        Toast.makeText(this, msg, Toast.LENGTH_SHORT).show()
    }

    private fun addButton(layout: LinearLayout, text: String, action: Runnable) {
        val btn = Button(this).apply {
            this.text = text
            setOnClickListener { action.run() }
        }
        layout.addView(btn)
    }
}
