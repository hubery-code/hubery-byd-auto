package com.hubery.byd.auto.manager

import com.hubery.byd.auto.sdk.BYDAutoAcDevice
import com.hubery.byd.auto.sdk.BYDAutoPM2p5Device
import com.hubery.byd.auto.sdk.BYDAutoSettingDevice

enum class WindDirectionPart {
    FACE,
    FOOT,
    DEFROST
}

data class WindDirections(
    val face: Boolean,
    val foot: Boolean,
    val defrost: Boolean
)

/**
 * 空调悬浮面板纯逻辑工具（无 Android 视图依赖，可独立单测）。
 */
object AcPanelLogic {

    const val AUTO_HIDE_DELAY_MS = 5_000L
    const val DEFAULT_NAV_BAR_GAP_DP = 10
    const val CARD_WIDTH_RATIO = 0.76f
    const val CARD_HEIGHT_RATIO = 0.84f

    data class CardLayout(
        val width: Int,
        val height: Int,
        val topMargin: Int
    )

    /**
     * 计算紧凑悬浮卡片尺寸与顶部位置，并让卡片底部贴近导航栏上方。
     */
    fun computeCardLayoutPx(
        rootWidth: Int,
        rootHeight: Int,
        navBarTopInRoot: Int?,
        topGapPx: Int,
        bottomGapPx: Int
    ): CardLayout {
        val safeRootWidth = rootWidth.coerceAtLeast(1)
        val safeRootHeight = rootHeight.coerceAtLeast(1)
        val safeTopGap = topGapPx.coerceAtLeast(0)
        val safeBottomGap = bottomGapPx.coerceAtLeast(0)
        val safeNavTop = navBarTopInRoot?.coerceIn(0, safeRootHeight) ?: safeRootHeight
        val availableBottom = (safeNavTop - safeBottomGap).coerceAtLeast(safeTopGap + 1)
        val maxCardHeight = (availableBottom - safeTopGap).coerceAtLeast(1)
        val width = (safeRootWidth * CARD_WIDTH_RATIO).toInt().coerceIn(1, safeRootWidth)
        val height = (safeRootHeight * CARD_HEIGHT_RATIO).toInt().coerceIn(1, maxCardHeight)
        val topMargin = availableBottom - height
        return CardLayout(width = width, height = height, topMargin = topMargin)
    }

    /**
     * 根据悬浮层窗口底边与导航栏顶边的屏幕坐标计算卡片底部外边距，
     * 避免系统已排除导航栏区域时再叠加大块空白，同时兼容沉浸模式下的重叠避让。
     */
    fun computeCardBottomMarginPx(
        overlayBottomY: Int,
        navBarTopY: Int?,
        navBarHeightPx: Int,
        gapPx: Int
    ): Int {
        val safeGap = gapPx.coerceAtLeast(0)
        if (navBarTopY == null || overlayBottomY <= 0 || navBarTopY <= 0) {
            return safeGap
        }
        val rawOverlap = (overlayBottomY - navBarTopY).coerceAtLeast(0)
        val boundedOverlap = if (navBarHeightPx > 0) {
            rawOverlap.coerceAtMost(navBarHeightPx)
        } else {
            rawOverlap
        }
        return boundedOverlap + safeGap
    }

    fun decodeWindMode(mode: Int): WindDirections = when (mode) {
        BYDAutoAcDevice.AC_WINDMODE_FACE -> WindDirections(face = true, foot = false, defrost = false)
        BYDAutoAcDevice.AC_WINDMODE_FACEFOOT -> WindDirections(face = true, foot = true, defrost = false)
        BYDAutoAcDevice.AC_WINDMODE_FOOT -> WindDirections(face = false, foot = true, defrost = false)
        BYDAutoAcDevice.AC_WINDMODE_FOOTDEFROST -> WindDirections(face = false, foot = true, defrost = true)
        BYDAutoAcDevice.AC_WINDMODE_DEFROST -> WindDirections(face = false, foot = false, defrost = true)
        BYDAutoAcDevice.AC_WINDMODE_FACEFOOTDEFROST -> WindDirections(face = true, foot = true, defrost = true)
        BYDAutoAcDevice.AC_WINDMODE_FACEDEFROST -> WindDirections(face = true, foot = false, defrost = true)
        else -> WindDirections(face = false, foot = false, defrost = false)
    }

    fun encodeWindMode(directions: WindDirections): Int = when {
        directions.face && directions.foot && directions.defrost -> BYDAutoAcDevice.AC_WINDMODE_FACEFOOTDEFROST
        directions.face && directions.foot -> BYDAutoAcDevice.AC_WINDMODE_FACEFOOT
        directions.face && directions.defrost -> BYDAutoAcDevice.AC_WINDMODE_FACEDEFROST
        directions.foot && directions.defrost -> BYDAutoAcDevice.AC_WINDMODE_FOOTDEFROST
        directions.face -> BYDAutoAcDevice.AC_WINDMODE_FACE
        directions.foot -> BYDAutoAcDevice.AC_WINDMODE_FOOT
        directions.defrost -> BYDAutoAcDevice.AC_WINDMODE_DEFROST
        else -> BYDAutoAcDevice.AC_WINDMODE_FACE
    }

    /**
     * 切换前排出风方向之一；不允许关闭最后一个保持开启的方向。
     */
    fun toggleFrontWindDirection(currentMode: Int, part: WindDirectionPart): Int {
        val current = decodeWindMode(currentMode)
        if (!current.face && !current.foot && !current.defrost) {
            return encodeWindMode(
                WindDirections(
                    face = part == WindDirectionPart.FACE,
                    foot = part == WindDirectionPart.FOOT,
                    defrost = part == WindDirectionPart.DEFROST
                )
            )
        }
        val next = when (part) {
            WindDirectionPart.FACE -> current.copy(face = !current.face)
            WindDirectionPart.FOOT -> current.copy(foot = !current.foot)
            WindDirectionPart.DEFROST -> current.copy(defrost = !current.defrost)
        }
        if (!next.face && !next.foot && !next.defrost) {
            return encodeWindMode(current)
        }
        return encodeWindMode(next)
    }

    /**
     * 切换后排出风方向（仅支持吹面 / 吹脚 / 吹面吹脚）；不允许全关。
     */
    fun toggleRearWindDirection(currentMode: Int, part: WindDirectionPart): Int {
        if (part == WindDirectionPart.DEFROST) {
            return if (currentMode in BYDAutoAcDevice.AC_WINDMODE_FACE..BYDAutoAcDevice.AC_WINDMODE_FOOT) {
                currentMode
            } else {
                BYDAutoAcDevice.AC_WINDMODE_FACE
            }
        }
        val decoded = decodeWindMode(currentMode)
        val face = decoded.face
        val foot = decoded.foot
        if (!face && !foot) {
            return if (part == WindDirectionPart.FOOT) {
                BYDAutoAcDevice.AC_WINDMODE_FOOT
            } else {
                BYDAutoAcDevice.AC_WINDMODE_FACE
            }
        }
        val nextFace = if (part == WindDirectionPart.FACE) !face else face
        val nextFoot = if (part == WindDirectionPart.FOOT) !foot else foot
        if (!nextFace && !nextFoot) {
            return encodeWindMode(WindDirections(face = face, foot = foot, defrost = false))
        }
        return encodeWindMode(WindDirections(face = nextFace, foot = nextFoot, defrost = false))
    }

    fun clampTemp(temp: Int): Int =
        temp.coerceIn(BYDAutoAcDevice.TEMP_MIN_C, BYDAutoAcDevice.TEMP_MAX_C)

    fun stepTemp(current: Int, delta: Int, fallback: Int = 24): Int {
        val base = if (current in BYDAutoAcDevice.TEMP_MIN_C..BYDAutoAcDevice.TEMP_MAX_C) {
            current
        } else {
            clampTemp(fallback)
        }
        return clampTemp(base + delta)
    }

    fun formatTempMain(temp: Int): String = when {
        temp <= 0 -> "--"
        temp <= BYDAutoAcDevice.TEMP_MIN_C -> "LO"
        temp >= BYDAutoAcDevice.TEMP_MAX_C -> "HI"
        else -> temp.toString()
    }

    fun formatTempNeighbor(current: Int, delta: Int): String {
        if (current !in BYDAutoAcDevice.TEMP_MIN_C..BYDAutoAcDevice.TEMP_MAX_C) return ""
        val target = current + delta
        if (target !in BYDAutoAcDevice.TEMP_MIN_C..BYDAutoAcDevice.TEMP_MAX_C) return ""
        return when {
            target == BYDAutoAcDevice.TEMP_MIN_C -> "LO"
            target == BYDAutoAcDevice.TEMP_MAX_C -> "HI"
            else -> target.toString()
        }
    }

    fun pm25QualityText(sdkLevel: Int, value: Int): String {
        return when (sdkLevel) {
            BYDAutoPM2p5Device.LEVEL_EXCELLENT -> "优"
            BYDAutoPM2p5Device.LEVEL_GOOD -> "良"
            BYDAutoPM2p5Device.LEVEL_LOW_GRADE -> "轻度"
            BYDAutoPM2p5Device.LEVEL_MIDDLE -> "中度"
            BYDAutoPM2p5Device.LEVEL_HEAVY -> "重度"
            BYDAutoPM2p5Device.LEVEL_SERIOUS -> "严重"
            else -> {
                if (value < 0) "--"
                else when {
                    value <= 35 -> "优"
                    value <= 75 -> "良"
                    value <= 115 -> "轻度"
                    value <= 150 -> "中度"
                    value <= 250 -> "重度"
                    else -> "严重"
                }
            }
        }
    }

    fun pm25QualityColor(sdkLevel: Int, value: Int): Int {
        val effective = if (sdkLevel in 1..6) sdkLevel else when {
            value < 0 -> 0
            value <= 35 -> BYDAutoPM2p5Device.LEVEL_EXCELLENT
            value <= 75 -> BYDAutoPM2p5Device.LEVEL_GOOD
            value <= 115 -> BYDAutoPM2p5Device.LEVEL_LOW_GRADE
            value <= 150 -> BYDAutoPM2p5Device.LEVEL_MIDDLE
            value <= 250 -> BYDAutoPM2p5Device.LEVEL_HEAVY
            else -> BYDAutoPM2p5Device.LEVEL_SERIOUS
        }
        return when (effective) {
            BYDAutoPM2p5Device.LEVEL_EXCELLENT -> 0xFF34D399.toInt()
            BYDAutoPM2p5Device.LEVEL_GOOD -> 0xFF38BDF8.toInt()
            BYDAutoPM2p5Device.LEVEL_LOW_GRADE -> 0xFFFBBF24.toInt()
            BYDAutoPM2p5Device.LEVEL_MIDDLE -> 0xFFFB923C.toInt()
            BYDAutoPM2p5Device.LEVEL_HEAVY, BYDAutoPM2p5Device.LEVEL_SERIOUS -> 0xFFF87171.toInt()
            else -> 0xFF90A4B8.toInt()
        }
    }

    fun resolveRearMaxWindLevel(sdkMaxFlag: Int): Int =
        if (sdkMaxFlag == BYDAutoAcDevice.REAR_AC_MAX_WINDLEVEL_4) 4 else 7

    /**
     * 点击按摩强度档位（0=OFF, 1..3）时返回目标 `(mode, level)`。
     * 若开启档位但当前模式未激活/关闭，则自动默认进入波浪模式。
     */
    fun nextMassageOnLevelClick(currentMode: Int, targetLevel: Int): Pair<Int, Int> {
        if (targetLevel <= BYDAutoSettingDevice.MASSAGE_LEVEL_OFF) {
            return BYDAutoSettingDevice.MASSAGE_MODE_CLOSE to BYDAutoSettingDevice.MASSAGE_LEVEL_OFF
        }
        val clampedLevel = targetLevel.coerceIn(
            BYDAutoSettingDevice.MASSAGE_LEVEL_1,
            BYDAutoSettingDevice.MASSAGE_LEVEL_3
        )
        val validActiveMode = currentMode in BYDAutoSettingDevice.MASSAGE_MODE_WAVE..BYDAutoSettingDevice.MASSAGE_MODE_SHOULDER
        val nextMode = if (validActiveMode) currentMode else BYDAutoSettingDevice.MASSAGE_MODE_WAVE
        return nextMode to clampedLevel
    }

    /**
     * 点击按摩模式时返回目标 `(mode, level)`。
     * 若当前强度为关闭，则自动激活为 1 档。
     */
    fun nextMassageOnModeClick(currentLevel: Int, targetMode: Int): Pair<Int, Int> {
        if (targetMode <= BYDAutoSettingDevice.MASSAGE_MODE_CLOSE) {
            return BYDAutoSettingDevice.MASSAGE_MODE_CLOSE to BYDAutoSettingDevice.MASSAGE_LEVEL_OFF
        }
        val nextLevel = if (currentLevel <= BYDAutoSettingDevice.MASSAGE_LEVEL_OFF) {
            BYDAutoSettingDevice.MASSAGE_LEVEL_1
        } else {
            currentLevel.coerceIn(BYDAutoSettingDevice.MASSAGE_LEVEL_1, BYDAutoSettingDevice.MASSAGE_LEVEL_3)
        }
        return targetMode to nextLevel
    }

    /**
     * 根据当前状态和目标参数计算最终按摩模式与档位。
     * 未指定目标时默认开启一档；关闭时同时关闭模式。
     */
    fun resolveMassageTarget(
        currentMode: Int,
        currentLevel: Int,
        targetLevel: Int? = null,
        targetMode: Int? = null,
        levelDelta: Int? = null
    ): Pair<Int, Int> {
        val safeCurrentLevel = currentLevel.takeIf {
            it in BYDAutoSettingDevice.MASSAGE_LEVEL_OFF..BYDAutoSettingDevice.MASSAGE_LEVEL_3
        } ?: BYDAutoSettingDevice.MASSAGE_LEVEL_OFF
        val safeCurrentMode = currentMode.takeIf {
            it in BYDAutoSettingDevice.MASSAGE_MODE_WAVE..BYDAutoSettingDevice.MASSAGE_MODE_SHOULDER
        } ?: BYDAutoSettingDevice.MASSAGE_MODE_WAVE
        val requestedLevel = when {
            targetLevel != null -> targetLevel
            levelDelta != null -> safeCurrentLevel + levelDelta
            else -> null
        }
        return when {
            requestedLevel != null -> {
                val nextLevel = requestedLevel.coerceIn(
                    BYDAutoSettingDevice.MASSAGE_LEVEL_OFF,
                    BYDAutoSettingDevice.MASSAGE_LEVEL_3
                )
                if (nextLevel == BYDAutoSettingDevice.MASSAGE_LEVEL_OFF) {
                    BYDAutoSettingDevice.MASSAGE_MODE_CLOSE to BYDAutoSettingDevice.MASSAGE_LEVEL_OFF
                } else {
                    (targetMode ?: safeCurrentMode) to nextLevel
                }
            }
            targetMode != null -> targetMode to
                if (safeCurrentLevel == BYDAutoSettingDevice.MASSAGE_LEVEL_OFF) {
                    BYDAutoSettingDevice.MASSAGE_LEVEL_1
                } else {
                    safeCurrentLevel
                }
            else -> safeCurrentMode to BYDAutoSettingDevice.MASSAGE_LEVEL_1
        }
    }

    /**
     * 防止 BYD SDK `getSeatHeatingState()` 在部分车型恒返回 1（OFF）覆盖用户乐观操作。
     */
    fun shouldAcceptSeatHeatReadback(currentOptimistic: Int, hardwareReadback: Int): Boolean {
        if (hardwareReadback !in BYDAutoSettingDevice.SEAT_STATE_OFF..BYDAutoSettingDevice.SEAT_STATE_HIGH) {
            return false
        }
        return currentOptimistic == -1 || hardwareReadback in BYDAutoSettingDevice.SEAT_STATE_LOW..BYDAutoSettingDevice.SEAT_STATE_HIGH
    }
}
