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
 *
 * The other artists it names are its guests ([guests]).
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
    /** What is skipped at the start of a name when sorting ("The Beatles" under B, "A Perfect Circle" under P). */
    val sortPrefixes: SortPrefixes = SortPrefixes.Default,
) {
    // " feat. Y…", " (ft Y…)", " [featuring Y…]": the featuring word, then a dot or a space and
    // at least one more character, so a name that merely ends in such a word ("Little Feat") stays.
    private val featuring: Regex? = featuringWords.takeIf { it.isNotEmpty() }?.let { words ->
        val alternatives = words.joinToString("|") { Regex.escape(it) }
        Regex("""\s*[(\[]?\s*\b(?:$alternatives)(?:\.\s*|\s+)(\S.*)$""", RegexOption.IGNORE_CASE)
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
    fun mainArtist(tag: String, isArtist: (String) -> Boolean = { false }): String =
        mainArtistOfCredit(creditedArtist(tag), isArtist)

    /** [mainArtist] of a tag that [creditedArtist] already read as [credited]. */
    internal fun mainArtistOfCredit(credited: String, isArtist: (String) -> Boolean): String {
        if (neverSplit.any { it.equals(credited, ignoreCase = true) }) return credited
        val first = cutAtFirst(credited, maybe)
        return if (first != credited && isArtist(first)) first else credited
    }

    /**
     * Everyone a tag names besides its main artist, in parts that are certainly not one artist:
     * "X; Y feat. Z & Q" → "Y", "Z & Q". [credited] and [main] are what the tag was read as before.
     */
    internal fun guestParts(tag: String, credited: String, main: String): List<String> {
        val trimmed = tag.trim()
        if (main == trimmed) return emptyList() // Most tags.
        val guests = featuring?.find(trimmed)?.takeIf { it.range.first > 0 }
        val named = if (guests == null) trimmed else trimmed.substring(0, guests.range.first).trim()
        return buildList {
            // What was cut off "X & Y", then off "X; Y", and what follows "feat.".
            if (main != credited) add(credited.substring(main.length).trim().let { rest -> maybe?.matchAt(rest, 0)?.let { rest.substring(it.value.length) } ?: rest })
            if (named != credited) addAll(split(named.removePrefix(credited), always))
            if (guests != null) addAll(split(guests.groupValues[1].withoutLooseBrackets(), always))
        }.map { it.trim() }.filter { it.isNotEmpty() }
    }

    /**
     * The artists in a [part] of a list of guests. "Y & Z" and "Y, Z" are split like in [mainArtist],
     * where Y is known to be an artist, but also where Z is, unless the library has "Y & Z" as one.
     */
    internal fun namesIn(part: String, isArtist: (String) -> Boolean): List<String> {
        val cuts = maybe?.findAll(part)?.filter { it.range.first > 0 && it.range.last < part.lastIndex }?.toList().orEmpty()
        if (cuts.isEmpty() || neverSplit.any { it.equals(part, ignoreCase = true) }) return listOf(part)
        fun before(cut: MatchResult) = part.substring(0, cut.range.first).trim()
        fun after(cut: MatchResult) = part.substring(cut.range.last + 1).trim()
        cuts.firstOrNull { isArtist(before(it)) }?.let { return listOf(before(it)) + namesIn(after(it), isArtist) }
        if (isArtist(part)) return listOf(part)
        cuts.firstOrNull { isArtist(after(it)) }?.let { return namesIn(before(it), isArtist) + after(it) }
        return listOf(part)
    }

    /** True when [name] could be several artists in one ("Y & Z"). */
    internal fun isMaybeSeveral(name: String): Boolean = maybe?.containsMatchIn(name) == true

    /** The text an artist sorts by: "The Beatles" → "Beatles" (see [sortPrefixes]). */
    fun sortName(name: String): String = sortPrefixes.strip(name)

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

        private fun split(text: String, separator: Regex?): List<String> = separator?.split(text) ?: listOf(text)

        /** "Y)" → "Y": the bracket was opened before "feat.". Those of a name stay: "Y (UK)". */
        private fun String.withoutLooseBrackets(): String {
            var open = 0
            return filter { char ->
                when (char) {
                    '(', '[' -> true.also { open++ }
                    ')', ']' -> (open > 0).also { if (it) open-- }
                    else -> true
                }
            }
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
 *
 * Every tag in [tags] is read once, here: grouping, sorting and the fast-scroll letters ask
 * about each song's tag several times, and a library has only a few hundred distinct tags.
 * Immutable, so it can be used from any thread.
 */
class ArtistNames(val rules: ArtistRules, tags: Collection<String?> = emptyList()) {
    /** What a tag reads as: its [mainArtist], the [sortText] of that, and its [guests]. */
    private class Reading(val mainArtist: String, val sortText: String, val guests: List<String>)

    /** Credited artists ([ArtistRules.creditedArtist]) of [tags], lowercase. */
    private val known: Set<String>

    /** Those who are named alone as a guest somewhere, lowercase. They only help to tell guests apart. */
    private val knownGuests: Set<String>

    /** The reading of each distinct tag in [tags], by its [cleaned] text. */
    private val readings: Map<String, Reading>

    init {
        val credits = HashMap<String, String>()
        for (tag in tags) tag.cleaned()?.let { cleaned -> credits.getOrPut(cleaned) { rules.creditedArtist(cleaned) } }
        known = credits.values.mapTo(HashSet()) { it.lowercase() }
        val parts = credits.mapValues { (tag, credited) ->
            val main = rules.mainArtistOfCredit(credited, ::isArtist)
            main to rules.guestParts(tag, credited, main)
        }
        knownGuests = parts.values.flatMapTo(HashSet()) { (_, guests) -> guests.filterNot(rules::isMaybeSeveral).map { it.lowercase() } }
        readings = parts.mapValues { (_, read) -> reading(read.first, read.second) }
    }

    private fun isArtist(name: String) = name.lowercase() in known

    private fun isArtistOrGuest(name: String) = name.lowercase().let { it in known || it in knownGuests }

    private fun reading(mainArtist: String, guestParts: List<String>) = Reading(
        mainArtist, rules.sortName(mainArtist),
        guestParts.flatMap { rules.namesIn(it, ::isArtistOrGuest) }.distinctBy { it.lowercase() }.filterNot { it.equals(mainArtist, ignoreCase = true) },
    )

    /** [tag]'s reading: looked up for the library's tags, worked out for others (an album's shared artist). */
    private fun read(tag: String?): Reading? {
        val cleaned = tag.cleaned() ?: return null
        readings[cleaned]?.let { return it }
        val credited = rules.creditedArtist(cleaned)
        val main = rules.mainArtistOfCredit(credited, ::isArtist)
        return reading(main, rules.guestParts(cleaned, credited, main))
    }

    /** The artist a song tagged [tag] counts for, as written; null when missing or blank. */
    fun mainArtist(tag: String?): String? = read(tag)?.mainArtist

    /** The other artists a song tagged [tag] names ("X feat. Y & Z" → Y and Z), as written. */
    fun guests(tag: String?): List<String> = read(tag)?.guests.orEmpty()

    /** The text the artist tagged [tag] sorts by ("The Beatles" → "Beatles"); null when missing. */
    fun sortText(tag: String?): String? = read(tag)?.sortText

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
