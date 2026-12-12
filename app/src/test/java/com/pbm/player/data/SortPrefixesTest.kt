package com.pbm.player.data

import org.junit.Assert.assertEquals
import org.junit.Test

class SortPrefixesTest {

    private val prefixes = SortPrefixes.Default

    @Test
    fun leadingArticlesEllipsesAndQuotesAreSkipped() {
        assertEquals("Wall", prefixes.strip("The Wall"))
        assertEquals("Night at the Opera", prefixes.strip("A Night at the Opera"))
        assertEquals("Baby One More Time", prefixes.strip("...Baby One More Time"))
        assertEquals("Ready for It?", prefixes.strip("\u2026Ready for It?"))
        assertEquals("Heroes\"", prefixes.strip("\"Heroes\""))
        assertEquals("Heroes\u201D", prefixes.strip("\u201CHeroes\u201D"))
        assertEquals("Cure\"", prefixes.strip("\"The Cure\""))
    }

    @Test
    fun textThatOnlyLooksLikeItStays() {
        listOf("A-ha", "Abba", "Theory", "The", "A", "...", "\"", "Them Changes").forEach {
            assertEquals(it, it, prefixes.strip(it))
        }
    }

    @Test
    fun theListsCanBeChanged() {
        val spanish = SortPrefixes(words = listOf("El", "La", "Los"), symbols = listOf("\u00BF"))
        assertEquals("Lobos", spanish.strip("Los Lobos"))
        assertEquals("Qu\u00E9 Pasa?", spanish.strip("\u00BFQu\u00E9 Pasa?"))
        assertEquals("The Wall", spanish.strip("The Wall"))
        val none = SortPrefixes(words = emptyList(), symbols = emptyList())
        assertEquals("\"The Wall\"", none.strip("\"The Wall\""))
    }
}
