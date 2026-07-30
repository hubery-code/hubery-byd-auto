package com.hubery.byd.auto.ui

import android.content.Intent
import androidx.appcompat.app.AppCompatActivity
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.lifecycleScope
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import com.hubery.byd.auto.R
import com.hubery.byd.auto.manager.AppRelease
import com.hubery.byd.auto.manager.AppUpdateManager
import com.hubery.byd.auto.manager.UpdateCheckResult
import com.hubery.byd.auto.util.FileLogger
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

object UpdatePromptController {
    private const val TAG = "UpdatePromptController"
    private const val STARTUP_CHECK_DELAY_MS = 30_000L

    fun scheduleStartupCheck(activity: AppCompatActivity) {
        activity.lifecycleScope.launch {
            delay(STARTUP_CHECK_DELAY_MS)
            when (val result = AppUpdateManager.checkForUpdate()) {
                is UpdateCheckResult.Available -> {
                    if (
                        !activity.isFinishing &&
                        activity.lifecycle.currentState.isAtLeast(Lifecycle.State.RESUMED)
                    ) {
                        showUpdateDialog(activity, result.release)
                    }
                }
                is UpdateCheckResult.Failed -> {
                    FileLogger.w(TAG, "Startup update check failed: ${result.message}")
                }
                UpdateCheckResult.UpToDate -> Unit
            }
        }
    }

    fun showUpdateDialog(activity: AppCompatActivity, release: AppRelease) {
        val message = activity.getString(
            R.string.update_dialog_message,
            release.versionName,
            formatFileSize(release.sizeBytes),
            release.changelog
        )
        val builder = MaterialAlertDialogBuilder(
            activity,
            R.style.ThemeOverlay_Hubery_BindingDialog
        )
            .setTitle(R.string.update_dialog_title)
            .setMessage(message)
            .setPositiveButton(R.string.update_download_action) { _, _ ->
                activity.startActivity(
                    UpdateActivity.createIntent(
                        activity,
                        release,
                        autoDownload = true
                    )
                )
            }

        if (!release.force) {
            builder.setNegativeButton(R.string.update_later, null)
        }
        builder.setCancelable(!release.force)
        builder.show()
    }

    fun putRelease(intent: Intent, release: AppRelease, autoDownload: Boolean) {
        intent.putExtra(EXTRA_VERSION_CODE, release.versionCode)
        intent.putExtra(EXTRA_VERSION_NAME, release.versionName)
        intent.putExtra(EXTRA_CHANGELOG, release.changelog)
        intent.putExtra(EXTRA_FORCE, release.force)
        intent.putExtra(EXTRA_APK_URL, release.apkUrl)
        intent.putExtra(EXTRA_SHA256, release.sha256)
        intent.putExtra(EXTRA_SIZE_BYTES, release.sizeBytes)
        intent.putExtra(EXTRA_PUBLISHED_AT, release.publishedAt)
        intent.putExtra(EXTRA_AUTO_DOWNLOAD, autoDownload)
    }

    fun getRelease(intent: Intent): AppRelease? {
        val versionCode = intent.getIntExtra(EXTRA_VERSION_CODE, -1)
        if (versionCode <= 0) return null
        return AppRelease(
            versionCode = versionCode,
            versionName = intent.getStringExtra(EXTRA_VERSION_NAME).orEmpty(),
            changelog = intent.getStringExtra(EXTRA_CHANGELOG).orEmpty(),
            force = intent.getBooleanExtra(EXTRA_FORCE, false),
            apkUrl = intent.getStringExtra(EXTRA_APK_URL).orEmpty(),
            sha256 = intent.getStringExtra(EXTRA_SHA256).orEmpty(),
            sizeBytes = intent.getLongExtra(EXTRA_SIZE_BYTES, -1L),
            publishedAt = intent.getStringExtra(EXTRA_PUBLISHED_AT).orEmpty()
        )
    }

    fun shouldAutoDownload(intent: Intent): Boolean {
        return intent.getBooleanExtra(EXTRA_AUTO_DOWNLOAD, false)
    }

    fun formatFileSize(sizeBytes: Long): String {
        return if (sizeBytes >= 1024L * 1024L) {
            String.format("%.1f MB", sizeBytes / 1024f / 1024f)
        } else {
            String.format("%.0f KB", sizeBytes / 1024f)
        }
    }

    private const val EXTRA_VERSION_CODE = "update_version_code"
    private const val EXTRA_VERSION_NAME = "update_version_name"
    private const val EXTRA_CHANGELOG = "update_changelog"
    private const val EXTRA_FORCE = "update_force"
    private const val EXTRA_APK_URL = "update_apk_url"
    private const val EXTRA_SHA256 = "update_sha256"
    private const val EXTRA_SIZE_BYTES = "update_size_bytes"
    private const val EXTRA_PUBLISHED_AT = "update_published_at"
    private const val EXTRA_AUTO_DOWNLOAD = "update_auto_download"
}
