package com.hubery.byd.auto.voice

import com.hubery.byd.auto.manager.CarAppLauncher
import com.hubery.byd.auto.manager.InstalledApp
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class VoiceLocalIntentFallbackTest {

    private val installedApps = listOf(
        InstalledApp("com.luna.music.car", "汽水音乐"),
        InstalledApp("com.byd.automap", "高德地图定制版"),
        InstalledApp("com.byd.carsettings", "车辆设置"),
        InstalledApp("com.byd.systemsettings", "系统设置"),
        InstalledApp("tv.danmaku.bili", "哔哩哔哩"),
        InstalledApp("com.hubery.byd.auto", "Hubery BYD Auto")
    )

    @Test
    fun `recognizes open app requests`() {
        assertEquals(VoiceLocalIntent.OpenApp("高德地图"), VoiceLocalIntentFallback.classify("打开高德地图"))
        assertEquals(VoiceLocalIntent.OpenApp("高德地图"), VoiceLocalIntentFallback.classify("帮我打开高德地图吧"))
        assertEquals(VoiceLocalIntent.OpenApp("高德地图"), VoiceLocalIntentFallback.classify("请打开高德地图！"))
        assertEquals(VoiceLocalIntent.OpenApp("汽水音乐"), VoiceLocalIntentFallback.classify("启动汽水音乐"))
        assertEquals(VoiceLocalIntent.OpenApp("设置"), VoiceLocalIntentFallback.classify("打开设置"))
    }

    @Test
    fun `strips filler words before matching`() {
        assertEquals(
            VoiceLocalIntent.OpenApp("汽水音乐"),
            VoiceLocalIntentFallback.classify("嗯，帮我打开汽水音乐。")
        )
        assertEquals(
            VoiceLocalIntent.OpenApp("高德地图"),
            VoiceLocalIntentFallback.classify("呃，打开高德地图")
        )
        assertEquals(
            VoiceLocalIntent.OpenApp("高德地图"),
            VoiceLocalIntentFallback.classify("那个打开高德地图")
        )
    }

    @Test
    fun `recognizes system ui intents`() {
        assertEquals(VoiceLocalIntent.Home, VoiceLocalIntentFallback.classify("回到桌面"))
        assertEquals(VoiceLocalIntent.Home, VoiceLocalIntentFallback.classify("返回桌面吧"))
        assertEquals(VoiceLocalIntent.Home, VoiceLocalIntentFallback.classify("打开桌面"))
        assertEquals(VoiceLocalIntent.Home, VoiceLocalIntentFallback.classify("回主界面"))
        assertEquals(VoiceLocalIntent.Back, VoiceLocalIntentFallback.classify("返回"))
        assertEquals(VoiceLocalIntent.Recents, VoiceLocalIntentFallback.classify("打开最近任务"))
    }

    @Test
    fun `recognizes navigation preset intents`() {
        assertEquals(
            VoiceLocalIntent.NavigatePreset(NavPreset.HOME),
            VoiceLocalIntentFallback.classify("回家")
        )
        assertEquals(
            VoiceLocalIntent.NavigatePreset(NavPreset.HOME),
            VoiceLocalIntentFallback.classify("导航回家")
        )
        assertEquals(
            VoiceLocalIntent.NavigatePreset(NavPreset.HOME),
            VoiceLocalIntentFallback.classify("我要回家")
        )
        assertEquals(
            VoiceLocalIntent.NavigatePreset(NavPreset.COMPANY),
            VoiceLocalIntentFallback.classify("帮我导航去公司")
        )
        assertEquals(
            VoiceLocalIntent.NavigatePreset(NavPreset.COMPANY),
            VoiceLocalIntentFallback.classify("去公司")
        )
        assertEquals(
            VoiceLocalIntent.NavigatePreset(NavPreset.COMPANY),
            VoiceLocalIntentFallback.classify("导航到公司")
        )
    }

    @Test
    fun `recognizes end session intents`() {
        assertEquals(VoiceLocalIntent.EndSession, VoiceLocalIntentFallback.classify("退下"))
        assertEquals(VoiceLocalIntent.EndSession, VoiceLocalIntentFallback.classify("退下吧"))
        assertEquals(VoiceLocalIntent.EndSession, VoiceLocalIntentFallback.classify("你可以退下了"))
        assertEquals(VoiceLocalIntent.EndSession, VoiceLocalIntentFallback.classify("好了，你退下吧"))
        assertEquals(VoiceLocalIntent.EndSession, VoiceLocalIntentFallback.classify("再见"))
        assertEquals(VoiceLocalIntent.EndSession, VoiceLocalIntentFallback.classify("关闭语音助手"))
        assertEquals(VoiceLocalIntent.EndSession, VoiceLocalIntentFallback.classify("不聊了"))
    }

    @Test
    fun `recognizes air conditioning intents`() {
        assertEquals(
            VoiceLocalIntent.ControlAc(cycleMode = "outer"),
            VoiceLocalIntentFallback.classify("嗯，空调给我调到外循环")
        )
        assertEquals(
            VoiceLocalIntent.ControlAc(cycleMode = "inner"),
            VoiceLocalIntentFallback.classify("再调到内循环吧")
        )
        assertEquals(
            VoiceLocalIntent.ControlAc(windLevel = 2),
            VoiceLocalIntentFallback.classify("空调风档调到 2 档")
        )
        assertEquals(
            VoiceLocalIntent.ControlAc(windLevel = 3),
            VoiceLocalIntentFallback.classify("调到 3 档")
        )
        assertEquals(
            VoiceLocalIntent.ControlAc(driverTemp = 24),
            VoiceLocalIntentFallback.classify("空调调到24度")
        )
        assertEquals(
            VoiceLocalIntent.ControlAc(driverTemp = 22),
            VoiceLocalIntentFallback.classify("温度调到二十二度")
        )
        assertEquals(
            VoiceLocalIntent.ControlAc(power = true),
            VoiceLocalIntentFallback.classify("打开空调")
        )
        assertEquals(
            VoiceLocalIntent.ControlAc(power = false),
            VoiceLocalIntentFallback.classify("把空调关了")
        )
    }

    @Test
    fun `tolerates asr noise at clause start but not negation`() {
        assertEquals(
            VoiceLocalIntent.ControlAc(cycleMode = "outer"),
            VoiceLocalIntentFallback.classify("个空调调成外循环")
        )
        assertEquals(
            VoiceLocalIntent.ControlAc(cycleMode = "outer"),
            VoiceLocalIntentFallback.classify("把空调调成外循环")
        )
        assertNull(VoiceLocalIntentFallback.classify("别把天窗打开"))
        assertNull(VoiceLocalIntentFallback.classify("不要打开空调"))
        assertNull(VoiceLocalIntentFallback.classify("别开空调"))
    }

    @Test
    fun `recognizes sunroof and sunshade intents`() {
        assertEquals(
            VoiceLocalIntent.ControlSunroof("sunshade", "open"),
            VoiceLocalIntentFallback.classify("你把天幕给我完全打开")
        )
        assertEquals(
            VoiceLocalIntent.ControlSunroof("moonroof", "open"),
            VoiceLocalIntentFallback.classify("打开天窗")
        )
        assertEquals(
            VoiceLocalIntent.ControlSunroof("moonroof", "close"),
            VoiceLocalIntentFallback.classify("天窗关上")
        )
        assertEquals(
            VoiceLocalIntent.ControlSunroof("sunshade", "ventilate"),
            VoiceLocalIntentFallback.classify("天幕透气")
        )
        assertEquals(
            listOf(
                VoiceLocalIntent.ControlSunroof("moonroof", "close"),
                VoiceLocalIntent.ControlSunroof("sunshade", "open")
            ),
            VoiceLocalIntentFallback.classifyAll("天窗关上，天幕打开。")
        )
    }

    @Test
    fun `recognizes seat massage intents and maps them to control seat`() {
        assertEquals(
            VoiceLocalIntent.ControlSeatMassage("driver", level = 1),
            VoiceLocalIntentFallback.classify("打开主驾座椅按摩")
        )
        assertEquals(
            VoiceLocalIntent.ControlSeatMassage("passenger", level = 0),
            VoiceLocalIntentFallback.classify("把副驾按摩关上")
        )
        assertEquals(
            VoiceLocalIntent.ControlSeatMassage("driver", level = 2),
            VoiceLocalIntentFallback.classify("主驾按摩强度调到二档")
        )
        assertEquals(
            VoiceLocalIntent.ControlSeatMassage("passenger", mode = "wave"),
            VoiceLocalIntentFallback.classify("副驾按摩模式换成波浪")
        )
        assertEquals(
            VoiceLocalIntent.ControlSeatMassage("rear_left", levelDelta = 1),
            VoiceLocalIntentFallback.classify("把左后按摩调大一点")
        )
        assertEquals(
            VoiceLocalIntent.ControlSeatMassage("rear_right", levelDelta = -1),
            VoiceLocalIntentFallback.classify("右后按摩调小一点")
        )
        assertEquals(
            listOf(
                VoiceLocalIntent.ControlSeatMassage("driver", level = 1),
                VoiceLocalIntent.ControlSeatMassage("passenger", level = 0)
            ),
            VoiceLocalIntentFallback.classifyAll("打开主驾按摩，关闭副驾按摩")
        )

        val spec = VoiceLocalIntentFallback.toolSpecFor(
            VoiceLocalIntent.ControlSeatMassage("driver", levelDelta = 1)
        )
        assertEquals(VoiceVehicleToolRegistry.TOOL_CONTROL_SEAT, spec?.first)
        assertEquals("driver", spec?.second?.getString("seat"))
        assertEquals("massage", spec?.second?.getString("feature"))
        assertEquals(1, spec?.second?.getInt("level_delta"))
    }

    @Test
    fun `ambiguous seat massage phrases are left to the model`() {
        listOf("打开座椅按摩", "打开后排按摩", "按摩调大一点").forEach { phrase ->
            val intent = VoiceLocalIntentFallback.classify(phrase)
            assertTrue("「$phrase」不应被兜底识别为座椅按摩", intent !is VoiceLocalIntent.ControlSeatMassage)
        }
    }

    @Test
    fun `recognizes window intents`() {
        assertEquals(
            VoiceLocalIntent.ControlWindow("driver", "open_half"),
            VoiceLocalIntentFallback.classify("主驾车窗打开一半")
        )
        assertEquals(
            VoiceLocalIntent.ControlWindow("rear_right", "open_half"),
            VoiceLocalIntentFallback.classify("右后车窗打开一半")
        )
        assertEquals(
            VoiceLocalIntent.ControlWindow("driver", "open_full"),
            VoiceLocalIntentFallback.classify("打开主驾车窗")
        )
        assertEquals(
            VoiceLocalIntent.ControlWindow("driver", "close"),
            VoiceLocalIntentFallback.classify("把主驾车窗关上")
        )
        assertEquals(
            VoiceLocalIntent.ControlWindow("left_side", "open_full"),
            VoiceLocalIntentFallback.classify("左侧车窗打开")
        )
    }

    @Test
    fun `ambiguous window phrases are left to the model`() {
        val ambiguous = listOf("打开左边车窗", "打开后车窗", "打开车窗", "你把那个后车窗给我打开一半")
        ambiguous.forEach { phrase ->
            val intent = VoiceLocalIntentFallback.classify(phrase)
            assertTrue("「$phrase」不应被兜底识别为车控", intent !is VoiceLocalIntent.ControlWindow)
            if (intent is VoiceLocalIntent.OpenApp) {
                assertNull(CarAppLauncher.resolveApp(intent.appName, installedApps))
            }
        }
    }

    @Test
    fun `does not treat navigation exit or car control as session end`() {
        assertNull(VoiceLocalIntentFallback.classify("退出导航"))
        assertNull(VoiceLocalIntentFallback.classify("好的"))
        assertNull(VoiceLocalIntentFallback.classify(""))
        assertNull(VoiceLocalIntentFallback.classify("打开"))
        assertNull(VoiceLocalIntentFallback.classify("打开呀"))
    }

    @Test
    fun `finds car control intents missed by partial model tool calls`() {
        val sunroofCloseOnly = listOf(
            VoiceToolCallRequest(
                "c1",
                "control_sunroof",
                """{"part":"moonroof","action":"close"}"""
            )
        )
        assertEquals(
            listOf(VoiceLocalIntent.ControlSunroof("sunshade", "open")),
            VoiceLocalIntentFallback.findMissingCarControlIntents("天窗关上，天幕打开。", sunroofCloseOnly)
        )
        assertEquals(
            emptyList<VoiceLocalIntent>(),
            VoiceLocalIntentFallback.findMissingCarControlIntents(
                "天窗关上，天幕打开。",
                sunroofCloseOnly + VoiceToolCallRequest(
                    "c2",
                    "control_sunroof",
                    """{"part":"sunshade","action":"open"}"""
                )
            )
        )
        assertEquals(
            emptyList<VoiceLocalIntent>(),
            VoiceLocalIntentFallback.findMissingCarControlIntents(
                "空调调到外循环",
                listOf(VoiceToolCallRequest("c3", "control_ac", """{"cycle_mode":"outer"}"""))
            )
        )
        assertEquals(
            listOf(VoiceLocalIntent.ControlAc(windLevel = 3)),
            VoiceLocalIntentFallback.findMissingCarControlIntents(
                "空调调到外循环，风量调到3档",
                listOf(VoiceToolCallRequest("c4", "control_ac", """{"cycle_mode":"outer"}"""))
            )
        )
        assertEquals(
            emptyList<VoiceLocalIntent>(),
            VoiceLocalIntentFallback.findMissingCarControlIntents("天幕打开", emptyList())
        )
        assertEquals(
            listOf(VoiceLocalIntent.ControlWindow("driver", "open_half")),
            VoiceLocalIntentFallback.findMissingCarControlIntents(
                "打开汽水音乐，主驾车窗打开一半",
                listOf(VoiceToolCallRequest("c5", "open_app", """{"app_name":"汽水音乐"}"""))
            )
        )
        val massageOpenCall = listOf(
            VoiceToolCallRequest(
                "c6",
                "control_seat",
                """{"seat":"driver","feature":"massage","level":1}"""
            )
        )
        assertEquals(
            emptyList<VoiceLocalIntent>(),
            VoiceLocalIntentFallback.findMissingCarControlIntents("打开主驾按摩", massageOpenCall)
        )
        assertEquals(
            listOf(VoiceLocalIntent.ControlSeatMassage("passenger", level = 0)),
            VoiceLocalIntentFallback.findMissingCarControlIntents(
                "打开主驾按摩，关闭副驾按摩",
                massageOpenCall
            )
        )
    }

    @Test
    fun `car control phrases never resolve to installed apps`() {
        val carControlPhrases = listOf(
            "左边车窗", "车窗", "空调", "天窗", "座椅加热", "座椅按摩", "方向盘加热", "日间行车灯"
        )
        carControlPhrases.forEach { phrase ->
            val intent = VoiceLocalIntentFallback.classify("打开$phrase")
            if (intent is VoiceLocalIntent.OpenApp) {
                assertNull(
                    "不应把「$phrase」识别成应用",
                    CarAppLauncher.resolveApp(intent.appName, installedApps)
                )
            }
        }
        assertEquals(
            VoiceLocalIntent.ControlAc(power = true),
            VoiceLocalIntentFallback.classify("打开空调")
        )
        assertEquals(
            VoiceLocalIntent.ControlSunroof("moonroof", "open"),
            VoiceLocalIntentFallback.classify("打开天窗")
        )
    }

    @Test
    fun `installed app phrases resolve through launcher aliases`() {
        val map = VoiceLocalIntentFallback.classify("打开高德地图") as VoiceLocalIntent.OpenApp
        assertEquals("com.byd.automap", CarAppLauncher.resolveApp(map.appName, installedApps)?.packageName)
        val music = VoiceLocalIntentFallback.classify("打开汽水音乐") as VoiceLocalIntent.OpenApp
        assertEquals("com.luna.music.car", CarAppLauncher.resolveApp(music.appName, installedApps)?.packageName)
    }
}
