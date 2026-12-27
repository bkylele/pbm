package com.pbm.player.data

import java.text.Normalizer

/**
 * What was typed or said, ready to be looked for. The app, cars and assistants all search through
 * this, so the same words find the same songs everywhere. Case and accents don't count:
 * "beyonce" finds "Beyoncé".
 */
internal class SearchText(query: String) {
    private val whole = query.folded()
    /** Empty when looking for the words one by one could find nothing that the whole text doesn't. */
    private val words = whole.split(' ').filter { it.isNotBlank() && !it.equals("by", ignoreCase = true) }
        .takeUnless { it == listOf(whole) }.orEmpty()

    /** True when [text] is this and nothing more. */
    fun isAllOf(text: String?): Boolean = text?.folded().equals(whole, ignoreCase = true)

    /** True when [text] holds this somewhere. */
    fun isIn(text: String?): Boolean = text?.folded()?.contains(whole, ignoreCase = true) == true

    /** True when the title, artist, album or album artist of [track] holds this. */
    fun matches(track: Track): Boolean =
        isIn(track.title) || isIn(track.artist) || isIn(track.album) || isIn(track.albumArtist)

    /**
     * For when no whole text matches ("yellow coldplay"): true when every word is in one of those
     * four, each word in any of them. "by" is left out, as in "Yellow by Coldplay".
     */
    fun matchesEveryWord(track: Track): Boolean {
        if (words.isEmpty()) return false
        val fields = listOfNotNull(track.title, track.artist, track.album, track.albumArtist).map { it.folded() }
        return words.all { word -> fields.any { it.contains(word, ignoreCase = true) } }
    }
}

/**
 * This text without accents. Most tags are plain ASCII and are returned as they are, which keeps
 * a search through thousands of songs on every keystroke cheap.
 */
private fun String.folded(): String {
    if (all { it.code < 128 }) return this
    val stripped = Normalizer.normalize(this, Normalizer.Form.NFD).filterNot { it in '\u0300'..'\u036F' }
    // Put back together what NFD took apart without it being an accent (Korean, Japanese voicing marks).
    return Normalizer.normalize(stripped, Normalizer.Form.NFC)
}
