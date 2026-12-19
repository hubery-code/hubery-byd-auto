package com.hubery.byd.auto.manager

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class CarAppLauncherTest {

    private val apps = listOf(
        InstalledApp("com.luna.music.car", "汽水音乐车机版"),
        InstalledApp("com.byd.automap", "高德地图"),
        InstalledApp("tv.danmaku.bili", "哔哩哔哩"),
        InstalledApp("cn.kuwo.kwmusiccar", "酷我音乐"),
        InstalledApp("com.byd.carsettings", "车辆设置"),
        InstalledApp("com.byd.systemsettings", "系统设置"),
        InstalledApp("com.byd.avc", "360全景"),
        InstalledApp("com.zentraedi.zspace.tv", "极空间")
    )

    @Test
    fun `resolves aliases accurately`() {
        assertEquals("com.luna.music.car", CarAppLauncher.resolveApp("汽水音乐", apps)?.packageName)
        assertEquals("com.luna.music.car", CarAppLauncher.resolveApp("汽水", apps)?.packageName)
        assertEquals("tv.danmaku.bili", CarAppLauncher.resolveApp("B站", apps)?.packageName)
        assertEquals("tv.danmaku.bili", CarAppLauncher.resolveApp("bilibili", apps)?.packageName)
        assertEquals("com.byd.automap", CarAppLauncher.resolveApp("高德", apps)?.packageName)
        assertEquals("com.byd.automap", CarAppLauncher.resolveApp("导航", apps)?.packageName)
    }

    @Test
    fun `resolves suffix normalized and exact package names`() {
        assertEquals(
            "com.luna.music.car",
            CarAppLauncher.resolveApp("汽水音乐HD", apps)?.packageName
        )
        assertEquals(
            "com.byd.automap",
            CarAppLauncher.resolveApp("COM.BYD.AUTOMAP", apps)?.packageName
        )
    }

    @Test
    fun `handles missing app and returns similar suggestions`() {
        assertNull(CarAppLauncher.resolveApp("不存在的软件", apps))
        val suggestions = CarAppLauncher.suggestSimilarApps("酷狗音乐", apps, limit = 3)
        assertTrue(suggestions.isNotEmpty())
        assertEquals("酷我音乐", suggestions.first().label)
    }
}
