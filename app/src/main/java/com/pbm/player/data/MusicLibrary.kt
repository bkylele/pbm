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
 * - **Artists** group whole albums by the album's artist: its album artist tag, else the artist
 *   all its songs share. That is read as the main artist (see [ArtistRules]: "X feat. Y",
 *   "X; Y", and "X & Y" when X has songs of their own, count as X), ignoring case and
 *   surrounding whitespace. Everyone a song names who isn't its album's artist gets the song too
 *   ([Artist.appearances]): the performers on a compilation, and guests ("Y" above). There is no
 *   "unknown artist".
 *
 * Extension point: [rules] (featuring words, separators, sort prefixes) are meant to become
 * settings. Screens only see [albums] and [artists].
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
    fun albumOf(track: Track): Album? = albumOf(track.id)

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

/** One artist: their albums, and the songs of others that they are on. */
data class Artist(
    /** Unique within a library and stable across rescans while the tags don't change. */
    val id: String,
    /** As written on the first of [albums], or else in the first of [appearances]. */
    val name: String,
    /** The songs of [albums], album by album, each in its own album order; then the [appearances]. */
    val tracks: List<Track>,
    /** The albums whose [Album.artist] this is: oldest year first (untagged last), then by title. Empty for guests. */
    val albums: List<Album>,
    /** The songs on other artists' albums and on compilations that name this artist, in the same order. */
    val appearances: List<Track> = emptyList(),
) {
    /** Picture to show for the artist: their first album's artwork, or the first song's. */
    val artwork: ArtworkSource? get() = albums.firstOrNull()?.artwork ?: appearances.firstOrNull()?.artwork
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
 * The id of the artist that the tag [artist] is credited to (its main artist, see
 * [ArtistRules.mainArtist]). Ids go into navigation routes.
 */
private fun artistKey(artist: String, names: ArtistNames): String = keyOfName(names.mainArtist(artist))

/** The id of the artist called [name], which is one artist's name and not a tag to be read. */
private fun keyOfName(name: String?): String = "artist:" + name.normalized()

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

// An album belongs to its album artist, not to each performer on it. Those get their songs.
private fun buildArtists(albums: List<Album>, names: ArtistNames, titles: SortPrefixes): List<Artist> {
    /** The artists a tag names, by id. A few hundred tags are shared by thousands of songs. */
    val named = HashMap<String?, Map<String, String>>()
    fun namedIn(tag: String?) = named.getOrPut(tag) { (listOfNotNull(names.mainArtist(tag)) + names.guests(tag)).associateBy(::keyOfName) }

    class Found(val name: String) {
        val albums = ArrayList<Album>()
        val appearances = ArrayList<Track>()
    }
    val found = LinkedHashMap<String, Found>()
    val inOrder = sortAlbumsForArtist(albums, titles)
    for (album in inOrder) {
        val name = names.mainArtist(album.artist) ?: continue
        found.getOrPut(keyOfName(name)) { Found(name) }.albums += album
    }
    for (album in inOrder) {
        val owner = album.artist?.let { artistKey(it, names) }
        for (track in album.tracks) {
            val performers = namedIn(track.artist)
            for ((id, name) in performers) if (id != owner) found.getOrPut(id) { Found(name) }.appearances += track
            // Guests of the whole album ("X feat. Y").
            for ((id, name) in namedIn(track.albumArtist)) if (id != owner && id !in performers) found.getOrPut(id) { Found(name) }.appearances += track
        }
    }
    return found.map { (id, artist) ->
        Artist(id, artist.name, artist.albums.flatMap { it.tracks } + artist.appearances, artist.albums, artist.appearances)
    }
}
