package com.hubery.byd.auto.ui

import android.content.Context
import android.content.Intent
import android.graphics.Color
import android.os.Build
import android.os.Bundle
import android.provider.Settings
import android.text.TextUtils
import android.view.Gravity
import android.view.View
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView
import android.widget.Toast
import androidx.core.app.ActivityCompat
import com.google.android.material.button.MaterialButton
import com.google.android.material.card.MaterialCardView
import com.google.android.material.switchmaterial.SwitchMaterial
import com.hubery.byd.auto.BuildConfig
import com.hubery.byd.auto.R
import com.hubery.byd.auto.manager.BluetoothKeyManager
import com.hubery.byd.auto.manager.FloatNavBarManager
import com.hubery.byd.auto.manager.NavBarCatalog
import com.hubery.byd.auto.manager.NavBarConfigurationStore
import com.hubery.byd.auto.manager.NavBarRecoveryManager
import com.hubery.byd.auto.manager.NavBarZone
import com.hubery.byd.auto.manager.RotationManager
import com.hubery.byd.auto.manager.RuntimePermissionRequests
import com.hubery.byd.auto.manager.SetupGuidePrefs
import com.hubery.byd.auto.manager.SetupStatus
import com.hubery.byd.auto.manager.SetupStatusChecker
import com.hubery.byd.auto.service.BYDCoreService
import com.hubery.byd.auto.service.BleDeviceService
import com.hubery.byd.auto.service.NavBarAccessibilityService
import com.hubery.byd.auto.util.FileLogger
import com.hubery.byd.auto.util.VehicleSystemInfo

class MainActivity : BaseActivity() {
    private lateinit var coreStatus: TextView
    private lateinit var accStatus: TextView
    private lateinit var bluetoothStatus: TextView
    private lateinit var navStatus: TextView
    private lateinit var navToggleSwitch: SwitchMaterial
    private lateinit var forceLandscapeSwitch: SwitchMaterial
    private lateinit var mappingSummary: TextView
    private lateinit var mappingBadgeButton: MaterialButton
    private lateinit var bleSummary: TextView
    private lateinit var navSummary: TextView
    private lateinit var dockCapacity: TextView
    private lateinit var dockLeftPreview: LinearLayout
    private lateinit var dockCenterPreview: LinearLayout
    private lateinit var dockRightPreview: LinearLayout
    private lateinit var hotkeyPreviewContainer: LinearLayout
    private lateinit var permSecureView: TextView
    private lateinit var permOverlayView: TextView
    private lateinit var permAccView: TextView
    private lateinit var permBtView: TextView
    private lateinit var immersiveStatusView: TextView
    private lateinit var dilinkInfoView: TextView
    private lateinit var versionView: TextView
    private lateinit var setupBanner: View
    private lateinit var setupBannerText: TextView

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        FileLogger.init(this)
        BluetoothKeyManager.init(this)
        startService(Intent(this, BYDCoreService::class.java))

        setContentView(R.layout.activity_main)
        CockpitNavRailHelper.bind(this, CockpitTab.HOME)
        bindViews()
        bindActions()
        refreshHomeState()
        NavBarRecoveryManager.ensureAccessibilityService(this)
        val autoShowGuide = maybeAutoShowSetupGuide()
        if (isBydCarEnvironment()) {
            // 车机环境下优先等待本地 ADB 完成静默授权，再检查是否仍有缺失权限需要弹窗兜底
            if (!autoShowGuide) {
                window.decorView.postDelayed({
                    if (!isFinishing && !isDestroyed) {
                        requestAllRuntimePermissions()
                        refreshHomeState()
                    }
                }, 2500L)
            }
        } else if (!autoShowGuide) {
            requestAllRuntimePermissions()
        }
        UpdatePromptController.scheduleStartupCheck(this)
        window.decorView.postDelayed({
            if (!isFinishing && ::bleSummary.isInitialized) {
                refreshHomeState()
            }
        }, 1000L)
    }

    private fun bindViews() {
        coreStatus = findViewById(R.id.tv_core_status)
        accStatus = findViewById(R.id.tv_home_acc_status)
        bluetoothStatus = findViewById(R.id.tv_bluetooth_status)
        navStatus = findViewById(R.id.tv_nav_status)
        navToggleSwitch = findViewById(R.id.switch_nav_bar_home)
        forceLandscapeSwitch = findViewById(R.id.switch_home_force_landscape)
        mappingSummary = findViewById(R.id.tv_home_mapping_summary)
        mappingBadgeButton = findViewById(R.id.btn_home_mapping_badge_btn)
        bleSummary = findViewById(R.id.tv_home_ble_summary)
        navSummary = findViewById(R.id.tv_home_nav_summary)
        dockCapacity = findViewById(R.id.tv_home_dock_capacity)
        dockLeftPreview = findViewById(R.id.home_dock_preview_left)
        dockCenterPreview = findViewById(R.id.home_dock_preview_center)
        dockRightPreview = findViewById(R.id.home_dock_preview_right)
        hotkeyPreviewContainer = findViewById(R.id.home_hotkey_preview_container)
        permSecureView = findViewById(R.id.tv_home_perm_secure)
        permOverlayView = findViewById(R.id.tv_home_perm_overlay)
        permAccView = findViewById(R.id.tv_home_perm_acc)
        permBtView = findViewById(R.id.tv_home_perm_bt)
        immersiveStatusView = findViewById(R.id.tv_home_immersive_status)
        dilinkInfoView = findViewById(R.id.tv_home_dilink_info)
        versionView = findViewById(R.id.tv_home_version)
        setupBanner = findViewById(R.id.card_setup_banner)
        setupBannerText = findViewById(R.id.tv_setup_banner)
    }

    private fun bindActions() {
        val setupGuideAction = {
            startActivity(Intent(this, SetupGuideActivity::class.java))
        }
        setupBanner.setOnClickListener { setupGuideAction() }
        findViewById<MaterialButton>(R.id.btn_setup_banner).setOnClickListener {
            setupGuideAction()
        }

        val bluetoothAction = {
            startActivity(Intent(this, BleConfigActivity::class.java))
        }
        findViewById<View>(R.id.card_bluetooth).setOnClickListener { bluetoothAction() }
        findViewById<MaterialButton>(R.id.btn_bluetooth_manage).setOnClickListener { bluetoothAction() }
        mappingBadgeButton.setOnClickListener { bluetoothAction() }

        val navLayoutAction = {
            startActivity(Intent(this, NavBarLayoutActivity::class.java))
        }
        val navSettingsAction = {
            startActivity(Intent(this, ImmersiveConfigActivity::class.java))
        }
        findViewById<View>(R.id.card_nav).setOnClickListener { navLayoutAction() }
        findViewById<MaterialButton>(R.id.btn_home_nav_layout).setOnClickListener { navLayoutAction() }
        findViewById<MaterialButton>(R.id.btn_nav_settings).setOnClickListener { navSettingsAction() }
        findViewById<View>(R.id.row_home_immersive_status).setOnClickListener { navSettingsAction() }

        val carToolsAction = {
            startActivity(Intent(this, CarToolsActivity::class.java))
        }
        findViewById<MaterialCardView>(R.id.card_home_permissions).setOnClickListener { carToolsAction() }
        findViewById<MaterialButton>(R.id.btn_home_car_tools).setOnClickListener { carToolsAction() }

        findViewById<MaterialButton>(R.id.btn_home_check_update).setOnClickListener {
            startActivity(Intent(this, UpdateActivity::class.java))
        }
    }

    /**
     * 首次启动或升级后首次打开时，如果核心授权还没完成，自动进入初始化向导。
     * 只自动弹一次，之后由首页横幅持续提醒。
     */
    private fun maybeAutoShowSetupGuide(): Boolean {
        if (SetupGuidePrefs.isAutoShown(this)) return false
        SetupGuidePrefs.markAutoShown(this)
        val status = SetupStatusChecker.captureLocal(this)
        if (status.coreReady) return false
        FileLogger.i(TAG, "Core setup incomplete, opening setup guide")
        startActivity(Intent(this, SetupGuideActivity::class.java))
        return true
    }

    private fun toggleNavigationBar() {
        val prefs = getSharedPreferences("app_prefs", Context.MODE_PRIVATE)
        val currentlyEnabled = prefs.getBoolean("nav_bar_enabled", true)
        val enable = !currentlyEnabled
        prefs.edit().putBoolean("nav_bar_enabled", enable).apply()

        if (enable) {
            NavBarRecoveryManager.ensureAccessibilityService(this)
            Toast.makeText(this, "自定义导航栏已开启", Toast.LENGTH_SHORT).show()
        } else {
            FloatNavBarManager.hide()
            Toast.makeText(this, "自定义导航栏已关闭", Toast.LENGTH_SHORT).show()
        }
        refreshHomeState()
    }

    private fun isBydCarEnvironment(): Boolean {
        if (isCarMode()) return true
        val identity = listOf(Build.MANUFACTURER, Build.BRAND, Build.MODEL)
            .joinToString(" ")
        return identity.contains("byd", ignoreCase = true)
    }

    private fun requestAllRuntimePermissions() {
        val needed = RuntimePermissionRequests.missing(this)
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
        CockpitNavRailHelper.refreshKeysBadge(this)

        val status = SetupStatusChecker.captureLocal(this)
        val accConnected = status.accessibilityReady
        accStatus.text = if (NavBarAccessibilityService.isRunning) {
            "● 无障碍已连接"
        } else if (accConnected) {
            "● 无障碍等待重连"
        } else {
            "● 无障碍未授权"
        }
        accStatus.setBackgroundResource(
            if (NavBarAccessibilityService.isRunning) R.drawable.bg_cockpit_pill_blue else R.drawable.bg_cockpit_pill_amber
        )
        accStatus.setTextColor(
            Color.parseColor(if (NavBarAccessibilityService.isRunning) "#8FD0FF" else "#FFC66D")
        )

        val bluetoothGranted = status.bluetoothLocation

        bluetoothStatus.text = if (bluetoothGranted) {
            getString(R.string.home_bluetooth_ready)
        } else {
            getString(R.string.home_permission_required)
        }
        val mappingCount = BluetoothKeyManager.getMappingCount()
        val mappingText = getString(R.string.home_summary_mapping_value, mappingCount)
        mappingSummary.text = mappingText
        mappingBadgeButton.text = mappingText
        bleSummary.text = if (BleDeviceService.isRunning) {
            getString(R.string.home_summary_ble_running)
        } else {
            getString(R.string.home_summary_ble_starting)
        }

        val navEnabled = getSharedPreferences("app_prefs", Context.MODE_PRIVATE)
            .getBoolean("nav_bar_enabled", true)
        navStatus.text = when {
            !navEnabled -> getString(R.string.home_nav_disabled)
            NavBarAccessibilityService.isRunning && FloatNavBarManager.isShowing ->
                getString(R.string.home_nav_running)
            else -> getString(R.string.home_nav_enabled)
        }
        navSummary.text = when {
            !navEnabled -> getString(R.string.home_summary_nav_disabled)
            FloatNavBarManager.isShowing -> getString(R.string.home_summary_nav_running)
            else -> getString(R.string.home_summary_nav_enabled)
        }

        navToggleSwitch.setOnCheckedChangeListener(null)
        navToggleSwitch.isChecked = navEnabled
        navToggleSwitch.setOnCheckedChangeListener { _, isChecked ->
            if (isChecked != getSharedPreferences("app_prefs", Context.MODE_PRIVATE)
                    .getBoolean("nav_bar_enabled", true)
            ) {
                toggleNavigationBar()
            }
        }

        forceLandscapeSwitch.setOnCheckedChangeListener(null)
        forceLandscapeSwitch.isChecked = RotationManager.isForceLandscapeEnabled(this)
        forceLandscapeSwitch.setOnCheckedChangeListener { _, isChecked ->
            RotationManager.setForceLandscapeEnabled(this, isChecked)
        }

        renderDockPreview()
        renderHotkeyPreview()
        renderPermissionGrid(status)
        renderSetupBanner(status)
        renderSystemSummary()
    }

    private fun renderDockPreview() {
        val config = NavBarConfigurationStore.load(this)
        val used = NavBarCatalog.widthUnits(config.allItems())
        dockCapacity.text = "当前底栏布局 · 已用 $used / ${NavBarCatalog.MAX_WIDTH_UNITS} 格"

        populatePreviewZone(dockLeftPreview, config.items(NavBarZone.LEFT), maxCount = 3)
        populatePreviewZone(dockCenterPreview, config.items(NavBarZone.CENTER), maxCount = 3)
        populatePreviewZone(dockRightPreview, config.items(NavBarZone.RIGHT), maxCount = 3)
    }

    private fun populatePreviewZone(
        container: LinearLayout,
        itemIds: List<String>,
        maxCount: Int
    ) {
        container.removeAllViews()
        itemIds.take(maxCount).forEach { id ->
            val def = NavBarCatalog.find(id) ?: return@forEach
            val chip = LinearLayout(this).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
                setBackgroundResource(R.drawable.bg_cockpit_inset_box)
                setPadding(dp(6), 0, dp(6), 0)
                layoutParams = LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.WRAP_CONTENT,
                    dp(26)
                ).apply {
                    marginEnd = dp(4)
                }
            }
            val icon = ImageView(this).apply {
                if (def.appPackageName != null) {
                    try {
                        setImageDrawable(packageManager.getApplicationIcon(def.appPackageName))
                    } catch (_: Exception) {
                        setImageResource(def.iconRes)
                    }
                } else {
                    setImageResource(def.iconRes)
                }
                layoutParams = LinearLayout.LayoutParams(dp(13), dp(13))
            }
            val label = TextView(this).apply {
                text = NavBarCatalog.displayLabel(this@MainActivity, def)
                setTextColor(Color.parseColor("#D7E5F5"))
                textSize = 9.5f
                maxLines = 1
                ellipsize = TextUtils.TruncateAt.END
                setPadding(dp(4), 0, 0, 0)
            }
            chip.addView(icon)
            chip.addView(label)
            container.addView(chip)
        }
    }

    private fun renderHotkeyPreview() {
        hotkeyPreviewContainer.removeAllViews()
        val mappings = BluetoothKeyManager.getMappings().toList().take(3)
        if (mappings.isEmpty()) {
            val empty = TextView(this).apply {
                text = "暂无已生效按键绑定，点击下方进入配置"
                gravity = Gravity.CENTER
                setTextColor(Color.parseColor("#667C94"))
                textSize = 12f
                setBackgroundResource(R.drawable.bg_cockpit_inset_box)
                layoutParams = LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.MATCH_PARENT,
                    dp(84)
                )
            }
            hotkeyPreviewContainer.addView(empty)
            return
        }

        mappings.forEachIndexed { index, (keyString, commandId) ->
            val segments = keyString.split("_")
            val hasClickType = segments.size >= 3 &&
                segments.last().toIntOrNull() in 0..2 &&
                segments[segments.lastIndex - 1].toIntOrNull() != null
            val clickType = if (hasClickType) segments.last().toIntOrNull() ?: 0 else 0
            val keyCode = when {
                hasClickType -> segments[segments.lastIndex - 1]
                segments.size >= 2 -> segments.last()
                else -> keyString
            }
            val rawDevice = when {
                hasClickType -> segments.dropLast(2).joinToString("_")
                segments.size >= 2 -> segments.dropLast(1).joinToString("_")
                else -> getString(R.string.ble_unknown_device)
            }
            val clickLabel = when (clickType) {
                1 -> "双击"
                2 -> "长按"
                else -> "单击"
            }

            val row = LinearLayout(this).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
                setBackgroundResource(R.drawable.bg_cockpit_inset_box)
                setPadding(dp(11), 0, dp(11), 0)
                layoutParams = LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.MATCH_PARENT,
                    dp(34)
                ).apply {
                    if (index > 0) topMargin = dp(6)
                }
            }
            row.addView(TextView(this).apply {
                text = "$rawDevice (Key $keyCode)"
                setTextColor(Color.parseColor("#F4F8FD"))
                textSize = 11.5f
                maxLines = 1
                ellipsize = TextUtils.TruncateAt.END
                layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
            })
            row.addView(TextView(this).apply {
                text = clickLabel
                setTextColor(Color.parseColor("#8FD0FF"))
                textSize = 10f
                gravity = Gravity.CENTER
                setBackgroundResource(R.drawable.bg_cockpit_pill_blue)
                setPadding(dp(8), dp(2), dp(8), dp(2))
            })
            row.addView(TextView(this).apply {
                text = "→ 指令 #$commandId"
                setTextColor(Color.parseColor("#7CEAC7"))
                textSize = 11f
                setPadding(dp(8), 0, 0, 0)
            })
            hotkeyPreviewContainer.addView(row)
        }
    }

    private fun renderPermissionGrid(status: SetupStatus) {
        applyPermBadge(permSecureView, "系统设置", status.writeSecureSettings)
        applyPermBadge(permOverlayView, "悬浮窗", status.overlay)
        applyPermBadge(permAccView, "无障碍服务", status.accessibilityReady)
        applyPermBadge(permBtView, "蓝牙定位", status.bluetoothLocation)
    }

    private fun renderSetupBanner(status: SetupStatus) {
        if (status.coreReady) {
            setupBanner.visibility = View.GONE
            return
        }
        setupBanner.visibility = View.VISIBLE
        val missing = status.missingCoreItems
        setupBannerText.text =
            "还有 ${missing.size} 项核心授权未完成：${missing.joinToString(" / ") { it.label }}"
    }

    private fun applyPermBadge(view: TextView, label: String, ok: Boolean) {
        view.text = if (ok) "✓ $label" else "✗ $label"
        view.setTextColor(Color.parseColor(if (ok) "#7CEAC7" else "#FFC66D"))
    }

    private fun renderSystemSummary() {
        val snapshot = VehicleSystemInfo.capture()
        val dilink = snapshot.displayOrFallback(snapshot.dilinkVersion, "DiLink 车机")
        val slot = snapshot.activeSlotLabel()
        dilinkInfoView.text = "$dilink · $slot"
        versionView.text = "v${BuildConfig.VERSION_NAME} (Code ${BuildConfig.VERSION_CODE})"

        val policy = try {
            Settings.Global.getString(contentResolver, "policy_control").orEmpty()
        } catch (_: Exception) {
            ""
        }
        immersiveStatusView.text = when {
            policy.contains("=*") -> "已启用：所有应用全局沉浸隐藏"
            policy.startsWith("immersive.navigation=") -> "已启用：按选定应用隐藏底栏"
            else -> "未开启全局沉浸，点击配置"
        }
    }

    private fun dp(value: Int): Int {
        return (value * resources.displayMetrics.density).toInt()
    }

    companion object {
        private const val TAG = "MainActivity"
        private const val REQ_PERMISSIONS = 1001
    }
}
