package com.hubery.byd.auto.manager

import android.content.Context
import android.content.pm.PackageManager
import android.view.View
import androidx.annotation.DrawableRes
import androidx.annotation.IdRes
import androidx.annotation.StringRes
import com.hubery.byd.auto.R

enum class NavBarZone {
    LEFT,
    CENTER,
    RIGHT
}

enum class NavBarItemCategory(@StringRes val labelRes: Int) {
    SYSTEM(R.string.nav_editor_category_system),
    VEHICLE(R.string.nav_editor_category_vehicle),
    APPLICATION(R.string.nav_editor_category_application)
}

enum class NavBarItemKind {
    ICON,
    TEMPERATURE_CONTROL,
    FAN_CONTROL
}

data class NavBarItemDefinition(
    val id: String,
    @StringRes val labelRes: Int,
    @DrawableRes val iconRes: Int,
    @IdRes val viewId: Int,
    val category: NavBarItemCategory,
    val defaultZone: NavBarZone,
    val widthUnits: Int = 1,
    val kind: NavBarItemKind = NavBarItemKind.ICON,
    val spacingBeforeDp: Int = 12,
    val separatorBefore: Boolean = false,
    val appPackageName: String? = null
)

data class NavBarConfiguration(
    val left: List<String>,
    val center: List<String>,
    val right: List<String>
) {
    fun items(zone: NavBarZone): List<String> = when (zone) {
        NavBarZone.LEFT -> left
        NavBarZone.CENTER -> center
        NavBarZone.RIGHT -> right
    }

    fun allItems(): List<String> = left + center + right
}

object NavBarCatalog {
    private const val APP_ITEM_PREFIX = "app:"

    const val ITEM_BACK = "back"
    const val ITEM_HOME = "home"
    const val ITEM_RECENTS = "recents"
    const val ITEM_AC_PANEL = "ac_panel"
    const val ITEM_SEAT_VENTILATION = "seat_ventilation"
    const val ITEM_SEAT_HEATING = "seat_heating"
    const val ITEM_ENGINE_SOUND = "engine_sound"
    const val ITEM_AC_VENTILATION = "ac_ventilation"
    const val ITEM_AC_CYCLE = "ac_cycle"
    const val ITEM_TEMPERATURE = "temperature"
    const val ITEM_FAN = "fan"
    const val ITEM_LOCK_SCREEN = "lock_screen"
    const val ITEM_SPLIT_SCREEN = "split_screen"

    // 车机 1920x1080@240dpi 下单行最多可容纳约 20 个图标单位（含温度/风量各占 3 单位）。
    // 从 18 放宽到 20，保证已有满布局仍能追加新条目，避免 sanitize() 回退默认布局。
    const val MAX_WIDTH_UNITS = 20

    val items = listOf(
        NavBarItemDefinition(
            id = ITEM_BACK,
            labelRes = R.string.nav_item_back,
            iconRes = R.drawable.nav_common_back_w_icon,
            viewId = R.id.nav_back,
            category = NavBarItemCategory.SYSTEM,
            defaultZone = NavBarZone.LEFT
        ),
        NavBarItemDefinition(
            id = ITEM_HOME,
            labelRes = R.string.nav_item_home,
            iconRes = R.drawable.nav_common_home_w_icon,
            viewId = R.id.nav_home,
            category = NavBarItemCategory.SYSTEM,
            defaultZone = NavBarZone.LEFT
        ),
        NavBarItemDefinition(
            id = ITEM_RECENTS,
            labelRes = R.string.nav_item_recents,
            iconRes = R.drawable.nav_common_recent_task_w_icon,
            viewId = R.id.nav_recents,
            category = NavBarItemCategory.SYSTEM,
            defaultZone = NavBarZone.LEFT
        ),
        NavBarItemDefinition(
            id = ITEM_LOCK_SCREEN,
            labelRes = R.string.nav_item_lock_screen,
            iconRes = R.drawable.nav_common_lock_screen_w_icon,
            viewId = R.id.nav_lock_screen,
            category = NavBarItemCategory.SYSTEM,
            defaultZone = NavBarZone.RIGHT
        ),
        NavBarItemDefinition(
            id = ITEM_SPLIT_SCREEN,
            labelRes = R.string.nav_item_split_screen,
            iconRes = R.drawable.nav_common_split_screen_w_icon,
            viewId = R.id.nav_split,
            category = NavBarItemCategory.SYSTEM,
            defaultZone = NavBarZone.RIGHT
        ),
        NavBarItemDefinition(
            id = ITEM_AC_PANEL,
            labelRes = R.string.nav_item_ac_panel,
            // 用"面板展开"图标，避免原风扇+电源图形被误认为空调开关
            iconRes = R.drawable.nav_ac_panel_expand_w_icon,
            viewId = R.id.nav_ac_panel,
            category = NavBarItemCategory.VEHICLE,
            defaultZone = NavBarZone.CENTER
        ),
        NavBarItemDefinition(
            id = ITEM_SEAT_VENTILATION,
            labelRes = R.string.nav_item_seat_ventilation,
            iconRes = R.drawable.nav_common_left_seat_vent_w_icon,
            viewId = R.id.nav_ac_vent,
            category = NavBarItemCategory.VEHICLE,
            defaultZone = NavBarZone.CENTER
        ),
        NavBarItemDefinition(
            id = ITEM_SEAT_HEATING,
            labelRes = R.string.nav_item_seat_heating,
            iconRes = R.drawable.nav_common_left_seat_warm_w_icon,
            viewId = R.id.nav_ac_heat,
            category = NavBarItemCategory.VEHICLE,
            defaultZone = NavBarZone.CENTER
        ),
        NavBarItemDefinition(
            id = ITEM_ENGINE_SOUND,
            labelRes = R.string.nav_item_engine_sound,
            iconRes = R.drawable.default_quick_panels_engine_voice_w_icon,
            viewId = R.id.nav_engine_sound,
            category = NavBarItemCategory.VEHICLE,
            defaultZone = NavBarZone.CENTER
        ),
        NavBarItemDefinition(
            id = ITEM_AC_VENTILATION,
            labelRes = R.string.nav_item_ac_ventilation,
            iconRes = R.drawable.free_item_ac_ventilate_w_icon,
            viewId = R.id.nav_ac_ventilation,
            category = NavBarItemCategory.VEHICLE,
            defaultZone = NavBarZone.CENTER
        ),
        NavBarItemDefinition(
            id = ITEM_AC_CYCLE,
            labelRes = R.string.nav_item_ac_cycle,
            iconRes = R.drawable.nav_common_cycle_mode_out_w_icon,
            viewId = R.id.nav_ac_cycle_mode,
            category = NavBarItemCategory.VEHICLE,
            defaultZone = NavBarZone.CENTER
        ),
        NavBarItemDefinition(
            id = ITEM_TEMPERATURE,
            labelRes = R.string.nav_item_temperature,
            iconRes = R.drawable.free_item_ac_temperature_w_icon,
            viewId = R.id.nav_temperature_control,
            category = NavBarItemCategory.VEHICLE,
            defaultZone = NavBarZone.CENTER,
            widthUnits = 3,
            kind = NavBarItemKind.TEMPERATURE_CONTROL,
            spacingBeforeDp = 16
        ),
        NavBarItemDefinition(
            id = ITEM_FAN,
            labelRes = R.string.nav_item_fan,
            iconRes = R.drawable.free_item_ac_wind_level_w_icon,
            viewId = R.id.nav_fan_control,
            category = NavBarItemCategory.VEHICLE,
            defaultZone = NavBarZone.CENTER,
            widthUnits = 3,
            kind = NavBarItemKind.FAN_CONTROL,
            separatorBefore = true
        )
    )

    private val itemMap = items.associateBy { it.id }

    val defaultConfiguration = NavBarConfiguration(
        left = listOf(ITEM_BACK, ITEM_HOME, ITEM_RECENTS),
        center = listOf(
            ITEM_AC_PANEL,
            ITEM_SEAT_VENTILATION,
            ITEM_SEAT_HEATING,
            ITEM_ENGINE_SOUND,
            ITEM_AC_VENTILATION,
            ITEM_AC_CYCLE,
            ITEM_TEMPERATURE,
            ITEM_FAN
        ),
        right = listOf(ITEM_LOCK_SCREEN, ITEM_SPLIT_SCREEN)
    )

    fun find(id: String): NavBarItemDefinition? {
        return itemMap[id] ?: appPackageName(id)?.let { packageName ->
            NavBarItemDefinition(
                id = id,
                labelRes = R.string.nav_item_app,
                iconRes = R.drawable.nav_common_menu_w_icon,
                viewId = View.NO_ID,
                category = NavBarItemCategory.APPLICATION,
                defaultZone = NavBarZone.RIGHT,
                appPackageName = packageName
            )
        }
    }

    fun appItemId(packageName: String): String = "$APP_ITEM_PREFIX$packageName"

    fun appPackageName(itemId: String): String? {
        if (!itemId.startsWith(APP_ITEM_PREFIX)) return null
        return itemId.removePrefix(APP_ITEM_PREFIX).takeIf { it.isNotBlank() }
    }

    fun displayLabel(context: Context, definition: NavBarItemDefinition): String {
        val packageName = definition.appPackageName
            ?: return context.getString(definition.labelRes)
        return try {
            val appInfo = context.packageManager.getApplicationInfo(packageName, 0)
            context.packageManager.getApplicationLabel(appInfo).toString()
        } catch (_: PackageManager.NameNotFoundException) {
            packageName
        } catch (_: RuntimeException) {
            packageName
        }
    }

    fun widthUnits(ids: Collection<String>): Int {
        return ids.sumOf { itemMap[it]?.widthUnits ?: 0 }
    }
}

object NavBarConfigurationStore {
    private const val PREFS_NAME = "app_prefs"
    private const val KEY_VERSION = "nav_bar_layout_version"
    private const val KEY_LEFT = "nav_bar_layout_left"
    private const val KEY_CENTER = "nav_bar_layout_center"
    private const val KEY_RIGHT = "nav_bar_layout_right"
    private const val CURRENT_VERSION = 3

    fun load(context: Context): NavBarConfiguration {
        val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        if (!prefs.contains(KEY_VERSION)) {
            return NavBarCatalog.defaultConfiguration
        }

        val storedVersion = prefs.getInt(KEY_VERSION, 1)
        val raw = NavBarConfiguration(
            left = decode(prefs.getString(KEY_LEFT, null)),
            center = decode(prefs.getString(KEY_CENTER, null)),
            right = decode(prefs.getString(KEY_RIGHT, null))
        )
        val sanitized = sanitize(raw)
        val migrated = migrate(storedVersion, sanitized)
        if (storedVersion < CURRENT_VERSION) {
            save(context, migrated)
        }
        return migrated
    }

    internal fun migrate(
        storedVersion: Int,
        configuration: NavBarConfiguration
    ): NavBarConfiguration {
        // v3 removes the legacy dock voice_assistant item (now a draggable floating orb);
        // sanitize() already strips unknown item IDs, so migrate() simply returns as-is.
        return configuration
    }

    fun save(context: Context, configuration: NavBarConfiguration) {
        val safe = sanitize(configuration)
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .edit()
            .putInt(KEY_VERSION, CURRENT_VERSION)
            .putString(KEY_LEFT, encode(safe.left))
            .putString(KEY_CENTER, encode(safe.center))
            .putString(KEY_RIGHT, encode(safe.right))
            .apply()
    }

    fun reset(context: Context): NavBarConfiguration {
        val default = NavBarCatalog.defaultConfiguration
        save(context, default)
        return default
    }

    fun sanitize(configuration: NavBarConfiguration): NavBarConfiguration {
        val seen = mutableSetOf<String>()

        fun clean(items: List<String>): MutableList<String> {
            return items.mapNotNull { id ->
                if (NavBarCatalog.find(id) == null || !seen.add(id)) null else id
            }.toMutableList()
        }

        val left = clean(configuration.left)
        val center = clean(configuration.center)
        val right = clean(configuration.right)

        val all = left + center + right
        if (NavBarCatalog.ITEM_BACK !in all && NavBarCatalog.ITEM_HOME !in all) {
            left.add(0, NavBarCatalog.ITEM_HOME)
        }

        val sanitized = NavBarConfiguration(left, center, right)
        return if (NavBarCatalog.widthUnits(sanitized.allItems()) <= NavBarCatalog.MAX_WIDTH_UNITS) {
            sanitized
        } else {
            NavBarCatalog.defaultConfiguration
        }
    }

    private fun encode(items: List<String>): String = items.joinToString(",")

    private fun decode(value: String?): List<String> {
        return value.orEmpty()
            .split(',')
            .map { it.trim() }
            .filter { it.isNotEmpty() }
    }
}
