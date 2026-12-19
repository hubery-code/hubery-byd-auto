package com.hubery.byd.auto.voice

enum class WindowTarget(val id: String, val displayName: String) {
    DRIVER("driver", "主驾（左前）车窗"),
    PASSENGER("passenger", "副驾（右前）车窗"),
    REAR_LEFT("rear_left", "左后车窗"),
    REAR_RIGHT("rear_right", "右后车窗"),
    LEFT_SIDE("left_side", "左侧两扇车窗"),
    RIGHT_SIDE("right_side", "右侧两扇车窗"),
    ALL("all", "全部车窗");

    companion object {
        fun fromId(raw: String): WindowTarget? = entries.firstOrNull { it.id == raw.trim().lowercase() }
    }
}

enum class WindowAction(val id: String, val verb: String) {
    OPEN_FULL("open_full", "打开"),
    OPEN_HALF("open_half", "半开"),
    VENTILATE("ventilate", "设为透气"),
    CLOSE("close", "关闭"),
    STOP("stop", "停止");

    companion object {
        fun fromId(raw: String): WindowAction? = entries.firstOrNull { it.id == raw.trim().lowercase() }
    }
}

enum class SunroofPart(val id: String, val displayName: String) {
    MOONROOF("moonroof", "天窗"),
    SUNSHADE("sunshade", "遮阳帘");

    companion object {
        fun fromId(raw: String): SunroofPart? = entries.firstOrNull { it.id == raw.trim().lowercase() }
    }
}

enum class SunroofAction(val id: String, val verb: String) {
    OPEN("open", "打开"),
    OPEN_HALF("open_half", "半开"),
    VENTILATE("ventilate", "设为透气"),
    CLOSE("close", "关闭"),
    STOP("stop", "停止");

    companion object {
        fun fromId(raw: String): SunroofAction? = entries.firstOrNull { it.id == raw.trim().lowercase() }
    }
}

enum class SeatTarget(val id: String, val displayName: String) {
    DRIVER("driver", "主驾座椅"),
    PASSENGER("passenger", "副驾座椅");

    companion object {
        fun fromId(raw: String): SeatTarget? = entries.firstOrNull { it.id == raw.trim().lowercase() }
    }
}

enum class SeatFeature(val id: String, val displayName: String) {
    VENTILATION("ventilation", "通风"),
    HEATING("heating", "加热");

    companion object {
        fun fromId(raw: String): SeatFeature? = entries.firstOrNull { it.id == raw.trim().lowercase() }
    }
}

enum class NavPreset(val id: String, val displayName: String) {
    HOME("home", "回家"),
    COMPANY("company", "去公司");

    companion object {
        fun fromId(raw: String): NavPreset? = entries.firstOrNull { it.id == raw.trim().lowercase() }
    }
}

enum class StatusScope(val id: String) {
    ALL("all"),
    AC("ac"),
    BODYWORK("bodywork"),
    BATTERY("battery");

    companion object {
        fun fromId(raw: String): StatusScope =
            entries.firstOrNull { it.id == raw.trim().lowercase() } ?: ALL
    }
}

data class AcControlRequest(
    val power: Boolean? = null,
    val rearPower: Boolean? = null,
    val driverTemp: Int? = null,
    val passengerTemp: Int? = null,
    val windLevel: Int? = null,
    val cycleMode: String? = null, // "inner" / "outer"
    val windMode: String? = null,  // "face" / "foot" / "face_foot" / "defrost"
    val autoMode: Boolean? = null,
    val defrostFront: Boolean? = null,
    val defrostRear: Boolean? = null,
    val ventilation: Boolean? = null
) {
    fun hasAnyField(): Boolean {
        return power != null ||
            rearPower != null ||
            driverTemp != null ||
            passengerTemp != null ||
            windLevel != null ||
            cycleMode != null ||
            windMode != null ||
            autoMode != null ||
            defrostFront != null ||
            defrostRear != null ||
            ventilation != null
    }
}

data class VehicleOpResult(
    val ok: Boolean,
    val message: String
)

interface VehicleControlBackend {
    fun controlWindow(target: WindowTarget, action: WindowAction): VehicleOpResult
    fun controlSunroof(part: SunroofPart, action: SunroofAction): VehicleOpResult
    fun controlAc(request: AcControlRequest): VehicleOpResult
    fun controlSeat(seat: SeatTarget, feature: SeatFeature, level: Int): VehicleOpResult
    fun navigatePreset(destination: NavPreset): VehicleOpResult
    fun queryVehicleStatus(scope: StatusScope): VehicleOpResult
    fun controlDoorLock(lock: Boolean): VehicleOpResult
}
