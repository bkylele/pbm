package com.pbm.player.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class ArtistRulesTest {

    private val rules = ArtistRules.Default

    @Test
    fun featuredArtistsAreDropped() {
        listOf(
            "X feat. Y",
            "X Feat. Y",
            "X FEAT Y",
            "X ft. Y",
            "X ft Y & Z",
            "X featuring Y",
            "X (feat. Y)",
            "X [ft. Y]",
            "X feat.Y",
            "  X   feat. Y  ",
        ).forEach { assertEquals(it, "X", rules.mainArtist(it)) }
    }

    @Test
    fun namesThatOnlyLookLikeFeaturingStay() {
        listOf("Little Feat", "Daft Punk", "Leftfield", "Feat", "Soft Cell", "Craft Spells").forEach {
            assertEquals(it, it, rules.mainArtist(it))
        }
        // A tag that would become empty keeps its text.
        assertEquals("feat. Y", rules.mainArtist("feat. Y"))
    }

    @Test
    fun leadingTheIsSkippedWhenSorting() {
        assertEquals("Beatles", rules.sortName("The Beatles"))
        assertEquals("beatles", rules.sortName("the beatles"))
        assertEquals("Who", rules.sortName("THE Who"))
        assertEquals("Theory of a Deadman", rules.sortName("Theory of a Deadman"))
        assertEquals("The", rules.sortName("The"))
        assertEquals("The", rules.sortName("The The"))
        assertEquals("Them Crooked Vultures", rules.sortName("Them Crooked Vultures"))
    }

    @Test
    fun rulesAreValuesThatCanBeChanged() {
        val custom = ArtistRules(featuringWords = listOf("with"), ignoredSortPrefixes = listOf("Los", "A"))
        assertEquals("X", custom.mainArtist("X with Y"))
        assertEquals("X feat. Y", custom.mainArtist("X feat. Y"))
        assertEquals("Lobos", custom.sortName("Los Lobos"))
        assertEquals("The Beatles", custom.sortName("The Beatles"))
        val none = ArtistRules(featuringWords = emptyList(), ignoredSortPrefixes = emptyList())
        assertEquals("X feat. Y", none.mainArtist("X feat. Y"))
        assertEquals("The Beatles", none.sortName("The Beatles"))
    }

    @Test
    fun indexLettersIgnoreCaseAndAccentsAndGroupTheRest() {
        assertEquals("A", indexLetter("abba"))
        assertEquals("E", indexLetter("Élan"))
        assertEquals("E", indexLetter("  eagles"))
        assertEquals("#", indexLetter("2Pac"))
        assertEquals("#", indexLetter("(What's the Story)"))
        assertEquals("Ж", indexLetter("жара"))
        assertNull(indexLetter(null))
        assertNull(indexLetter("   "))
    }
}
