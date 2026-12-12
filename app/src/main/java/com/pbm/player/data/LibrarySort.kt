package com.pbm.player.data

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
fun sortSongs(tracks: List<Track>, order: SortOrder<SongSortKey>): List<Track> = TODO()

/** Sorts albums. Ties, in order: title, artist, id. */
fun sortAlbums(albums: List<Album>, order: SortOrder<AlbumSortKey>): List<Album> = TODO()

/** Sorts artists. Ties, in order: name, id. */
fun sortArtists(artists: List<Artist>, order: SortOrder<ArtistSortKey>): List<Artist> = TODO()
