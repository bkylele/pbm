package com.pbm.player.playback.browse

import android.content.ContentResolver
import android.content.Context
import android.net.Uri
import android.os.Bundle
import android.provider.MediaStore
import androidx.annotation.DrawableRes
import androidx.annotation.OptIn
import androidx.annotation.PluralsRes
import androidx.media3.common.MediaItem
import androidx.media3.common.MediaMetadata
import androidx.media3.common.util.UnstableApi
import androidx.media3.session.MediaConstants
import com.pbm.player.R
import com.pbm.player.data.Album
import com.pbm.player.data.AlbumSortKey
import com.pbm.player.data.Artist
import com.pbm.player.data.ArtistSortKey
import com.pbm.player.data.FavoriteSongs
import com.pbm.player.data.MusicLibrary
import com.pbm.player.data.SearchText
import com.pbm.player.data.SongSortKey
import com.pbm.player.data.SortOrder
import com.pbm.player.data.Track
import com.pbm.player.data.key
import com.pbm.player.data.sectionLabel
import com.pbm.player.data.sortSongs

/**
 * Songs to play from [startIndex]. [shuffle] is true to play them in random order, false to play
 * them in order, and null when one song was picked: the player then stays as it is, as it does
 * when a row is tapped in the app. [name] says where the songs are from.
 */
internal data class PlayRequest(val tracks: List<Track>, val startIndex: Int = 0, val shuffle: Boolean? = null, val name: String? = null)

/**
 * The library as a tree of folders and songs, the way a car's screen or an assistant asks for it:
 * four tabs (favorites, albums, artists, songs), and below them albums, artists and songs.
 *
 * No list is longer than [MAX_LIST]: Media3 cuts off what doesn't fit into 256 KB without a word,
 * and nobody scrolls through 3,000 songs while driving. Longer ones are split by first letter, those
 * of an album or an artist by number.
 *
 * Ids are paths, for example "songs/B", "album/<id>" or "album/<id>/1–200"; a song's id also says from which list it
 * is, because that list goes on playing after it: "play:<song>:album/<id>".
 */
@OptIn(UnstableApi::class)
internal class BrowseTree(
    private val context: Context,
    private val library: MusicLibrary,
    private val favorites: FavoriteSongs,
) {
    private val songs by lazy {
        sortSongs(library.tracks, SortOrder(SongSortKey.Title), library.artistNames, library.titleSortPrefixes)
    }
    private val hearted by lazy { favorites.among(library.tracks) }
    private val tracksByKey by lazy { library.tracks.associateBy { it.key } }

    private val songSections by lazy {
        sections(songs) { sectionLabel(it, SongSortKey.Title, library.artistNames, library.titleSortPrefixes) }
    }
    private val albumSections by lazy {
        sections(library.albums) { sectionLabel(it, AlbumSortKey.Title, library.artistNames, library.titleSortPrefixes) }
    }
    private val artistSections by lazy { sections(library.artists) { sectionLabel(it, ArtistSortKey.Name, library.artistNames) } }
    private val favoriteSections by lazy { sections(hearted) { null } }

    fun track(key: String): Track? = tracksByKey[key]

    /** The entry with this [id] itself, or null if there is none (any more). */
    fun item(id: String): MediaItem? {
        if (id == ROOT) return root(context)
        if (id.startsWith(PLAY)) return playRequest(id)?.let { songItem(it.tracks[it.startIndex], id.substringAfter(':').substringAfter(':')) }
        if (id.startsWith(SHUFFLE)) return shuffleItem(id.removePrefix(SHUFFLE))
        val path = id.toPath()
        if (path.size == 1) return tabs().firstOrNull { it.mediaId == id }
        return when {
            path.size == 2 && path[0] == ALBUM -> library.album(path[1])?.let(::albumItem)
            path.size == 2 && path[0] == ARTIST -> library.artist(path[1])?.let(::artistItem)
            else -> if (children(id) == null) null else folder(id, path.last())
        }
    }

    /** What is in the folder [id], or null if there is no such folder (any more). */
    fun children(id: String): List<MediaItem>? {
        if (id == ROOT) return tabs()
        val path = id.toPath()
        val section = path.getOrNull(1)
        return when (path[0]) {
            FAVORITES -> list(FAVORITES, section, hearted, favoriteSections, shuffle = true) { songItem(it, FAVORITES) }
            SONGS -> list(SONGS, section, songs, songSections, shuffle = true) { songItem(it, SONGS) }
            ALBUMS -> list(ALBUMS, section, library.albums, albumSections, shuffle = false, item = ::albumItem)
            ARTISTS -> list(ARTISTS, section, library.artists, artistSections, shuffle = false, item = ::artistItem)
            ALBUM -> section?.let(library::album)?.let { album ->
                val own = pathOf(ALBUM, album.id)
                // Songs say they are from the album, not from a part of it, so all of it plays on.
                list(own, path.getOrNull(2), album.tracks, numbered(album.tracks), shuffle = false) { songItem(it, own, showAlbum = false) }
            }
            ARTIST -> section?.let(library::artist)?.let { artist ->
                val own = pathOf(ARTIST, artist.id)
                val entries: List<() -> MediaItem> = artist.albums.map { { albumItem(it) } } + artist.appearances.map { { songItem(it, own) } }
                // Albums and songs together have no name to count them by.
                val counted = if (artist.appearances.isEmpty()) R.plurals.library_album_count else R.plurals.library_song_count.takeIf { artist.albums.isEmpty() }
                list(own, path.getOrNull(2), entries, numbered(entries), shuffle = true, counted) { it() }
            }
            else -> null
        }
    }

    /** The songs, albums and artists that match what was typed or said. */
    fun search(query: String): List<MediaItem> {
        if (query.isBlank()) return emptyList()
        val text = query.trim()
        val search = SearchText(text)
        // Those with albums first.
        val artists = library.artists.filter { search.isIn(it.name) }.sortedBy { it.albums.isEmpty() }.take(MAX_FOUND_ARTISTS)
        val albums = library.albums.filter { search.isIn(it.title) }.take(MAX_FOUND_ALBUMS)
        val found = matching(search)
        return artists.map { artistItem(it, group = R.string.library_tab_artists) } +
            albums.map { albumItem(it, group = R.string.library_tab_albums) } +
            found.take(MAX_LIST - artists.size - albums.size)
                .map { songItem(it, pathOf(SEARCH, text), group = R.string.library_tab_songs) }
    }

    /** What to play when the entry [id] was picked, or null if it is gone or can't be played. */
    fun playRequest(id: String): PlayRequest? {
        val request = when {
            id.startsWith(SHUFFLE) -> id.removePrefix(SHUFFLE).let { parent -> PlayRequest(tracksIn(parent), shuffle = true, name = nameOf(parent)) }
            id.startsWith(PLAY) -> {
                val (key, parent) = id.removePrefix(PLAY).split(':', limit = 2).takeIf { it.size == 2 } ?: return null
                val tracks = tracksIn(parent)
                val index = tracks.indexOfFirst { it.key == key }
                // The song may have left the list, say the favorites, but still be there.
                if (index >= 0) PlayRequest(tracks, index, name = nameOf(parent)) else PlayRequest(listOfNotNull(track(key)))
            }
            // A whole folder.
            else -> PlayRequest(tracksIn(id), shuffle = false, name = nameOf(id))
        }
        return request.takeIf { it.tracks.isNotEmpty() }
    }

    /**
     * What to play for a spoken [query] such as "Abbey Road" or "Yellow by Coldplay". Assistants
     * that understood more pass the title, album and artist in [extras]. Nothing in particular
     * ("play some music") is everything in random order. Null when nothing matches.
     *
     * An album plays in order and an artist shuffled. A song, or a list of songs that only match,
     * counts as a picked song: the player's shuffle stays as it is.
     */
    fun playRequestFor(query: String?, extras: Bundle?): PlayRequest? {
        val text = query?.trim().orEmpty()
        val title = extras?.getString(MediaStore.EXTRA_MEDIA_TITLE)
        val album = extras?.getString(MediaStore.EXTRA_MEDIA_ALBUM)
        val artist = extras?.getString(MediaStore.EXTRA_MEDIA_ARTIST)
        if (title != null || album != null || artist != null) requestFor(title, album, artist)?.let { return it }
        if (text.isEmpty()) return playRequest(SHUFFLE + SONGS)

        val search = SearchText(text)
        fun play(artist: Artist) = PlayRequest(artist.tracks, shuffle = true, name = artist.name)
        fun play(album: Album) = PlayRequest(album.tracks, shuffle = false, name = album.title)
        library.artists.firstOrNull { search.isAllOf(it.name) }?.let { return play(it) }
        library.albums.firstOrNull { search.isAllOf(it.title) }?.let { return play(it) }
        songs.filter { search.isAllOf(it.title) }.takeIf { it.isNotEmpty() }?.let { return PlayRequest(it) }
        library.artists.firstOrNull { it.albums.isNotEmpty() && search.isIn(it.name) }?.let { return play(it) }
        library.albums.firstOrNull { search.isIn(it.title) }?.let { return play(it) }
        library.artists.firstOrNull { search.isIn(it.name) }?.let { return play(it) }
        return matching(search).takeIf { it.isNotEmpty() }?.let { PlayRequest(it) }
    }

    /** The songs that have the given [title], [album] and [artist], of which at least one is given, or null. */
    private fun requestFor(title: String?, album: String?, artist: String?): PlayRequest? {
        val titleText = title?.let(::SearchText)
        val albumText = album?.let(::SearchText)
        val artistText = artist?.let(::SearchText)
        val found = library.albums.asSequence().flatMap { it.tracks }.filter {
            (titleText == null || titleText.isIn(it.title)) && (albumText == null || albumText.isIn(it.album)) &&
                (artistText == null || artistText.isIn(it.artist) || artistText.isIn(it.albumArtist))
        }.sortedByDescending { titleText?.isAllOf(it.title) == true }.toList()
        if (found.isEmpty()) return null
        val shuffle = when {
            title != null -> null
            album != null -> false
            else -> true
        }
        /** The one name all found songs share, or null. */
        fun shared(name: (Track) -> String?) = found.map(name).distinctBy { it?.lowercase() }.singleOrNull()
        val name = if (title != null) null else {
            album?.let { shared { it.album } } ?: artist?.let { shared { library.artistNames.mainArtist(it.albumArtist ?: it.artist) } }
        }
        return PlayRequest(found, shuffle = shuffle, name = name)
    }

    /** The songs that match [search] as a whole, those with it in their title first, or else word by word. */
    private fun matching(search: SearchText): List<Track> {
        val whole = songs.filter(search::matches)
        return if (whole.isNotEmpty()) whole.sortedByDescending { search.isIn(it.title) } else songs.filter(search::matchesEveryWord)
    }

    private fun tracksIn(parent: String): List<Track> {
        val path = parent.toPath()
        return when (path[0]) {
            FAVORITES -> hearted
            SONGS -> songs
            ALBUM -> path.getOrNull(1)?.let(library::album)?.tracks.orEmpty()
            ARTIST -> path.getOrNull(1)?.let(library::artist)?.tracks.orEmpty()
            SEARCH -> path.getOrNull(1)?.let { matching(SearchText(it)) }.orEmpty()
            else -> emptyList()
        }
    }

    private fun nameOf(parent: String): String? {
        val path = parent.toPath()
        return when (path[0]) {
            FAVORITES -> context.getString(R.string.library_tab_favorites)
            SONGS -> context.getString(R.string.library_tab_songs)
            ALBUM -> path.getOrNull(1)?.let(library::album)?.let { it.title ?: context.getString(R.string.library_unknown_album) }
            ARTIST -> path.getOrNull(1)?.let(library::artist)?.name
            else -> path.getOrNull(1)
        }
    }

    // region Long lists split into folders

    private class Section<T>(val title: String, val items: List<T>)

    /** Parts by number, for lists whose order says more than the first letters do. */
    private fun <T> numbered(items: List<T>): List<Section<T>> = sections(items) { null }

    /**
     * Nothing if [items] fit into one list. Otherwise parts by [label], as long as a list may be
     * at most. The items of a letter aren't always neighbors: in Swedish "Ä" comes after "Z", but
     * is filed under "A", and there is only one folder "A".
     */
    private fun <T> sections(items: List<T>, label: (T) -> String?): List<Section<T>> {
        if (items.size <= MAX_LIST) return emptyList()
        return items.groupBy(label).flatMap { (letter, all) ->
            all.chunked(MAX_LIST).mapIndexed { part, some ->
                val from = part * MAX_LIST
                val range = "${from + 1}–${from + some.size}"
                Section(if (letter == null) range else if (all.size <= MAX_LIST) letter else "$letter $range", some)
            }
        }
    }

    /** The folder [tab] itself (its [items], or a folder per part), or with [section] what is in that part. */
    private fun <T> list(
        tab: String,
        section: String?,
        items: List<T>,
        sections: List<Section<T>>,
        shuffle: Boolean,
        @PluralsRes counted: Int? = countedIn(tab),
        item: (T) -> MediaItem,
    ): List<MediaItem>? {
        if (section != null) return sections.firstOrNull { it.title == section }?.items?.map(item)
        val shown = if (sections.isEmpty()) items.map(item) else sections.take(MAX_LIST).map { part ->
            folder(pathOf(tab, part.title), part.title, subtitle = counted?.let { countOf(it, part.items.size) }, childStyle = childStyle(tab))
        }
        return if (shuffle && items.isNotEmpty()) listOf(shuffleItem(tab)) + shown else shown
    }

    @PluralsRes
    private fun countedIn(tab: String): Int = when (tab) {
        ALBUMS -> R.plurals.library_album_count
        ARTISTS -> R.plurals.library_artist_count
        else -> R.plurals.library_song_count
    }

    private fun countOf(@PluralsRes counted: Int, count: Int): String = context.resources.getQuantityString(counted, count, count)

    // endregion

    // region Entries

    private fun tabs(): List<MediaItem> = listOf(
        folder(FAVORITES, context.getString(R.string.library_tab_favorites), icon = R.drawable.ic_browse_favorites),
        folder(ALBUMS, context.getString(R.string.library_tab_albums), icon = R.drawable.ic_browse_albums, childStyle = albumStyle(library.albums.size)),
        folder(ARTISTS, context.getString(R.string.library_tab_artists), icon = R.drawable.ic_browse_artists),
        folder(SONGS, context.getString(R.string.library_tab_songs), icon = R.drawable.ic_browse_songs),
    )

    /** Covers side by side, unless the folder only holds other folders. */
    private fun albumStyle(count: Int) = if (count <= MAX_LIST) MediaConstants.EXTRAS_VALUE_CONTENT_STYLE_GRID_ITEM else null
    private fun childStyle(tab: String) =
        if (tab == ALBUMS || tab.substringBefore('/') == ARTIST) MediaConstants.EXTRAS_VALUE_CONTENT_STYLE_GRID_ITEM else null

    private fun folder(
        id: String,
        title: String,
        subtitle: String? = null,
        @DrawableRes icon: Int? = null,
        childStyle: Int? = null,
    ) = item(id, title, subtitle, icon?.let(::iconUri), MediaMetadata.MEDIA_TYPE_FOLDER_MIXED, isFolder = true) {
        if (childStyle != null) putInt(MediaConstants.EXTRAS_KEY_CONTENT_STYLE_BROWSABLE, childStyle)
    }

    private fun albumItem(album: Album, group: Int? = null) = item(
        id = pathOf(ALBUM, album.id),
        title = album.title ?: context.getString(R.string.library_unknown_album),
        subtitle = album.artist ?: context.getString(
            if (album.hasVariousArtists) R.string.library_various_artists else R.string.library_unknown_artist,
        ),
        artwork = artworkUri(album),
        type = MediaMetadata.MEDIA_TYPE_ALBUM,
        isFolder = true,
        group = group,
    )

    private fun artistItem(artist: Artist, group: Int? = null) = item(
        id = pathOf(ARTIST, artist.id),
        title = artist.name,
        subtitle = countOf(R.plurals.library_song_count, artist.tracks.size),
        artwork = artist.albums.firstOrNull()?.let(::artworkUri) ?: artist.appearances.firstOrNull()?.let { ArtworkProvider.uriFor(context, it.key) },
        type = MediaMetadata.MEDIA_TYPE_ARTIST,
        isFolder = true,
        group = group,
    ) { albumStyle(artist.albums.size)?.let { putInt(MediaConstants.EXTRAS_KEY_CONTENT_STYLE_BROWSABLE, it) } }

    private fun songItem(track: Track, parent: String, showAlbum: Boolean = true, group: Int? = null) = item(
        id = PLAY + track.key + ":" + parent,
        title = track.title,
        subtitle = track.artist ?: context.getString(R.string.library_unknown_artist),
        artwork = if (showAlbum) ArtworkProvider.uriFor(context, track.key) else null,
        type = MediaMetadata.MEDIA_TYPE_MUSIC,
        isFolder = false,
        group = group,
    )

    private fun shuffleItem(parent: String) = item(
        id = SHUFFLE + parent,
        title = context.getString(R.string.library_shuffle),
        subtitle = null,
        artwork = iconUri(R.drawable.ic_browse_shuffle),
        type = MediaMetadata.MEDIA_TYPE_PLAYLIST,
        isFolder = false,
    )

    private fun item(
        id: String,
        title: String,
        subtitle: String?,
        artwork: Uri?,
        type: Int,
        isFolder: Boolean,
        group: Int? = null,
        extras: Bundle.() -> Unit = {},
    ): MediaItem = MediaItem.Builder()
        .setMediaId(id)
        .setMediaMetadata(
            MediaMetadata.Builder()
                .setTitle(title)
                .setArtist(subtitle)
                .setSubtitle(subtitle)
                .setArtworkUri(artwork)
                .setMediaType(type)
                .setIsBrowsable(isFolder)
                .setIsPlayable(!isFolder)
                .setExtras(
                    Bundle().apply {
                        if (group != null) putString(MediaConstants.EXTRAS_KEY_CONTENT_STYLE_GROUP_TITLE, context.getString(group))
                        extras()
                    },
                )
                .build(),
        )
        .build()

    private fun artworkUri(album: Album): Uri? =
        album.tracks.firstOrNull { it.artwork == album.artwork }?.let { ArtworkProvider.uriFor(context, it.key) }

    private fun iconUri(@DrawableRes icon: Int): Uri =
        Uri.Builder().scheme(ContentResolver.SCHEME_ANDROID_RESOURCE).authority(context.packageName).appendPath("$icon").build()

    // endregion

    internal companion object {
        const val ROOT = "root"
        const val FAVORITES = "favorites"
        const val ALBUMS = "albums"
        const val ARTISTS = "artists"
        const val SONGS = "songs"
        const val ALBUM = "album"
        const val ARTIST = "artist"
        const val SEARCH = "search"
        const val PLAY = "play:"
        const val SHUFFLE = "shuffle:"
        val TABS = listOf(FAVORITES, ALBUMS, ARTISTS, SONGS)

        /** Fits into what Media3 sends at once, with room for long titles. */
        const val MAX_LIST = 200
        private const val MAX_FOUND_ARTISTS = 10
        private const val MAX_FOUND_ALBUMS = 30

        /** The folder everything is in. The same for every library, so it is there at once. */
        fun root(context: Context): MediaItem = BrowseTree(context, MusicLibrary.EMPTY, FavoriteSongs())
            .folder(ROOT, context.getString(R.string.app_name))

        fun pathOf(kind: String, name: String) = kind + "/" + Uri.encode(name)
        private fun String.toPath() = split('/').map(Uri::decode)
    }
}
