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
        val custom = ArtistRules(featuringWords = listOf("with"), sortPrefixes = SortPrefixes(words = listOf("Los", "A")))
        assertEquals("X", custom.mainArtist("X with Y"))
        assertEquals("X feat. Y", custom.mainArtist("X feat. Y"))
        assertEquals("Lobos", custom.sortName("Los Lobos"))
        assertEquals("The Beatles", custom.sortName("The Beatles"))
        val none = ArtistRules(featuringWords = emptyList(), sortPrefixes = SortPrefixes(words = emptyList()))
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

    @Test
    fun clearSeparatorsAlwaysSplit() {
        listOf("X; Y", "X;Y", "X w/ Y", "X W/ Y", "X × Y", "X×Y", "X feat. Y; Z").forEach {
            assertEquals(it, "X", rules.creditedArtist(it))
            assertEquals(it, "X", rules.mainArtist(it))
        }
        // "w/" only after a space, so names with a slash stay.
        listOf("AC/DC", "Bow/Wow", "Matt w/out", "X w/Y").forEach { assertEquals(it, it, rules.creditedArtist(it)) }
    }

    @Test
    fun ampersandsAndCommasSplitOnlyForArtistsOnTheirOwn() {
        val known = setOf("Drake", "Beyoncé")
        val isArtist = { name: String -> name in known }
        assertEquals("Drake", rules.mainArtist("Drake & Future", isArtist))
        assertEquals("Drake", rules.mainArtist("Drake, Future & 21 Savage", isArtist))
        assertEquals("Beyoncé", rules.mainArtist("Beyoncé feat. Jay-Z & Kendrick", isArtist))
        // Band names keep their "&" and "," when the first part isn't an artist on its own.
        listOf("Simon & Garfunkel", "Earth, Wind & Fire", "Tyler, the Creator", "Mumford & Sons").forEach {
            assertEquals(it, it, rules.mainArtist(it, isArtist))
        }
        // Without knowing the library, such tags stay whole.
        assertEquals("Drake & Future", rules.mainArtist("Drake & Future"))
    }

    @Test
    fun neverSplitKeepsNamesWhole() {
        val custom = ArtistRules(neverSplit = listOf("simon & garfunkel"))
        assertEquals("Simon & Garfunkel", custom.mainArtist("Simon & Garfunkel") { true })
        assertEquals("Simon & Garfunkel", custom.mainArtist("Simon & Garfunkel feat. Someone") { true })
        assertEquals("Simon", ArtistRules().mainArtist("Simon & Garfunkel") { true })
    }

    @Test
    fun separatorListsCanBeChanged() {
        val custom = ArtistRules(separators = listOf("/", "x"), maybeSeparators = emptyList())
        assertEquals("AC", custom.creditedArtist("AC/DC"))
        assertEquals("A", custom.creditedArtist("A x B"))
        assertEquals("Xzibit", custom.creditedArtist("Xzibit")) // letters need a space before them
        assertEquals("A & B", custom.mainArtist("A & B") { true })
    }

    @Test
    fun artistNamesKnowTheLibrary() {
        val names = ArtistNames(ArtistRules.Default, listOf("Drake", "Drake & Future", "Simon & Garfunkel", "The Beatles", null, " "))
        assertEquals("Drake", names.mainArtist("Drake & Future"))
        assertEquals("Simon & Garfunkel", names.mainArtist("Simon & Garfunkel"))
        assertEquals("Beatles", names.sortText("The Beatles & Someone"))
        assertEquals(null, names.mainArtist("  "))
    }

    @Test
    fun aLeadingAEllipsisOrQuoteIsSkippedWhenSorting() {
        assertEquals("Perfect Circle", rules.sortName("A Perfect Circle"))
        assertEquals("tribe called quest", rules.sortName("a tribe called quest"))
        assertEquals("And You Will Know Us by the Trail of Dead", rules.sortName("...And You Will Know Us by the Trail of Dead"))
        assertEquals("And You Will Know Us", rules.sortName("\u2026And You Will Know Us"))
        assertEquals("Weird Al\" Yankovic", rules.sortName("\"Weird Al\" Yankovic"))
        assertEquals("Weird Al\u201D", rules.sortName("\u201CWeird Al\u201D"))
        // Symbols and words come off in any order.
        assertEquals("Cure\"", rules.sortName("\"The Cure\""))
        assertEquals("Band", rules.sortName("... The \"A Band"))
        // Names that only look like it stay.
        listOf("A-ha", "A\$AP Rocky", "Abba", "ABBA", "A", "...", "\"").forEach { assertEquals(it, it, rules.sortName(it)) }
    }

    @Test
    fun sortSymbolsCanBeChanged() {
        val none = ArtistRules(sortPrefixes = SortPrefixes(words = emptyList(), symbols = emptyList()))
        assertEquals("\"Weird Al\"", none.sortName("\"Weird Al\""))
        assertEquals("A Perfect Circle", none.sortName("A Perfect Circle"))
        val custom = ArtistRules(sortPrefixes = SortPrefixes(symbols = listOf("'", "*")))
        assertEquals("Til Tuesday", custom.sortName("'Til Tuesday"))
        assertEquals("NSYNC", custom.sortName("*NSYNC"))
    }
}
