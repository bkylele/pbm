package com.pbm.player.ui.components

import org.junit.Assert.assertEquals
import org.junit.Test

/** Where the "#" catch-all sits on the alphabet rail: next to the end of the list its items are at. */
class AlphabetIndexTest {
    private val letters = ('A'..'Z').map(Char::toString)

    private data class Case(val name: String, val sections: Map<String, Int>, val reversed: Boolean, val rail: List<String>)

    @Test
    fun theCatchAllIsOnTopOnlyWhenItsItemsComeBeforeTheLetters() {
        val bottom = letters + "#"
        listOf(
            // "1999" and "24K" sort before "Abba": their section starts the list.
            Case("digits sorted before A", mapOf("#" to 1, "A" to 3, "M" to 10), false, listOf("#") + letters),
            // Only missing titles (sorted last) or other scripts (sorted after Z) in the catch-all.
            Case("the catch-all after the letters", mapOf("A" to 1, "Z" to 40, "#" to 52), false, bottom),
            // Z to A puts digits after A, and missing metadata stays last.
            Case("reversed, the catch-all last", mapOf("Z" to 1, "A" to 30, "#" to 31), true, letters.reversed() + "#"),
            // Z to A puts other scripts (sorted after Z in A to Z) before Z.
            Case("reversed, the catch-all first", mapOf("#" to 1, "Z" to 5, "A" to 30), true, listOf("#") + letters.reversed()),
            Case("no catch-all", mapOf("A" to 1, "B" to 2), false, bottom),
            Case("no letters", mapOf("#" to 1), false, bottom),
            Case("an empty list", emptyMap(), false, bottom),
        ).forEach { assertEquals(it.name, it.rail, alphabetRail(it.sections, it.reversed)) }
    }
}
