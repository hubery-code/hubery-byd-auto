package com.hubery.byd.auto.ui

import android.content.Intent
import android.content.res.ColorStateList
import android.graphics.Color
import android.view.View
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView
import androidx.appcompat.app.AppCompatActivity
import androidx.core.widget.ImageViewCompat
import com.hubery.byd.auto.BuildConfig
import com.hubery.byd.auto.R
import com.hubery.byd.auto.manager.BluetoothKeyManager

enum class CockpitTab {
    HOME,
    KEYS,
    NAVBAR,
    VOICE,
    TOOLS,
    SYSTEM
}

/**
 * 统一绑定并驱动 5 个一级界面共享的左侧驾驶舱导航栏，不涉及任何业务逻辑修改。
 */
object CockpitNavRailHelper {

    private val ACTIVE_COLOR = Color.parseColor("#FFFFFF")
    private val INACTIVE_COLOR = Color.parseColor("#9BB0C6")

    fun bind(activity: AppCompatActivity, activeTab: CockpitTab) {
        activity.findViewById<TextView>(R.id.tv_rail_version)?.text =
            "v${BuildConfig.VERSION_NAME} · DiLink"

        val items = listOf(
            Triple(CockpitTab.HOME, R.id.nav_rail_home, Pair(R.id.iv_rail_home, R.id.tv_rail_home)),
            Triple(CockpitTab.KEYS, R.id.nav_rail_keys, Pair(R.id.iv_rail_keys, R.id.tv_rail_keys)),
            Triple(CockpitTab.NAVBAR, R.id.nav_rail_navbar, Pair(R.id.iv_rail_navbar, R.id.tv_rail_navbar)),
            Triple(CockpitTab.VOICE, R.id.nav_rail_voice, Pair(R.id.iv_rail_voice, R.id.tv_rail_voice)),
            Triple(CockpitTab.TOOLS, R.id.nav_rail_tools, Pair(R.id.iv_rail_tools, R.id.tv_rail_tools)),
            Triple(CockpitTab.SYSTEM, R.id.nav_rail_system, Pair(R.id.iv_rail_system, R.id.tv_rail_system))
        )

        items.forEach { (tab, containerId, childIds) ->
            val container = activity.findViewById<LinearLayout>(containerId) ?: return@forEach
            val icon = activity.findViewById<ImageView>(childIds.first)
            val label = activity.findViewById<TextView>(childIds.second)
            val isActive = tab == activeTab

            if (isActive) {
                container.setBackgroundResource(R.drawable.bg_cockpit_rail_item_active)
            } else {
                container.background = null
            }

            val tintColor = if (isActive) ACTIVE_COLOR else INACTIVE_COLOR
            icon?.let {
                ImageViewCompat.setImageTintList(it, ColorStateList.valueOf(tintColor))
            }
            label?.setTextColor(tintColor)

            container.setOnClickListener {
                if (tab == activeTab) return@setOnClickListener
                navigateToTab(activity, tab)
            }
        }

        refreshKeysBadge(activity)
    }

    fun refreshKeysBadge(activity: AppCompatActivity) {
        val badge = activity.findViewById<TextView>(R.id.tv_rail_keys_badge) ?: return
        val count = BluetoothKeyManager.getMappingCount()
        if (count > 0) {
            badge.visibility = View.VISIBLE
            badge.text = count.toString()
        } else {
            badge.visibility = View.GONE
        }
    }

    fun switchNavBarTab(
        activity: AppCompatActivity,
        targetClass: Class<out AppCompatActivity>
    ) {
        if (activity::class.java == targetClass) return
        val intent = Intent(activity, targetClass).apply {
            addFlags(Intent.FLAG_ACTIVITY_NO_ANIMATION)
        }
        activity.startActivity(intent)
        activity.finish()
        @Suppress("DEPRECATION")
        activity.overridePendingTransition(0, 0)
    }

    private fun navigateToTab(activity: AppCompatActivity, targetTab: CockpitTab) {
        val targetClass: Class<out AppCompatActivity> = when (targetTab) {
            CockpitTab.HOME -> MainActivity::class.java
            CockpitTab.KEYS -> BleConfigActivity::class.java
            CockpitTab.NAVBAR -> NavBarLayoutActivity::class.java
            CockpitTab.VOICE -> VoiceAssistantConfigActivity::class.java
            CockpitTab.TOOLS -> CarToolsActivity::class.java
            CockpitTab.SYSTEM -> UpdateActivity::class.java
        }

        val intent = Intent(activity, targetClass).apply {
            if (targetTab == CockpitTab.HOME) {
                addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP)
            }
            addFlags(Intent.FLAG_ACTIVITY_NO_ANIMATION)
        }
        activity.startActivity(intent)
        if (activity !is MainActivity) {
            activity.finish()
        }
        @Suppress("DEPRECATION")
        activity.overridePendingTransition(0, 0)
    }
}
