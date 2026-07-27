package com.hubery.byd.auto.ui

import android.Manifest
import android.app.ActivityManager
import android.content.Context
import android.content.DialogInterface
import android.content.pm.PackageManager
import android.graphics.Color
import android.os.Build
import android.os.Bundle
import android.text.TextUtils
import android.view.Gravity
import android.view.View
import android.widget.ImageButton
import android.widget.LinearLayout
import android.widget.TextView
import android.widget.Toast
import androidx.appcompat.app.AlertDialog
import androidx.core.content.ContextCompat
import com.google.android.material.button.MaterialButton
import com.google.android.material.card.MaterialCardView
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import com.hubery.byd.auto.R
import com.hubery.byd.auto.manager.BluetoothKeyManager
import com.hubery.byd.auto.service.BleDeviceService

class BleConfigActivity : BaseActivity() {

    private lateinit var mappingListContainer: LinearLayout
    private lateinit var mappingEmptyState: View
    private lateinit var mappingCount: TextView
    private lateinit var bluetoothStatus: TextView
    private lateinit var bleServiceStatus: TextView

    private var listeningDialog: AlertDialog? = null
    private var capturedDeviceName: String? = null
    private var capturedKeyCode: Int? = null

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_ble_config)
        bindViews()
        bindActions()
        refreshPageState()
    }

    override fun onResume() {
        super.onResume()
        if (::mappingListContainer.isInitialized) {
            refreshPageState()
        }
    }

    override fun onDestroy() {
        stopListeningForKey()
        listeningDialog?.dismiss()
        listeningDialog = null
        super.onDestroy()
    }

    private fun bindViews() {
        mappingListContainer = findViewById(R.id.mapping_list_container)
        mappingEmptyState = findViewById(R.id.mapping_empty_state)
        mappingCount = findViewById(R.id.tv_mapping_count)
        bluetoothStatus = findViewById(R.id.tv_ble_page_status)
        bleServiceStatus = findViewById(R.id.tv_ble_service_status)
    }

    private fun bindActions() {
        findViewById<ImageButton>(R.id.btn_back).setOnClickListener { finish() }
        findViewById<MaterialButton>(R.id.btn_start_key_capture).setOnClickListener {
            startListeningForKey()
        }
    }

    private fun refreshPageState() {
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

        bluetoothStatus.text = getString(
            if (bluetoothGranted) {
                R.string.ble_status_ready
            } else {
                R.string.ble_status_permission_required
            }
        )

        refreshMappingsList()
        refreshBleServiceState()
    }

    private fun startListeningForKey() {
        BluetoothKeyManager.isListeningMode = true
        capturedDeviceName = null
        capturedKeyCode = null

        val dialogView = TextView(this).apply {
            text = getString(R.string.ble_capture_waiting)
            setPadding(dp(24), dp(18), dp(24), dp(18))
            setTextColor(Color.parseColor("#B8C9DA"))
            textSize = 15f
            gravity = Gravity.CENTER
        }

        listeningDialog = MaterialAlertDialogBuilder(this)
            .setTitle(R.string.ble_capture_dialog_title)
            .setView(dialogView)
            .setPositiveButton(R.string.ble_capture_next) { _, _ ->
                stopListeningForKey()
                val deviceName = capturedDeviceName
                val keyCode = capturedKeyCode
                if (deviceName != null && keyCode != null) {
                    showMappingDialog(deviceName, keyCode)
                } else {
                    Toast.makeText(this, R.string.ble_capture_empty, Toast.LENGTH_SHORT).show()
                }
            }
            .setNegativeButton(android.R.string.cancel) { _, _ ->
                stopListeningForKey()
            }
            .setOnDismissListener {
                stopListeningForKey()
                listeningDialog = null
            }
            .setCancelable(false)
            .show()

        listeningDialog
            ?.getButton(DialogInterface.BUTTON_POSITIVE)
            ?.isEnabled = false

        BluetoothKeyManager.onKeyCapturedListener = { deviceName, keyCode ->
            runOnUiThread {
                capturedDeviceName = deviceName
                capturedKeyCode = keyCode
                dialogView.text = getString(
                    R.string.ble_capture_result,
                    deviceName,
                    keyCode
                )
                listeningDialog
                    ?.getButton(DialogInterface.BUTTON_POSITIVE)
                    ?.isEnabled = true
            }
        }
    }

    private fun stopListeningForKey() {
        BluetoothKeyManager.isListeningMode = false
        BluetoothKeyManager.onKeyCapturedListener = null
    }

    private fun showMappingDialog(deviceName: String, keyCode: Int) {
        MaterialAlertDialogBuilder(this)
            .setTitle(getString(R.string.ble_trigger_dialog_title, keyCode))
            .setItems(CLICK_TYPE_LABELS) { _, modeWhich ->
                showActionSelectionDialog(deviceName, keyCode, modeWhich)
            }
            .setNegativeButton(android.R.string.cancel, null)
            .show()
    }

    private fun showActionSelectionDialog(
        deviceName: String,
        keyCode: Int,
        clickType: Int
    ) {
        val actionNames = ACTION_OPTIONS.keys.toTypedArray()
        MaterialAlertDialogBuilder(this)
            .setTitle(R.string.ble_action_dialog_title)
            .setItems(actionNames) { _, actionWhich ->
                val selectedName = actionNames[actionWhich]
                val cmdId = ACTION_OPTIONS[selectedName] ?: return@setItems

                if (cmdId == CMD_OPEN_APP) {
                    showAppSelectionDialog(deviceName, keyCode, clickType)
                } else {
                    BluetoothKeyManager.saveMapping(
                        this,
                        deviceName,
                        keyCode,
                        clickType,
                        cmdId
                    )
                    Toast.makeText(this, R.string.ble_mapping_saved, Toast.LENGTH_SHORT).show()
                    refreshMappingsList()
                }
            }
            .setNegativeButton(android.R.string.cancel, null)
            .show()
    }

    private fun refreshMappingsList() {
        mappingListContainer.removeAllViews()
        val mappings = BluetoothKeyManager.getMappings()
            .toList()
            .sortedBy { it.first.lowercase() }

        mappingCount.text = resources.getQuantityString(
            R.plurals.ble_mapping_count,
            mappings.size,
            mappings.size
        )
        mappingEmptyState.visibility = if (mappings.isEmpty()) View.VISIBLE else View.GONE

        mappings.forEach { (keyString, commandId) ->
            mappingListContainer.addView(
                createMappingRow(keyString, commandId)
            )
        }
    }

    private fun createMappingRow(keyString: String, commandId: Int): View {
        val parsedKey = parseMappingKey(keyString)

        val card = MaterialCardView(this).apply {
            radius = dp(14).toFloat()
            cardElevation = 0f
            setCardBackgroundColor(Color.parseColor("#182532"))
            strokeColor = Color.parseColor("#2D4053")
            strokeWidth = dp(1)
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply {
                bottomMargin = dp(9)
            }
        }

        val content = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(14), dp(12), dp(12), dp(12))
        }

        val topRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }

        val keyIcon = TextView(this).apply {
            text = "K"
            gravity = Gravity.CENTER
            setTextColor(Color.WHITE)
            textSize = 15f
            setTypeface(typeface, android.graphics.Typeface.BOLD)
            setBackgroundResource(R.drawable.bg_mapping_key)
            layoutParams = LinearLayout.LayoutParams(dp(38), dp(38))
        }
        topRow.addView(keyIcon)

        val keyInfo = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(11), 0, dp(8), 0)
            layoutParams = LinearLayout.LayoutParams(
                0,
                LinearLayout.LayoutParams.WRAP_CONTENT,
                1f
            )
        }

        val deviceName = TextView(this).apply {
            text = parsedKey.deviceName
            setTextColor(Color.parseColor("#F4F8FC"))
            textSize = 14f
            setTypeface(typeface, android.graphics.Typeface.BOLD)
            maxLines = 1
            ellipsize = TextUtils.TruncateAt.END
        }
        keyInfo.addView(deviceName)

        val keyCode = TextView(this).apply {
            text = getString(R.string.ble_mapping_key_code, parsedKey.keyCode)
            setTextColor(Color.parseColor("#8297AB"))
            textSize = 11f
            maxLines = 1
        }
        keyInfo.addView(keyCode)
        topRow.addView(keyInfo)

        val clickType = TextView(this).apply {
            text = parsedKey.clickTypeLabel
            gravity = Gravity.CENTER
            setTextColor(Color.parseColor("#AAB8FF"))
            textSize = 11f
            setTypeface(typeface, android.graphics.Typeface.BOLD)
            setBackgroundResource(R.drawable.bg_mapping_type)
            layoutParams = LinearLayout.LayoutParams(dp(54), dp(28))
        }
        topRow.addView(clickType)

        val deleteButton = TextView(this).apply {
            text = getString(R.string.ble_mapping_delete)
            gravity = Gravity.CENTER
            setTextColor(Color.parseColor("#FF8F99"))
            textSize = 12f
            isClickable = true
            isFocusable = true
            setOnClickListener {
                MaterialAlertDialogBuilder(this@BleConfigActivity)
                    .setTitle(R.string.ble_delete_dialog_title)
                    .setMessage(
                        getString(
                            R.string.ble_delete_dialog_message,
                            parsedKey.deviceName,
                            parsedKey.clickTypeLabel
                        )
                    )
                    .setPositiveButton(R.string.ble_mapping_delete) { _, _ ->
                        BluetoothKeyManager.removeMapping(this@BleConfigActivity, keyString)
                        refreshMappingsList()
                    }
                    .setNegativeButton(android.R.string.cancel, null)
                    .show()
            }
            layoutParams = LinearLayout.LayoutParams(dp(52), dp(36)).apply {
                marginStart = dp(5)
            }
        }
        topRow.addView(deleteButton)
        content.addView(topRow)

        val action = TextView(this).apply {
            text = getString(
                R.string.ble_mapping_action,
                resolveActionLabel(commandId, keyString)
            )
            setTextColor(Color.parseColor("#8FD7FF"))
            textSize = 12f
            gravity = Gravity.CENTER_VERTICAL
            setPadding(dp(11), 0, dp(11), 0)
            setBackgroundResource(R.drawable.bg_mapping_action)
            maxLines = 1
            ellipsize = TextUtils.TruncateAt.END
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                dp(31)
            ).apply {
                topMargin = dp(9)
            }
        }
        content.addView(action)
        card.addView(content)
        return card
    }

    private fun parseMappingKey(keyString: String): ParsedMappingKey {
        val segments = keyString.split("_")
        val hasClickType = segments.size >= 3 &&
            segments.last().toIntOrNull() in 0..2 &&
            segments[segments.lastIndex - 1].toIntOrNull() != null

        val keyCode = when {
            hasClickType -> segments[segments.lastIndex - 1]
            segments.size >= 2 -> segments.last()
            else -> keyString
        }
        val deviceName = when {
            hasClickType -> segments.dropLast(2).joinToString("_")
            segments.size >= 2 -> segments.dropLast(1).joinToString("_")
            else -> getString(R.string.ble_unknown_device)
        }.ifBlank {
            getString(R.string.ble_unknown_device)
        }
        val clickType = if (hasClickType) {
            segments.last().toIntOrNull() ?: CLICK_SINGLE
        } else {
            CLICK_SINGLE
        }

        return ParsedMappingKey(
            deviceName = deviceName,
            keyCode = keyCode,
            clickTypeLabel = CLICK_TYPE_LABELS.getOrElse(clickType) {
                CLICK_TYPE_LABELS[CLICK_SINGLE]
            }
        )
    }

    private fun resolveActionLabel(commandId: Int, keyString: String): String {
        if (commandId != CMD_OPEN_APP) {
            return ACTION_OPTIONS.entries
                .firstOrNull { it.value == commandId }
                ?.key
                ?: getString(R.string.ble_unknown_action, commandId)
        }

        val packageName = BluetoothKeyManager.getMappedPackage(this, keyString)
        if (packageName.isBlank()) {
            return getString(R.string.ble_open_app)
        }

        return try {
            val appInfo = packageManager.getApplicationInfo(packageName, 0)
            getString(
                R.string.ble_open_named_app,
                packageManager.getApplicationLabel(appInfo)
            )
        } catch (_: PackageManager.NameNotFoundException) {
            getString(R.string.ble_open_named_app, packageName)
        }
    }

    private fun showAppSelectionDialog(
        deviceName: String,
        keyCode: Int,
        clickType: Int
    ) {
        val appList = packageManager
            .getInstalledPackages(PackageManager.GET_META_DATA)
            .mapNotNull { packageInfo ->
                val appInfo = packageInfo.applicationInfo ?: return@mapNotNull null
                if (packageManager.getLaunchIntentForPackage(packageInfo.packageName) == null) {
                    return@mapNotNull null
                }
                packageManager.getApplicationLabel(appInfo).toString() to packageInfo.packageName
            }
            .sortedBy { it.first.lowercase() }

        val appNames = appList.map { it.first }.toTypedArray()
        MaterialAlertDialogBuilder(this)
            .setTitle(R.string.ble_app_dialog_title)
            .setItems(appNames) { _, which ->
                val selectedApp = appList[which]
                BluetoothKeyManager.saveAppMapping(
                    this,
                    deviceName,
                    keyCode,
                    clickType,
                    selectedApp.second
                )
                Toast.makeText(
                    this,
                    getString(R.string.ble_app_mapping_saved, selectedApp.first),
                    Toast.LENGTH_SHORT
                ).show()
                refreshMappingsList()
            }
            .setNegativeButton(android.R.string.cancel, null)
            .show()
    }

    private fun refreshBleServiceState() {
        val running = isBleServiceRunning()
        bleServiceStatus.text = getString(
            if (running) {
                R.string.ble_service_running
            } else {
                R.string.ble_service_stopped
            }
        )
        bleServiceStatus.setTextColor(
            Color.parseColor(if (running) "#79DFB7" else "#E7BC75")
        )
    }

    @Suppress("DEPRECATION")
    private fun isBleServiceRunning(): Boolean {
        val activityManager = getSystemService(Context.ACTIVITY_SERVICE) as ActivityManager
        return activityManager
            .getRunningServices(Int.MAX_VALUE)
            .any { it.service.className == BleDeviceService::class.java.name }
    }

    private fun dp(value: Int): Int {
        return (value * resources.displayMetrics.density).toInt()
    }

    private data class ParsedMappingKey(
        val deviceName: String,
        val keyCode: String,
        val clickTypeLabel: String
    )

    companion object {
        private const val CLICK_SINGLE = 0
        private const val CMD_OPEN_APP = 100

        private val CLICK_TYPE_LABELS = arrayOf("单击", "双击", "长按")

        private val ACTION_OPTIONS = linkedMapOf(
            "开启空调" to 1,
            "关闭空调" to 2,
            "开启后排空调" to 3,
            "关闭后排空调" to 4,
            "内循环" to 5,
            "外循环" to 6,
            "风量 +1" to 11,
            "风量 -1" to 12,
            "主驾温度 +5度" to 17,
            "主驾温度 -5度" to 18,
            "副驾温度 +5度" to 19,
            "副驾温度 -5度" to 20,
            "开启通风" to 25,
            "关闭通风" to 26,
            "锁车" to 30,
            "解锁" to 31,
            "强制横屏" to 40,
            "取消强制横屏" to 41,
            "显示/隐藏底部导航栏" to 50,
            "打开/关闭空调悬浮窗" to 150,
            "分屏" to 60,
            "打开三方应用" to CMD_OPEN_APP
        )
    }
}
