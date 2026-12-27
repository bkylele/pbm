package com.pbm.player.data

import org.junit.Assert.assertEquals
import org.junit.Test

/** What is skipped at the start of a title, and of an artist's name ([ArtistRules.sortName]), when sorting. */
class SortPrefixesTest {

    private fun assertSortsAs(prefixes: SortPrefixes, vararg cases: Pair<String, String>) {
        val names = ArtistRules(sortPrefixes = prefixes)
        for ((text, sortsAs) in cases) {
            assertEquals("title $text", sortsAs, prefixes.strip(text))
            assertEquals("artist $text", sortsAs, names.sortName(text))
        }
    }

    @Test
    fun leadingArticlesEllipsesAndQuotesAreSkipped() {
        assertEquals(SortPrefixes.Default, ArtistRules.Default.sortPrefixes)
        assertSortsAs(
            SortPrefixes.Default,
            "The Wall" to "Wall",
            "The Beatles" to "Beatles",
            "the beatles" to "beatles",
            "THE Who" to "Who",
            "The The" to "The",
            "A Night at the Opera" to "Night at the Opera",
            "A Perfect Circle" to "Perfect Circle",
            "a tribe called quest" to "tribe called quest",
            "...Baby One More Time" to "Baby One More Time",
            "...And You Will Know Us by the Trail of Dead" to "And You Will Know Us by the Trail of Dead",
            "\u2026Ready for It?" to "Ready for It?",
            "\"Heroes\"" to "Heroes\"",
            "\u201CHeroes\u201D" to "Heroes\u201D",
            "\"Weird Al\" Yankovic" to "Weird Al\" Yankovic",
            // Symbols and words come off in any order.
            "\"The Cure\"" to "Cure\"",
            "... The \"A Band" to "Band",
        )
    }

    @Test
    fun textThatOnlyLooksLikeItStays() {
        val kept = listOf(
            "A-ha", "A\$AP Rocky", "Abba", "ABBA", "Theory", "Theory of a Deadman", "The", "A", "...", "\"",
            "Them Changes", "Them Crooked Vultures",
        )
        assertSortsAs(SortPrefixes.Default, *kept.map { it to it }.toTypedArray())
    }

    @Test
    fun theListsCanBeChanged() {
        assertSortsAs(
            SortPrefixes(words = listOf("El", "La", "Los"), symbols = listOf("\u00BF")),
            "Los Lobos" to "Lobos",
            "\u00BFQu\u00E9 Pasa?" to "Qu\u00E9 Pasa?",
            "The Wall" to "The Wall",
        )
        assertSortsAs(
            SortPrefixes(words = emptyList(), symbols = emptyList()),
            "\"The Wall\"" to "\"The Wall\"",
            "\"Weird Al\"" to "\"Weird Al\"",
            "A Perfect Circle" to "A Perfect Circle",
        )
        assertSortsAs(SortPrefixes(symbols = listOf("'", "*")), "'Til Tuesday" to "Til Tuesday", "*NSYNC" to "NSYNC")
    }
}
