package com.hubery.byd.auto.ui

import android.content.pm.ActivityInfo
import android.os.Bundle
import android.widget.Toast
import android.view.View
import com.hubery.byd.auto.R
import com.hubery.byd.auto.manager.NavBarConfigurationStore
import com.hubery.byd.auto.manager.NavBarViewRenderer

class NavBarDebugActivity : BaseActivity() {

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        
        // 强制横屏，以便更好地模拟车机宽屏比例
        requestedOrientation = ActivityInfo.SCREEN_ORIENTATION_LANDSCAPE
        
        setContentView(R.layout.layout_custom_nav_bar)
        NavBarViewRenderer.render(
            findViewById(android.R.id.content),
            NavBarConfigurationStore.load(this)
        )

        // 简单的点击提示，模拟按键反馈
        val btnBack = findViewById<View>(R.id.nav_back)
        val btnHome = findViewById<View>(R.id.nav_home)
        val btnRecents = findViewById<View>(R.id.nav_recents)
        val btnSplit = findViewById<View>(R.id.nav_split)
        val btnLock = findViewById<View>(R.id.nav_lock_screen)
        val btnVentToggle = findViewById<View>(R.id.nav_ac_vent)
        val btnHeatToggle = findViewById<View>(R.id.nav_ac_heat)
        val btnEngineSound = findViewById<View>(R.id.nav_engine_sound)
        val btnTempDown = findViewById<View>(R.id.nav_ac_temp_down)
        val btnTempUp = findViewById<View>(R.id.nav_ac_temp_up)
        val btnFanDown = findViewById<View>(R.id.nav_ac_fan_down)
        val btnFanUp = findViewById<View>(R.id.nav_ac_fan_up)

        val clickListener = View.OnClickListener { v ->
            val msg = when (v.id) {
                R.id.nav_back -> "返回"
                R.id.nav_home -> "主页"
                R.id.nav_recents -> "最近任务"
                R.id.nav_split -> "分屏"
                R.id.nav_lock_screen -> "息屏"
                R.id.nav_ac_vent -> "座椅通风"
                R.id.nav_ac_heat -> "主驾座椅加热"
                R.id.nav_engine_sound -> "模拟音开关"
                R.id.nav_ac_temp_down -> "温度-"
                R.id.nav_ac_temp_up -> "温度+"
                R.id.nav_ac_fan_down -> "风量-"
                R.id.nav_ac_fan_up -> "风量+"
                else -> "未知按键"
            }
            Toast.makeText(this, "点击了: $msg", Toast.LENGTH_SHORT).show()
        }

        btnBack?.setOnClickListener(clickListener)
        btnHome?.setOnClickListener(clickListener)
        btnRecents?.setOnClickListener(clickListener)
        btnSplit?.setOnClickListener(clickListener)
        btnLock?.setOnClickListener(clickListener)
        btnVentToggle?.setOnClickListener(clickListener)
        btnHeatToggle?.setOnClickListener(clickListener)
        btnEngineSound?.setOnClickListener(clickListener)
        btnTempDown?.setOnClickListener(clickListener)
        btnTempUp?.setOnClickListener(clickListener)
        btnFanDown?.setOnClickListener(clickListener)
        btnFanUp?.setOnClickListener(clickListener)
    }
}
