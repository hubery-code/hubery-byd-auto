package com.hubery.byd.auto.ui

import android.graphics.Color
import android.os.Bundle
import android.view.View
import android.widget.TextView
import android.widget.Toast
import androidx.core.app.ActivityCompat
import androidx.lifecycle.lifecycleScope
import com.google.android.material.button.MaterialButton
import com.hubery.byd.auto.R
import com.hubery.byd.auto.manager.BydSettingsLauncher
import com.hubery.byd.auto.manager.PermissionAutoGrantManager
import com.hubery.byd.auto.manager.RuntimePermissionRequests
import com.hubery.byd.auto.manager.SetupGuidePrefs
import com.hubery.byd.auto.manager.SetupStatus
import com.hubery.byd.auto.manager.SetupStatusChecker
import com.hubery.byd.auto.util.FileLogger
import kotlinx.coroutines.launch

/**
 * 全新车机首次安装向导：
 * 1. 引导开启车机本地 ADB（优先 BYD 系统 ADB 开关页）
 * 2. 通过本地 ADB 一键自动授权
 * 3. ADB 不可用时给出手动授权入口
 */
class SetupGuideActivity : BaseActivity() {

    private lateinit var tvAdbStatus: TextView
    private lateinit var tvAdbDetail: TextView
    private lateinit var tvPermAdb: TextView
    private lateinit var tvPermSecure: TextView
    private lateinit var tvPermOverlay: TextView
    private lateinit var tvPermAcc: TextView
    private lateinit var tvPermBt: TextView
    private lateinit var tvPermInstall: TextView
    private lateinit var tvGrantProgress: TextView
    private lateinit var tvSummary: TextView
    private lateinit var btnAutoGrant: MaterialButton

    private var grantInProgress = false

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        SetupGuidePrefs.markAutoShown(this)
        setContentView(R.layout.activity_setup_guide)
        bindViews()
        bindActions()
    }

    override fun onResume() {
        super.onResume()
        if (::tvAdbStatus.isInitialized) {
            refreshStatus()
        }
    }

    private fun bindViews() {
        tvAdbStatus = findViewById(R.id.tv_guide_adb_status)
        tvAdbDetail = findViewById(R.id.tv_guide_adb_detail)
        tvPermAdb = findViewById(R.id.tv_guide_perm_adb)
        tvPermSecure = findViewById(R.id.tv_guide_perm_secure)
        tvPermOverlay = findViewById(R.id.tv_guide_perm_overlay)
        tvPermAcc = findViewById(R.id.tv_guide_perm_acc)
        tvPermBt = findViewById(R.id.tv_guide_perm_bt)
        tvPermInstall = findViewById(R.id.tv_guide_perm_install)
        tvGrantProgress = findViewById(R.id.tv_guide_grant_progress)
        tvSummary = findViewById(R.id.tv_guide_summary)
        btnAutoGrant = findViewById(R.id.btn_guide_auto_grant)
    }

    private fun bindActions() {
        findViewById<MaterialButton>(R.id.btn_guide_open_adb).setOnClickListener {
            if (!BydSettingsLauncher.openAdbSettings(this)) {
                Toast.makeText(this, "未找到 ADB 设置入口，请手动打开系统开发者选项", Toast.LENGTH_LONG).show()
            }
        }
        findViewById<MaterialButton>(R.id.btn_guide_recheck).setOnClickListener {
            tvSummary.text = "正在检测本地 ADB 与权限状态…"
            refreshStatus()
        }
        btnAutoGrant.setOnClickListener { startAutoGrant() }

        findViewById<MaterialButton>(R.id.btn_guide_request_runtime).setOnClickListener {
            requestRuntimePermissions()
        }
        findViewById<MaterialButton>(R.id.btn_guide_open_accessibility).setOnClickListener {
            if (!BydSettingsLauncher.openAccessibilitySettings(this)) {
                Toast.makeText(this, "未找到无障碍设置入口", Toast.LENGTH_SHORT).show()
            }
        }
        findViewById<MaterialButton>(R.id.btn_guide_open_overlay).setOnClickListener {
            if (!BydSettingsLauncher.openOverlaySettings(this)) {
                Toast.makeText(this, "未找到悬浮窗权限入口", Toast.LENGTH_SHORT).show()
            }
        }
        findViewById<MaterialButton>(R.id.btn_guide_open_autostart).setOnClickListener {
            if (!BydSettingsLauncher.openAutoStartSettings(this)) {
                Toast.makeText(this, "未找到自启动管理入口，请在应用详情中手动设置", Toast.LENGTH_SHORT).show()
            }
        }
        findViewById<MaterialButton>(R.id.btn_guide_open_unknown_install).setOnClickListener {
            if (!BydSettingsLauncher.openUnknownInstallSettings(this)) {
                Toast.makeText(this, "未找到未知来源安装入口", Toast.LENGTH_SHORT).show()
            }
        }
        findViewById<MaterialButton>(R.id.btn_guide_open_app_details).setOnClickListener {
            if (!BydSettingsLauncher.openAppDetails(this)) {
                Toast.makeText(this, "无法打开应用详情", Toast.LENGTH_SHORT).show()
            }
        }
        findViewById<MaterialButton>(R.id.btn_guide_finish).setOnClickListener {
            SetupGuidePrefs.markCompleted(this)
            finish()
        }
        findViewById<MaterialButton>(R.id.btn_guide_skip).setOnClickListener {
            finish()
        }
    }

    private fun refreshStatus() {
        lifecycleScope.launch {
            val status = SetupStatusChecker.capture(this@SetupGuideActivity)
            if (isFinishing || isDestroyed) return@launch
            render(status)
        }
    }

    private fun render(status: SetupStatus) {
        if (status.adbConnected) {
            tvAdbStatus.text = "● 本地 ADB 已连接 (${status.adbPort})"
            tvAdbStatus.setBackgroundResource(R.drawable.bg_cockpit_pill_mint)
            tvAdbStatus.setTextColor(Color.parseColor("#7CEAC7"))
            tvAdbDetail.text = "本地 ADB 已连接 · 127.0.0.1:${status.adbPort}"
            tvAdbDetail.setTextColor(Color.parseColor("#7CEAC7"))
        } else {
            tvAdbStatus.setText(R.string.setup_guide_adb_disconnected)
            tvAdbStatus.setBackgroundResource(R.drawable.bg_cockpit_pill_amber)
            tvAdbStatus.setTextColor(Color.parseColor("#FFC66D"))
            tvAdbDetail.text = "本地 ADB 未连接 · 请先开启车机 ADB"
            tvAdbDetail.setTextColor(Color.parseColor("#FFC66D"))
        }

        renderPerm(tvPermAdb, "本地 ADB", status.adbConnected)
        renderPerm(tvPermSecure, "系统设置", status.writeSecureSettings)
        renderPerm(tvPermOverlay, "悬浮窗", status.overlay)
        renderPerm(tvPermAcc, "无障碍服务", status.accessibilityReady)
        renderPerm(tvPermBt, "定位与蓝牙", status.bluetoothLocation)
        renderPerm(tvPermInstall, "未知来源安装", status.unknownInstall)

        if (grantInProgress) {
            btnAutoGrant.isEnabled = false
            btnAutoGrant.text = "正在自动授权…"
        } else if (status.adbConnected) {
            btnAutoGrant.isEnabled = true
            btnAutoGrant.text = "开始自动授权"
        } else {
            btnAutoGrant.isEnabled = false
            btnAutoGrant.text = "请先完成第 1 步"
        }

        val missingCore = status.missingCoreItems
        if (status.coreReady) {
            tvSummary.text = "核心授权已完成，可进入驾驶舱"
            tvSummary.setTextColor(Color.parseColor("#7CEAC7"))
        } else {
            val labels = missingCore.joinToString(" / ") { it.label }
            tvSummary.text = "还有 ${missingCore.size} 项核心授权未完成：$labels"
            tvSummary.setTextColor(Color.parseColor("#FFC66D"))
        }
    }

    private fun renderPerm(view: TextView, label: String, ok: Boolean) {
        view.text = if (ok) "✓ $label" else "✗ $label"
        view.setTextColor(Color.parseColor(if (ok) "#7CEAC7" else "#FFC66D"))
    }

    private fun startAutoGrant() {
        if (grantInProgress) return
        grantInProgress = true
        btnAutoGrant.isEnabled = false
        btnAutoGrant.text = "正在自动授权…"
        tvGrantProgress.text = "正在等待本地 ADB 并执行授权命令，请稍候…"
        FileLogger.i(TAG, "Setup guide auto-grant started")

        PermissionAutoGrantManager.startAutoGrantProcess(
            context = this,
            forceToggle = false,
            callback = object : PermissionAutoGrantManager.Callback {
                override fun onGrantFinished(result: PermissionAutoGrantManager.GrantResult) {
                    grantInProgress = false
                    if (isFinishing || isDestroyed) return
                    tvGrantProgress.text = buildGrantSummary(result)
                    FileLogger.i(
                        TAG,
                        "Setup guide auto-grant finished adb=${result.adbConnected}" +
                            " acc=${result.accessibilityInSettings}" +
                            " overlay=${result.overlayGranted}" +
                            " secure=${result.writeSecureSettingsGranted}" +
                            " failed=${result.failedCommands}"
                    )
                    refreshStatus()
                }
            },
            forceReapplyAll = true,
            adbWaitAttempts = 10
        )
    }

    private fun buildGrantSummary(result: PermissionAutoGrantManager.GrantResult): String {
        if (!result.adbConnected) {
            return "本地 ADB 未连接，自动授权未执行。请先完成第 1 步，或使用第 3 步手动授权。"
        }
        val notes = mutableListOf<String>()
        if (!result.accessibilityInSettings) {
            notes += "无障碍服务未写入系统设置，请使用第 3 步手动开启。"
        }
        if (!result.overlayGranted) {
            notes += "悬浮窗权限仍未生效，请手动开启。"
        }
        if (!result.writeSecureSettingsGranted) {
            notes += "系统设置权限未授予，沉浸式策略等高级功能将不可用。"
        }
        if (result.failedCommands > 0) {
            notes += "有 ${result.failedCommands} 条命令返回错误，请检查下方权限状态。"
        }
        return if (notes.isEmpty()) {
            "自动授权完成，权限状态已刷新。"
        } else {
            "自动授权已执行：\n" + notes.joinToString("\n")
        }
    }

    private fun requestRuntimePermissions() {
        val needed = RuntimePermissionRequests.missing(this)
        if (needed.isEmpty()) {
            Toast.makeText(this, "运行时权限已全部授予", Toast.LENGTH_SHORT).show()
            return
        }
        ActivityCompat.requestPermissions(this, needed.toTypedArray(), REQ_RUNTIME_PERMISSIONS)
    }

    override fun onRequestPermissionsResult(
        requestCode: Int,
        permissions: Array<out String>,
        grantResults: IntArray
    ) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults)
        if (requestCode == REQ_RUNTIME_PERMISSIONS) {
            refreshStatus()
        }
    }

    companion object {
        private const val TAG = "SetupGuideActivity"
        private const val REQ_RUNTIME_PERMISSIONS = 2001
    }
}
