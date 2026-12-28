package com.hubery.byd.auto.ui

import android.content.Intent
import android.content.pm.PackageManager
import android.content.res.ColorStateList
import android.graphics.Color
import android.graphics.drawable.Drawable
import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.ImageView
import android.widget.TextView
import android.widget.Toast
import androidx.core.content.ContextCompat
import androidx.lifecycle.lifecycleScope
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.RecyclerView
import com.google.android.material.button.MaterialButton
import com.google.android.material.card.MaterialCardView
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import com.hubery.byd.auto.R
import com.hubery.byd.auto.manager.AppFreezeActionResult
import com.hubery.byd.auto.manager.AppFreezeManager
import com.hubery.byd.auto.manager.AppFreezeShell
import com.hubery.byd.auto.manager.BydSettingsLauncher
import com.hubery.byd.auto.manager.PermissionAutoGrantManager
import com.hubery.byd.auto.manager.SetupStatusChecker
import com.hubery.byd.auto.sdk.BYDPermissionState
import com.hubery.byd.auto.util.FileLogger
import com.hubery.byd.auto.util.VehicleSystemInfo
import com.hubery.byd.auto.adb.LocalAdbClient
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.collect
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
    private lateinit var tvBydPermissionWarning: TextView
    private lateinit var tvSpecDilink: TextView
    private lateinit var tvSpecMcu: TextView
    private lateinit var tvSpecSoc: TextView
    private lateinit var tvSpecBl: TextView
    private lateinit var tvSpecSlot: TextView
    private lateinit var tvSpecAdb: TextView
    private lateinit var tvPermSecure: TextView
    private lateinit var tvPermOverlay: TextView
    private lateinit var tvPermAcc: TextView
    private lateinit var tvPermBt: TextView
    private lateinit var tvPermInstall: TextView
    private lateinit var btnGrantAll: MaterialButton
    private lateinit var btnOpenDevSettings: MaterialButton
    private lateinit var btnOpenSetupGuide: MaterialButton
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
        CockpitNavRailHelper.bind(this, CockpitTab.TOOLS)

        bindViews()
        bindActions()
        configureRecyclerView()
        lifecycleScope.launch {
            BYDPermissionState.denied.collect { denied ->
                tvBydPermissionWarning.visibility = if (denied) View.VISIBLE else View.GONE
            }
        }
        refreshAllState()
    }

    private fun bindViews() {
        tvAdbStatus = findViewById(R.id.tv_adb_status)
        tvBydPermissionWarning = findViewById(R.id.tv_byd_permission_warning)
        tvSpecDilink = findViewById(R.id.tv_spec_dilink)
        tvSpecMcu = findViewById(R.id.tv_spec_mcu)
        tvSpecSoc = findViewById(R.id.tv_spec_soc)
        tvSpecBl = findViewById(R.id.tv_spec_bl)
        tvSpecSlot = findViewById(R.id.tv_spec_slot)
        tvSpecAdb = findViewById(R.id.tv_spec_adb)
        tvPermSecure = findViewById(R.id.tv_perm_secure)
        tvPermOverlay = findViewById(R.id.tv_perm_overlay)
        tvPermAcc = findViewById(R.id.tv_perm_acc)
        tvPermBt = findViewById(R.id.tv_perm_bt)
        tvPermInstall = findViewById(R.id.tv_perm_install)
        btnGrantAll = findViewById(R.id.btn_grant_all)
        btnOpenDevSettings = findViewById(R.id.btn_open_dev_settings)
        btnOpenSetupGuide = findViewById(R.id.btn_open_setup_guide)
        btnRebootNormal = findViewById(R.id.btn_reboot_normal)
        btnRebootBootloader = findViewById(R.id.btn_reboot_bootloader)
        btnFilterAll = findViewById(R.id.btn_filter_all)
        btnFilterDisabled = findViewById(R.id.btn_filter_disabled)
        tvFreezeCount = findViewById(R.id.tv_freeze_count)
        tvFreezeHint = findViewById(R.id.tv_freeze_hint)
        rvFreezeApps = findViewById(R.id.rv_freeze_apps)
    }

    private fun bindActions() {
        btnGrantAll.setOnClickListener { triggerGrantAllPermissions() }
        btnOpenDevSettings.setOnClickListener { openDeveloperSettings() }
        btnOpenSetupGuide.setOnClickListener {
            startActivity(Intent(this, SetupGuideActivity::class.java))
        }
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

        tvSpecDilink.text = snapshot.displayOrFallback(snapshot.dilinkVersion)
        tvSpecMcu.text = snapshot.displayOrFallback(snapshot.mcuVersion)
        tvSpecSoc.text = "$socLabel · $hwLabel"
        tvSpecBl.text = blDetail
        tvSpecSlot.text = "${snapshot.activeSlotLabel()} · ${snapshot.displayOrFallback(snapshot.cryptoState)}"
        tvSpecAdb.text = "127.0.0.1:$adbPortLabel"
    }

    private fun renderPermissionsSummary() {
        val status = SetupStatusChecker.captureLocal(this)
        applyPermPill(tvPermSecure, "系统设置权限", status.writeSecureSettings)
        applyPermPill(tvPermOverlay, "悬浮窗", status.overlay)
        applyPermPill(tvPermAcc, "无障碍服务", status.accessibilityReady)
        applyPermPill(tvPermBt, "定位与蓝牙", status.bluetoothLocation)
        applyPermPill(tvPermInstall, "未知来源安装", status.unknownInstall)
    }

    private fun applyPermPill(view: TextView, label: String, ok: Boolean) {
        view.text = if (ok) "✓ $label" else "✗ $label"
        view.setBackgroundResource(if (ok) R.drawable.bg_cockpit_pill_mint else R.drawable.bg_cockpit_pill_amber)
        view.setTextColor(Color.parseColor(if (ok) "#7CEAC7" else "#FFC66D"))
    }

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
                tvAdbStatus.setBackgroundResource(R.drawable.bg_cockpit_pill_mint)
                tvAdbStatus.setTextColor(Color.parseColor("#7CEAC7"))
                tvFreezeHint.setText(R.string.car_tools_freeze_hint_ready)
            } else {
                tvAdbStatus.setText(R.string.car_tools_adb_disconnected)
                tvAdbStatus.setBackgroundResource(R.drawable.bg_cockpit_pill_amber)
                tvAdbStatus.setTextColor(Color.parseColor("#FFC66D"))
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
        val activeBg = ColorStateList.valueOf(Color.parseColor("#1E9E7A"))
        val inactiveBg = ColorStateList.valueOf(Color.parseColor("#101A28"))
        val activeText = Color.parseColor("#FFFFFF")
        val inactiveText = Color.parseColor("#9BB0C6")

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
                override fun onGrantFinished(result: PermissionAutoGrantManager.GrantResult) {
                    if (isFinishing || isDestroyed) return
                    btnGrantAll.isEnabled = true
                    btnGrantAll.setText(R.string.car_tools_grant_all)
                    renderPermissionsSummary()
                    refreshAdbAndApps()
                    if (!result.adbConnected) {
                        showAdbGuidanceDialog()
                    } else {
                        Toast.makeText(
                            this@CarToolsActivity,
                            R.string.car_tools_grant_done,
                            Toast.LENGTH_SHORT
                        ).show()
                    }
                }
            },
            forceReapplyAll = true,
            adbWaitAttempts = 5
        )
    }

    private fun openDeveloperSettings() {
        if (!BydSettingsLauncher.openAdbSettings(this)) {
            Toast.makeText(this, R.string.car_tools_dev_settings_unavailable, Toast.LENGTH_SHORT).show()
        }
    }

    private fun showAdbGuidanceDialog() {
        MaterialAlertDialogBuilder(this, R.style.ThemeOverlay_Hubery_BindingDialog)
            .setTitle("本地 ADB 未连接")
            .setMessage("自动授权需要车机本地 ADB。请先打开 ADB 开关，或使用初始化向导手动完成无障碍、悬浮窗等核心授权。")
            .setNegativeButton(android.R.string.cancel, null)
            .setNeutralButton("手动引导") { _, _ ->
                startActivity(Intent(this, SetupGuideActivity::class.java))
            }
            .setPositiveButton("打开 ADB 开关") { _, _ ->
                if (!BydSettingsLauncher.openAdbSettings(this)) {
                    Toast.makeText(
                        this,
                        R.string.car_tools_dev_settings_unavailable,
                        Toast.LENGTH_SHORT
                    ).show()
                }
            }
            .show()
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
        val card: MaterialCardView = view.findViewById(R.id.card_freeze_item_root)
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
            holder.card.strokeColor = Color.parseColor("#47F5A623")
            holder.state.setText(R.string.car_tools_state_disabled)
            holder.state.setBackgroundResource(R.drawable.bg_cockpit_pill_amber)
            holder.state.setTextColor(Color.parseColor("#FFC66D"))
            holder.button.setText(R.string.car_tools_action_restore)
            holder.button.backgroundTintList = ColorStateList.valueOf(Color.parseColor("#1E9E7A"))
            holder.button.strokeWidth = 0
            holder.button.setTextColor(Color.parseColor("#FFFFFF"))
        } else {
            holder.card.strokeColor = Color.parseColor("#223347")
            holder.state.setText(R.string.car_tools_state_enabled)
            holder.state.setBackgroundResource(R.drawable.bg_cockpit_pill_mint)
            holder.state.setTextColor(Color.parseColor("#7CEAC7"))
            holder.button.setText(R.string.car_tools_action_freeze)
            holder.button.backgroundTintList = ColorStateList.valueOf(Color.parseColor("#2B161B"))
            holder.button.strokeColor = ColorStateList.valueOf(Color.parseColor("#6B2D36"))
            holder.button.strokeWidth = (1 * holder.itemView.resources.displayMetrics.density).toInt()
            holder.button.setTextColor(Color.parseColor("#FF8E97"))
        }

        holder.button.setOnClickListener {
            onToggleClick(item)
        }
    }

    override fun getItemCount(): Int = items.size
}
