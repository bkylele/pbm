package com.pbm.player.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class ArtistNamesTest {

    /** [ArtistRules.neverSplit] that counts how often the rules check it: once per tag they read. */
    private class CountingNeverSplit : AbstractList<String>() {
        var reads = 0
        override val size get() = 1
        override fun get(index: Int) = "Never Split"
        override fun iterator(): Iterator<String> {
            reads++
            return super.iterator()
        }
    }

    private val tags = listOf("Drake", "Drake & Future", " Drake ", "X feat. Y", "The Beatles", "Simon & Garfunkel", null, "  ")

    @Test
    fun eachTagOfTheLibraryIsReadOnceHoweverOftenItIsAskedAbout() {
        val neverSplit = CountingNeverSplit()
        val names = ArtistNames(ArtistRules(neverSplit = neverSplit), tags)
        val reads = neverSplit.reads
        repeat(100) { tags.forEach { names.mainArtist(it); names.sortText(it) } }
        assertEquals("asking about a tag read it again", reads, neverSplit.reads)
        // Five distinct tags (" Drake " is "Drake"; null and blank aren't tags).
        assertEquals(5, reads)
    }

    @Test
    fun namesTheGuests() {
        val names = ArtistNames(
            ArtistRules.Default,
            listOf("Drake", "Simon & Garfunkel", "Earth, Wind & Fire", "Rihanna", "Ñengo", "X feat. Quavo", "Fire"),
        )
        fun check(tag: String?, vararg guests: String) = assertEquals("$tag", guests.toList(), names.guests(tag))
        check("Drake")
        check(null)
        check("  ")
        check("Drake feat. Wizkid", "Wizkid")
        check("Drake (ft. Wizkid)", "Wizkid")
        check("Drake [featuring Rob (UK)]", "Rob (UK)")
        check("Drake; Wizkid", "Wizkid")
        check("Drake w/ Wizkid × Kyla feat. Tems", "Wizkid", "Kyla", "Tems")
        check("Drake & Rihanna", "Rihanna")
        check("Drake, Wizkid", "Wizkid")
        // Who is known, from anywhere, tells several guests apart.
        check("X feat. Rihanna & Wizkid", "Rihanna", "Wizkid")
        check("X feat. Wizkid & Rihanna", "Wizkid", "Rihanna")
        check("X feat. Quavo, Takeoff & Offset", "Quavo", "Takeoff & Offset")
        check("X feat. Wizkid, Simon & Garfunkel", "Wizkid", "Simon & Garfunkel")
        // Names stay whole, and nobody is made up: nothing says that these are two.
        check("X feat. Simon & Garfunkel", "Simon & Garfunkel")
        check("X feat. Earth, Wind & Fire & Rihanna", "Earth, Wind & Fire", "Rihanna")
        check("X feat. Earth, Wind & Fire", "Earth, Wind & Fire")
        check("X feat. Tyler, the Creator", "Tyler, the Creator")
        check("Simon & Garfunkel")
        check("Little Feat")
        check("feat. Wizkid")
        // Once each, and never the main artist.
        check("Drake feat. Rihanna & rihanna", "Rihanna")
        check("Drake feat. drake")
    }

    @Test
    fun readsTagsTheWayTheRulesDo() {
        val names = ArtistNames(ArtistRules.Default, tags)
        assertEquals(listOf("Drake", "Drake", "Drake", "X", "The Beatles", "Simon & Garfunkel", null, null), tags.map(names::mainArtist))
        assertEquals(listOf("Drake", "Drake", "Drake", "X", "Beatles", "Simon & Garfunkel", null, null), tags.map(names::sortText))
        // Tags that aren't in the library are read on the spot, knowing the library's artists.
        assertEquals("Drake", names.mainArtist("Drake & Rihanna"))
        assertEquals("Paul & Art", names.mainArtist("Paul & Art"))
        assertEquals("Who", names.sortText("The Who ft. Someone"))
        assertEquals("Beatles", names.sortText("The Beatles & Someone"))
        assertNull(names.sortText(" "))
    }
}
