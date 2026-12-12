package com.pbm.player.data

/**
 * The songs of a library organized into albums and artists, derived purely from their tags (the
 * files on disk are never moved). Immutable; build a new one when the songs change. Building is
 * linear in the number of songs but not free for big libraries: do it off the main thread.
 *
 * Grouping rules:
 * - **Albums** group songs by album tag plus album artist tag. Songs without an album artist
 *   group by album tag plus folder instead, so a compilation in one folder stays one album and
 *   two different "Greatest Hits" in two folders stay two. Songs without an album tag form an
 *   "unknown album" per folder (or per album artist). Comparisons ignore case and surrounding
 *   whitespace.
 * - **Artists** group songs by artist tag (ignoring case and surrounding whitespace); songs
 *   without one form a single "unknown artist". An artist's albums are the albums holding at
 *   least one of their songs.
 *
 * Extension points: smarter artist rules (splitting "A feat. B", grouping by album artist)
 * belong here; screens only see [albums] and [artists].
 */
class MusicLibrary(
    /** Every song, in the order given. */
    val tracks: List<Track>,
) {
    /** Every album, ordered by title (see [sortAlbums] for other orders). */
    val albums: List<Album> = TODO()

    /** Every artist, ordered by name (see [sortArtists] for other orders). */
    val artists: List<Artist> = TODO()

    /** The album with [id], or null if there is none (for example after a rescan). */
    fun album(id: String): Album? = TODO()

    /** The artist with [id], or null if there is none (for example after a rescan). */
    fun artist(id: String): Artist? = TODO()

    /** The album [track] belongs to, or null if [track] is not in this library. */
    fun albumOf(track: Track): Album? = TODO()

    companion object {
        val EMPTY = MusicLibrary(emptyList())
    }
}

/** Songs grouped as one album. */
data class Album(
    /** Unique within a library and stable across rescans while the tags don't change. */
    val id: String,
    /** The album tag as written in the first song that has it; null for untagged songs. */
    val title: String?,
    /**
     * The album artist tag, else the artist shared by every song; null when unknown or when the
     * songs have different artists (see [hasVariousArtists]).
     */
    val artist: String?,
    /** True when there is no album artist tag and the songs name more than one artist. */
    val hasVariousArtists: Boolean,
    /** The latest year among the songs, or null if none is tagged. */
    val year: Int?,
    /** The most recent [Track.dateAddedMs] among the songs. */
    val dateAddedMs: Long,
    /**
     * Songs in album order: by disc number, then track number, then path. Songs without a
     * disc number count as disc 1; songs without a track number come after the numbered ones
     * of their disc.
     */
    val tracks: List<Track>,
    /** The first song's image file in album order if any song has one, else the first song's embedded picture. */
    val artwork: ArtworkSource,
)

/** Songs grouped by their artist tag. */
data class Artist(
    /** Unique within a library and stable across rescans while the tags don't change. */
    val id: String,
    /** The artist tag as written in the first song that has it; null for untagged songs. */
    val name: String?,
    /** The artist's songs in album order: albums as in [albums], each in its own album order. */
    val tracks: List<Track>,
    /** Albums holding at least one of the artist's songs: oldest year first (untagged last), then by title. */
    val albums: List<Album>,
) {
    /** Picture to show for the artist: their first album's artwork. */
    val artwork: ArtworkSource? get() = albums.firstOrNull()?.artwork
}
