package com.hubery.byd.auto.manager

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class MapNavigationUriTest {

    @Test
    fun `builds encoded keyword navigation URIs for each scheme`() {
        val byd = MapNavigationManager.buildKeywordNaviUri("bydautomap", "深圳北站 东广场")
        assertEquals(
            "bydautomap://searchBase?sourceApplication=hubery_byd_auto&keyword=%E6%B7%B1%E5%9C%B3%E5%8C%97%E7%AB%99%20%E4%B8%9C%E5%B9%BF%E5%9C%BA",
            byd
        )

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
        assertEquals("bydautomap://launch_go_charge", MapNavigationManager.buildSearchNearbyUri("bydautomap", "充电站"))
        assertEquals("bydautomap://launch_go_charge", MapNavigationManager.buildSearchNearbyUri("bydautomap", "附近充电桩"))

        val gas = MapNavigationManager.buildSearchNearbyUri("bydautomap", "加油站")
        assertEquals(
            "bydautomap://searchBase?sourceApplication=hubery_byd_auto&keyword=%E9%99%84%E8%BF%91%E5%8A%A0%E6%B2%B9%E7%AB%99",
            gas
        )

        val gasWithPrefix = MapNavigationManager.buildSearchNearbyUri("bydautomap", "附近的加油站")
        assertEquals(
            "bydautomap://searchBase?sourceApplication=hubery_byd_auto&keyword=%E9%99%84%E8%BF%91%E7%9A%84%E5%8A%A0%E6%B2%B9%E7%AB%99",
            gasWithPrefix
        )

        val autoNearby = MapNavigationManager.buildSearchNearbyUri("androidauto", "加油站")
        assertEquals(
            "androidauto://arroundpoi?sourceApplication=hubery_byd_auto&keywords=%E5%8A%A0%E6%B2%B9%E7%AB%99&dev=0",
            autoNearby
        )

        val exit = MapNavigationManager.buildExitNaviUri("bydautomap")
        assertEquals("bydautomap://naviExit?sourceApplication=hubery_byd_auto", exit)
    }
}
