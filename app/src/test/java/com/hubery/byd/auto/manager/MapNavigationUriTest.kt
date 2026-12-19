package com.hubery.byd.auto.manager

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class MapNavigationUriTest {

    @Test
    fun `builds encoded keyword navigation URIs for each scheme`() {
        val byd = MapNavigationManager.buildKeywordNaviUri("bydautomap", "深圳北站 东广场")
        assertTrue(byd.startsWith("bydautomap://keywordNavi?"))
        assertTrue(byd.contains("sourceApplication=hubery_byd_auto"))
        assertTrue(byd.contains("keyword=%E6%B7%B1%E5%9C%B3%E5%8C%97%E7%AB%99%20%E4%B8%9C%E5%B9%BF%E5%9C%BA"))
        assertTrue(byd.contains("keywords=%E6%B7%B1%E5%9C%B3%E5%8C%97%E7%AB%99%20%E4%B8%9C%E5%B9%BF%E5%9C%BA"))
        assertTrue(byd.contains("style=2"))

        val auto = MapNavigationManager.buildKeywordNaviUri("androidauto", "天安门")
        assertTrue(auto.startsWith("androidauto://keywordNavi?"))
        assertTrue(auto.contains("keywords=%E5%A4%A9%E5%AE%89%E9%97%A8"))

        val phone = MapNavigationManager.buildKeywordNaviUri("androidamap", "天安门")
        assertTrue(phone.startsWith("androidamap://keywordNavi?"))
        assertTrue(phone.contains("keyword=%E5%A4%A9%E5%AE%89%E9%97%A8"))
        assertFalse(phone.contains("keywords="))
    }

    @Test
    fun `builds nearby search and exit navigation URIs`() {
        val nearby = MapNavigationManager.buildSearchNearbyUri("bydautomap", "充电桩")
        assertEquals(
            "bydautomap://arroundpoi?sourceApplication=hubery_byd_auto&keywords=%E5%85%85%E7%94%B5%E6%A1%A9&dev=0",
            nearby
        )

        val exit = MapNavigationManager.buildExitNaviUri("bydautomap")
        assertEquals("bydautomap://naviExit?sourceApplication=hubery_byd_auto", exit)
    }
}
