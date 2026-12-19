package com.hubery.byd.auto.ui

import android.content.ClipData
import android.content.pm.PackageManager
import android.graphics.Color
import android.os.Bundle
import android.view.DragEvent
import android.view.HapticFeedbackConstants
import android.view.View
import android.view.ViewGroup
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ProgressBar
import android.widget.TextView
import android.widget.Toast
import androidx.lifecycle.lifecycleScope
import com.google.android.material.button.MaterialButton
import com.google.android.material.card.MaterialCardView
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import com.hubery.byd.auto.R
import com.hubery.byd.auto.manager.FloatNavBarManager
import com.hubery.byd.auto.manager.NavBarCatalog
import com.hubery.byd.auto.manager.NavBarConfiguration
import com.hubery.byd.auto.manager.NavBarConfigurationStore
import com.hubery.byd.auto.manager.NavBarItemCategory
import com.hubery.byd.auto.manager.NavBarItemDefinition
import com.hubery.byd.auto.manager.NavBarZone
import com.hubery.byd.auto.util.FileLogger
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

class NavBarLayoutActivity : BaseActivity() {

    private lateinit var capacityView: TextView
    private lateinit var capacityProgress: ProgressBar
    private lateinit var zoneLeftCount: TextView
    private lateinit var zoneCenterCount: TextView
    private lateinit var zoneRightCount: TextView
    private lateinit var systemLibraryContainer: LinearLayout
    private lateinit var vehicleLibraryContainer: LinearLayout
    private lateinit var appLibraryContainer: LinearLayout
    private lateinit var saveButton: MaterialButton
    private lateinit var resetButton: MaterialButton

    private val zoneContainers = mutableMapOf<NavBarZone, LinearLayout>()
    private val workingItems = mutableMapOf<NavBarZone, MutableList<String>>()
    private var isLoadingApps = false

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_nav_bar_layout)
        CockpitNavRailHelper.bind(this, CockpitTab.NAVBAR)

        bindViews()
        bindActions()
        setWorkingConfiguration(NavBarConfigurationStore.load(this))
        configureDropTargets()
        renderEditor()
    }

    private fun bindViews() {
        capacityView = findViewById(R.id.tv_nav_capacity)
        capacityProgress = findViewById(R.id.progress_nav_capacity)
        zoneLeftCount = findViewById(R.id.tv_zone_left_count)
        zoneCenterCount = findViewById(R.id.tv_zone_center_count)
        zoneRightCount = findViewById(R.id.tv_zone_right_count)
        systemLibraryContainer = findViewById(R.id.nav_editor_lib_system)
        vehicleLibraryContainer = findViewById(R.id.nav_editor_lib_vehicle)
        appLibraryContainer = findViewById(R.id.nav_editor_lib_app)
        saveButton = findViewById(R.id.btn_nav_save)
        resetButton = findViewById(R.id.btn_nav_reset)
        zoneContainers[NavBarZone.LEFT] = findViewById(R.id.nav_editor_left_zone)
        zoneContainers[NavBarZone.CENTER] = findViewById(R.id.nav_editor_center_zone)
        zoneContainers[NavBarZone.RIGHT] = findViewById(R.id.nav_editor_right_zone)
    }

    private fun bindActions() {
        findViewById<View>(R.id.tab_navbar_display).setOnClickListener {
            CockpitNavRailHelper.switchNavBarTab(this, ImmersiveConfigActivity::class.java)
        }
        findViewById<View>(R.id.btn_nav_add_app_dashed).setOnClickListener {
            showAppPicker()
        }
        resetButton.setOnClickListener {
            setWorkingConfiguration(NavBarCatalog.defaultConfiguration)
            renderEditor()
            Toast.makeText(this, R.string.nav_editor_reset_done, Toast.LENGTH_SHORT).show()
        }
        saveButton.setOnClickListener {
            saveAndApply()
        }
    }

    private fun setWorkingConfiguration(configuration: NavBarConfiguration) {
        workingItems.clear()
        NavBarZone.entries.forEach { zone ->
            workingItems[zone] = configuration.items(zone).toMutableList()
        }
    }

    private fun currentConfiguration(): NavBarConfiguration {
        return NavBarConfiguration(
            left = workingItems.getValue(NavBarZone.LEFT).toList(),
            center = workingItems.getValue(NavBarZone.CENTER).toList(),
            right = workingItems.getValue(NavBarZone.RIGHT).toList()
        )
    }

    private fun configureDropTargets() {
        zoneContainers.forEach { (zone, container) ->
            container.setOnDragListener { _, event ->
                val payload = event.localState as? NavItemDragPayload
                    ?: return@setOnDragListener false
                when (event.action) {
                    DragEvent.ACTION_DRAG_STARTED -> true
                    DragEvent.ACTION_DRAG_ENTERED -> {
                        container.setBackgroundResource(R.drawable.bg_nav_editor_zone_active)
                        true
                    }
                    DragEvent.ACTION_DRAG_EXITED -> {
                        container.background = null
                        true
                    }
                    DragEvent.ACTION_DROP -> {
                        container.background = null
                        moveItem(payload, zone, calculateDropIndex(container, event.x))
                        true
                    }
                    DragEvent.ACTION_DRAG_ENDED -> {
                        container.background = null
                        true
                    }
                    else -> true
                }
            }
        }
    }

    private fun calculateDropIndex(container: LinearLayout, dropX: Float): Int {
        val activeChildren = (0 until container.childCount)
            .map { container.getChildAt(it) }
            .filter { child -> NavBarCatalog.find(child.tag as? String ?: "") != null }

        activeChildren.forEachIndexed { index, child ->
            if (dropX < (child.left + child.right) / 2f) {
                return index
            }
        }
        return activeChildren.size
    }

    private fun moveItem(
        payload: NavItemDragPayload,
        targetZone: NavBarZone,
        requestedIndex: Int
    ) {
        val definition = NavBarCatalog.find(payload.itemId) ?: return
        val isAlreadyAdded = currentConfiguration().allItems().contains(payload.itemId)
        if (!isAlreadyAdded && !hasRoomFor(definition)) {
            Toast.makeText(this, R.string.nav_editor_capacity_full, Toast.LENGTH_SHORT).show()
            return
        }

        val sourceZone = findCurrentZone(payload.itemId)
        val sourceIndex = sourceZone?.let { workingItems.getValue(it).indexOf(payload.itemId) } ?: -1
        var targetIndex = requestedIndex
        if (sourceZone == targetZone && sourceIndex in 0 until targetIndex) {
            targetIndex--
        }

        workingItems.values.forEach { it.remove(payload.itemId) }
        val targetItems = workingItems.getValue(targetZone)
        targetItems.add(targetIndex.coerceIn(0, targetItems.size), payload.itemId)
        renderEditor()
    }

    private fun renderEditor() {
        renderPreview()
        renderLibrary()
        val used = NavBarCatalog.widthUnits(currentConfiguration().allItems())
        capacityView.text = getString(
            R.string.nav_editor_capacity,
            used,
            NavBarCatalog.MAX_WIDTH_UNITS
        )
        capacityView.setTextColor(
            Color.parseColor(if (used >= NavBarCatalog.MAX_WIDTH_UNITS) "#FFC66D" else "#7CEAC7")
        )
        capacityProgress.max = NavBarCatalog.MAX_WIDTH_UNITS
        capacityProgress.progress = used.coerceIn(0, NavBarCatalog.MAX_WIDTH_UNITS)
        zoneLeftCount.text = "${workingItems.getValue(NavBarZone.LEFT).size} 项"
        zoneCenterCount.text = "${workingItems.getValue(NavBarZone.CENTER).size} 项"
        zoneRightCount.text = "${workingItems.getValue(NavBarZone.RIGHT).size} 项"
    }

    private fun renderPreview() {
        NavBarZone.entries.forEach { zone ->
            val container = zoneContainers.getValue(zone)
            container.removeAllViews()
            val items = workingItems.getValue(zone)
            if (items.isEmpty()) {
                container.addView(createEmptyZoneHint())
            } else {
                items.forEach { itemId ->
                    NavBarCatalog.find(itemId)?.let { definition ->
                        container.addView(createActiveItem(definition))
                    }
                }
            }
        }
    }

    private fun createEmptyZoneHint(): TextView {
        return TextView(this).apply {
            text = getString(R.string.nav_editor_zone_empty)
            setTextColor(Color.parseColor("#53697D"))
            textSize = 10f
            gravity = android.view.Gravity.CENTER
            layoutParams = LinearLayout.LayoutParams(dp(100), ViewGroup.LayoutParams.MATCH_PARENT)
        }
    }

    private fun createActiveItem(definition: NavBarItemDefinition): View {
        val view = layoutInflater.inflate(R.layout.item_nav_editor_active, null)
        view.tag = definition.id
        setDefinitionIcon(
            view.findViewById(R.id.iv_nav_item_icon),
            definition
        )
        val displayLabel = NavBarCatalog.displayLabel(this, definition)
        view.findViewById<TextView>(R.id.tv_nav_item_label).text = displayLabel
        view.findViewById<TextView>(R.id.btn_nav_item_remove).apply {
            contentDescription = getString(
                R.string.nav_editor_remove,
                displayLabel
            )
            setOnClickListener { removeItem(definition.id) }
        }
        view.setOnLongClickListener {
            startItemDrag(it, NavItemDragPayload(definition.id))
        }
        view.layoutParams = LinearLayout.LayoutParams(
            LinearLayout.LayoutParams.WRAP_CONTENT,
            dp(40)
        ).apply {
            marginEnd = dp(6)
        }
        return view
    }

    private fun renderLibrary() {
        systemLibraryContainer.removeAllViews()
        vehicleLibraryContainer.removeAllViews()
        appLibraryContainer.removeAllViews()

        val allAddedIds = currentConfiguration().allItems()
        val added = allAddedIds.toSet()

        NavBarCatalog.items
            .filter { it.category == NavBarItemCategory.SYSTEM }
            .forEach { definition ->
                systemLibraryContainer.addView(createLibraryItem(definition, definition.id in added))
            }

        NavBarCatalog.items
            .filter { it.category == NavBarItemCategory.VEHICLE }
            .forEach { definition ->
                vehicleLibraryContainer.addView(createLibraryItem(definition, definition.id in added))
            }

        val addedApps = allAddedIds.mapNotNull { id ->
            NavBarCatalog.find(id)?.takeIf { it.category == NavBarItemCategory.APPLICATION }
        }
        if (addedApps.isEmpty()) {
            appLibraryContainer.addView(TextView(this).apply {
                text = "尚未添加应用快捷方式，点击上方虚线框选择车机应用。"
                setTextColor(Color.parseColor("#667C94"))
                textSize = 11.5f
                setPadding(dp(4), dp(8), dp(4), dp(8))
            })
        } else {
            addedApps.forEach { definition ->
                appLibraryContainer.addView(createLibraryItem(definition, isAdded = true))
            }
        }
    }

    private fun createLibraryItem(
        definition: NavBarItemDefinition,
        isAdded: Boolean
    ): View {
        val view = layoutInflater.inflate(R.layout.item_nav_editor_library, null) as MaterialCardView
        val iconBox = view.findViewById<View>(R.id.fl_nav_lib_icon_box)
        val iconView = view.findViewById<ImageView>(R.id.iv_nav_library_icon)
        setDefinitionIcon(iconView, definition)
        view.findViewById<TextView>(R.id.tv_nav_library_label).text =
            NavBarCatalog.displayLabel(this, definition)

        val statusView = view.findViewById<TextView>(R.id.tv_nav_library_status)
        if (isAdded) {
            view.strokeColor = Color.parseColor("#3D2FD4A4")
            iconBox.setBackgroundResource(R.drawable.bg_cockpit_icon_mint)
            statusView.text = "已添加"
            statusView.setBackgroundResource(R.drawable.bg_cockpit_pill_mint)
            statusView.setTextColor(Color.parseColor("#7CEAC7"))
        } else {
            view.strokeColor = Color.parseColor("#223347")
            iconBox.setBackgroundResource(R.drawable.bg_cockpit_icon_blue)
            statusView.text = "+ 添加"
            statusView.setBackgroundResource(R.drawable.bg_cockpit_pill_blue)
            statusView.setTextColor(Color.parseColor("#8FD0FF"))
        }

        view.setOnClickListener {
            if (isAdded) {
                Toast.makeText(this, R.string.nav_editor_already_added, Toast.LENGTH_SHORT).show()
            } else {
                addItem(definition)
            }
        }
        if (!isAdded) {
            view.setOnLongClickListener {
                startItemDrag(it, NavItemDragPayload(definition.id))
            }
        }
        view.layoutParams = LinearLayout.LayoutParams(
            LinearLayout.LayoutParams.MATCH_PARENT,
            dp(48)
        ).apply {
            bottomMargin = dp(6)
        }
        return view
    }

    private fun showAppPicker() {
        if (isLoadingApps) return
        isLoadingApps = true
        Toast.makeText(this, R.string.nav_editor_loading_apps, Toast.LENGTH_SHORT).show()
        lifecycleScope.launch {
            val apps = withContext(Dispatchers.IO) { loadLaunchableApps() }
            isLoadingApps = false
            if (isFinishing || isDestroyed) return@launch

            val addedItems = currentConfiguration().allItems().toSet()
            val availableApps = apps.filter {
                NavBarCatalog.appItemId(it.packageName) !in addedItems
            }
            if (availableApps.isEmpty()) {
                Toast.makeText(
                    this@NavBarLayoutActivity,
                    R.string.nav_editor_no_apps_available,
                    Toast.LENGTH_SHORT
                ).show()
                return@launch
            }

            val labels = availableApps.map { "${it.label}\n${it.packageName}" }.toTypedArray()
            MaterialAlertDialogBuilder(
                this@NavBarLayoutActivity,
                R.style.ThemeOverlay_Hubery_BindingDialog
            )
                .setTitle(R.string.nav_editor_choose_app)
                .setItems(labels) { dialog, which ->
                    availableApps.getOrNull(which)?.let { addAppShortcut(it) }
                    dialog.dismiss()
                }
                .setNegativeButton(android.R.string.cancel, null)
                .show()
        }
    }

    private fun addAppShortcut(app: AppOption) {
        val itemId = NavBarCatalog.appItemId(app.packageName)
        if (findCurrentZone(itemId) != null) {
            Toast.makeText(this, R.string.nav_editor_already_added, Toast.LENGTH_SHORT).show()
            return
        }
        val definition = NavBarCatalog.find(itemId) ?: return
        if (!hasRoomFor(definition)) {
            Toast.makeText(this, R.string.nav_editor_capacity_full, Toast.LENGTH_SHORT).show()
            return
        }

        workingItems.getValue(definition.defaultZone).add(itemId)
        renderEditor()
        Toast.makeText(
            this,
            getString(R.string.nav_editor_app_added, app.label),
            Toast.LENGTH_SHORT
        ).show()
    }

    private fun loadLaunchableApps(): List<AppOption> {
        return try {
            packageManager
                .getInstalledPackages(PackageManager.GET_META_DATA)
                .mapNotNull { packageInfo ->
                    val appInfo = packageInfo.applicationInfo ?: return@mapNotNull null
                    if (packageManager.getLaunchIntentForPackage(packageInfo.packageName) == null) {
                        return@mapNotNull null
                    }
                    AppOption(
                        label = packageManager.getApplicationLabel(appInfo).toString(),
                        packageName = packageInfo.packageName
                    )
                }
                .distinctBy { it.packageName }
                .sortedBy { it.label.lowercase() }
        } catch (error: Exception) {
            FileLogger.e(TAG, "Failed to load apps for navigation shortcut", error)
            emptyList()
        }
    }

    private fun setDefinitionIcon(
        imageView: ImageView,
        definition: NavBarItemDefinition
    ) {
        val packageName = definition.appPackageName
        if (packageName == null) {
            imageView.setImageResource(definition.iconRes)
            return
        }
        try {
            imageView.setImageDrawable(packageManager.getApplicationIcon(packageName))
        } catch (_: Exception) {
            imageView.setImageResource(definition.iconRes)
        }
    }

    private fun addItem(definition: NavBarItemDefinition) {
        if (findCurrentZone(definition.id) != null) {
            Toast.makeText(this, R.string.nav_editor_already_added, Toast.LENGTH_SHORT).show()
            return
        }
        if (!hasRoomFor(definition)) {
            Toast.makeText(this, R.string.nav_editor_capacity_full, Toast.LENGTH_SHORT).show()
            return
        }

        workingItems.getValue(definition.defaultZone).add(definition.id)
        renderEditor()
        Toast.makeText(
            this,
            getString(R.string.nav_editor_added, zoneLabel(definition.defaultZone)),
            Toast.LENGTH_SHORT
        ).show()
    }

    private fun removeItem(itemId: String) {
        if (itemId == NavBarCatalog.ITEM_BACK || itemId == NavBarCatalog.ITEM_HOME) {
            val remaining = currentConfiguration().allItems() - itemId
            if (
                NavBarCatalog.ITEM_BACK !in remaining &&
                NavBarCatalog.ITEM_HOME !in remaining
            ) {
                Toast.makeText(
                    this,
                    R.string.nav_editor_required_navigation,
                    Toast.LENGTH_SHORT
                ).show()
                return
            }
        }
        workingItems.values.forEach { it.remove(itemId) }
        renderEditor()
    }

    private fun hasRoomFor(definition: NavBarItemDefinition): Boolean {
        val used = NavBarCatalog.widthUnits(currentConfiguration().allItems())
        return used + definition.widthUnits <= NavBarCatalog.MAX_WIDTH_UNITS
    }

    private fun findCurrentZone(itemId: String): NavBarZone? {
        return NavBarZone.entries.firstOrNull { zone ->
            itemId in workingItems.getValue(zone)
        }
    }

    private fun startItemDrag(view: View, payload: NavItemDragPayload): Boolean {
        view.performHapticFeedback(HapticFeedbackConstants.LONG_PRESS)
        val clipData = ClipData.newPlainText("nav_bar_item", payload.itemId)
        return view.startDragAndDrop(
            clipData,
            View.DragShadowBuilder(view),
            payload,
            0
        )
    }

    private fun saveAndApply() {
        val configuration = currentConfiguration()
        val allItems = configuration.allItems()
        if (
            NavBarCatalog.ITEM_BACK !in allItems &&
            NavBarCatalog.ITEM_HOME !in allItems
        ) {
            Toast.makeText(this, R.string.nav_editor_required_navigation, Toast.LENGTH_SHORT).show()
            return
        }

        NavBarConfigurationStore.save(this, configuration)
        FloatNavBarManager.reload(this)
        FileLogger.i(TAG, "Saved navigation bar layout: $configuration")
        Toast.makeText(this, R.string.nav_editor_saved, Toast.LENGTH_SHORT).show()
    }

    private fun zoneLabel(zone: NavBarZone): String {
        return getString(
            when (zone) {
                NavBarZone.LEFT -> R.string.nav_editor_zone_left
                NavBarZone.CENTER -> R.string.nav_editor_zone_center
                NavBarZone.RIGHT -> R.string.nav_editor_zone_right
            }
        )
    }

    private fun dp(value: Int): Int {
        return (value * resources.displayMetrics.density).toInt()
    }

    private data class NavItemDragPayload(val itemId: String)

    private data class AppOption(
        val label: String,
        val packageName: String
    )

    companion object {
        private const val TAG = "NavBarLayoutActivity"
    }
}
