package com.hubery.byd.auto.ui

import android.Manifest
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.provider.Settings
import android.widget.Button
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import android.widget.Toast
import androidx.core.app.ActivityCompat
import androidx.core.content.ContextCompat
import com.hubery.byd.auto.manager.FloatNavBarManager
import com.hubery.byd.auto.manager.PermissionAutoGrantManager
import com.hubery.byd.auto.service.BYDCoreService
import com.hubery.byd.auto.service.NavBarAccessibilityService
import com.hubery.byd.auto.util.FileLogger

class MainActivity : BaseActivity() {
    private lateinit var mPermissionStatus: TextView
    private lateinit var mLogPathView: TextView
    private val mainHandler = Handler(Looper.getMainLooper())

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        FileLogger.init(this)
        com.hubery.byd.auto.manager.BluetoothKeyManager.init(this)
        startService(Intent(this, BYDCoreService::class.java))

        val scroll = ScrollView(this)
        val layout = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(32, 32, 32, 32)
        }
        scroll.addView(layout)
        setContentView(scroll)

        val title = TextView(this).apply {
            text = "Hubery BYD Auto 控制面板"
            textSize = 24f
        }
        layout.addView(title)

        mPermissionStatus = TextView(this).apply {
            textSize = 14f
            setPadding(0, 16, 0, 16)
        }
        layout.addView(mPermissionStatus)

        mLogPathView = TextView(this).apply {
            textSize = 12f
            setPadding(0, 8, 0, 16)
        }
        layout.addView(mLogPathView)

        addButton(layout, "【权限】申请所有动态权限") { requestAllRuntimePermissions() }
        addButton(layout, "【权限】开启所有文件访问") { requestAllFilesAccess() }

        addButton(layout, "【全功能测试】硬件控制大满贯测试") { startActivity(Intent(this, HardwareTestActivity::class.java)) }
        addButton(layout, "【界面】预览空调悬浮窗") {
            if (!android.provider.Settings.canDrawOverlays(this)) {
                startActivityForResult(Intent(android.provider.Settings.ACTION_MANAGE_OVERLAY_PERMISSION, android.net.Uri.parse("package:$packageName")), 1234)
            } else {
                com.hubery.byd.auto.manager.FloatAcWindowManager.toggle(this)
            }
        }
        addButton(layout, "【UI调试】预览新底栏UI") { startActivity(Intent(this, NavBarDebugActivity::class.java)) }
        addButton(layout, "强制横屏开关") { 
            if (com.hubery.byd.auto.manager.RotationManager.isLandscapeForced()) {
                com.hubery.byd.auto.manager.RotationManager.removeForceLandscape(this)
            } else {
                com.hubery.byd.auto.manager.RotationManager.forceLandscape(this)
            }
        }
        addButton(layout, "空调控制") { startActivity(Intent(this, AcControlActivity::class.java)) }
        addButton(layout, "车身状态") { startActivity(Intent(this, BodyworkActivity::class.java)) }
        addButton(layout, "规则配置") { startActivity(Intent(this, RuleConfigActivity::class.java)) }
        addButton(layout, "实体按键映射 (方向盘/蓝牙)") { startActivity(Intent(this, BleConfigActivity::class.java)) }
        
        addButton(layout, "【开关】开启/关闭自定义悬浮导航栏") {
            val prefs = getSharedPreferences("app_prefs", Context.MODE_PRIVATE)
            val current = prefs.getBoolean("nav_bar_enabled", true)
            prefs.edit().putBoolean("nav_bar_enabled", !current).apply()
            
            if (!current) {
                // 开启
                com.hubery.byd.auto.manager.NavBarRecoveryManager.ensureNavBarShown(this)
                Toast.makeText(this, "悬浮导航栏已开启", Toast.LENGTH_SHORT).show()
            } else {
                // 关闭
                FloatNavBarManager.hide()
                Toast.makeText(this, "悬浮导航栏已彻底关闭", Toast.LENGTH_SHORT).show()
            }
        }
        
        addButton(layout, "隐藏系统导航栏配置") { startActivity(Intent(this, ImmersiveConfigActivity::class.java)) }
        addButton(layout, "恢复系统自带导航栏 (解决遮挡问题)") { 
            try {
                android.provider.Settings.Global.putString(contentResolver, "policy_control", "null")
                Toast.makeText(this, "已恢复系统自带导航栏！地图等应用将不再被遮挡。", Toast.LENGTH_LONG).show()
            } catch (e: SecurityException) {
                Toast.makeText(this, "缺少安全设置权限，请参考ADB提权！", Toast.LENGTH_LONG).show()
            }
        }

        refreshPermissionStatus()
        requestAllRuntimePermissions()
        
        // 自动提权 + 自动显示导航栏
        com.hubery.byd.auto.manager.NavBarRecoveryManager.ensureNavBarShown(this)
    }

    // ==================== 权限管理 ====================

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

    private fun requestAllFilesAccess() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            if (!android.os.Environment.isExternalStorageManager()) {
                try {
                    val intent = Intent(Settings.ACTION_MANAGE_APP_ALL_FILES_ACCESS_PERMISSION)
                    intent.data = Uri.parse("package:$packageName")
                    startActivity(intent)
                } catch (e: Exception) {
                    val intent = Intent(Settings.ACTION_MANAGE_ALL_FILES_ACCESS_PERMISSION)
                    startActivity(intent)
                }
            } else {
                Toast.makeText(this, "所有文件访问权限已开启", Toast.LENGTH_SHORT).show()
            }
        }
    }

    override fun onResume() {
        super.onResume()
        refreshPermissionStatus()
    }

    private fun refreshPermissionStatus() {
        val sb = StringBuilder()
        sb.append("核心权限状态:\n")
        sb.append("- 蓝牙: ").append(
            if (ContextCompat.checkSelfPermission(this, Manifest.permission.ACCESS_FINE_LOCATION) == PackageManager.PERMISSION_GRANTED) "已授权" else "未授权"
        ).append("\n")

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            sb.append("- 文件访问: ").append(
                if (android.os.Environment.isExternalStorageManager()) "已授权" else "未授权"
            ).append("\n")
        }
        
        mPermissionStatus.text = sb.toString()
        mLogPathView.text = "日志路径: " + FileLogger.getPrivateLogPath()
    }

    private fun addButton(layout: LinearLayout, text: String, action: Runnable) {
        val btn = Button(this).apply {
            this.text = text
            setOnClickListener { action.run() }
        }
        layout.addView(btn)
    }

    companion object {
        private const val TAG = "MainActivity"
        private const val REQ_PERMISSIONS = 1001
    }
}
