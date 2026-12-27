package com.pbm.player.ui.library

import androidx.annotation.StringRes
import com.pbm.player.R
import com.pbm.player.data.Album
import com.pbm.player.data.AlbumSortKey
import com.pbm.player.data.Artist
import com.pbm.player.data.ArtistSortKey
import com.pbm.player.data.FavoriteSongs
import com.pbm.player.data.FavoriteSortKey
import com.pbm.player.data.MusicLibrary
import com.pbm.player.data.ScanProgress
import com.pbm.player.data.SongSortKey
import com.pbm.player.data.SortOrder
import com.pbm.player.data.Track
import com.pbm.player.data.sectionLabel
import com.pbm.player.data.usualOrder

/**
 * What the library screens render: the scan status plus the library's songs, albums and artists,
 * each already sorted the way the user chose, with its alphabet rail. The library screen filters
 * these lists for search.
 *
 * The rails default to being worked out from the lists here; the view model passes them in,
 * worked out with the sorted lists on a background thread. A new list needs its new rail too
 * ([copy] keeps the old one).
 */
data class LibraryUiState(
    /** Display name of the chosen music folder; null until the user picks one. */
    val folderName: String? = null,
    /** Every song, grouped into albums and artists; album and artist screens look items up here. */
    val library: MusicLibrary = MusicLibrary.EMPTY,
    /** Every song, in [songSort] order. */
    val tracks: List<Track> = emptyList(),
    /** Every album, in [albumSort] order. */
    val albums: List<Album> = emptyList(),
    /** Every artist, in [artistSort] order. */
    val artists: List<Artist> = emptyList(),
    /** The hearted songs of the library, in [favoriteSort] order. */
    val favorites: List<Track> = emptyList(),
    /** Every hearted song, for the heart marks on song rows. */
    val favoriteSongs: FavoriteSongs = FavoriteSongs(),
    val songSort: SortOrder<SongSortKey> = SortOrder(SongSortKey.Title),
    val albumSort: SortOrder<AlbumSortKey> = SortOrder(AlbumSortKey.Title),
    val artistSort: SortOrder<ArtistSortKey> = SortOrder(ArtistSortKey.Name),
    val favoriteSort: SortOrder<FavoriteSortKey> = usualOrder(FavoriteSortKey.DateHearted),
    /** True while scanning with nothing to show yet. */
    val isLoading: Boolean = false,
    /** True while scanning again with [tracks] (possibly from the cache) still on screen. */
    val isRefreshing: Boolean = false,
    /** Progress of the running scan, once the number of files is known. */
    val scanProgress: ScanProgress? = null,
    /** Why the last scan failed, if it did. With songs on screen, only until the user was told. */
    val error: ScanError? = null,
    /** The Songs tab's alphabet rail, for [tracks]. */
    val songSections: AlphabetSections<Track> = songSections(library, tracks, songSort.key),
    /** The Albums tab's alphabet rail, for [albums]. */
    val albumSections: AlphabetSections<Album> = albumSections(library, albums, albumSort.key),
    /** The Artists tab's alphabet rail, for [artists]. */
    val artistSections: AlphabetSections<Artist> = artistSections(library, artists, artistSort.key),
    /** The Favorites tab's alphabet rail, for [favorites]. */
    val favoriteSections: AlphabetSections<Track> = favoriteSections(library, favorites, favoriteSort.key),
)

/**
 * Why the music folder couldn't be read: [explanation] fills the page when there is nothing else to
 * show, [message] goes over the lists of the last scan.
 */
enum class ScanError(@param:StringRes val explanation: Int, @param:StringRes val message: Int) {
    /** Only choosing the folder again helps. */
    NoAccess(R.string.library_error_no_access, R.string.library_no_access),
    Failed(R.string.library_error_scan_failed, R.string.library_scan_failed),
}

/** What the library screen's body shows. */
internal enum class LibraryBody { NoFolder, Loading, Error, NoTracks, Tabs }

internal fun LibraryUiState.body() = when {
    folderName == null && !isLoading -> LibraryBody.NoFolder
    isLoading -> LibraryBody.Loading
    tracks.isEmpty() -> if (error != null) LibraryBody.Error else LibraryBody.NoTracks
    else -> LibraryBody.Tabs
}

/**
 * The alphabet rail of [items], a list sorted by text: the lazy-list index of the first item of
 * each letter, by letter ("A" to "Z"; "#" for digits, symbols, other scripts and missing text).
 * [label] is an item's fast-scroll letter ([sectionLabel]).
 *
 * Going through a whole library takes a while (the letter of each item is worked out from its
 * text), so this is made off the main thread, and only when the list changes.
 */
class AlphabetSections<T>(val items: List<T>, private val label: (T) -> String?) {
    /** Letter → index; each tab has one header row before its items. */
    val starts: Map<String, Int> = buildMap {
        items.forEachIndexed { index, item ->
            val letter = label(item)?.singleOrNull()?.takeIf { it in 'A'..'Z' }
            putIfAbsent(letter?.toString() ?: "#", index + 1)
        }
    }

    /** The rail of [subset] (these [items] filtered, say by a search), with the same letters. */
    fun of(subset: List<T>): AlphabetSections<T> = if (subset === items) this else AlphabetSections(subset, label)
}

/** The rail of [tracks] in [key] order, read the way [library] reads tags. */
internal fun songSections(library: MusicLibrary, tracks: List<Track>, key: SongSortKey) =
    AlphabetSections(tracks) { sectionLabel(it, key, library.artistNames, library.titleSortPrefixes) }

/** The rail of the hearted [tracks] in [key] order, read the way [library] reads tags. */
internal fun favoriteSections(library: MusicLibrary, tracks: List<Track>, key: FavoriteSortKey) =
    key.songKey?.let { songSections(library, tracks, it) } ?: AlphabetSections(tracks) { null }

/** The rail of [albums] in [key] order, read the way [library] reads tags. */
internal fun albumSections(library: MusicLibrary, albums: List<Album>, key: AlbumSortKey) =
    AlphabetSections(albums) { sectionLabel(it, key, library.artistNames, library.titleSortPrefixes) }

/** The rail of [artists] in [key] order, read the way [library] reads tags. */
internal fun artistSections(library: MusicLibrary, artists: List<Artist>, key: ArtistSortKey) =
    AlphabetSections(artists) { sectionLabel(it, key, library.artistNames) }
