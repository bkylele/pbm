package com.pbm.player.ui.components

import org.junit.Assert.assertEquals
import org.junit.Test

/** Where the "#" catch-all sits on the alphabet rail: next to the end of the list its items are at. */
class AlphabetIndexTest {
    private val letters = ('A'..'Z').map(Char::toString)

    @Test
    fun digitsSortedBeforeAPutTheCatchAllOnTop() {
        // "1999" and "24K" sort before "Abba": their section starts the list.
        val sections = mapOf("#" to 1, "A" to 3, "M" to 10)
        assertEquals(listOf("#") + letters, alphabetRail(sections, reversed = false))
    }

    @Test
    fun catchAllAfterTheLettersStaysAtTheBottom() {
        // Only missing titles (sorted last) or other scripts (sorted after Z) in the catch-all.
        val sections = mapOf("A" to 1, "Z" to 40, "#" to 52)
        assertEquals(letters + "#", alphabetRail(sections, reversed = false))
    }

    @Test
    fun reversedOrderKeepsTheCatchAllAtTheBottom() {
        // Z to A puts digits after A, and missing metadata stays last.
        val sections = mapOf("Z" to 1, "A" to 30, "#" to 31)
        assertEquals(letters.reversed() + "#", alphabetRail(sections, reversed = true))
    }

    @Test
    fun reversedOrderPutsTheCatchAllOnTopWhenItsItemsComeFirst() {
        // Z to A puts other scripts (sorted after Z in A to Z) before Z.
        val sections = mapOf("#" to 1, "Z" to 5, "A" to 30)
        assertEquals(listOf("#") + letters.reversed(), alphabetRail(sections, reversed = true))
    }

    @Test
    fun withoutACatchAllOrWithoutLettersItIsAtTheBottom() {
        assertEquals(letters + "#", alphabetRail(mapOf("A" to 1, "B" to 2), reversed = false))
        assertEquals(letters + "#", alphabetRail(mapOf("#" to 1), reversed = false))
        assertEquals(letters + "#", alphabetRail(emptyMap(), reversed = false))
    }
}
