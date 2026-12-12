package com.pbm.player.data

import java.text.Normalizer

/**
 * How artist tags are read when the library groups and sorts artists. Plain values, so each rule
 * can become a user setting: pass a different instance to [MusicLibrary] and the sort functions.
 *
 * Extension points: more featuring words ("with", "x"), other separators ("&", ",", ";") or other
 * languages' articles are list entries here.
 */
data class ArtistRules(
    /**
     * Words that introduce guest artists: "X feat. Y", "X ft. Y" and "X (featuring Y)" all count
     * as songs by X. Whole words, any case, with or without a dot after them.
     */
    val featuringWords: List<String> = listOf("feat", "ft", "featuring"),
    /** Leading words skipped when sorting by artist: "The Beatles" sorts under B. Any case. */
    val ignoredSortPrefixes: List<String> = listOf("The"),
) {
    // " feat. Y…", " (ft Y…)", " [featuring Y…]": the featuring word, then a dot or a space and
    // at least one more character, so a name that merely ends in such a word ("Little Feat") stays.
    private val featuring: Regex? = featuringWords.takeIf { it.isNotEmpty() }?.let { words ->
        val alternatives = words.joinToString("|") { Regex.escape(it) }
        Regex("""\s*[(\[]?\s*\b(?:$alternatives)(?:\.\s*|\s+)\S.*$""", RegexOption.IGNORE_CASE)
    }

    /** The artist a tag is credited to: "X feat. Y" → "X". A tag that would become empty stays as is. */
    fun mainArtist(tag: String): String {
        val main = featuring?.replaceFirst(tag, "")?.trim()
        return if (main.isNullOrEmpty()) tag.trim() else main
    }

    /** The text an artist sorts by: "The Beatles" → "Beatles". A name that is only the word stays. */
    fun sortName(name: String): String {
        val trimmed = name.trim()
        for (prefix in ignoredSortPrefixes) {
            if (trimmed.length > prefix.length + 1 &&
                trimmed.startsWith(prefix, ignoreCase = true) &&
                trimmed[prefix.length].isWhitespace()
            ) {
                return trimmed.substring(prefix.length).trim()
            }
        }
        return trimmed
    }

    companion object {
        /** The rules the app uses until they become settings. */
        val Default = ArtistRules()
    }
}

/**
 * The letter a text is filed under in a fast-scroll index: its first character without accents,
 * upper-cased ("élan" → "E"); "#" for digits and symbols; null for missing or blank text.
 */
fun indexLetter(text: String?): String? {
    val first = text?.trim()?.firstOrNull() ?: return null
    val base = Normalizer.normalize(first.toString(), Normalizer.Form.NFD).first()
    return if (base.isLetter()) base.uppercase() else "#"
}
