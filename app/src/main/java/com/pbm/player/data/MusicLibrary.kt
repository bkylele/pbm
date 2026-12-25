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
 * - **Artists** group songs by their main artist (see [ArtistRules]: "X feat. Y", "X; Y", and
 *   "X & Y" when X has songs of their own, count as X), ignoring case and surrounding
 *   whitespace; songs without an artist tag form a single "unknown artist". An artist's albums are the albums holding at least one of their
 *   songs.
 *
 * Extension points: [rules] (featuring words, separators, sort prefixes) are meant to become
 * settings; other artist rules (grouping by album artist, listing a song under every artist it
 * names) belong here too. Screens only see [albums] and [artists].
 */
class MusicLibrary(
    /** Every song, in the order given. */
    val tracks: List<Track>,
    /** How artist tags are read; also used to order [artists]. */
    val rules: ArtistRules = ArtistRules.Default,
    /** What is skipped at the start of song and album titles when sorting ("The Wall" under W). */
    val titleSortPrefixes: SortPrefixes = SortPrefixes.Default,
) {
    /** How this library reads artist tags; sorting and fast-scroll letters use it too. */
    val artistNames: ArtistNames = ArtistNames(rules, tracks.flatMap { listOf(it.artist, it.albumArtist) })

    private val albumList: List<Album> = buildAlbums(tracks, artistNames)
    private val albumsById: Map<String, Album> = albumList.associateBy { it.id }
    private val albumsByTrackId: Map<String, Album> = HashMap<String, Album>(tracks.size * 2).also { map ->
        for (album in albumList) for (track in album.tracks) map.putIfAbsent(track.id, album)
    }
    private val artistList: List<Artist> = buildArtists(albumList, artistNames, titleSortPrefixes)
    private val artistsById: Map<String, Artist> = artistList.associateBy { it.id }

    /** Every album, ordered by title (see [sortAlbums] for other orders). */
    val albums: List<Album> = sortAlbums(albumList, SortOrder(AlbumSortKey.Title), artistNames, titleSortPrefixes)

    /** Every artist, ordered by name (see [sortArtists] for other orders). */
    val artists: List<Artist> = sortArtists(artistList, SortOrder(ArtistSortKey.Name), artistNames)

    /** The album with [id], or null if there is none (for example after a rescan). */
    fun album(id: String): Album? = albumsById[id]

    /** The artist with [id], or null if there is none (for example after a rescan). */
    fun artist(id: String): Artist? = artistsById[id]

    /**
     * The artist whose tag is [name] (ignoring case and surrounding whitespace, and featured
     * artists), or null if no song has it. For linking an album's artist to their page.
     */
    fun artistNamed(name: String?): Artist? = name.cleaned()?.let { artist(artistKey(it, artistNames)) }

    /** The album [track] belongs to, or null if [track] is not in this library. */
    fun albumOf(track: Track): Album? = albumsByTrackId[track.id]

    /** The album of the song with [Track.id] [trackId] (e.g. the one playing), or null if it isn't in this library. */
    fun albumOf(trackId: String): Album? = albumsByTrackId[trackId]

    /** The song with [Track.id] [id], or null. */
    fun track(id: String): Track? = albumOf(id)?.tracks?.firstOrNull { it.id == id }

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

/** A tag value without surrounding whitespace; null when missing or blank. */
internal fun String?.cleaned(): String? = this?.trim()?.takeIf { it.isNotEmpty() }

/** The tag value as compared for grouping: trimmed and lowercased, "" when missing or blank. */
private fun String?.normalized(): String = cleaned()?.lowercase() ?: ""

/**
 * Which album [track] belongs to: album tag plus album artist, or plus the album's folder (disc
 * folders count as their parent) when it has no album artist. The "folder:" prefix keeps a folder
 * named like an artist from merging with it. Shared with the sorting code so both agree on what
 * one album is.
 */
internal fun albumKey(track: Track): String {
    val owner = track.albumArtist.cleaned()?.lowercase() ?: "folder:" + track.albumFolder
    return track.album.normalized() + KEY_SEPARATOR + owner
}

/**
 * The id of the artist a song tagged [artist] is credited to (its main artist, see
 * [ArtistRules.mainArtist]). Prefixed so even the unknown artist's id is not empty (ids go into
 * navigation routes).
 */
private fun artistKey(artist: String?, names: ArtistNames): String = "artist:" + names.mainArtist(artist).normalized()

/** Control character that cannot appear in a title, so two keys never run together ambiguously. */
private const val KEY_SEPARATOR = "\u001F"

/** Album order: disc ([Track.disc]), then track number (untagged last), then path. */
internal val ALBUM_ORDER: Comparator<Track> = Comparator { a, b ->
    val disc = a.disc.compareTo(b.disc)
    if (disc != 0) return@Comparator disc
    val na = a.trackNumber
    val nb = b.trackNumber
    when {
        na != null && nb != null && na != nb -> na.compareTo(nb)
        na != null && nb == null -> -1
        na == null && nb != null -> 1
        else -> FolderTrackSource.PATH_ORDER.compare(a.path, b.path)
    }
}

private fun buildAlbums(tracks: List<Track>, names: ArtistNames): List<Album> {
    val groups = LinkedHashMap<String, MutableList<Track>>()
    for (track in tracks) groups.getOrPut(albumKey(track)) { ArrayList() }.add(track)
    return groups.map { (key, songs) ->
        songs.sortWith(ALBUM_ORDER) // stable: equal songs keep the given order
        val albumArtist = songs.firstNotNullOfOrNull { names.mainArtist(it.albumArtist) }
        // Main artists, so "X" and "X feat. Y" on one album still make it X's album.
        val artists = LinkedHashMap<String, String>() // normalized -> as written
        for (song in songs) names.mainArtist(song.artist)?.let { artists.putIfAbsent(it.lowercase(), it) }
        Album(
            id = key,
            title = songs.firstNotNullOfOrNull { it.album.cleaned() },
            // Songs without an artist tag don't count against a shared artist.
            artist = albumArtist ?: artists.values.singleOrNull(),
            hasVariousArtists = albumArtist == null && artists.size >= 2,
            year = songs.mapNotNull { it.year }.maxOrNull(),
            dateAddedMs = songs.maxOf { it.dateAddedMs },
            tracks = songs,
            artwork = songs.firstNotNullOfOrNull { it.artworkUri }?.let(ArtworkSource::ImageFile)
                ?: songs.first().artwork,
        )
    }
}

private fun buildArtists(albums: List<Album>, names: ArtistNames, titles: SortPrefixes): List<Artist> {
    val artistNames = LinkedHashMap<String, String?>() // key -> album artist as written on the first album
    val songs = HashMap<String, MutableList<Track>>()
    val artistAlbums = HashMap<String, MutableList<Album>>()
    // An album belongs to its album artist, not each performer credited on its tracks. Albums
    // without an album-artist tag use Album.artist's shared-artist fallback; compilations with
    // several contributors and no album artist have no artist page.
    for (album in sortAlbumsForArtist(albums, titles)) {
        val albumArtist = album.artist ?: continue
        val key = artistKey(albumArtist, names)
        artistNames.putIfAbsent(key, names.mainArtist(albumArtist))
        songs.getOrPut(key) { ArrayList() }.addAll(album.tracks)
        artistAlbums.getOrPut(key) { ArrayList() }.add(album)
    }
    return artistNames.map { (key, name) ->
        Artist(id = key, name = name, tracks = songs.getValue(key), albums = artistAlbums.getValue(key))
    }
}
