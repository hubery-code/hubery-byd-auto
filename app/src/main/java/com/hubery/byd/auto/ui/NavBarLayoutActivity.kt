package com.hubery.byd.auto.ui

import android.content.ClipData
import android.content.pm.PackageManager
import android.graphics.Color
import android.os.Bundle
import android.view.DragEvent
import android.view.HapticFeedbackConstants
import android.view.View
import android.view.ViewGroup
import android.widget.HorizontalScrollView
import android.widget.ImageButton
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView
import android.widget.Toast
import androidx.lifecycle.lifecycleScope
import com.google.android.material.button.MaterialButton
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
    private lateinit var libraryContainer: LinearLayout
    private lateinit var saveButton: MaterialButton
    private lateinit var resetButton: MaterialButton

    private val zoneContainers = mutableMapOf<NavBarZone, LinearLayout>()
    private val workingItems = mutableMapOf<NavBarZone, MutableList<String>>()
    private var isLoadingApps = false

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_nav_bar_layout)

        bindViews()
        bindActions()
        setWorkingConfiguration(NavBarConfigurationStore.load(this))
        configureDropTargets()
        renderEditor()
    }

    private fun bindViews() {
        capacityView = findViewById(R.id.tv_nav_capacity)
        libraryContainer = findViewById(R.id.nav_editor_library_container)
        saveButton = findViewById(R.id.btn_nav_save)
        resetButton = findViewById(R.id.btn_nav_reset)
        zoneContainers[NavBarZone.LEFT] = findViewById(R.id.nav_editor_left_zone)
        zoneContainers[NavBarZone.CENTER] = findViewById(R.id.nav_editor_center_zone)
        zoneContainers[NavBarZone.RIGHT] = findViewById(R.id.nav_editor_right_zone)
    }

    private fun bindActions() {
        findViewById<ImageButton>(R.id.btn_back).setOnClickListener { finish() }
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
            Color.parseColor(if (used >= NavBarCatalog.MAX_WIDTH_UNITS) "#FFB56B" else "#83E9BD")
        )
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
        view.layoutParams = LinearLayout.LayoutParams(dp(104), dp(56)).apply {
            marginEnd = dp(6)
        }
        return view
    }

    private fun renderLibrary() {
        libraryContainer.removeAllViews()
        val added = currentConfiguration().allItems().toSet()
        NavBarItemCategory.entries.forEachIndexed { categoryIndex, category ->
            val categoryTitle = TextView(this).apply {
                setText(category.labelRes)
                setTextColor(Color.parseColor("#93A8BC"))
                textSize = 11f
                setTypeface(typeface, android.graphics.Typeface.BOLD)
                layoutParams = LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT,
                    ViewGroup.LayoutParams.WRAP_CONTENT
                ).apply {
                    topMargin = if (categoryIndex == 0) 0 else dp(10)
                    bottomMargin = dp(5)
                }
            }
            libraryContainer.addView(categoryTitle)

            val row = LinearLayout(this).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = android.view.Gravity.CENTER_VERTICAL
                setPadding(0, 0, dp(6), 0)
            }
            NavBarCatalog.items
                .filter { it.category == category }
                .forEach { definition ->
                    row.addView(createLibraryItem(definition, definition.id in added))
                }
            if (category == NavBarItemCategory.APPLICATION) {
                row.addView(createAppPickerItem())
            }

            val scroll = HorizontalScrollView(this).apply {
                isHorizontalScrollBarEnabled = false
                overScrollMode = View.OVER_SCROLL_NEVER
                addView(row)
            }
            libraryContainer.addView(
                scroll,
                LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT,
                    dp(62)
                )
            )
        }
    }

    private fun createLibraryItem(
        definition: NavBarItemDefinition,
        isAdded: Boolean
    ): View {
        val view = layoutInflater.inflate(R.layout.item_nav_editor_library, null)
        view.findViewById<ImageView>(R.id.iv_nav_library_icon).setImageResource(definition.iconRes)
        view.findViewById<TextView>(R.id.tv_nav_library_label).setText(definition.labelRes)
        view.findViewById<TextView>(R.id.tv_nav_library_status).apply {
            text = if (isAdded) "✓" else "+"
            alpha = if (isAdded) 0.55f else 1f
        }
        view.alpha = if (isAdded) 0.52f else 1f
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
        view.layoutParams = LinearLayout.LayoutParams(dp(150), dp(58)).apply {
            marginEnd = dp(8)
        }
        return view
    }

    private fun createAppPickerItem(): View {
        val view = layoutInflater.inflate(R.layout.item_nav_editor_library, null)
        view.findViewById<ImageView>(R.id.iv_nav_library_icon)
            .setImageResource(R.drawable.nav_common_menu_w_icon)
        view.findViewById<TextView>(R.id.tv_nav_library_label)
            .setText(R.string.nav_editor_add_app)
        view.findViewById<TextView>(R.id.tv_nav_library_status).text = "+"
        view.setOnClickListener { showAppPicker() }
        view.layoutParams = LinearLayout.LayoutParams(dp(180), dp(58)).apply {
            marginEnd = dp(8)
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
