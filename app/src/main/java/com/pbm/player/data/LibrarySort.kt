package com.pbm.player.data

import java.text.CollationKey
import java.text.Collator

/** What the Songs list can be sorted by. */
enum class SongSortKey { Title, Album, Artist, DateAdded, Year }

/** What the Albums list can be sorted by. */
enum class AlbumSortKey { Title, Artist, DateAdded, Year }

/** What the Artists list can be sorted by. */
enum class ArtistSortKey { Name, SongCount, AlbumCount }

/**
 * A sort order: [key] ascending (A to Z, oldest first, fewest first), or descending when
 * [reversed].
 *
 * Shared rules for [sortSongs], [sortAlbums] and [sortArtists]:
 * - Text compares like a person would read it: ignoring case and accents, in the device's language.
 * - Artists sort by their [ArtistRules.sortName] ("The Beatles" under B) and main artist
 *   ("X feat. Y" next to X).
 * - [reversed] flips only [key]; ties keep their natural order (for example songs of one album
 *   stay in track order), so reversing "Album" lists albums Z to A, each still from track 1.
 * - Items with no value for [key] (no year, unknown artist, ...) come last either way.
 *
 * Extension point: a new key is a new enum constant plus a comparator in LibrarySort.kt.
 */
data class SortOrder<K : Enum<K>>(val key: K, val reversed: Boolean = false)

/**
 * Sorts songs. Ties, in order: Title → artist, album, path. Album → album, then the album's
 * own order (disc, track number, path); songs of different albums with the same title stay
 * apart. Artist → artist, then album, then album order. DateAdded / Year → album, then album
 * order.
 */
fun sortSongs(
    tracks: List<Track>,
    order: SortOrder<SongSortKey>,
    rules: ArtistRules = ArtistRules.Default,
): List<Track> {
    val collation = Collation()
    val rows = tracks.map { track ->
        SongRow(
            track = track,
            title = collation.key(track.title),
            artist = collation.key(artistSortText(track.artist, rules)),
            album = collation.key(track.album),
            albumKey = albumKey(track),
        )
    }
    val byTrack = Comparator<SongRow> { a, b -> ALBUM_ORDER.compare(a.track, b.track) }
    // Group by the album key, not just the title, so equal titles of different albums stay apart.
    val byAlbum = by<SongRow, CollationKey>(false) { it.album }
        .then(by<SongRow, String>(false) { it.albumKey })
        .then(byTrack)
    val comparator = when (order.key) {
        SongSortKey.Title -> by<SongRow, CollationKey>(order.reversed) { it.title }
            .then(by<SongRow, CollationKey>(false) { it.artist })
            .then(by<SongRow, CollationKey>(false) { it.album })
            .then { a, b -> FolderTrackSource.PATH_ORDER.compare(a.track.path, b.track.path) }
        SongSortKey.Album -> by<SongRow, CollationKey>(order.reversed) { it.album }
            .then(by<SongRow, String>(false) { it.albumKey })
            .then(byTrack)
        SongSortKey.Artist -> by<SongRow, CollationKey>(order.reversed) { it.artist }.then(byAlbum)
        SongSortKey.DateAdded -> by<SongRow, Long>(order.reversed) { it.track.dateAddedMs }.then(byAlbum)
        SongSortKey.Year -> by<SongRow, Int>(order.reversed) { it.track.year }.then(byAlbum)
    }
    return rows.sortedWith(comparator).map { it.track }
}

/** Sorts albums. Ties, in order: title, artist, id. */
fun sortAlbums(
    albums: List<Album>,
    order: SortOrder<AlbumSortKey>,
    rules: ArtistRules = ArtistRules.Default,
): List<Album> {
    val collation = Collation()
    val rows = albums.map { AlbumRow(it, collation.key(it.title), collation.key(artistSortText(it.artist, rules))) }
    val byTitle = by<AlbumRow, CollationKey>(false) { it.title }
    val ties = byTitle
        .then(by<AlbumRow, CollationKey>(false) { it.artist })
        .then(by<AlbumRow, String>(false) { it.album.id })
    val comparator = when (order.key) {
        AlbumSortKey.Title -> by<AlbumRow, CollationKey>(order.reversed) { it.title }
            .then(by<AlbumRow, CollationKey>(false) { it.artist })
            .then(by<AlbumRow, String>(false) { it.album.id })
        AlbumSortKey.Artist -> by<AlbumRow, CollationKey>(order.reversed) { it.artist }.then(ties)
        AlbumSortKey.DateAdded -> by<AlbumRow, Long>(order.reversed) { it.album.dateAddedMs }.then(ties)
        AlbumSortKey.Year -> by<AlbumRow, Int>(order.reversed) { it.album.year }.then(ties)
    }
    return rows.sortedWith(comparator).map { it.album }
}

/** An artist's albums: oldest year first, untagged years last, then title, then id. */
internal fun sortAlbumsForArtist(albums: List<Album>): List<Album> {
    val collation = Collation()
    val rows = albums.map { AlbumRow(it, collation.key(it.title), null) }
    val comparator = by<AlbumRow, Int>(false) { it.album.year }
        .then(by<AlbumRow, CollationKey>(false) { it.title })
        .then(by<AlbumRow, String>(false) { it.album.id })
    return rows.sortedWith(comparator).map { it.album }
}

/** Sorts artists. Ties, in order: name, id. */
fun sortArtists(
    artists: List<Artist>,
    order: SortOrder<ArtistSortKey>,
    rules: ArtistRules = ArtistRules.Default,
): List<Artist> {
    val collation = Collation()
    val rows = artists.map { ArtistRow(it, collation.key(artistSortText(it.name, rules))) }
    val ties = by<ArtistRow, CollationKey>(false) { it.name }.then(by<ArtistRow, String>(false) { it.artist.id })
    val comparator = when (order.key) {
        ArtistSortKey.Name -> by<ArtistRow, CollationKey>(order.reversed) { it.name }.then(ties)
        ArtistSortKey.SongCount -> by<ArtistRow, Int>(order.reversed) { it.artist.tracks.size }.then(ties)
        ArtistSortKey.AlbumCount -> by<ArtistRow, Int>(order.reversed) { it.artist.albums.size }.then(ties)
    }
    return rows.sortedWith(comparator).map { it.artist }
}

/** The text an artist tag sorts by: its main artist without ignored prefixes; null if missing. */
private fun artistSortText(artist: String?, rules: ArtistRules): String? =
    mainArtist(artist, rules)?.let(rules::sortName)

/**
 * The fast-scroll index label of [track] in a song list sorted by [key]: the first letter of
 * the text it is sorted by (see [indexLetter]), the year for [SongSortKey.Year], and null when
 * the order isn't by text (date added). Uses the same text as [sortSongs], so labels follow the
 * list's order.
 */
fun sectionLabel(track: Track, key: SongSortKey, rules: ArtistRules = ArtistRules.Default): String? = when (key) {
    SongSortKey.Title -> indexLetter(track.title)
    SongSortKey.Album -> indexLetter(track.album)
    SongSortKey.Artist -> indexLetter(artistSortText(track.artist, rules))
    SongSortKey.Year -> track.year?.toString()
    SongSortKey.DateAdded -> null
}

/** Like the song [sectionLabel], for an album list sorted by [key]. */
fun sectionLabel(album: Album, key: AlbumSortKey, rules: ArtistRules = ArtistRules.Default): String? = when (key) {
    AlbumSortKey.Title -> indexLetter(album.title)
    AlbumSortKey.Artist -> indexLetter(artistSortText(album.artist, rules))
    AlbumSortKey.Year -> album.year?.toString()
    AlbumSortKey.DateAdded -> null
}

/** Like the song [sectionLabel], for an artist list sorted by [key]; none for the counts. */
fun sectionLabel(artist: Artist, key: ArtistSortKey, rules: ArtistRules = ArtistRules.Default): String? = when (key) {
    ArtistSortKey.Name -> indexLetter(artistSortText(artist.name, rules))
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
