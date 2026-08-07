package com.hubery.byd.auto.manager

import android.content.Context
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.ImageView
import android.widget.LinearLayout
import com.hubery.byd.auto.R

object NavBarViewRenderer {

    fun render(root: View, configuration: NavBarConfiguration) {
        renderZone(
            root.findViewById(R.id.nav_left_container),
            configuration.left
        )
        renderZone(
            root.findViewById(R.id.nav_center_container),
            configuration.center
        )
        renderZone(
            root.findViewById(R.id.nav_right_container),
            configuration.right
        )
    }

    private fun renderZone(container: LinearLayout, itemIds: List<String>) {
        container.removeAllViews()
        itemIds.forEach { itemId ->
            val definition = NavBarCatalog.find(itemId) ?: return@forEach
            if (definition.separatorBefore && container.childCount > 0) {
                container.addView(createSeparator(container.context))
            }
            container.addView(createItemView(container, definition))
        }
    }

    private fun createItemView(
        parent: ViewGroup,
        definition: NavBarItemDefinition
    ): View {
        val view = when (definition.kind) {
            NavBarItemKind.ICON -> createIconView(parent.context, definition)
            NavBarItemKind.TEMPERATURE_CONTROL -> LayoutInflater.from(parent.context)
                .inflate(R.layout.item_nav_bar_temperature, parent, false)
            NavBarItemKind.FAN_CONTROL -> LayoutInflater.from(parent.context)
                .inflate(R.layout.item_nav_bar_fan, parent, false)
        }
        view.contentDescription = NavBarCatalog.displayLabel(parent.context, definition)
        view.tag = definition.id

        val marginStart = if (parent.childCount == 0) {
            0
        } else {
            dp(parent.context, definition.spacingBeforeDp)
        }
        val width = when (definition.kind) {
            NavBarItemKind.ICON -> dp(parent.context, 48)
            else -> dp(parent.context, 146)
        }
        view.layoutParams = LinearLayout.LayoutParams(
            width,
            dp(parent.context, 48)
        ).apply {
            this.marginStart = marginStart
        }
        return view
    }

    private fun createIconView(
        context: Context,
        definition: NavBarItemDefinition
    ): ImageView {
        return ImageView(context).apply {
            if (definition.viewId != View.NO_ID) {
                id = definition.viewId
            }
            setBackgroundResource(R.drawable.nav_common_selector)
            val packageName = definition.appPackageName
            if (packageName == null) {
                setImageResource(definition.iconRes)
            } else {
                try {
                    setImageDrawable(context.packageManager.getApplicationIcon(packageName))
                } catch (_: Exception) {
                    setImageResource(definition.iconRes)
                }
            }
            scaleType = ImageView.ScaleType.CENTER_INSIDE
            val padding = dp(context, 8)
            setPadding(padding, padding, padding, padding)
            isClickable = true
            isFocusable = true
        }
    }

    private fun createSeparator(context: Context): View {
        return View(context).apply {
            setBackgroundColor(0xFFFFFFFF.toInt())
            layoutParams = LinearLayout.LayoutParams(
                dp(context, 1),
                dp(context, 24)
            ).apply {
                marginStart = dp(context, 12)
            }
        }
    }

    private fun dp(context: Context, value: Int): Int {
        return (value * context.resources.displayMetrics.density).toInt()
    }
}
