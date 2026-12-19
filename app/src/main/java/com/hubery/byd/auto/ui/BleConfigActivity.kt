package com.hubery.byd.auto.ui

import android.Manifest
import android.app.ActivityManager
import android.content.Context
import android.content.DialogInterface
import android.content.pm.PackageManager
import android.content.res.ColorStateList
import android.graphics.Color
import android.os.Build
import android.os.Bundle
import android.text.TextUtils
import android.view.Gravity
import android.view.View
import android.view.WindowManager
import android.widget.ArrayAdapter
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ProgressBar
import android.widget.TextView
import android.widget.Toast
import androidx.appcompat.app.AlertDialog
import androidx.core.content.ContextCompat
import androidx.core.widget.ImageViewCompat
import com.google.android.material.button.MaterialButton
import com.google.android.material.button.MaterialButtonToggleGroup
import com.google.android.material.card.MaterialCardView
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import com.google.android.material.textfield.MaterialAutoCompleteTextView
import com.google.android.material.textfield.TextInputLayout
import com.hubery.byd.auto.R
import com.hubery.byd.auto.manager.BodyworkActionManager
import com.hubery.byd.auto.manager.BluetoothKeyManager
import com.hubery.byd.auto.manager.BluetoothKeyManager.CMD_MINIMAL_AC_PANEL
import com.hubery.byd.auto.manager.BluetoothKeyManager.CMD_NAVIGATE_COMPANY
import com.hubery.byd.auto.manager.BluetoothKeyManager.CMD_NAVIGATE_HOME
import com.hubery.byd.auto.manager.BluetoothKeyManager.CMD_VOICE_ASSISTANT
import com.hubery.byd.auto.manager.KeyDeviceClassifier
import com.hubery.byd.auto.service.BleDeviceService
import com.hubery.byd.auto.util.FileLogger

class BleConfigActivity : BaseActivity() {

    private lateinit var mappingListContainer: LinearLayout
    private lateinit var mappingEmptyState: View
    private lateinit var mappingCount: TextView
    private lateinit var bluetoothStatus: TextView
    private lateinit var bleServiceStatus: TextView
    private lateinit var btnFilterAll: MaterialButton
    private lateinit var btnFilterSteering: MaterialButton
    private lateinit var btnFilterExternal: MaterialButton

    private enum class FilterMode { ALL, STEERING, EXTERNAL }
    private var currentFilter = FilterMode.ALL

    private var listeningDialog: AlertDialog? = null
    private var capturedDeviceName: String? = null
    private var capturedKeyCode: Int? = null
    private var bindingSessionId: String? = null

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        FileLogger.i(
            TAG,
            "Binding page create sdk=${Build.VERSION.SDK_INT}" +
                " model=${Build.MODEL} savedState=${savedInstanceState != null}"
        )
        setContentView(R.layout.activity_ble_config)
        CockpitNavRailHelper.bind(this, CockpitTab.KEYS)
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
        btnFilterAll = findViewById(R.id.btn_filter_all)
        btnFilterSteering = findViewById(R.id.btn_filter_steering)
        btnFilterExternal = findViewById(R.id.btn_filter_external)
    }

    private fun bindActions() {
        findViewById<MaterialButton>(R.id.btn_start_key_capture).setOnClickListener {
            startListeningForKey()
        }
        btnFilterAll.setOnClickListener {
            currentFilter = FilterMode.ALL
            updateFilterButtons()
            refreshMappingsList()
        }
        btnFilterSteering.setOnClickListener {
            currentFilter = FilterMode.STEERING
            updateFilterButtons()
            refreshMappingsList()
        }
        btnFilterExternal.setOnClickListener {
            currentFilter = FilterMode.EXTERNAL
            updateFilterButtons()
            refreshMappingsList()
        }
        updateFilterButtons()
    }

    private fun updateFilterButtons() {
        val pairs = listOf(
            btnFilterAll to FilterMode.ALL,
            btnFilterSteering to FilterMode.STEERING,
            btnFilterExternal to FilterMode.EXTERNAL
        )
        pairs.forEach { (btn, mode) ->
            val active = mode == currentFilter
            btn.backgroundTintList = ColorStateList.valueOf(
                Color.parseColor(if (active) "#2185F7" else "#101A28")
            )
            btn.strokeColor = ColorStateList.valueOf(
                Color.parseColor(if (active) "#5C2B9CFF" else "#26394E")
            )
            btn.setTextColor(Color.parseColor(if (active) "#FFFFFF" else "#9BB0C6"))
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
        bindingSessionId = System.currentTimeMillis().toString(36)
        logBindingStep("capture_open_requested")
        capturedDeviceName = null
        capturedKeyCode = null

        val dialogView = layoutInflater.inflate(R.layout.dialog_key_capture, null)
        val captureProgress = dialogView.findViewById<ProgressBar>(R.id.progress_key_capture)
        val captureBadge = dialogView.findViewById<TextView>(R.id.tv_key_capture_badge)
        val captureState = dialogView.findViewById<TextView>(R.id.tv_key_capture_state)
        val captureDetails = dialogView.findViewById<TextView>(R.id.tv_key_capture_details)

        listeningDialog = MaterialAlertDialogBuilder(
            this,
            R.style.ThemeOverlay_Hubery_BindingDialog
        )
            .setView(dialogView)
            .setPositiveButton(R.string.ble_capture_next) { _, _ ->
                logBindingStep(
                    "capture_next_clicked",
                    "captured=${capturedDeviceName != null && capturedKeyCode != null}"
                )
                stopListeningForKey()
                val deviceName = capturedDeviceName
                val keyCode = capturedKeyCode
                if (deviceName != null && keyCode != null) {
                    showBindingEditorDialog(deviceName, keyCode)
                } else {
                    Toast.makeText(this, R.string.ble_capture_empty, Toast.LENGTH_SHORT).show()
                }
            }
            .setNegativeButton(android.R.string.cancel) { _, _ ->
                logBindingStep("capture_cancelled")
                stopListeningForKey()
            }
            .setOnDismissListener {
                logBindingStep("capture_dialog_dismissed")
                stopListeningForKey()
                listeningDialog = null
            }
            .setCancelable(false)
            .show()
        logBindingStep(
            "capture_dialog_shown",
            "screen=${resources.displayMetrics.widthPixels}x${resources.displayMetrics.heightPixels}"
        )

        val captureDialogWidth = resources.displayMetrics.widthPixels - dp(40)
        listeningDialog?.window?.setLayout(
            minOf(captureDialogWidth, dp(620)),
            WindowManager.LayoutParams.WRAP_CONTENT
        )
        listeningDialog
            ?.getButton(DialogInterface.BUTTON_POSITIVE)
            ?.isEnabled = false

        BluetoothKeyManager.onKeyCapturedListener = { deviceName, keyCode ->
            runOnUiThread {
                capturedDeviceName = deviceName
                capturedKeyCode = keyCode
                val isExternal = isExternalDevice(deviceName)
                FileLogger.i(
                    TAG,
                    "bindingSession=${bindingSessionId.orEmpty()} step=capture_ui_update" +
                        " device=$deviceName keyCode=$keyCode external=$isExternal"
                )
                captureProgress.visibility = View.GONE
                captureBadge.visibility = View.VISIBLE
                captureState.text = getString(
                    if (isExternal) {
                        R.string.ble_capture_external_detected
                    } else {
                        R.string.ble_capture_direction_detected
                    }
                )
                captureDetails.text = getString(
                    R.string.ble_capture_result,
                    getString(
                        if (isExternal) {
                            R.string.ble_mapping_external_title
                        } else {
                            R.string.ble_mapping_direction_device
                        }
                    ),
                    deviceName,
                    keyCode
                )
                listeningDialog
                    ?.getButton(DialogInterface.BUTTON_POSITIVE)
                    ?.isEnabled = true
            }
        }
        BluetoothKeyManager.isListeningMode = true
    }

    private fun stopListeningForKey() {
        if (BluetoothKeyManager.isListeningMode) {
            logBindingStep("capture_listener_stopping")
        }
        BluetoothKeyManager.isListeningMode = false
        BluetoothKeyManager.onKeyCapturedListener = null
    }

    private fun showBindingEditorDialog(
        deviceName: String,
        keyCode: Int,
        existingMapping: MappingEntry? = null
    ) {
        val isEditing = existingMapping != null
        logBindingStep(
            "editor_open_requested",
            "device=$deviceName keyCode=$keyCode editing=$isEditing"
        )
        val dialogView = layoutInflater.inflate(R.layout.dialog_key_binding_editor, null)
        val isExternal = isExternalDevice(deviceName)
        logBindingStep(
            "editor_layout_inflated",
            "external=$isExternal categories=${ACTION_CATEGORIES.size}"
        )

        if (isEditing) {
            dialogView.findViewById<TextView>(R.id.tv_binding_editor_title)
                .setText(R.string.ble_binding_editor_edit_title)
            dialogView.findViewById<TextView>(R.id.tv_binding_editor_subtitle)
                .setText(R.string.ble_binding_editor_edit_subtitle)
        }
        dialogView.findViewById<TextView>(R.id.tv_binding_device_badge).text =
            if (isExternal) "蓝" else "盘"
        dialogView.findViewById<TextView>(R.id.tv_binding_device_name).text =
            if (isExternal) deviceName else getString(R.string.ble_mapping_direction_device)
        dialogView.findViewById<TextView>(R.id.tv_binding_key_code).text =
            getString(R.string.ble_mapping_key_code, keyCode.toString())

        val clickTypeGroup = dialogView.findViewById<MaterialButtonToggleGroup>(
            R.id.group_binding_click_type
        )
        val categoryInput = dialogView.findViewById<TextInputLayout>(
            R.id.input_binding_category
        )
        val actionInput = dialogView.findViewById<TextInputLayout>(
            R.id.input_binding_action
        )
        val appInput = dialogView.findViewById<TextInputLayout>(R.id.input_binding_app)
        val categoryDropdown = dialogView.findViewById<MaterialAutoCompleteTextView>(
            R.id.dropdown_binding_category
        )
        val actionDropdown = dialogView.findViewById<MaterialAutoCompleteTextView>(
            R.id.dropdown_binding_action
        )
        val appDropdown = dialogView.findViewById<MaterialAutoCompleteTextView>(
            R.id.dropdown_binding_app
        )
        val categoryHint = dialogView.findViewById<TextView>(R.id.tv_binding_category_hint)
        val bindingSummary = dialogView.findViewById<TextView>(R.id.tv_binding_summary)

        val initialCategory = existingMapping?.let { mapping ->
            ACTION_CATEGORIES.firstOrNull { category ->
                category.actions.any { it.commandId == mapping.commandId }
            }
        }
        val initialAction = existingMapping?.let { mapping ->
            initialCategory?.actions?.firstOrNull {
                it.commandId == mapping.commandId
            }
        }
        val initialPackageName = existingMapping
            ?.takeIf { it.commandId == CMD_OPEN_APP }
            ?.let { BluetoothKeyManager.getMappedPackage(this, it.keyString) }

        var selectedClickType = existingMapping?.parsedKey?.clickType ?: CLICK_SINGLE
        var selectedCategory = initialCategory ?: ACTION_CATEGORIES.first()
        var selectedAction: ActionOption? = null
        var selectedApp: AppOption? = null
        var appOptions: List<AppOption> = emptyList()
        var editorDialog: AlertDialog? = null

        fun updateSummary() {
            val action = selectedAction
            if (action == null) {
                bindingSummary.setText(R.string.ble_binding_summary_empty)
                return
            }

            val actionLabel = if (action.commandId == CMD_OPEN_APP && selectedApp != null) {
                getString(R.string.ble_open_named_app, selectedApp?.label)
            } else {
                action.label
            }
            bindingSummary.text = getString(
                R.string.ble_binding_summary,
                CLICK_TYPE_LABELS[selectedClickType],
                actionLabel
            )
        }

        fun updateSaveState() {
            val action = selectedAction
            val isReady = action != null &&
                (action.commandId != CMD_OPEN_APP || selectedApp != null)
            editorDialog
                ?.getButton(DialogInterface.BUTTON_POSITIVE)
                ?.isEnabled = isReady
            updateSummary()
        }

        fun showAppSelectorIfNeeded(
            action: ActionOption,
            preferredPackageName: String? = null
        ) {
            if (action.commandId != CMD_OPEN_APP) {
                selectedApp = null
                appInput.error = null
                appInput.visibility = View.GONE
                return
            }

            appInput.visibility = View.VISIBLE
            if (appOptions.isEmpty()) {
                appOptions = loadLaunchableApps()
                logBindingStep("editor_apps_loaded", "count=${appOptions.size}")
            }
            selectedApp = preferredPackageName
                ?.takeIf { it.isNotBlank() }
                ?.let { packageName ->
                    appOptions.firstOrNull { it.packageName == packageName }
                        ?: resolveAppOption(packageName).also { missingApp ->
                            appOptions = (appOptions + missingApp)
                                .sortedBy { it.label.lowercase() }
                        }
                }
            appDropdown.setAdapter(
                createDropdownAdapter(appOptions.map { it.label })
            )
            appDropdown.setText(selectedApp?.label.orEmpty(), false)
        }

        fun selectCategory(
            category: ActionCategory,
            preferredAction: ActionOption? = null,
            preferredPackageName: String? = null
        ) {
            selectedCategory = category
            selectedAction = preferredAction
            selectedApp = null
            actionInput.error = null
            appInput.error = null
            appInput.visibility = View.GONE
            actionDropdown.setText(preferredAction?.label.orEmpty(), false)
            actionDropdown.setAdapter(
                createDropdownAdapter(category.actions.map { it.label })
            )
            categoryHint.text = category.description
            if (preferredAction != null) {
                showAppSelectorIfNeeded(preferredAction, preferredPackageName)
            }
            updateSaveState()
        }

        categoryDropdown.setAdapter(
            createDropdownAdapter(ACTION_CATEGORIES.map { it.label })
        )
        categoryDropdown.setText(selectedCategory.label, false)
        selectCategory(selectedCategory, initialAction, initialPackageName)

        categoryDropdown.setOnItemClickListener { _, _, position, _ ->
            val category = ACTION_CATEGORIES.getOrNull(position)
            if (category == null) {
                logBindingStep(
                    "editor_invalid_category_position",
                    "position=$position size=${ACTION_CATEGORIES.size}",
                    warning = true
                )
                return@setOnItemClickListener
            }
            categoryDropdown.setText(category.label, false)
            categoryInput.error = null
            logBindingStep(
                "editor_category_selected",
                "position=$position category=${category.label}"
            )
            selectCategory(category)
        }
        actionDropdown.setOnItemClickListener { _, _, position, _ ->
            val action = selectedCategory.actions.getOrNull(position)
            if (action == null) {
                logBindingStep(
                    "editor_invalid_action_position",
                    "position=$position size=${selectedCategory.actions.size}" +
                        " category=${selectedCategory.label}",
                    warning = true
                )
                return@setOnItemClickListener
            }
            selectedAction = action
            actionDropdown.setText(action.label, false)
            actionInput.error = null
            logBindingStep(
                "editor_action_selected",
                "position=$position action=${action.label} cmdId=${action.commandId}"
            )
            showAppSelectorIfNeeded(action)
            updateSaveState()
        }
        appDropdown.setOnItemClickListener { _, _, position, _ ->
            val app = appOptions.getOrNull(position)
            if (app == null) {
                logBindingStep(
                    "editor_invalid_app_position",
                    "position=$position size=${appOptions.size}",
                    warning = true
                )
                return@setOnItemClickListener
            }
            selectedApp = app
            appDropdown.setText(selectedApp?.label, false)
            appInput.error = null
            logBindingStep(
                "editor_app_selected",
                "position=$position package=${app.packageName}"
            )
            updateSaveState()
        }

        categoryDropdown.setOnClickListener { categoryDropdown.showDropDown() }
        actionDropdown.setOnClickListener { actionDropdown.showDropDown() }
        appDropdown.setOnClickListener { appDropdown.showDropDown() }

        clickTypeGroup.check(
            when (selectedClickType) {
                CLICK_DOUBLE -> R.id.btn_binding_double
                CLICK_LONG -> R.id.btn_binding_long
                else -> R.id.btn_binding_single
            }
        )
        if (isEditing) {
            listOf(
                R.id.btn_binding_single,
                R.id.btn_binding_double,
                R.id.btn_binding_long
            ).forEach { buttonId ->
                dialogView.findViewById<MaterialButton>(buttonId).isEnabled = false
            }
        }
        clickTypeGroup.addOnButtonCheckedListener { _, checkedId, isChecked ->
            if (!isChecked) return@addOnButtonCheckedListener
            selectedClickType = when (checkedId) {
                R.id.btn_binding_double -> CLICK_DOUBLE
                R.id.btn_binding_long -> CLICK_LONG
                else -> CLICK_SINGLE
            }
            logBindingStep(
                "editor_click_type_selected",
                "clickType=$selectedClickType"
            )
            updateSaveState()
        }

        val dialog = MaterialAlertDialogBuilder(
            this,
            R.style.ThemeOverlay_Hubery_BindingDialog
        )
            .setView(dialogView)
            .setPositiveButton(
                if (isEditing) R.string.ble_binding_update else R.string.ble_binding_save,
                null
            )
            .setNegativeButton(android.R.string.cancel, null)
            .create()
        editorDialog = dialog

        dialog.setOnShowListener {
            logBindingStep("editor_dialog_shown")
            val maxWidth = resources.displayMetrics.widthPixels - dp(40)
            dialog.window?.setLayout(
                minOf(maxWidth, dp(760)),
                WindowManager.LayoutParams.WRAP_CONTENT
            )
            updateSaveState()

            dialog.getButton(DialogInterface.BUTTON_POSITIVE).setOnClickListener {
                val action = selectedAction
                if (action == null) {
                    logBindingStep("editor_save_blocked", "reason=action_missing", true)
                    actionInput.error = getString(R.string.ble_binding_action_required)
                    return@setOnClickListener
                }

                logBindingStep(
                    "editor_save_started",
                    "device=$deviceName keyCode=$keyCode clickType=$selectedClickType" +
                        " action=${action.label} cmdId=${action.commandId}"
                )
                if (action.commandId == CMD_OPEN_APP) {
                    val app = selectedApp
                    if (app == null) {
                        logBindingStep("editor_save_blocked", "reason=app_missing", true)
                        appInput.error = getString(R.string.ble_binding_app_required)
                        return@setOnClickListener
                    }
                    BluetoothKeyManager.saveAppMapping(
                        this,
                        deviceName,
                        keyCode,
                        selectedClickType,
                        app.packageName
                    )
                } else {
                    BluetoothKeyManager.saveMapping(
                        this,
                        deviceName,
                        keyCode,
                        selectedClickType,
                        action.commandId
                    )
                }
                logBindingStep(
                    "editor_save_completed",
                    "mappingCount=${BluetoothKeyManager.getMappingCount()}"
                )

                Toast.makeText(
                    this,
                    getString(
                        if (isEditing) {
                            R.string.ble_mapping_updated_detail
                        } else {
                            R.string.ble_mapping_saved_detail
                        },
                        CLICK_TYPE_LABELS[selectedClickType],
                        if (action.commandId == CMD_OPEN_APP) {
                            getString(R.string.ble_open_named_app, selectedApp?.label)
                        } else {
                            action.label
                        }
                    ),
                    Toast.LENGTH_SHORT
                ).show()
                dialog.dismiss()
                refreshMappingsList()
                bindingSessionId = null
            }
        }
        dialog.setOnDismissListener {
            logBindingStep("editor_dialog_dismissed")
            bindingSessionId = null
        }
        dialog.show()
        logBindingStep("editor_show_invoked")
    }

    private fun refreshMappingsList() {
        mappingListContainer.removeAllViews()
        CockpitNavRailHelper.refreshKeysBadge(this)
        val mappings = BluetoothKeyManager.getMappings()
            .toList()
            .sortedBy { it.first.lowercase() }
            .map { (keyString, commandId) ->
                val parsedKey = parseMappingKey(keyString)
                MappingEntry(
                    keyString = keyString,
                    commandId = commandId,
                    parsedKey = parsedKey,
                    isExternal = isExternalDevice(parsedKey.deviceName)
                )
            }

        mappingCount.text = resources.getQuantityString(
            R.plurals.ble_mapping_count,
            mappings.size,
            mappings.size
        )

        val visibleEntries = when (currentFilter) {
            FilterMode.ALL -> mappings
            FilterMode.STEERING -> mappings.filterNot { it.isExternal }
            FilterMode.EXTERNAL -> mappings.filter { it.isExternal }
        }
        mappingEmptyState.visibility = if (visibleEntries.isEmpty()) View.VISIBLE else View.GONE

        visibleEntries.chunked(2).forEach { pair ->
            val row = LinearLayout(this).apply {
                orientation = LinearLayout.HORIZONTAL
                isBaselineAligned = false
                layoutParams = LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.MATCH_PARENT,
                    LinearLayout.LayoutParams.WRAP_CONTENT
                ).apply {
                    bottomMargin = dp(10)
                }
            }
            val leftCard = createMappingRow(pair[0]).apply {
                layoutParams = LinearLayout.LayoutParams(
                    0,
                    LinearLayout.LayoutParams.WRAP_CONTENT,
                    1f
                ).apply {
                    marginEnd = dp(5)
                }
            }
            row.addView(leftCard)

            if (pair.size > 1) {
                val rightCard = createMappingRow(pair[1]).apply {
                    layoutParams = LinearLayout.LayoutParams(
                        0,
                        LinearLayout.LayoutParams.WRAP_CONTENT,
                        1f
                    ).apply {
                        marginStart = dp(5)
                    }
                }
                row.addView(rightCard)
            } else {
                val spacer = View(this).apply {
                    layoutParams = LinearLayout.LayoutParams(
                        0,
                        0,
                        1f
                    ).apply {
                        marginStart = dp(5)
                    }
                }
                row.addView(spacer)
            }
            mappingListContainer.addView(row)
        }
    }

    private fun createMappingRow(entry: MappingEntry): View {
        val parsedKey = entry.parsedKey
        val card = layoutInflater.inflate(R.layout.item_key_binding_card, null) as MaterialCardView

        val iconBox = card.findViewById<FrameLayout>(R.id.fl_binding_icon_box)
        val iconView = card.findViewById<ImageView>(R.id.iv_binding_device_icon)
        val deviceNameView = card.findViewById<TextView>(R.id.tv_binding_item_device)
        val keyCodeView = card.findViewById<TextView>(R.id.tv_binding_item_keycode)
        val triggerView = card.findViewById<TextView>(R.id.tv_binding_item_trigger)
        val categoryView = card.findViewById<TextView>(R.id.tv_binding_item_category)
        val actionView = card.findViewById<TextView>(R.id.tv_binding_item_action)
        val editButton = card.findViewById<MaterialButton>(R.id.btn_binding_item_edit)
        val deleteButton = card.findViewById<MaterialButton>(R.id.btn_binding_item_delete)

        if (entry.isExternal) {
            card.strokeColor = Color.parseColor("#3D7C8BFF")
            iconBox.setBackgroundResource(R.drawable.bg_cockpit_icon_indigo)
            iconView.setImageResource(R.drawable.ic_cockpit_bluetooth)
            ImageViewCompat.setImageTintList(iconView, ColorStateList.valueOf(Color.parseColor("#B4BEFF")))
        } else {
            card.strokeColor = Color.parseColor("#223347")
            iconBox.setBackgroundResource(R.drawable.bg_cockpit_icon_blue)
            iconView.setImageResource(R.drawable.ic_cockpit_steering)
            ImageViewCompat.setImageTintList(iconView, ColorStateList.valueOf(Color.parseColor("#8FD0FF")))
        }

        val resolvedDeviceName = if (entry.isExternal) {
            parsedKey.deviceName
        } else {
            getString(R.string.ble_mapping_direction_device)
        }
        deviceNameView.text = resolvedDeviceName
        val typeSubtitle = if (entry.isExternal) {
            getString(R.string.ble_mapping_external_title)
        } else {
            getString(R.string.ble_mapping_direction_title)
        }
        keyCodeView.text = "${getString(R.string.ble_mapping_key_code, parsedKey.keyCode)} · $typeSubtitle"

        triggerView.text = parsedKey.clickTypeLabel
        when (parsedKey.clickType) {
            CLICK_DOUBLE -> {
                triggerView.setBackgroundResource(R.drawable.bg_cockpit_pill_blue)
                triggerView.setTextColor(Color.parseColor("#8FD0FF"))
            }
            CLICK_LONG -> {
                triggerView.setBackgroundResource(R.drawable.bg_cockpit_pill_indigo)
                triggerView.setTextColor(Color.parseColor("#B4BEFF"))
            }
            else -> {
                triggerView.setBackgroundResource(R.drawable.bg_cockpit_pill_mint)
                triggerView.setTextColor(Color.parseColor("#7CEAC7"))
            }
        }

        categoryView.text = "动作分类：${resolveCategoryLabel(entry.commandId)}"
        actionView.text = resolveActionLabel(entry.commandId, entry.keyString)

        editButton.setOnClickListener { editMapping(entry) }
        deleteButton.setOnClickListener {
            MaterialAlertDialogBuilder(
                this@BleConfigActivity,
                R.style.ThemeOverlay_Hubery_BindingDialog
            )
                .setTitle(R.string.ble_delete_dialog_title)
                .setMessage(
                    getString(
                        R.string.ble_delete_dialog_message,
                        resolvedDeviceName,
                        parsedKey.clickTypeLabel
                    )
                )
                .setPositiveButton(R.string.ble_mapping_delete) { _, _ ->
                    BluetoothKeyManager.removeMapping(
                        this@BleConfigActivity,
                        entry.keyString
                    )
                    refreshMappingsList()
                }
                .setNegativeButton(android.R.string.cancel, null)
                .show()
        }
        card.setOnClickListener { editMapping(entry) }
        return card
    }

    private fun resolveCategoryLabel(commandId: Int): String {
        return ACTION_CATEGORIES
            .firstOrNull { cat -> cat.actions.any { it.commandId == commandId } }
            ?.label
            ?: "系统功能"
    }

    private fun editMapping(entry: MappingEntry) {
        val keyCode = entry.parsedKey.keyCode.toIntOrNull()
        if (keyCode == null) {
            FileLogger.w(
                TAG,
                "Cannot edit malformed mapping key=${entry.keyString}"
            )
            Toast.makeText(
                this,
                R.string.ble_mapping_edit_unavailable,
                Toast.LENGTH_SHORT
            ).show()
            return
        }

        bindingSessionId = System.currentTimeMillis().toString(36)
        logBindingStep("existing_mapping_edit_requested", "key=${entry.keyString}")
        showBindingEditorDialog(
            deviceName = entry.parsedKey.deviceName,
            keyCode = keyCode,
            existingMapping = entry
        )
    }

    private fun isExternalDevice(deviceName: String): Boolean {
        return KeyDeviceClassifier.isExternalDevice(deviceName)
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
            clickType = clickType,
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

    private fun loadLaunchableApps(): List<AppOption> {
        return try {
            packageManager
                .getInstalledPackages(PackageManager.GET_META_DATA)
                .mapNotNull { packageInfo ->
                    try {
                        val appInfo = packageInfo.applicationInfo ?: return@mapNotNull null
                        if (
                            packageManager.getLaunchIntentForPackage(
                                packageInfo.packageName
                            ) == null
                        ) {
                            return@mapNotNull null
                        }
                        AppOption(
                            label = packageManager.getApplicationLabel(appInfo).toString(),
                            packageName = packageInfo.packageName
                        )
                    } catch (error: RuntimeException) {
                        FileLogger.w(
                            TAG,
                            "Skip launchable app package=${packageInfo.packageName}" +
                                " error=${error.javaClass.simpleName}:${error.message}"
                        )
                        null
                    }
                }
                .sortedBy { it.label.lowercase() }
        } catch (error: Exception) {
            FileLogger.e(TAG, "Failed to load launchable apps", error)
            emptyList()
        }
    }

    private fun resolveAppOption(packageName: String): AppOption {
        val label = try {
            val appInfo = packageManager.getApplicationInfo(packageName, 0)
            packageManager.getApplicationLabel(appInfo).toString()
        } catch (_: PackageManager.NameNotFoundException) {
            packageName
        }
        return AppOption(label = label, packageName = packageName)
    }

    private fun logBindingStep(
        step: String,
        details: String = "",
        warning: Boolean = false
    ) {
        val message = buildString {
            append("bindingSession=")
            append(bindingSessionId ?: "none")
            append(" step=")
            append(step)
            if (details.isNotBlank()) {
                append(' ')
                append(details)
            }
        }
        if (warning) {
            FileLogger.w(TAG, message)
        } else {
            FileLogger.i(TAG, message)
        }
    }

    private fun createDropdownAdapter(items: List<String>): ArrayAdapter<String> {
        return ArrayAdapter(this, R.layout.item_binding_dropdown, items)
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
        val clickType: Int,
        val clickTypeLabel: String
    )

    private data class MappingEntry(
        val keyString: String,
        val commandId: Int,
        val parsedKey: ParsedMappingKey,
        val isExternal: Boolean
    )

    private data class ActionOption(
        val label: String,
        val commandId: Int
    )

    private data class ActionCategory(
        val label: String,
        val description: String,
        val actions: List<ActionOption>
    )

    private data class AppOption(
        val label: String,
        val packageName: String
    )

    companion object {
        private const val TAG = "BleConfigActivity"
        private const val CLICK_SINGLE = 0
        private const val CLICK_DOUBLE = 1
        private const val CLICK_LONG = 2
        private const val CMD_OPEN_APP = 100

        private val CLICK_TYPE_LABELS = arrayOf("单击", "双击", "长按")

        private val ACTION_CATEGORIES = listOf(
            ActionCategory(
                label = "导航出行",
                description = "高德地图回家与去公司快捷导航",
                actions = listOf(
                    ActionOption("导航回家", CMD_NAVIGATE_HOME),
                    ActionOption("导航去公司", CMD_NAVIGATE_COMPANY)
                )
            ),
            ActionCategory(
                label = "车窗控制",
                description = "四门车窗统一控制或单独打开、关闭",
                actions = listOf(
                    ActionOption(
                        "全部车窗打开",
                        BodyworkActionManager.CMD_ALL_WINDOWS_OPEN
                    ),
                    ActionOption(
                        "全部车窗关闭",
                        BodyworkActionManager.CMD_ALL_WINDOWS_CLOSE
                    ),
                    ActionOption(
                        "全部车窗通风",
                        BodyworkActionManager.CMD_ALL_WINDOWS_VENTILATE
                    ),
                    ActionOption(
                        "全部车窗半开",
                        BodyworkActionManager.CMD_ALL_WINDOWS_HALF_OPEN
                    ),
                    ActionOption(
                        "全部车窗停止",
                        BodyworkActionManager.CMD_ALL_WINDOWS_STOP
                    ),
                    ActionOption(
                        "主驾车窗打开",
                        BodyworkActionManager.CMD_DRIVER_WINDOW_OPEN
                    ),
                    ActionOption(
                        "主驾车窗关闭",
                        BodyworkActionManager.CMD_DRIVER_WINDOW_CLOSE
                    ),
                    ActionOption(
                        "副驾车窗打开",
                        BodyworkActionManager.CMD_PASSENGER_WINDOW_OPEN
                    ),
                    ActionOption(
                        "副驾车窗关闭",
                        BodyworkActionManager.CMD_PASSENGER_WINDOW_CLOSE
                    ),
                    ActionOption(
                        "左后车窗打开",
                        BodyworkActionManager.CMD_REAR_LEFT_WINDOW_OPEN
                    ),
                    ActionOption(
                        "左后车窗关闭",
                        BodyworkActionManager.CMD_REAR_LEFT_WINDOW_CLOSE
                    ),
                    ActionOption(
                        "右后车窗打开",
                        BodyworkActionManager.CMD_REAR_RIGHT_WINDOW_OPEN
                    ),
                    ActionOption(
                        "右后车窗关闭",
                        BodyworkActionManager.CMD_REAR_RIGHT_WINDOW_CLOSE
                    )
                )
            ),
            ActionCategory(
                label = "天窗与遮阳帘",
                description = "天窗开合、通风以及遮阳帘位置控制",
                actions = listOf(
                    ActionOption("天窗打开", BodyworkActionManager.CMD_MOON_ROOF_OPEN),
                    ActionOption("天窗关闭", BodyworkActionManager.CMD_MOON_ROOF_CLOSE),
                    ActionOption(
                        "天窗半开",
                        BodyworkActionManager.CMD_MOON_ROOF_HALF_OPEN
                    ),
                    ActionOption(
                        "天窗通风",
                        BodyworkActionManager.CMD_MOON_ROOF_VENTILATE
                    ),
                    ActionOption("天窗停止", BodyworkActionManager.CMD_MOON_ROOF_STOP),
                    ActionOption("遮阳帘打开", BodyworkActionManager.CMD_SUNSHADE_OPEN),
                    ActionOption("遮阳帘关闭", BodyworkActionManager.CMD_SUNSHADE_CLOSE),
                    ActionOption(
                        "遮阳帘半开",
                        BodyworkActionManager.CMD_SUNSHADE_HALF_OPEN
                    ),
                    ActionOption("遮阳帘停止", BodyworkActionManager.CMD_SUNSHADE_STOP)
                )
            ),
            ActionCategory(
                label = "空调模式",
                description = "空调开关、循环、除霜、压缩机与通风",
                actions = listOf(
                    ActionOption("开启空调", 1),
                    ActionOption("关闭空调", 2),
                    ActionOption("开启后排空调", 3),
                    ActionOption("关闭后排空调", 4),
                    ActionOption("内循环", 5),
                    ActionOption("外循环", 6),
                    ActionOption("开启前挡除霜", 7),
                    ActionOption("关闭前挡除霜", 8),
                    ActionOption("开启后挡除霜", 9),
                    ActionOption("关闭后挡除霜", 10),
                    ActionOption("自动空调模式", 21),
                    ActionOption("手动空调模式", 22),
                    ActionOption("开启压缩机", 23),
                    ActionOption("关闭压缩机", 24),
                    ActionOption("开启通风", 25),
                    ActionOption("关闭通风", 26)
                )
            ),
            ActionCategory(
                label = "温度与送风",
                description = "调节风量、出风方向与主副驾温度",
                actions = listOf(
                    ActionOption("风量 +1", 11),
                    ActionOption("风量 -1", 12),
                    ActionOption("吹面", 13),
                    ActionOption("吹脚", 14),
                    ActionOption("吹面和吹脚", 15),
                    ActionOption("除霜出风", 16),
                    ActionOption("主驾温度 +5度", 17),
                    ActionOption("主驾温度 -5度", 18),
                    ActionOption("副驾温度 +5度", 19),
                    ActionOption("副驾温度 -5度", 20)
                )
            ),
            ActionCategory(
                label = "车身安全",
                description = "车门锁止与解锁",
                actions = listOf(
                    ActionOption("锁车", 30),
                    ActionOption("解锁", 31)
                )
            ),
            ActionCategory(
                label = "系统与应用",
                description = "屏幕、导航栏、悬浮窗、分屏与应用启动",
                actions = listOf(
                    ActionOption("强制横屏", 40),
                    ActionOption("取消强制横屏", 41),
                    ActionOption("显示/隐藏底部导航栏", 50),
                    ActionOption("打开/关闭空调悬浮窗", 150),
                    ActionOption("调起/隐藏极简空调面板", CMD_MINIMAL_AC_PANEL),
                    ActionOption("唤起/退出豆包语音", CMD_VOICE_ASSISTANT),
                    ActionOption("分屏", 60),
                    ActionOption("打开三方应用", CMD_OPEN_APP)
                )
            )
        )

        private val ACTION_OPTIONS = linkedMapOf<String, Int>().apply {
            ACTION_CATEGORIES.forEach { category ->
                category.actions.forEach { action ->
                    put(action.label, action.commandId)
                }
            }
        }
    }
}
