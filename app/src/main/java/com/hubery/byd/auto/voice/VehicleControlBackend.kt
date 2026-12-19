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

enum class MediaAction(val id: String, val displayName: String) {
    PLAY("play", "播放"),
    PAUSE("pause", "暂停"),
    TOGGLE("toggle", "播放/暂停"),
    NEXT("next", "下一首"),
    PREVIOUS("previous", "上一首"),
    VOLUME_UP("volume_up", "调大音量"),
    VOLUME_DOWN("volume_down", "调小音量"),
    SET_VOLUME("set_volume", "设置音量"),
    MUTE("mute", "静音"),
    UNMUTE("unmute", "取消静音"),
    FAVORITE("favorite", "收藏当前歌曲"),
    UNFAVORITE("unfavorite", "取消收藏"),
    MODE_SINGLE("mode_single", "单曲循环"),
    MODE_RANDOM("mode_random", "随机播放"),
    MODE_LOOP("mode_loop", "列表循环");

    companion object {
        fun fromId(raw: String): MediaAction? =
            entries.firstOrNull { it.id == raw.trim().lowercase() }
    }
}

enum class MusicPlayMode(val id: String, val displayName: String) {
    SEARCH("search", "搜索播放"),
    RECOMMEND("recommend", "推荐音乐"),
    FAVORITE("favorite", "我喜欢的音乐"),
    RECENT("recent", "最近播放"),
    PLAYLIST("playlist", "歌单");

    companion object {
        fun fromId(raw: String): MusicPlayMode? =
            entries.firstOrNull { it.id == raw.trim().lowercase() }
    }
}

data class MusicPlayRequest(
    val mode: MusicPlayMode = MusicPlayMode.SEARCH,
    val song: String? = null,
    val artist: String? = null,
    val keyword: String? = null,
    val playlist: String? = null,
    val app: String? = null
)

enum class NavAction(val id: String, val displayName: String) {
    NAVIGATE("navigate", "导航"),
    SEARCH_NEARBY("search_nearby", "搜索附近"),
    EXIT("exit", "退出导航");

    companion object {
        fun fromId(raw: String): NavAction? =
            entries.firstOrNull { it.id == raw.trim().lowercase() }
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
    val message: String,
    val closeSessionAfterReply: Boolean = false,
    val postCloseAction: (() -> Unit)? = null
)

interface VehicleControlBackend {
    fun controlWindow(target: WindowTarget, action: WindowAction): VehicleOpResult
    fun controlSunroof(part: SunroofPart, action: SunroofAction): VehicleOpResult
    fun controlAc(request: AcControlRequest): VehicleOpResult
    fun controlSeat(seat: SeatTarget, feature: SeatFeature, level: Int): VehicleOpResult
    fun navigatePreset(destination: NavPreset): VehicleOpResult
    fun navigateTo(action: NavAction, destination: String? = null): VehicleOpResult
    fun openApp(appName: String): VehicleOpResult
    fun playMusic(request: MusicPlayRequest): VehicleOpResult
    fun controlMedia(action: MediaAction, volumePercent: Int? = null, step: Int? = null): VehicleOpResult
    fun queryVehicleStatus(scope: StatusScope): VehicleOpResult
    fun controlDoorLock(lock: Boolean): VehicleOpResult
}
