package com.pbm.player.data

import java.text.Normalizer

/**
 * How artist tags are read when the library groups and sorts artists: which part of a tag like
 * "A feat. B" or "A & B" is the artist the song counts for, and what an artist sorts by. Plain
 * lists, so each rule can become a user setting: pass a different instance to [MusicLibrary].
 *
 * A song counts for the first artist named in its tag:
 * - [featuringWords] ("A feat. B", "A (ft. B)") and [separators] ("A; B", "A w/ B", "A × B")
 *   always split the tag.
 * - [maybeSeparators] ("A & B", "A, B") split it only when A also has songs under just that name,
 *   because these characters are common inside band names ("Simon & Garfunkel",
 *   "Earth, Wind & Fire", "Tyler, the Creator"), which then stay whole.
 * - Names in [neverSplit] are always kept whole.
 */
data class ArtistRules(
    /** Words that introduce guest artists: whole words, any case, with or without a dot. */
    val featuringWords: List<String> = listOf("feat", "ft", "featuring"),
    /** Text that always separates artists. Ones with letters ("w/") need spaces around them. */
    val separators: List<String> = listOf(";", "w/", "×"),
    /** Text that separates artists only when the first one is an artist on their own (see above). */
    val maybeSeparators: List<String> = listOf(",", "&"),
    /** Artist names never split, whatever they contain (any case). */
    val neverSplit: List<String> = emptyList(),
    /** Leading words skipped when sorting by artist: "The Beatles" and "A Perfect Circle" sort under B and P. Any case. */
    val ignoredSortPrefixes: List<String> = listOf("The", "A"),
    /**
     * Leading symbols skipped when sorting by artist: ellipses ("...And You Will Know Us…" sorts
     * under A) and double quotes ("\"Weird Al\" Yankovic" sorts under W), straight or curly.
     */
    val ignoredSortSymbols: List<String> = listOf("...", "\u2026", "\"", "\u201C", "\u201D", "\u201E"),
) {
    // " feat. Y…", " (ft Y…)", " [featuring Y…]": the featuring word, then a dot or a space and
    // at least one more character, so a name that merely ends in such a word ("Little Feat") stays.
    private val featuring: Regex? = featuringWords.takeIf { it.isNotEmpty() }?.let { words ->
        val alternatives = words.joinToString("|") { Regex.escape(it) }
        Regex("""\s*[(\[]?\s*\b(?:$alternatives)(?:\.\s*|\s+)\S.*$""", RegexOption.IGNORE_CASE)
    }
    private val always: Regex? = separatorPattern(separators)
    private val maybe: Regex? = separatorPattern(maybeSeparators)

    /**
     * The artists a tag credits, minus guests and clear separators: "X feat. Y" and "X; Y" → "X",
     * "X & Y" stays (see [mainArtist]). A tag that would become empty stays as it is.
     */
    fun creditedArtist(tag: String): String {
        val trimmed = tag.trim()
        val withoutGuests = featuring?.replaceFirst(trimmed, "")?.trim().orEmpty().ifEmpty { trimmed }
        return cutAtFirst(withoutGuests, always)
    }

    /**
     * The artist a tag is credited to: [creditedArtist], then "X & Y" or "X, Y" → "X" when
     * [isArtist] says X has songs under just that name (the library knows; without it, such tags
     * stay whole).
     */
    fun mainArtist(tag: String, isArtist: (String) -> Boolean = { false }): String {
        val credited = creditedArtist(tag)
        if (neverSplit.any { it.equals(credited, ignoreCase = true) }) return credited
        val first = cutAtFirst(credited, maybe)
        return if (first != credited && isArtist(first)) first else credited
    }

    /**
     * The text an artist sorts by: leading [ignoredSortSymbols] and [ignoredSortPrefixes] removed,
     * in any order ("The Beatles" → "Beatles", "\"The Cure\"" → "Cure\""). A name made only of
     * them stays as it is ("The", "...").
     */
    fun sortName(name: String): String {
        val trimmed = name.trim()
        var rest = trimmed
        while (true) {
            val next = rest.withoutLeadingSymbol() ?: rest.withoutLeadingWord() ?: break
            rest = next
        }
        return rest.ifEmpty { trimmed }
    }

    /** [this] without one leading ignored symbol, or null if it doesn't start with one. */
    private fun String.withoutLeadingSymbol(): String? =
        ignoredSortSymbols.firstOrNull { it.isNotEmpty() && startsWith(it) }
            ?.let { substring(it.length).trimStart() }

    /** [this] without one leading ignored word (a whole word, so "A-ha" stays), or null. */
    private fun String.withoutLeadingWord(): String? =
        ignoredSortPrefixes.firstOrNull { prefix ->
            length > prefix.length + 1 && startsWith(prefix, ignoreCase = true) && this[prefix.length].isWhitespace()
        }?.let { substring(it.length).trimStart() }

    companion object {
        /** The rules the app uses until they become settings. */
        val Default = ArtistRules()

        /**
         * Any of [separators]. Those with letters ("w/") need spaces around them, so they don't match
         * inside words or names ("w/out", "Xzibit").
         */
        private fun separatorPattern(separators: List<String>): Regex? =
            separators.filter { it.isNotBlank() }.takeIf { it.isNotEmpty() }?.let { list ->
                val alternatives = list.joinToString("|") { separator ->
                    if (separator.any(Char::isLetterOrDigit)) "\\s+" + Regex.escape(separator) + "(?=\\s)" else Regex.escape(separator)
                }
                Regex(alternatives, RegexOption.IGNORE_CASE)
            }

        /** The text before the first match of [separator], or all of [text] if that would be empty. */
        private fun cutAtFirst(text: String, separator: Regex?): String {
            val match = separator?.find(text) ?: return text
            return text.substring(0, match.range.first).trim().ifEmpty { text }
        }
    }
}

/**
 * Reads artist tags with [rules], knowing which names are artists in their own right in a
 * library ([tags]: every artist and album artist tag in it), which decides "A & B" splits. The
 * library, the sorting and the fast-scroll letters all read artists through one of these, so they
 * agree.
 */
class ArtistNames(val rules: ArtistRules, tags: Collection<String?> = emptyList()) {
    private val known: Set<String> =
        tags.mapNotNullTo(HashSet()) { tag -> tag.cleaned()?.let(rules::creditedArtist)?.lowercase() }

    /** The artist a song tagged [tag] counts for, as written; null when missing or blank. */
    fun mainArtist(tag: String?): String? =
        tag.cleaned()?.let { rules.mainArtist(it) { name -> name.lowercase() in known } }

    /** The text the artist tagged [tag] sorts by ("The Beatles" → "Beatles"); null when missing. */
    fun sortText(tag: String?): String? = mainArtist(tag)?.let(rules::sortName)

    companion object {
        /** Default rules, no library: "A & B" stays whole. */
        val Default = ArtistNames(ArtistRules.Default)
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
