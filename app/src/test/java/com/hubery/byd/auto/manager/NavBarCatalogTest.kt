package com.hubery.byd.auto.manager

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test

class NavBarCatalogTest {

    @Test
    fun `default configuration keeps standard left nav items without voice button`() {
        val defaultConfig = NavBarCatalog.defaultConfiguration

        assertEquals(
            listOf(NavBarCatalog.ITEM_BACK, NavBarCatalog.ITEM_HOME, NavBarCatalog.ITEM_RECENTS),
            defaultConfig.left
        )
        assertTrue(NavBarCatalog.widthUnits(defaultConfig.allItems()) <= NavBarCatalog.MAX_WIDTH_UNITS)
    }

    @Test
    fun `sanitize strips legacy voice_assistant item from saved layouts`() {
        val legacy = NavBarConfiguration(
            left = listOf("voice_assistant", NavBarCatalog.ITEM_BACK, NavBarCatalog.ITEM_HOME),
            center = listOf(NavBarCatalog.ITEM_TEMPERATURE, NavBarCatalog.ITEM_FAN),
            right = listOf(NavBarCatalog.ITEM_LOCK_SCREEN)
        )

        val sanitized = NavBarConfigurationStore.sanitize(legacy)

        assertEquals(
            listOf(NavBarCatalog.ITEM_BACK, NavBarCatalog.ITEM_HOME),
            sanitized.left
        )
    }

    @Test
    fun `migrate returns configuration unchanged`() {
        val userConfig = NavBarConfiguration(
            left = listOf(NavBarCatalog.ITEM_BACK, NavBarCatalog.ITEM_HOME),
            center = emptyList(),
            right = listOf(NavBarCatalog.ITEM_LOCK_SCREEN)
        )

        val migrated = NavBarConfigurationStore.migrate(storedVersion = 2, configuration = userConfig)

        assertEquals(userConfig, migrated)
    }

    @Test
    fun `app shortcut id resolves to dynamic navigation item`() {
        val itemId = NavBarCatalog.appItemId("com.example.music")

        val definition = NavBarCatalog.find(itemId)

        assertNotNull(definition)
        assertEquals("com.example.music", definition?.appPackageName)
        assertEquals(NavBarItemCategory.APPLICATION, definition?.category)
        assertEquals(NavBarZone.RIGHT, definition?.defaultZone)
    }

    @Test
    fun `sanitize preserves one copy of configured app shortcut`() {
        val appItem = NavBarCatalog.appItemId("com.example.navigation")
        val configuration = NavBarConfiguration(
            left = listOf(NavBarCatalog.ITEM_HOME),
            center = listOf(appItem),
            right = listOf(appItem)
        )

        val sanitized = NavBarConfigurationStore.sanitize(configuration)

        assertEquals(1, sanitized.allItems().count { it == appItem })
        assertEquals(listOf(appItem), sanitized.center)
    }
}
