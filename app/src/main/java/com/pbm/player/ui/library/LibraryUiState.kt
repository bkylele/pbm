package com.pbm.player.ui.library

import com.pbm.player.data.Album
import com.pbm.player.data.AlbumSortKey
import com.pbm.player.data.Artist
import com.pbm.player.data.ArtistRules
import com.pbm.player.data.ArtistSortKey
import com.pbm.player.data.MusicLibrary
import com.pbm.player.data.ScanProgress
import com.pbm.player.data.SongSortKey
import com.pbm.player.data.SortOrder
import com.pbm.player.data.Track

/**
 * What the library screens render: the scan status plus the library's songs, albums and artists,
 * each already sorted the way the user chose.
 *
 * Extension point: filters would add fields here (for example a search query) and narrow
 * [tracks] / [albums] / [artists] in the view model; the screens keep rendering plain lists.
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
    val songSort: SortOrder<SongSortKey> = SortOrder(SongSortKey.Title),
    val albumSort: SortOrder<AlbumSortKey> = SortOrder(AlbumSortKey.Title),
    val artistSort: SortOrder<ArtistSortKey> = SortOrder(ArtistSortKey.Name),
    /** How artists were grouped and sorted; the fast-scroll letters must follow the same rules. */
    val artistRules: ArtistRules = ArtistRules.Default,
    /** True while scanning with nothing to show yet. */
    val isLoading: Boolean = false,
    /** True while scanning again with [tracks] (possibly from the cache) still on screen. */
    val isRefreshing: Boolean = false,
    /** Progress of the running scan, once the number of files is known. */
    val scanProgress: ScanProgress? = null,
    /** Human-readable error from the last scan, if it failed. */
    val errorMessage: String? = null,
)
