package com.prismpdf.studio

import com.prismpdf.studio.data.AppUpdater
import com.prismpdf.studio.data.ToolCatalog
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class ToolCatalogTest {

    @Test
    fun catalogHasExactly43UniqueTools() {
        assertEquals(43, ToolCatalog.TOOLS.size)
        assertEquals(43, ToolCatalog.BY_ID.size)
    }

    @Test
    fun searchFiltersByNameAndKeyword() {
        val ocr = ToolCatalog.filterByCategory("all", "ocr")
        assertTrue(ocr.any { it.id == "ocr-pdf" })

        val split = ToolCatalog.filterByCategory("split")
        assertEquals(6, split.size)

        val security = ToolCatalog.filterByCategory("security")
        assertEquals(4, security.size)
    }

    @Test
    fun versionComparisonWorksForReleases() {
        assertTrue(AppUpdater.compareVersions("v1.3.0", "1.2.0") > 0)
        assertEquals(0, AppUpdater.compareVersions("v1.2.0", "1.2.0"))
        assertTrue(AppUpdater.compareVersions("1.1.9", "1.2.0") < 0)
    }
}
