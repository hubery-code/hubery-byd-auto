package com.hubery.byd.auto.ui

import android.Manifest
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.os.Bundle
import android.widget.TextView
import android.widget.Toast
import androidx.core.app.ActivityCompat
import androidx.core.content.ContextCompat
import com.google.android.material.button.MaterialButton
import com.google.android.material.card.MaterialCardView
import com.hubery.byd.auto.R
import com.hubery.byd.auto.manager.FloatNavBarManager
import com.hubery.byd.auto.manager.NavBarRecoveryManager
import com.hubery.byd.auto.service.BYDCoreService
import com.hubery.byd.auto.service.BleDeviceService
import com.hubery.byd.auto.service.NavBarAccessibilityService
import com.hubery.byd.auto.util.FileLogger

class MainActivity : BaseActivity() {
    private lateinit var coreStatus: TextView
    private lateinit var bluetoothStatus: TextView
    private lateinit var navStatus: TextView
    private lateinit var navToggleButton: MaterialButton

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        FileLogger.init(this)
        com.hubery.byd.auto.manager.BluetoothKeyManager.init(this)
        startService(Intent(this, BYDCoreService::class.java))

        setContentView(R.layout.activity_main)
        bindViews()
        bindActions()
        refreshHomeState()
        requestAllRuntimePermissions()
        NavBarRecoveryManager.ensureNavBarShown(this)
    }

    private fun bindViews() {
        coreStatus = findViewById(R.id.tv_core_status)
        bluetoothStatus = findViewById(R.id.tv_bluetooth_status)
        navStatus = findViewById(R.id.tv_nav_status)
        navToggleButton = findViewById(R.id.btn_nav_toggle)
    }

    private fun bindActions() {
        val bluetoothAction = {
            startActivity(Intent(this, BleConfigActivity::class.java))
        }
        findViewById<MaterialCardView>(R.id.card_bluetooth).setOnClickListener { bluetoothAction() }
        findViewById<MaterialButton>(R.id.btn_bluetooth_manage).setOnClickListener { bluetoothAction() }

        findViewById<MaterialCardView>(R.id.card_nav).setOnClickListener {
            toggleNavigationBar()
        }
        navToggleButton.setOnClickListener {
            toggleNavigationBar()
        }
        findViewById<TextView>(R.id.btn_nav_settings).setOnClickListener {
            startActivity(Intent(this, ImmersiveConfigActivity::class.java))
        }
    }

    private fun toggleNavigationBar() {
        val prefs = getSharedPreferences("app_prefs", Context.MODE_PRIVATE)
        val currentlyEnabled = prefs.getBoolean("nav_bar_enabled", true)
        val enable = !currentlyEnabled
        prefs.edit().putBoolean("nav_bar_enabled", enable).apply()

        if (enable) {
            NavBarRecoveryManager.ensureNavBarShown(this)
            Toast.makeText(this, "自定义导航栏已开启", Toast.LENGTH_SHORT).show()
        } else {
            FloatNavBarManager.hide()
            Toast.makeText(this, "自定义导航栏已关闭", Toast.LENGTH_SHORT).show()
        }
        refreshHomeState()
    }

    private fun requestAllRuntimePermissions() {
        val needed = mutableListOf<String>()

        if (ContextCompat.checkSelfPermission(this, Manifest.permission.ACCESS_FINE_LOCATION) != PackageManager.PERMISSION_GRANTED) {
            needed.add(Manifest.permission.ACCESS_FINE_LOCATION)
        }

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            if (ContextCompat.checkSelfPermission(this, Manifest.permission.BLUETOOTH_SCAN) != PackageManager.PERMISSION_GRANTED) {
                needed.add(Manifest.permission.BLUETOOTH_SCAN)
            }
            if (ContextCompat.checkSelfPermission(this, Manifest.permission.BLUETOOTH_CONNECT) != PackageManager.PERMISSION_GRANTED) {
                needed.add(Manifest.permission.BLUETOOTH_CONNECT)
            }
            if (ContextCompat.checkSelfPermission(this, Manifest.permission.BLUETOOTH_ADVERTISE) != PackageManager.PERMISSION_GRANTED) {
                needed.add(Manifest.permission.BLUETOOTH_ADVERTISE)
            }
        }

        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.R) {
            if (ContextCompat.checkSelfPermission(this, Manifest.permission.WRITE_EXTERNAL_STORAGE) != PackageManager.PERMISSION_GRANTED) {
                needed.add(Manifest.permission.WRITE_EXTERNAL_STORAGE)
            }
        }

        if (needed.isNotEmpty()) {
            ActivityCompat.requestPermissions(this, needed.toTypedArray(), REQ_PERMISSIONS)
        }
    }

    override fun onRequestPermissionsResult(
        requestCode: Int,
        permissions: Array<out String>,
        grantResults: IntArray
    ) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults)
        if (requestCode == REQ_PERMISSIONS) {
            // BLE 服务可能早于权限对话框启动；再次 start 会触发其幂等重试。
            startService(Intent(this, BleDeviceService::class.java))
            refreshHomeState()
        }
    }

    override fun onResume() {
        super.onResume()
        if (::coreStatus.isInitialized) {
            refreshHomeState()
        }
    }

    private fun refreshHomeState() {
        coreStatus.text = getString(R.string.home_core_running)

        val bluetoothGranted = ContextCompat.checkSelfPermission(
            this,
            Manifest.permission.ACCESS_FINE_LOCATION
        ) == PackageManager.PERMISSION_GRANTED &&
            (Build.VERSION.SDK_INT < Build.VERSION_CODES.S ||
                ContextCompat.checkSelfPermission(
                    this,
                    Manifest.permission.BLUETOOTH_CONNECT
                ) == PackageManager.PERMISSION_GRANTED &&
                ContextCompat.checkSelfPermission(
                    this,
                    Manifest.permission.BLUETOOTH_ADVERTISE
                ) == PackageManager.PERMISSION_GRANTED)

        bluetoothStatus.text = if (bluetoothGranted) {
            getString(R.string.home_bluetooth_ready)
        } else {
            getString(R.string.home_permission_required)
        }

        val navEnabled = getSharedPreferences("app_prefs", Context.MODE_PRIVATE)
            .getBoolean("nav_bar_enabled", true)
        navStatus.text = when {
            !navEnabled -> getString(R.string.home_nav_disabled)
            NavBarAccessibilityService.isRunning && FloatNavBarManager.isShowing ->
                getString(R.string.home_nav_running)
            else -> getString(R.string.home_nav_enabled)
        }
        navToggleButton.text = if (navEnabled) {
            getString(R.string.home_nav_turn_off)
        } else {
            getString(R.string.home_nav_turn_on)
        }
    }

    companion object {
        private const val REQ_PERMISSIONS = 1001
    }
}
