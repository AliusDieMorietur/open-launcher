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
}
