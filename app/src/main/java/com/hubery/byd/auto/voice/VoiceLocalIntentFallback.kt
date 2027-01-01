package com.hubery.byd.auto.voice

import org.json.JSONObject

sealed class VoiceLocalIntent {
    data object EndSession : VoiceLocalIntent()
    data object Home : VoiceLocalIntent()
    data object Back : VoiceLocalIntent()
    data object Recents : VoiceLocalIntent()
    data class OpenApp(val appName: String) : VoiceLocalIntent()
    data class NavigatePreset(val preset: NavPreset) : VoiceLocalIntent()
    data class ControlAc(
        val power: Boolean? = null,
        val cycleMode: String? = null,
        val windLevel: Int? = null,
        val driverTemp: Int? = null,
        val passengerTemp: Int? = null
    ) : VoiceLocalIntent()
    data class ControlSunroof(val part: String, val action: String) : VoiceLocalIntent()
    data class ControlWindow(val target: String, val action: String) : VoiceLocalIntent()
}

/**
 * 端侧兜底意图识别。
 *
 * 实时语音模型偶尔只回复“好的”而不发出任何工具调用（StepFun 线上日志已复现），
 * 导致用户听到回应但车机没有动作，只能再说一遍。这里按 ASR 文本做整句匹配，
 * 只识别无歧义的确定性指令，供引擎在“本轮响应已完成且没有调用任何工具”时兜底执行。
 */
object VoiceLocalIntentFallback {
    private val PUNCTUATION = Regex("[\\s，。,.!！?？、；;：:~～\"'“”‘’]+")
    private val CLAUSE_SPLIT = Regex("[，。,.!！?？;；]+|然后|接着|并且")
    private val LEADING_FILLER = Regex("^(?:好的|好了|行了|那个|这个|就是|然后|嗯|呃|额|啊|哦|噢|那|好|行|来)+")
    private const val REQUEST_PREFIX =
        "(?:请|请你|帮我|帮忙|麻烦|麻烦你|给我|我要|我想|能不能|可以|带我|你|那就|先|导航|帮我导航)*"
    private val END_SESSION = Regex(
        "^(?:好了|行了|可以了|那就)?(?:你|请|你可以|你先|请先|麻烦你)?(?:先)?(?:退下|退出|退出吧|退出语音|退出语音助手|退出对话|" +
            "关闭语音|关闭语音助手|关闭对话|关闭助手|结束对话|结束|再见|拜拜|不聊了|没事了|走吧)(?:吧|啊|呀|啦|了|哈)?$"
    )
    private val HOME = Regex(
        "^(?:请|你|帮我|请帮我|麻烦|给我)?(?:回到|返回|回|去|切换到|切到|打开)?" +
            "(?:桌面|主界面|主屏幕|主屏|主页|主页面|首页)(?:吧|一下|啊|呀)?$"
    )
    private val RECENTS = Regex(
        "^(?:请|你|帮我|请帮我|麻烦|给我)?(?:打开|显示|查看)?(?:最近任务|最近使用的应用|多任务|任务列表)(?:吧|一下|啊|呀)?$"
    )
    private val BACK = Regex(
        "^(?:请|你|帮我|请帮我|麻烦|给我)?(?:返回上一页|返回上一级|返回|后退|退一步)(?:吧|一下|啊|呀)?$"
    )
    private val NAVIGATE_HOME = Regex(
        "^$REQUEST_PREFIX(?:导航)?(?:回|到|去)?(?:家|家里|老家)(?:吧|一下|啊|呀)?$"
    )
    private val NAVIGATE_COMPANY = Regex(
        "^$REQUEST_PREFIX(?:导航)?(?:回|到|去)?(?:公司|单位|上班)(?:吧|一下|啊|呀)?$"
    )
    private val OPEN_APP = Regex(
        "^(?:请|请你|帮我|帮忙|麻烦|麻烦你|给我|我要|我想|能不能|可以)?(?:打开|开启|启动|开一下|开)(.+)$"
    )
    private val TRAILING_PARTICLE = Regex("(?:吧|一下|看看|谢谢|好吗|可以吗|啊|呀|哦|哈|呢|嘛)+$")

    private val CLAUSE_LEADING = Regex(
        "^(?:请|请你|帮我|帮忙|麻烦你|麻烦|给我|你|把|将|那个|这个|个|再|先|重新|然后|那就|可以|能不能|能|我要|我想|来|" +
            "嗯|呃|额|啊|哦|噢|那|好|好的|好了|行了|行)+"
    )
    private val CLAUSE_INLINE = Regex("(?:给我|帮我|帮忙|麻烦你|麻烦|请|一下|那个|这个)")
    private val CLAUSE_TRAILING = Regex("(?:吧|啊|呀|呢|哦|哈|嘛|了|好吗|可以吗|谢谢)+$")

    private val AC_VERB = "(?:调到|调成|调为|调至|设置为|设为|切换为|切换成|切换到|切到|切成|改成|改到|开到|开成|打开|开启|切换|切|开|调)"
    private val AC_CYCLE = Regex("^(?:空调)?(?:模式)?$AC_VERB?(?:到)?(内循环|外循环)(?:模式)?$")
    private val AC_WIND = Regex(
        "^(?:空调)?(?:风量|风档|风挡|风速|风力|风)?$AC_VERB?(?:到)?([1-7一二三四五六七])档$"
    )
    private val AC_TEMP = Regex(
        "^(?:空调)?(?:主驾|驾驶位|驾驶座|副驾|副驾驶)?(?:温度)?$AC_VERB?(?:到)?([0-9]{2}|[一二三四五六七八九十两]{2,3})度(?:左右)?$"
    )
    private val AC_POWER_ON = Regex("^(?:空调(?:打开|开启|开)|(?:打开|开启|开)空调)$")
    private val AC_POWER_OFF = Regex("^(?:空调(?:关闭|关掉|关)|(?:关闭|关掉|关)空调)$")

    private val SUNROOF_PARTS = "(天窗|天幕|遮阳帘|全景天窗)"
    private val SUNROOF_ACTIONS = "(打开一半|开一半|半开|打开|开启|开|关上|关闭|关掉|合上|关|透气|留缝|起翘|停止|停)"
    private val SUNROOF_PART_ACTION = Regex("^$SUNROOF_PARTS(?:完全|全部|全)?$SUNROOF_ACTIONS$")
    private val SUNROOF_ACTION_PART = Regex("^$SUNROOF_ACTIONS$SUNROOF_PARTS(?:完全|全部|全)?$")

    private val WINDOW_TARGETS = listOf(
        "主驾驶" to "driver",
        "主驾" to "driver",
        "左前" to "driver",
        "驾驶位" to "driver",
        "驾驶座" to "driver",
        "我这边" to "driver",
        "副驾驶" to "passenger",
        "副驾" to "passenger",
        "右前" to "passenger",
        "左后" to "rear_left",
        "右后" to "rear_right",
        "全部" to "all",
        "所有" to "all",
        "全车" to "all",
        "四个" to "all",
        "左侧两个" to "left_side",
        "左边两个" to "left_side",
        "左侧" to "left_side",
        "右侧两个" to "right_side",
        "右边两个" to "right_side",
        "右侧" to "right_side"
    )
    private val WINDOW_TARGET_PATTERN = WINDOW_TARGETS.joinToString("|") { Regex.escape(it.first) }
    private val WINDOW_ACTIONS = "(打开一半|开一半|半开|打开|开启|开|关上|关闭|关掉|合上|关|透气|留缝|停止|停)"
    private val WINDOW_TARGET_ACTION = Regex(
        "^($WINDOW_TARGET_PATTERN)(?:的)?(?:车窗|窗|玻璃)?(?:完全|全部|全)?$WINDOW_ACTIONS$"
    )
    private val WINDOW_ACTION_TARGET = Regex(
        "^$WINDOW_ACTIONS($WINDOW_TARGET_PATTERN)(?:的)?(?:车窗|窗|玻璃)?(?:完全|全部|全)?$"
    )

    private val NEGATION = Regex("[不别勿莫没非]")
    private val CAR_CONTROL_ANCHORS = listOf(
        "空调", "全景天窗", "天窗", "天幕", "遮阳帘",
        "内循环", "外循环", "风量", "风档", "风挡", "风速", "温度",
        "主驾驶", "主驾", "副驾驶", "副驾", "左前", "右前", "左后", "右后",
        "左边两个", "右边两个", "左侧两个", "右侧两个", "全部", "所有", "全车", "四个",
        "左侧", "右侧", "车窗"
    )

    private val CN_DIGITS = mapOf(
        '零' to 0, '一' to 1, '二' to 2, '两' to 2, '三' to 3, '四' to 4,
        '五' to 5, '六' to 6, '七' to 7, '八' to 8, '九' to 9
    )

    fun classify(rawTranscript: String): VoiceLocalIntent? = classifyAll(rawTranscript).firstOrNull()

    fun classifyAll(rawTranscript: String): List<VoiceLocalIntent> {
        val clauses = splitClauses(rawTranscript)
        if (clauses.size >= 2) {
            val intents = mutableListOf<VoiceLocalIntent>()
            var allParsed = true
            for (clause in clauses) {
                val intent = classifySingle(clause)
                if (intent == null) {
                    allParsed = false
                    break
                }
                intents += intent
            }
            if (allParsed) return intents
        }
        classifySingle(rawTranscript)?.let { return listOf(it) }
        return emptyList()
    }

    fun normalize(raw: String): String {
        return raw.replace(PUNCTUATION, "").trim()
    }

    /**
     * 把兜底意图映射成对应的车控工具调用（工具名 + 参数）。
     * EndSession 与 OpenApp 由引擎单独处理（需要会话状态或已安装应用校验），这里返回 null。
     */
    fun toolSpecFor(intent: VoiceLocalIntent): Pair<String, JSONObject>? {
        return when (intent) {
            VoiceLocalIntent.Home -> VoiceVehicleToolRegistry.TOOL_CONTROL_SYSTEM_UI to
                JSONObject().put("action", "home")
            VoiceLocalIntent.Back -> VoiceVehicleToolRegistry.TOOL_CONTROL_SYSTEM_UI to
                JSONObject().put("action", "back")
            VoiceLocalIntent.Recents -> VoiceVehicleToolRegistry.TOOL_CONTROL_SYSTEM_UI to
                JSONObject().put("action", "recents")
            is VoiceLocalIntent.NavigatePreset -> VoiceVehicleToolRegistry.TOOL_NAVIGATE_PRESET to
                JSONObject().put("destination", intent.preset.id)
            is VoiceLocalIntent.ControlAc -> {
                val args = JSONObject()
                intent.power?.let { args.put("power", it) }
                intent.cycleMode?.let { args.put("cycle_mode", it) }
                intent.windLevel?.let { args.put("wind_level", it) }
                intent.driverTemp?.let { args.put("driver_temp", it) }
                intent.passengerTemp?.let { args.put("passenger_temp", it) }
                if (args.length() == 0) null else VoiceVehicleToolRegistry.TOOL_CONTROL_AC to args
            }
            is VoiceLocalIntent.ControlSunroof -> VoiceVehicleToolRegistry.TOOL_CONTROL_SUNROOF to
                JSONObject().put("part", intent.part).put("action", intent.action)
            is VoiceLocalIntent.ControlWindow -> VoiceVehicleToolRegistry.TOOL_CONTROL_WINDOW to
                JSONObject().put("target", intent.target).put("action", intent.action)
            VoiceLocalIntent.EndSession, is VoiceLocalIntent.OpenApp -> null
        }
    }

    /**
     * 模型已经调用过工具时，找出这句话里还没有被执行到的车控动作。
     * 只比较车控类意图（空调/天窗/车窗），且要求整句都能被端侧解析。
     */
    fun findMissingCarControlIntents(
        rawTranscript: String,
        executedCalls: List<VoiceToolCallRequest>
    ): List<VoiceLocalIntent> {
        if (executedCalls.isEmpty()) return emptyList()
        return classifyAll(rawTranscript).filter { intent ->
            intent.isCarControlIntent() && !isCoveredByCalls(intent, executedCalls)
        }
    }

    private fun VoiceLocalIntent.isCarControlIntent(): Boolean {
        return this is VoiceLocalIntent.ControlAc ||
            this is VoiceLocalIntent.ControlSunroof ||
            this is VoiceLocalIntent.ControlWindow
    }

    private fun isCoveredByCalls(intent: VoiceLocalIntent, calls: List<VoiceToolCallRequest>): Boolean {
        val spec = toolSpecFor(intent) ?: return true
        return calls.any { call ->
            if (call.name != spec.first) return@any false
            val callArgs = runCatching { JSONObject(call.argumentsJson) }.getOrNull() ?: return@any false
            spec.second.keys().asSequence().all { key ->
                val expected = spec.second.opt(key) ?: return@all false
                val actual = callArgs.opt(key) ?: return@all false
                expected.toString() == actual.toString()
            }
        }
    }

    private fun splitClauses(raw: String): List<String> {
        return raw.split(CLAUSE_SPLIT).map { it.trim() }.filter { it.isNotEmpty() }
    }

    private fun classifySingle(raw: String): VoiceLocalIntent? {
        val text = normalize(raw).replace(LEADING_FILLER, "")
        if (text.isEmpty()) return null
        if (END_SESSION.matches(text)) return VoiceLocalIntent.EndSession
        if (HOME.matches(text)) return VoiceLocalIntent.Home
        if (RECENTS.matches(text)) return VoiceLocalIntent.Recents
        if (BACK.matches(text)) return VoiceLocalIntent.Back
        if (NAVIGATE_HOME.matches(text)) return VoiceLocalIntent.NavigatePreset(NavPreset.HOME)
        if (NAVIGATE_COMPANY.matches(text)) return VoiceLocalIntent.NavigatePreset(NavPreset.COMPANY)
        classifyCarControl(text)?.let { return it }
        val match = OPEN_APP.matchEntire(text) ?: return null
        val appName = match.groupValues[1].replace(TRAILING_PARTICLE, "").trim()
        if (appName.isEmpty()) return null
        return VoiceLocalIntent.OpenApp(appName)
    }

    private fun cleanClause(raw: String): String {
        var text = normalize(raw)
        text = text.replace(CLAUSE_LEADING, "")
        text = text.replace(CLAUSE_INLINE, "")
        text = text.replace(CLAUSE_TRAILING, "")
        return text
    }

    private fun classifyCarControl(raw: String): VoiceLocalIntent? {
        val clause = cleanClause(raw)
        if (clause.isEmpty()) return null
        parseCarControl(clause)?.let { return it }
        if (NEGATION.containsMatchIn(clause)) return null
        // ASR 偶尔把句首一两个字听错（如“把空调调成外循环”识别成“个空调调成外循环”），
        // 允许跳过 1~2 个字符的句首噪声，从车控关键词重新解析；含否定词时不做该兜底。
        val anchor = CAR_CONTROL_ANCHORS
            .mapNotNull { keyword -> clause.indexOf(keyword).takeIf { it in 1..2 } }
            .minOrNull() ?: return null
        return parseCarControl(clause.substring(anchor))
    }

    private fun parseCarControl(clause: String): VoiceLocalIntent? {
        parseAc(clause)?.let { return it }
        parseSunroof(clause)?.let { return it }
        parseWindow(clause)?.let { return it }
        return null
    }

    private fun parseAc(clause: String): VoiceLocalIntent? {
        if (AC_POWER_ON.matches(clause)) return VoiceLocalIntent.ControlAc(power = true)
        if (AC_POWER_OFF.matches(clause)) return VoiceLocalIntent.ControlAc(power = false)
        AC_CYCLE.matchEntire(clause)?.let { match ->
            val mode = if (match.groupValues[1] == "内循环") "inner" else "outer"
            return VoiceLocalIntent.ControlAc(cycleMode = mode)
        }
        AC_WIND.matchEntire(clause)?.let { match ->
            val level = parseNumber(match.groupValues[1]) ?: return null
            if (level !in 1..7) return null
            return VoiceLocalIntent.ControlAc(windLevel = level)
        }
        AC_TEMP.matchEntire(clause)?.let { match ->
            val temp = parseNumber(match.groupValues[1]) ?: return null
            if (temp !in 17..33) return null
            return if (clause.contains("副驾")) {
                VoiceLocalIntent.ControlAc(passengerTemp = temp)
            } else {
                VoiceLocalIntent.ControlAc(driverTemp = temp)
            }
        }
        return null
    }

    private fun parseSunroof(clause: String): VoiceLocalIntent? {
        SUNROOF_PART_ACTION.matchEntire(clause)?.let { match ->
            val part = sunroofPart(match.groupValues[1]) ?: return null
            val action = sunroofAction(match.groupValues[2]) ?: return null
            return VoiceLocalIntent.ControlSunroof(part, action)
        }
        SUNROOF_ACTION_PART.matchEntire(clause)?.let { match ->
            val action = sunroofAction(match.groupValues[1]) ?: return null
            val part = sunroofPart(match.groupValues[2]) ?: return null
            return VoiceLocalIntent.ControlSunroof(part, action)
        }
        return null
    }

    private fun parseWindow(clause: String): VoiceLocalIntent? {
        WINDOW_TARGET_ACTION.matchEntire(clause)?.let { match ->
            val target = windowTarget(match.groupValues[1]) ?: return null
            val action = windowAction(match.groupValues[2]) ?: return null
            return VoiceLocalIntent.ControlWindow(target, action)
        }
        WINDOW_ACTION_TARGET.matchEntire(clause)?.let { match ->
            val action = windowAction(match.groupValues[1]) ?: return null
            val target = windowTarget(match.groupValues[2]) ?: return null
            return VoiceLocalIntent.ControlWindow(target, action)
        }
        return null
    }

    private fun sunroofPart(raw: String): String? = when (raw) {
        "天窗", "全景天窗" -> "moonroof"
        "天幕", "遮阳帘" -> "sunshade"
        else -> null
    }

    private fun sunroofAction(raw: String): String? = when (raw) {
        "打开一半", "开一半", "半开" -> "open_half"
        "打开", "开启", "开" -> "open"
        "关上", "关闭", "关掉", "合上", "关" -> "close"
        "透气", "留缝", "起翘" -> "ventilate"
        "停止", "停" -> "stop"
        else -> null
    }

    private fun windowTarget(raw: String): String? =
        WINDOW_TARGETS.firstOrNull { it.first == raw }?.second

    private fun windowAction(raw: String): String? = when (raw) {
        "打开一半", "开一半", "半开" -> "open_half"
        "打开", "开启", "开" -> "open_full"
        "关上", "关闭", "关掉", "合上", "关" -> "close"
        "透气", "留缝" -> "ventilate"
        "停止", "停" -> "stop"
        else -> null
    }

    private fun parseNumber(raw: String): Int? {
        raw.toIntOrNull()?.let { return it }
        if (raw.isEmpty()) return null
        val tenIndex = raw.indexOf('十')
        if (tenIndex < 0) {
            return if (raw.length == 1) CN_DIGITS[raw[0]] else null
        }
        val tensPart = raw.substring(0, tenIndex)
        val onesPart = raw.substring(tenIndex + 1)
        val tens = when {
            tensPart.isEmpty() -> 1
            tensPart.length == 1 -> CN_DIGITS[tensPart[0]] ?: return null
            else -> return null
        }
        val ones = when {
            onesPart.isEmpty() -> 0
            onesPart.length == 1 -> CN_DIGITS[onesPart[0]] ?: return null
            else -> return null
        }
        return tens * 10 + ones
    }
}
