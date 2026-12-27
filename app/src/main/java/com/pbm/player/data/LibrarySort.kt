package com.pbm.player.data

import java.text.CollationKey
import java.text.Collator

/** Something a list can be sorted by. */
interface SortKey {
    /** True when a list sorted by this usually starts at the end: the newest, or the most. */
    val reversedByDefault: Boolean
}

/** What the Songs list can be sorted by. */
enum class SongSortKey(override val reversedByDefault: Boolean = false) : SortKey {
    Title, Album, Artist, DateAdded(reversedByDefault = true), Year(reversedByDefault = true),
}

/** What the Favorites list can be sorted by: when a song was hearted, or like the Songs list ([songKey]). */
enum class FavoriteSortKey(internal val songKey: SongSortKey?) : SortKey {
    DateHearted(null),
    Title(SongSortKey.Title),
    Album(SongSortKey.Album),
    Artist(SongSortKey.Artist),
    DateAdded(SongSortKey.DateAdded),
    Year(SongSortKey.Year);

    override val reversedByDefault: Boolean get() = songKey?.reversedByDefault ?: true
}

/** What the Albums list can be sorted by. */
enum class AlbumSortKey(override val reversedByDefault: Boolean = false) : SortKey {
    Title, Artist, DateAdded(reversedByDefault = true), Year(reversedByDefault = true),
}

/** What the Artists list can be sorted by. */
enum class ArtistSortKey(override val reversedByDefault: Boolean = false) : SortKey {
    Name, SongCount(reversedByDefault = true), AlbumCount(reversedByDefault = true),
}

/**
 * A sort order: [key] ascending (A to Z, oldest first, fewest first), or descending when
 * [reversed].
 *
 * Shared rules for [sortSongs], [sortAlbums] and [sortArtists]:
 * - Text compares like a person would read it: ignoring case and accents, in the device's language.
 * - Artists sort by their main artist and sort name, as read by [ArtistNames] ("X feat. Y" next
 *   to X, "The Beatles" under B); song and album titles skip the leading words and symbols in
 *   `titles` ("The Wall" under W, "...Baby One More Time" under B).
 * - [reversed] flips only [key]; ties keep their natural order (for example songs of one album
 *   stay in track order), so reversing "Album" lists albums Z to A, each still from track 1.
 * - Items with no value for [key] (no year, unknown artist, ...) come last either way.
 *
 * Extension point: a new key is a new enum constant plus a comparator in LibrarySort.kt.
 */
data class SortOrder<K : Enum<K>>(val key: K, val reversed: Boolean = false)

/** The order a list gets when [key] is picked: names from A, dates from the newest, counts from the most. */
fun <K> usualOrder(key: K): SortOrder<K> where K : Enum<K>, K : SortKey = SortOrder(key, key.reversedByDefault)

/**
 * Sorts songs. Ties, in order: Title → artist, album, path. Album → album, then the album's
 * own order (disc, track number, path); songs of different albums with the same title stay
 * apart. Artist → artist, then album, then album order. DateAdded / Year → album, then album
 * order.
 */
fun sortSongs(
    tracks: List<Track>,
    order: SortOrder<SongSortKey>,
    names: ArtistNames = ArtistNames.Default,
    titles: SortPrefixes = SortPrefixes.Default,
): List<Track> {
    val collation = Collation()
    val artistKeys = collation.keysOf(names::sortText)
    val albumKeys = collation.keysOf(titles::strip)
    val rows = tracks.map { track ->
        SongRow(
            track = track,
            title = collation.key(titles.strip(track.title)),
            artist = artistKeys(track.artist),
            album = albumKeys(track.album),
            albumKey = albumKey(track),
        )
    }
    val byTrack = Comparator<SongRow> { a, b -> ALBUM_ORDER.compare(a.track, b.track) }
    // Group by the album key, not just the title, so equal titles of different albums stay apart.
    fun byAlbum(reversed: Boolean) = by<SongRow, CollationKey>(reversed) { it.album }
        .then(by<SongRow, String>(false) { it.albumKey })
        .then(byTrack)
    val comparator = when (order.key) {
        SongSortKey.Title -> by<SongRow, CollationKey>(order.reversed) { it.title }
            .then(by<SongRow, CollationKey>(false) { it.artist })
            .then(by<SongRow, CollationKey>(false) { it.album })
            .then { a, b -> FolderTrackSource.PATH_ORDER.compare(a.track.path, b.track.path) }
        SongSortKey.Album -> byAlbum(order.reversed)
        SongSortKey.Artist -> by<SongRow, CollationKey>(order.reversed) { it.artist }.then(byAlbum(false))
        SongSortKey.DateAdded -> by<SongRow, Long>(order.reversed) { it.track.dateAddedMs.knownDate() }.then(byAlbum(false))
        SongSortKey.Year -> by<SongRow, Int>(order.reversed) { it.track.year }.then(byAlbum(false))
    }
    return rows.sortedWith(comparator).map { it.track }
}

/**
 * The songs of [tracks] that are [favorites], sorted. By [FavoriteSortKey.DateHearted], songs
 * hearted together (an album) keep their order whichever way the list goes.
 */
fun sortFavorites(
    tracks: List<Track>,
    favorites: FavoriteSongs,
    order: SortOrder<FavoriteSortKey>,
    names: ArtistNames = ArtistNames.Default,
    titles: SortPrefixes = SortPrefixes.Default,
): List<Track> {
    val hearted = favorites.among(tracks)
    val songKey = order.key.songKey
    return when {
        songKey != null -> sortSongs(hearted, SortOrder(songKey, order.reversed), names, titles)
        order.reversed -> hearted
        else -> hearted.sortedBy { favorites.addedMs(it.id) }
    }
}

/** Sorts albums. Ties, in order: title, artist, id. */
fun sortAlbums(
    albums: List<Album>,
    order: SortOrder<AlbumSortKey>,
    names: ArtistNames = ArtistNames.Default,
    titles: SortPrefixes = SortPrefixes.Default,
): List<Album> {
    val collation = Collation()
    val rows = albums.map { AlbumRow(it, collation.key(it.title?.let(titles::strip)), collation.key(names.sortText(it.artist))) }
    val sameTitle = by<AlbumRow, CollationKey>(false) { it.artist }.then(by<AlbumRow, String>(false) { it.album.id })
    val ties = by<AlbumRow, CollationKey>(false) { it.title }.then(sameTitle)
    val comparator = when (order.key) {
        AlbumSortKey.Title -> by<AlbumRow, CollationKey>(order.reversed) { it.title }.then(sameTitle)
        AlbumSortKey.Artist -> by<AlbumRow, CollationKey>(order.reversed) { it.artist }.then(ties)
        AlbumSortKey.DateAdded -> by<AlbumRow, Long>(order.reversed) { it.album.dateAddedMs.knownDate() }.then(ties)
        AlbumSortKey.Year -> by<AlbumRow, Int>(order.reversed) { it.album.year }.then(ties)
    }
    return rows.sortedWith(comparator).map { it.album }
}

/** An artist's albums: oldest year first, untagged years last, then title, then id. */
internal fun sortAlbumsForArtist(albums: List<Album>, titles: SortPrefixes = SortPrefixes.Default): List<Album> {
    val collation = Collation()
    val rows = albums.map { AlbumRow(it, collation.key(it.title?.let(titles::strip)), null) }
    val comparator = by<AlbumRow, Int>(false) { it.album.year }
        .then(by<AlbumRow, CollationKey>(false) { it.title })
        .then(by<AlbumRow, String>(false) { it.album.id })
    return rows.sortedWith(comparator).map { it.album }
}

/** Sorts artists. Ties, in order: name, id. */
fun sortArtists(
    artists: List<Artist>,
    order: SortOrder<ArtistSortKey>,
    names: ArtistNames = ArtistNames.Default,
): List<Artist> {
    val collation = Collation()
    val rows = artists.map { ArtistRow(it, collation.key(names.sortText(it.name))) }
    val ties = by<ArtistRow, CollationKey>(false) { it.name }.then(by<ArtistRow, String>(false) { it.artist.id })
    val comparator = when (order.key) {
        ArtistSortKey.Name -> by<ArtistRow, CollationKey>(order.reversed) { it.name }.then(ties)
        ArtistSortKey.SongCount -> by<ArtistRow, Int>(order.reversed) { it.artist.tracks.size }.then(ties)
        ArtistSortKey.AlbumCount -> by<ArtistRow, Int>(order.reversed) { it.artist.albums.size }.then(ties)
    }
    return rows.sortedWith(comparator).map { it.artist }
}

/**
 * The fast-scroll index label of [track] in a song list sorted by [key]: the first letter of
 * the text it is sorted by (see [indexLetter]), the year for [SongSortKey.Year], and null when
 * the order isn't by text (date added). Uses the same text as [sortSongs], so labels follow the
 * list's order.
 */
fun sectionLabel(
    track: Track,
    key: SongSortKey,
    names: ArtistNames = ArtistNames.Default,
    titles: SortPrefixes = SortPrefixes.Default,
): String? = when (key) {
    SongSortKey.Title -> indexLetter(titles.strip(track.title))
    SongSortKey.Album -> indexLetter(track.album?.let(titles::strip))
    SongSortKey.Artist -> indexLetter(names.sortText(track.artist))
    SongSortKey.Year -> track.year?.toString()
    SongSortKey.DateAdded -> null
}

/** Like the song [sectionLabel], for an album list sorted by [key]. */
fun sectionLabel(
    album: Album,
    key: AlbumSortKey,
    names: ArtistNames = ArtistNames.Default,
    titles: SortPrefixes = SortPrefixes.Default,
): String? = when (key) {
    AlbumSortKey.Title -> indexLetter(album.title?.let(titles::strip))
    AlbumSortKey.Artist -> indexLetter(names.sortText(album.artist))
    AlbumSortKey.Year -> album.year?.toString()
    AlbumSortKey.DateAdded -> null
}

/** Like the song [sectionLabel], for an artist list sorted by [key]; none for the counts. */
fun sectionLabel(artist: Artist, key: ArtistSortKey, names: ArtistNames = ArtistNames.Default): String? = when (key) {
    ArtistSortKey.Name -> indexLetter(names.sortText(artist.name))
    ArtistSortKey.SongCount, ArtistSortKey.AlbumCount -> null
}

/**
 * Compares text the way a person reads it: ignoring case and accents, in the device's language.
 * [Collator] is not thread-safe, so every sort makes its own. Keys are computed once per item
 * instead of comparing strings inside the sort, which is several times faster on big libraries.
 */
private class Collation {
    private val collator = Collator.getInstance().apply { strength = Collator.PRIMARY }

    /** The sort key of [text]; null (unknown, sorts last) when missing or blank. */
    fun key(text: String?): CollationKey? = text.cleaned()?.let(collator::getCollationKey)

    /**
     * The [key] of a tag's [sortText], worked out once per distinct tag: artist and album tags
     * repeat across a library's songs, and keys are the slow part of a sort.
     */
    fun keysOf(sortText: (String) -> String?): (String?) -> CollationKey? {
        val keys = HashMap<String, CollationKey?>()
        return { tag -> tag?.let { keys.getOrPut(it) { key(sortText(it)) } } }
    }
}

private class SongRow(
    val track: Track,
    val title: CollationKey?,
    val artist: CollationKey?,
    val album: CollationKey?,
    val albumKey: String,
)

private class AlbumRow(val album: Album, val title: CollationKey?, val artist: CollationKey?)

private class ArtistRow(val artist: Artist, val name: CollationKey?)

/** A "date added" of 0 means unknown, which sorts last like any missing value. */
private fun Long.knownDate(): Long? = takeIf { it != 0L }

/** Compares by [key]: ascending, or descending when [reversed]; a null key is last either way. */
private fun <R, V : Comparable<V>> by(reversed: Boolean, key: (R) -> V?): Comparator<R> = Comparator { a, b ->
    val x = key(a)
    val y = key(b)
    when {
        x == null && y == null -> 0
        x == null -> 1
        y == null -> -1
        reversed -> y.compareTo(x)
        else -> x.compareTo(y)
    }
}
