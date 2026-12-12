package com.pbm.player.data

/**
 * Leading words and symbols skipped when sorting text, so names and titles file where a person
 * would look for them: "The Beatles" under B, "A Night at the Opera" under N, "...Baby One More
 * Time" under B, `"Heroes"` under H. Only the order (and the fast-scroll letters) change; the text
 * is still shown as tagged.
 *
 * Extension point: plain lists, so they can become settings (other languages' articles, single
 * quotes, ...). Artists ([ArtistRules.sortPrefixes]) and song and album titles
 * ([MusicLibrary.titleSortPrefixes]) each have their own, so they can differ.
 */
data class SortPrefixes(
    /** Leading whole words skipped, any case ("A-ha" and "Abba" keep their A). */
    val words: List<String> = listOf("The", "A"),
    /** Leading symbols skipped: ellipses and double quotes, straight or curly. */
    val symbols: List<String> = listOf("...", "…", "\"", "“", "”", "„"),
) {
    /**
     * [text] without its leading [symbols] and [words], in any order ("The Beatles" → "Beatles",
     * `"The Cure"` → `Cure"`). Text made only of them stays as it is ("The", "...").
     */
    fun strip(text: String): String {
        val trimmed = text.trim()
        var rest = trimmed
        while (true) {
            // Each step removes at least one character, so this ends.
            rest = rest.withoutLeadingSymbol() ?: rest.withoutLeadingWord() ?: break
        }
        return rest.ifEmpty { trimmed }
    }

    private fun String.withoutLeadingSymbol(): String? =
        symbols.firstOrNull { it.isNotEmpty() && startsWith(it) }?.let { substring(it.length).trimStart() }

    private fun String.withoutLeadingWord(): String? =
        words.firstOrNull { word ->
            word.isNotEmpty() && length > word.length + 1 && startsWith(word, ignoreCase = true) && this[word.length].isWhitespace()
        }?.let { substring(it.length).trimStart() }

    companion object {
        /** "The", "A", ellipses and double quotes. */
        val Default = SortPrefixes()
    }
}
