package com.hubery.byd.auto.manager

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Test

class NavBarCatalogTest {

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
