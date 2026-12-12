package com.hubery.byd.auto.ui

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.content.res.ColorStateList
import android.graphics.Color
import android.graphics.drawable.Drawable
import android.os.Build
import android.os.Bundle
import android.provider.Settings
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.ImageButton
import android.widget.ImageView
import android.widget.TextView
import android.widget.Toast
import androidx.core.content.ContextCompat
import androidx.lifecycle.lifecycleScope
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.RecyclerView
import com.google.android.material.button.MaterialButton
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import com.hubery.byd.auto.R
import com.hubery.byd.auto.manager.AppFreezeActionResult
import com.hubery.byd.auto.manager.AppFreezeManager
import com.hubery.byd.auto.manager.AppFreezeShell
import com.hubery.byd.auto.manager.PermissionAutoGrantManager
import com.hubery.byd.auto.service.NavBarAccessibilityService
import com.hubery.byd.auto.util.FileLogger
import com.hubery.byd.auto.util.VehicleSystemInfo
import com.hubery.byd.auto.adb.LocalAdbClient
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

data class FreezeAppItem(
    val name: String,
    val packageName: String,
    val icon: Drawable,
    val isDisabled: Boolean,
    val isSystemApp: Boolean
)

class CarToolsActivity : BaseActivity() {

    private lateinit var tvAdbStatus: TextView
    private lateinit var tvSystemInfo: TextView
    private lateinit var tvPermissionsSummary: TextView
    private lateinit var btnGrantAll: MaterialButton
    private lateinit var btnOpenDevSettings: MaterialButton
    private lateinit var btnRebootNormal: MaterialButton
    private lateinit var btnRebootBootloader: MaterialButton
    private lateinit var btnFilterAll: MaterialButton
    private lateinit var btnFilterDisabled: MaterialButton
    private lateinit var tvFreezeCount: TextView
    private lateinit var tvFreezeHint: TextView
    private lateinit var rvFreezeApps: RecyclerView

    private lateinit var adapter: FreezeAppAdapter
    private val allManageableApps = mutableListOf<FreezeAppItem>()
    private val displayedApps = mutableListOf<FreezeAppItem>()
    private var showDisabledOnly = false
    private var adbConnected = false

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_car_tools)

        bindViews()
        bindActions()
        configureRecyclerView()
        refreshAllState()
    }

    private fun bindViews() {
        tvAdbStatus = findViewById(R.id.tv_adb_status)
        tvSystemInfo = findViewById(R.id.tv_system_info)
        tvPermissionsSummary = findViewById(R.id.tv_permissions_summary)
        btnGrantAll = findViewById(R.id.btn_grant_all)
        btnOpenDevSettings = findViewById(R.id.btn_open_dev_settings)
        btnRebootNormal = findViewById(R.id.btn_reboot_normal)
        btnRebootBootloader = findViewById(R.id.btn_reboot_bootloader)
        btnFilterAll = findViewById(R.id.btn_filter_all)
        btnFilterDisabled = findViewById(R.id.btn_filter_disabled)
        tvFreezeCount = findViewById(R.id.tv_freeze_count)
        tvFreezeHint = findViewById(R.id.tv_freeze_hint)
        rvFreezeApps = findViewById(R.id.rv_freeze_apps)
    }

    private fun bindActions() {
        findViewById<ImageButton>(R.id.btn_back).setOnClickListener { finish() }

        btnGrantAll.setOnClickListener { triggerGrantAllPermissions() }
        btnOpenDevSettings.setOnClickListener { openDeveloperSettings() }
        btnRebootNormal.setOnClickListener { confirmPowerAction(toBootloader = false) }
        btnRebootBootloader.setOnClickListener { confirmPowerAction(toBootloader = true) }

        btnFilterAll.setOnClickListener {
            showDisabledOnly = false
            updateFilterButtons()
            applyAppFilter()
        }
        btnFilterDisabled.setOnClickListener {
            showDisabledOnly = true
            updateFilterButtons()
            applyAppFilter()
        }
    }

    private fun configureRecyclerView() {
        rvFreezeApps.layoutManager = LinearLayoutManager(this)
        adapter = FreezeAppAdapter(displayedApps) { item ->
            confirmToggleFreeze(item)
        }
        rvFreezeApps.adapter = adapter
        updateFilterButtons()
    }

    private fun refreshAllState() {
        renderSystemInfo()
        renderPermissionsSummary()
        refreshAdbAndApps()
    }

    private fun renderSystemInfo() {
        val snapshot = VehicleSystemInfo.capture()
        val socLabel = listOf(snapshot.socBoard, snapshot.boardPlatform)
            .filter { it.isNotBlank() }
            .joinToString(" / ")
            .ifEmpty { "未知" }
        val hwLabel = snapshot.displayOrFallback(snapshot.hardwareInfo)
        val blDetail = buildString {
            append(snapshot.bootloaderStatusLabel())
            if (snapshot.verifiedBootState.isNotBlank()) {
                append(" (${snapshot.verifiedBootState})")
            }
        }
        val adbPortLabel = if (snapshot.adbTcpPort.isNotBlank()) {
            snapshot.adbTcpPort
        } else {
            LocalAdbClient.getInstance(this).resolvedPort.toString()
        }

        tvSystemInfo.text = buildString {
            appendLine("DiLink 版本：${snapshot.displayOrFallback(snapshot.dilinkVersion)}")
            appendLine("MCU 版本：${snapshot.displayOrFallback(snapshot.mcuVersion)}")
            appendLine("SoC / 硬件：$socLabel · $hwLabel")
            appendLine("Bootloader：$blDetail")
            appendLine("活动槽位：${snapshot.activeSlotLabel()} · 加密：${snapshot.displayOrFallback(snapshot.cryptoState)}")
            append("本地 ADB 端口：$adbPortLabel")
        }
    }

    private fun renderPermissionsSummary() {
        val secureOk = ContextCompat.checkSelfPermission(
            this,
            Manifest.permission.WRITE_SECURE_SETTINGS
        ) == PackageManager.PERMISSION_GRANTED
        val overlayOk = Settings.canDrawOverlays(this)
        val accOk = NavBarAccessibilityService.isRunning ||
            PermissionAutoGrantManager.isAccessibilityServiceInSettings(this)
        val locationOk = ContextCompat.checkSelfPermission(
            this,
            Manifest.permission.ACCESS_FINE_LOCATION
        ) == PackageManager.PERMISSION_GRANTED
        val btOk = Build.VERSION.SDK_INT < Build.VERSION_CODES.S || (
            ContextCompat.checkSelfPermission(this, Manifest.permission.BLUETOOTH_CONNECT) == PackageManager.PERMISSION_GRANTED &&
                ContextCompat.checkSelfPermission(this, Manifest.permission.BLUETOOTH_ADVERTISE) == PackageManager.PERMISSION_GRANTED
            )
        val unknownInstallOk = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            packageManager.canRequestPackageInstalls()
        } else {
            true
        }

        tvPermissionsSummary.text = buildString {
            appendLine("系统设置权限：${flagLabel(secureOk)} · 悬浮窗：${flagLabel(overlayOk)}")
            appendLine("无障碍服务：${flagLabel(accOk)} · 定位/蓝牙：${flagLabel(locationOk && btOk)}")
            append("安装未知应用：${flagLabel(unknownInstallOk)}")
        }
    }

    private fun flagLabel(ok: Boolean): String = if (ok) "✓ 已就绪" else "✗ 未就绪"

    private fun refreshAdbAndApps() {
        lifecycleScope.launch {
            val (connected, port) = withContext(Dispatchers.IO) {
                val adb = LocalAdbClient.getInstance(applicationContext)
                val ok = try {
                    adb.generateConnection()
                } catch (_: Exception) {
                    false
                }
                ok to adb.resolvedPort
            }
            adbConnected = connected
            if (connected) {
                tvAdbStatus.text = getString(R.string.car_tools_adb_connected, port)
                tvAdbStatus.setTextColor(Color.parseColor("#83E9BD"))
                tvFreezeHint.setText(R.string.car_tools_freeze_hint_ready)
            } else {
                tvAdbStatus.setText(R.string.car_tools_adb_disconnected)
                tvAdbStatus.setTextColor(Color.parseColor("#FFB56B"))
                tvFreezeHint.setText(R.string.car_tools_freeze_hint_no_adb)
            }

            loadManageableApps()
        }
    }

    private suspend fun loadManageableApps() {
        val loaded = withContext(Dispatchers.IO) {
            val adbDisabled = AppFreezeManager.listDisabledPackages(applicationContext)
                .getOrDefault(emptySet())
            val pm = packageManager
            @Suppress("DEPRECATION")
            val packages = pm.getInstalledPackages(
                PackageManager.MATCH_DISABLED_COMPONENTS or PackageManager.GET_META_DATA
            )
            packages.mapNotNull { pkgInfo ->
                val appInfo = pkgInfo.applicationInfo ?: return@mapNotNull null
                val pkg = pkgInfo.packageName
                if (!AppFreezeShell.isValidPackageName(pkg) || AppFreezeShell.isProtectedPackage(pkg)) {
                    return@mapNotNull null
                }
                val isDisabled = !appInfo.enabled || pkg in adbDisabled
                val isSystem = (appInfo.flags and android.content.pm.ApplicationInfo.FLAG_SYSTEM) != 0
                val label = try {
                    pm.getApplicationLabel(appInfo).toString()
                } catch (_: Exception) {
                    pkg
                }
                val icon = try {
                    pm.getApplicationIcon(appInfo)
                } catch (_: Exception) {
                    ContextCompat.getDrawable(this@CarToolsActivity, R.drawable.ic_launcher)!!
                }
                FreezeAppItem(
                    name = label,
                    packageName = pkg,
                    icon = icon,
                    isDisabled = isDisabled,
                    isSystemApp = isSystem
                )
            }.sortedWith(
                compareByDescending<FreezeAppItem> { it.isDisabled }
                    .thenBy { it.name.lowercase() }
            )
        }

        allManageableApps.clear()
        allManageableApps.addAll(loaded)
        applyAppFilter()
    }

    private fun applyAppFilter() {
        displayedApps.clear()
        if (showDisabledOnly) {
            displayedApps.addAll(allManageableApps.filter { it.isDisabled })
        } else {
            displayedApps.addAll(allManageableApps)
        }
        val disabledCount = allManageableApps.count { it.isDisabled }
        tvFreezeCount.text = getString(
            R.string.car_tools_app_count,
            allManageableApps.size,
            disabledCount
        )
        adapter.notifyDataSetChanged()
    }

    private fun updateFilterButtons() {
        val activeBg = ColorStateList.valueOf(Color.parseColor("#277C68"))
        val inactiveBg = ColorStateList.valueOf(Color.parseColor("#1B2836"))
        val activeText = Color.parseColor("#FFFFFF")
        val inactiveText = Color.parseColor("#AEBBD0")

        btnFilterAll.backgroundTintList = if (!showDisabledOnly) activeBg else inactiveBg
        btnFilterAll.setTextColor(if (!showDisabledOnly) activeText else inactiveText)
        btnFilterDisabled.backgroundTintList = if (showDisabledOnly) activeBg else inactiveBg
        btnFilterDisabled.setTextColor(if (showDisabledOnly) activeText else inactiveText)
    }

    private fun triggerGrantAllPermissions() {
        btnGrantAll.isEnabled = false
        btnGrantAll.setText(R.string.car_tools_grant_running)
        FileLogger.i(TAG, "Manual full permission + whitelist grant triggered")

        PermissionAutoGrantManager.startAutoGrantProcess(
            context = this,
            forceToggle = false,
            callback = object : PermissionAutoGrantManager.Callback {
                override fun onGrantFinished(accessibilityServiceInSettings: Boolean) {
                    if (isFinishing || isDestroyed) return
                    btnGrantAll.isEnabled = true
                    btnGrantAll.setText(R.string.car_tools_grant_all)
                    renderPermissionsSummary()
                    refreshAdbAndApps()
                    Toast.makeText(
                        this@CarToolsActivity,
                        R.string.car_tools_grant_done,
                        Toast.LENGTH_SHORT
                    ).show()
                }
            },
            forceReapplyAll = true
        )
    }

    private fun openDeveloperSettings() {
        val candidates = listOf(
            Intent(Settings.ACTION_APPLICATION_DEVELOPMENT_SETTINGS),
            Intent(Settings.ACTION_SETTINGS)
        )
        for (intent in candidates) {
            try {
                if (intent.resolveActivity(packageManager) != null) {
                    startActivity(intent)
                    return
                }
            } catch (e: Exception) {
                FileLogger.w(TAG, "Failed opening settings ${intent.action}: ${e.message}")
            }
        }
        Toast.makeText(this, R.string.car_tools_dev_settings_unavailable, Toast.LENGTH_SHORT).show()
    }

    private fun confirmToggleFreeze(item: FreezeAppItem) {
        if (!adbConnected) {
            Toast.makeText(this, "本地 ADB 未连接，无法执行应用冻结或恢复", Toast.LENGTH_SHORT).show()
            return
        }
        val title = if (item.isDisabled) {
            getString(R.string.car_tools_restore_confirm_title, item.name)
        } else {
            getString(R.string.car_tools_freeze_confirm_title, item.name)
        }
        val message = if (item.isDisabled) {
            getString(R.string.car_tools_restore_confirm_msg, item.packageName)
        } else {
            getString(R.string.car_tools_freeze_confirm_msg, item.packageName)
        }
        val actionLabel = if (item.isDisabled) {
            R.string.car_tools_action_restore
        } else {
            R.string.car_tools_action_freeze
        }

        MaterialAlertDialogBuilder(this, R.style.ThemeOverlay_Hubery_BindingDialog)
            .setTitle(title)
            .setMessage(message)
            .setNegativeButton(android.R.string.cancel, null)
            .setPositiveButton(actionLabel) { _, _ ->
                executeToggleFreeze(item)
            }
            .show()
    }

    private fun executeToggleFreeze(item: FreezeAppItem) {
        lifecycleScope.launch {
            val result = if (item.isDisabled) {
                AppFreezeManager.restorePackage(this@CarToolsActivity, item.packageName)
            } else {
                AppFreezeManager.freezePackage(this@CarToolsActivity, item.packageName)
            }
            when (result) {
                is AppFreezeActionResult.Success -> {
                    Toast.makeText(this@CarToolsActivity, result.message, Toast.LENGTH_SHORT).show()
                    loadManageableApps()
                }
                is AppFreezeActionResult.Failed -> {
                    Toast.makeText(this@CarToolsActivity, result.message, Toast.LENGTH_LONG).show()
                }
            }
        }
    }

    private fun confirmPowerAction(toBootloader: Boolean) {
        val titleRes = if (toBootloader) {
            R.string.car_tools_bootloader_confirm_title
        } else {
            R.string.car_tools_reboot_confirm_title
        }
        val msgRes = if (toBootloader) {
            R.string.car_tools_bootloader_confirm_msg
        } else {
            R.string.car_tools_reboot_confirm_msg
        }

        MaterialAlertDialogBuilder(this, R.style.ThemeOverlay_Hubery_BindingDialog)
            .setTitle(titleRes)
            .setMessage(msgRes)
            .setNegativeButton(android.R.string.cancel, null)
            .setPositiveButton(android.R.string.ok) { _, _ ->
                lifecycleScope.launch {
                    val result = AppFreezeManager.rebootDevice(this@CarToolsActivity, toBootloader)
                    val msg = when (result) {
                        is AppFreezeActionResult.Success -> result.message
                        is AppFreezeActionResult.Failed -> result.message
                    }
                    Toast.makeText(this@CarToolsActivity, msg, Toast.LENGTH_LONG).show()
                }
            }
            .show()
    }

    companion object {
        private const val TAG = "CarToolsActivity"
    }
}

private class FreezeAppAdapter(
    private val items: List<FreezeAppItem>,
    private val onToggleClick: (FreezeAppItem) -> Unit
) : RecyclerView.Adapter<FreezeAppAdapter.ViewHolder>() {

    class ViewHolder(view: View) : RecyclerView.ViewHolder(view) {
        val icon: ImageView = view.findViewById(R.id.iv_app_icon)
        val name: TextView = view.findViewById(R.id.tv_app_name)
        val pkg: TextView = view.findViewById(R.id.tv_app_pkg)
        val state: TextView = view.findViewById(R.id.tv_app_state)
        val button: MaterialButton = view.findViewById(R.id.btn_toggle_freeze)
    }

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): ViewHolder {
        val view = LayoutInflater.from(parent.context)
            .inflate(R.layout.item_freeze_app, parent, false)
        return ViewHolder(view)
    }

    override fun onBindViewHolder(holder: ViewHolder, position: Int) {
        val item = items[position]
        holder.icon.setImageDrawable(item.icon)
        holder.name.text = item.name
        holder.pkg.text = item.packageName

        if (item.isDisabled) {
            holder.state.setText(R.string.car_tools_state_disabled)
            holder.state.setTextColor(Color.parseColor("#FFB56B"))
            holder.button.setText(R.string.car_tools_action_restore)
            holder.button.backgroundTintList = ColorStateList.valueOf(Color.parseColor("#277C68"))
        } else {
            holder.state.setText(R.string.car_tools_state_enabled)
            holder.state.setTextColor(Color.parseColor("#83E9BD"))
            holder.button.setText(R.string.car_tools_action_freeze)
            holder.button.backgroundTintList = ColorStateList.valueOf(Color.parseColor("#32475D"))
        }

        holder.button.setOnClickListener {
            onToggleClick(item)
        }
    }

    override fun getItemCount(): Int = items.size
}
