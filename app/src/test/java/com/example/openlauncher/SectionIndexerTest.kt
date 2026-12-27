package com.example.openlauncher

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class SectionIndexerTest {

    @Test
    fun mapsLatinAccentsNumbersAndCyrillic() {
        assertEquals("F", SectionIndexer.sectionKeyFor("Firefox"))
        assertEquals("F", SectionIndexer.sectionKeyFor("Фото"))
        assertEquals("E", SectionIndexer.sectionKeyFor("Éclair"))
        assertEquals("C", SectionIndexer.sectionKeyFor("chrome"))
        assertEquals("#", SectionIndexer.sectionKeyFor("1Password"))
        assertEquals("#", SectionIndexer.sectionKeyFor("   "))
    }

    @Test
    fun sortsHashBeforeAlphabet() {
        assertTrue(SectionIndexer.compareSectionKeys("#", "A") < 0)
        assertTrue(SectionIndexer.compareSectionKeys("A", "Z") < 0)
        assertEquals(0, SectionIndexer.compareSectionKeys("M", "M"))
    }

    @Test
    fun searchFilterPrioritizesPrefixMatches() {
        val labels = listOf("Firefox", "Fox Notes", "Chrome", "Spotify")
        assertEquals(
            listOf("Fox Notes", "Firefox"),
            AppSearchFilter.filterByLabel(labels, "fox") { it }
        )
        assertEquals(labels, AppSearchFilter.filterByLabel(labels, "   ") { it })
        assertEquals(emptyList<String>(), AppSearchFilter.filterByLabel(labels, "zzz") { it })
    }

    @Test
    fun appearanceDefaultsToAmoledBlackWithMintAccent() {
        val defaults = AppearanceConfig()
        assertEquals(SurfaceMode.BLACK, defaults.surfaceMode)
        assertEquals(0xFF000000.toInt(), defaults.backgroundColor)
        assertEquals(0xFF141414.toInt(), defaults.surfaceColor)
        assertEquals(0xFF242424.toInt(), defaults.elevatedColor)
        assertEquals(0xFF333333.toInt(), defaults.borderColor)
        assertEquals(0xFFF5F5F5.toInt(), defaults.primaryTextColor)
        assertEquals(0xFFA3A3A3.toInt(), defaults.secondaryTextColor)
        assertEquals(0xFF666666.toInt(), defaults.disabledTextColor)
        assertEquals(0xFF80E8C0.toInt(), defaults.accentColor)
        assertEquals(false, defaults.monochromeIcons)
        assertTrue(defaults.showAlphabet)
    }
}
