package com.hubery.byd.auto.ui

import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.graphics.Color
import android.os.Bundle
import android.view.View
import android.widget.ProgressBar
import android.widget.TextView
import android.widget.Toast
import androidx.activity.result.contract.ActivityResultContracts
import androidx.lifecycle.lifecycleScope
import com.google.android.material.button.MaterialButton
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import com.hubery.byd.auto.BuildConfig
import com.hubery.byd.auto.R
import com.hubery.byd.auto.manager.AppRelease
import com.hubery.byd.auto.manager.AppUpdateManager
import com.hubery.byd.auto.manager.DiagnosticReportManager
import com.hubery.byd.auto.manager.DiagnosticUploadResult
import com.hubery.byd.auto.manager.SilentInstallResult
import com.hubery.byd.auto.manager.SystemInstallResult
import com.hubery.byd.auto.manager.UpdateCheckResult
import com.hubery.byd.auto.manager.UpdateInstallManager
import com.hubery.byd.auto.util.FileLogger
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import java.io.File

class UpdateActivity : BaseActivity() {

    private lateinit var serverStatus: TextView
    private lateinit var targetVersion: TextView
    private lateinit var updateMeta: TextView
    private lateinit var updateNotes: TextView
    private lateinit var progress: ProgressBar
    private lateinit var progressText: TextView
    private lateinit var primaryButton: MaterialButton
    private lateinit var recheckButton: MaterialButton
    private lateinit var uploadDiagnosticsButton: MaterialButton
    private lateinit var diagnosticUploadStatus: TextView
    private lateinit var stepDownloadTag: TextView
    private lateinit var stepVerifyTag: TextView
    private lateinit var stepInstallTag: TextView

    private var release: AppRelease? = null
    private var downloadedFile: File? = null
    private var activeJob: Job? = null
    private var pendingPermissionInstall = false

    private val unknownSourcesLauncher = registerForActivityResult(
        ActivityResultContracts.StartActivityForResult()
    ) {
        if (pendingPermissionInstall) {
            pendingPermissionInstall = false
            downloadedFile?.let { installDownloadedApk(it) }
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_update)
        CockpitNavRailHelper.bind(this, CockpitTab.SYSTEM)
        bindViews()
        bindActions()
        renderCurrentVersion()
        renderLastDiagnosticUpload()

        release = UpdatePromptController.getRelease(intent)
        downloadedFile = savedInstanceState
            ?.getString(STATE_DOWNLOADED_PATH)
            ?.let(::File)
            ?.takeIf { it.exists() }

        val suppliedRelease = release
        if (suppliedRelease != null) {
            renderRelease(suppliedRelease)
            if (downloadedFile != null) {
                renderDownloaded()
            } else if (
                savedInstanceState == null &&
                UpdatePromptController.shouldAutoDownload(intent)
            ) {
                startDownload(suppliedRelease)
            }
        } else {
            checkForUpdate()
        }
    }

    override fun onSaveInstanceState(outState: Bundle) {
        super.onSaveInstanceState(outState)
        downloadedFile?.takeIf { it.exists() }?.let {
            outState.putString(STATE_DOWNLOADED_PATH, it.absolutePath)
        }
    }

    private fun bindViews() {
        serverStatus = findViewById(R.id.tv_update_server_status)
        targetVersion = findViewById(R.id.tv_update_target_version)
        updateMeta = findViewById(R.id.tv_update_meta)
        updateNotes = findViewById(R.id.tv_update_notes)
        progress = findViewById(R.id.progress_update)
        progressText = findViewById(R.id.tv_update_progress)
        primaryButton = findViewById(R.id.btn_update_primary)
        recheckButton = findViewById(R.id.btn_update_recheck)
        uploadDiagnosticsButton = findViewById(R.id.btn_upload_diagnostics)
        diagnosticUploadStatus = findViewById(R.id.tv_diagnostic_upload_status)
        stepDownloadTag = findViewById(R.id.tv_step_download_tag)
        stepVerifyTag = findViewById(R.id.tv_step_verify_tag)
        stepInstallTag = findViewById(R.id.tv_step_install_tag)
    }

    private fun bindActions() {
        recheckButton.setOnClickListener {
            checkForUpdate()
        }
        uploadDiagnosticsButton.setOnClickListener {
            confirmDiagnosticUpload()
        }
        primaryButton.setOnClickListener {
            val currentRelease = release
            when {
                downloadedFile?.exists() == true -> {
                    installDownloadedApk(downloadedFile!!)
                }
                currentRelease != null -> {
                    startDownload(currentRelease)
                }
                else -> {
                    checkForUpdate()
                }
            }
        }
    }

    private fun confirmDiagnosticUpload() {
        MaterialAlertDialogBuilder(
            this,
            R.style.ThemeOverlay_Hubery_BindingDialog
        )
            .setTitle(R.string.diagnostic_upload_confirm_title)
            .setMessage(R.string.diagnostic_upload_confirm_message)
            .setNegativeButton(android.R.string.cancel, null)
            .setPositiveButton(R.string.diagnostic_upload_action) { _, _ ->
                uploadDiagnostics()
            }
            .show()
    }

    private fun uploadDiagnostics() {
        uploadDiagnosticsButton.isEnabled = false
        uploadDiagnosticsButton.alpha = 0.62f
        diagnosticUploadStatus.setText(R.string.diagnostic_upload_collecting)
        FileLogger.i(TAG, "Manual diagnostic upload requested")

        lifecycleScope.launch {
            when (
                val result = DiagnosticReportManager.createAndUpload(
                    this@UpdateActivity,
                    reason = "manual_settings"
                )
            ) {
                is DiagnosticUploadResult.Success -> {
                    getSharedPreferences(DIAGNOSTIC_PREFS, Context.MODE_PRIVATE)
                        .edit()
                        .putString(KEY_LAST_REPORT_ID, result.reportId)
                        .apply()
                    diagnosticUploadStatus.text = getString(
                        R.string.diagnostic_upload_success,
                        result.reportId.take(8)
                    )
                    Toast.makeText(
                        this@UpdateActivity,
                        diagnosticUploadStatus.text,
                        Toast.LENGTH_LONG
                    ).show()
                }
                is DiagnosticUploadResult.Failed -> {
                    diagnosticUploadStatus.setText(R.string.diagnostic_upload_failed)
                    Toast.makeText(
                        this@UpdateActivity,
                        getString(
                            R.string.diagnostic_upload_failed_detail,
                            result.message
                        ),
                        Toast.LENGTH_LONG
                    ).show()
                }
            }
            uploadDiagnosticsButton.isEnabled = true
            uploadDiagnosticsButton.alpha = 1f
        }
    }

    private fun renderLastDiagnosticUpload() {
        val reportId = getSharedPreferences(DIAGNOSTIC_PREFS, Context.MODE_PRIVATE)
            .getString(KEY_LAST_REPORT_ID, null)
        if (!reportId.isNullOrBlank()) {
            diagnosticUploadStatus.text = getString(
                R.string.diagnostic_upload_last,
                reportId.take(8)
            )
        }
    }

    private fun renderCurrentVersion() {
        findViewById<TextView>(R.id.tv_update_current_version).text = getString(
            R.string.update_current_version_value,
            BuildConfig.VERSION_NAME
        )
        findViewById<TextView>(R.id.tv_update_current_description).text = getString(
            R.string.update_current_description,
            BuildConfig.VERSION_CODE
        )
    }

    private fun checkForUpdate() {
        activeJob?.cancel()
        setBusy(getString(R.string.update_checking))
        serverStatus.setText(R.string.update_server_connecting)
        activeJob = lifecycleScope.launch {
            when (val result = AppUpdateManager.checkForUpdate()) {
                is UpdateCheckResult.Available -> {
                    release = result.release
                    renderRelease(result.release)
                }
                UpdateCheckResult.UpToDate -> {
                    release = null
                    serverStatus.setText(R.string.update_server_online)
                    targetVersion.setText(R.string.update_latest_title)
                    updateMeta.text = getString(
                        R.string.update_latest_meta,
                        BuildConfig.VERSION_NAME
                    )
                    updateNotes.setText(R.string.update_latest_description)
                    hideProgress()
                    primaryButton.isEnabled = true
                    primaryButton.setText(R.string.update_check_again)
                }
                is UpdateCheckResult.Failed -> {
                    release = null
                    serverStatus.setText(R.string.update_server_unavailable)
                    targetVersion.setText(R.string.update_check_failed_title)
                    updateMeta.text = result.message
                    updateNotes.setText(R.string.update_check_failed_description)
                    hideProgress()
                    primaryButton.isEnabled = true
                    primaryButton.setText(R.string.update_retry)
                }
            }
        }
    }

    private fun renderRelease(value: AppRelease) {
        serverStatus.setText(R.string.update_server_online)
        targetVersion.text = getString(
            R.string.update_target_version_value,
            value.versionName
        )
        updateMeta.text = getString(
            R.string.update_release_meta,
            value.versionCode,
            UpdatePromptController.formatFileSize(value.sizeBytes)
        )
        updateNotes.text = value.changelog
        hideProgress()
        primaryButton.isEnabled = true
        primaryButton.setText(R.string.update_download_action)
    }

    private fun startDownload(value: AppRelease) {
        activeJob?.cancel()
        progress.visibility = View.VISIBLE
        progress.isIndeterminate = false
        progress.progress = 0
        progressText.visibility = View.VISIBLE
        progressText.setText(R.string.update_download_preparing)
        primaryButton.isEnabled = false
        primaryButton.setText(R.string.update_downloading)

        activeJob = lifecycleScope.launch {
            val result = AppUpdateManager.downloadUpdate(
                this@UpdateActivity,
                value
            ) { downloaded, total ->
                runOnUiThread {
                    stepDownloadTag.text = "STEP 01 · 进行中"
                    stepDownloadTag.setTextColor(Color.parseColor("#38BDF8"))
                    val percent = if (total > 0) {
                        ((downloaded * 100L) / total).toInt().coerceIn(0, 100)
                    } else {
                        0
                    }
                    progress.isIndeterminate = total <= 0
                    progress.progress = percent
                    progressText.text = getString(
                        R.string.update_download_progress,
                        percent,
                        UpdatePromptController.formatFileSize(downloaded),
                        if (total > 0) {
                            UpdatePromptController.formatFileSize(total)
                        } else {
                            getString(R.string.update_size_unknown)
                        }
                    )
                }
            }

            result.onSuccess { file ->
                downloadedFile = file
                renderDownloaded()
            }.onFailure { error ->
                downloadedFile = null
                progress.visibility = View.GONE
                progressText.visibility = View.VISIBLE
                progressText.text = getString(
                    R.string.update_download_failed,
                    error.message ?: getString(R.string.update_unknown_error)
                )
                primaryButton.isEnabled = true
                primaryButton.setText(R.string.update_retry_download)
            }
        }
    }

    private fun renderDownloaded() {
        progress.visibility = View.VISIBLE
        progress.isIndeterminate = false
        progress.progress = 100
        progressText.visibility = View.VISIBLE
        progressText.setText(R.string.update_download_complete)
        primaryButton.isEnabled = true
        primaryButton.setText(R.string.update_install_action)
        stepDownloadTag.text = "STEP 01 · 已完成"
        stepDownloadTag.setTextColor(Color.parseColor("#7CEAC7"))
        stepVerifyTag.text = "STEP 02 · 已校验"
        stepVerifyTag.setTextColor(Color.parseColor("#7CEAC7"))
        stepInstallTag.text = "STEP 03 · 待安装"
        stepInstallTag.setTextColor(Color.parseColor("#38BDF8"))
    }

    private fun installDownloadedApk(apkFile: File) {
        if (!apkFile.exists()) {
            downloadedFile = null
            Toast.makeText(this, R.string.update_file_missing, Toast.LENGTH_SHORT).show()
            release?.let(::startDownload)
            return
        }

        primaryButton.isEnabled = false
        primaryButton.setText(R.string.update_installing)
        lifecycleScope.launch {
            when (val silent = UpdateInstallManager.trySilentInstall(this@UpdateActivity, apkFile)) {
                SilentInstallResult.Started -> {
                    progressText.setText(R.string.update_silent_install_started)
                }
                SilentInstallResult.NotCar,
                is SilentInstallResult.Failed -> {
                    openSystemInstaller(apkFile, silent)
                }
            }
        }
    }

    private fun openSystemInstaller(
        apkFile: File,
        silentResult: SilentInstallResult
    ) {
        when (val result = UpdateInstallManager.openSystemInstaller(this, apkFile)) {
            SystemInstallResult.InstallerOpened -> {
                primaryButton.isEnabled = true
                primaryButton.setText(R.string.update_install_action)
                if (silentResult is SilentInstallResult.Failed) {
                    Toast.makeText(
                        this,
                        R.string.update_silent_install_fallback,
                        Toast.LENGTH_SHORT
                    ).show()
                }
            }
            SystemInstallResult.PermissionRequired -> {
                primaryButton.isEnabled = true
                primaryButton.setText(R.string.update_install_action)
                showUnknownSourcesPermissionDialog()
            }
            is SystemInstallResult.Failed -> {
                primaryButton.isEnabled = true
                primaryButton.setText(R.string.update_install_action)
                Toast.makeText(
                    this,
                    getString(R.string.update_install_failed, result.message),
                    Toast.LENGTH_LONG
                ).show()
            }
        }
    }

    private fun showUnknownSourcesPermissionDialog() {
        MaterialAlertDialogBuilder(
            this,
            R.style.ThemeOverlay_Hubery_BindingDialog
        )
            .setTitle(R.string.update_install_permission_title)
            .setMessage(R.string.update_install_permission_message)
            .setNegativeButton(android.R.string.cancel, null)
            .setPositiveButton(R.string.update_open_settings) { _, _ ->
                launchUnknownSourcesSettings()
            }
            .show()
    }

    private fun launchUnknownSourcesSettings() {
        val settingsIntent = UpdateInstallManager.unknownSourcesSettingsIntent(this)
        if (settingsIntent == null) {
            handleSettingsLaunchFailure(null)
            return
        }

        try {
            pendingPermissionInstall = true
            FileLogger.i(TAG, "Opening install permission settings: ${settingsIntent.action}")
            unknownSourcesLauncher.launch(settingsIntent)
        } catch (e: ActivityNotFoundException) {
            handleSettingsLaunchFailure(e)
        } catch (e: Exception) {
            handleSettingsLaunchFailure(e)
        }
    }

    private fun handleSettingsLaunchFailure(error: Exception?) {
        pendingPermissionInstall = false
        if (error == null) {
            FileLogger.w(TAG, "No install permission settings activity is available")
        } else {
            FileLogger.e(TAG, "Failed to open install permission settings", error)
        }
        progressText.visibility = View.VISIBLE
        progressText.setText(R.string.update_install_permission_unavailable)
        primaryButton.isEnabled = true
        primaryButton.setText(R.string.update_install_action)
        Toast.makeText(
            this,
            R.string.update_install_permission_unavailable,
            Toast.LENGTH_LONG
        ).show()
    }

    private fun setBusy(message: String) {
        progress.visibility = View.VISIBLE
        progress.isIndeterminate = true
        progressText.visibility = View.VISIBLE
        progressText.text = message
        primaryButton.isEnabled = false
        primaryButton.text = message
    }

    private fun hideProgress() {
        progress.visibility = View.GONE
        progressText.visibility = View.GONE
    }

    companion object {
        private const val TAG = "UpdateActivity"
        private const val STATE_DOWNLOADED_PATH = "downloaded_path"
        private const val DIAGNOSTIC_PREFS = "diagnostics"
        private const val KEY_LAST_REPORT_ID = "last_report_id"

        fun createIntent(
            context: Context,
            release: AppRelease,
            autoDownload: Boolean
        ): Intent {
            return Intent(context, UpdateActivity::class.java).also {
                UpdatePromptController.putRelease(it, release, autoDownload)
            }
        }
    }
}
