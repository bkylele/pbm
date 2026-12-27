package com.pbm.player.ui.library

import android.net.Uri
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.ui.Alignment
import androidx.compose.ui.draw.clip
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import com.pbm.player.R
import com.pbm.player.data.Album
import com.pbm.player.data.Artist
import com.pbm.player.data.FavoriteSongs
import com.pbm.player.data.MusicLibrary
import com.pbm.player.data.Track
import com.pbm.player.ui.components.Artwork
import com.pbm.player.ui.components.FastScrollbar
import com.pbm.player.ui.TrackActions
import com.pbm.player.ui.components.rememberFastScrollTarget
import com.pbm.player.ui.theme.PbmTheme

/**
 * One artist: their albums as a row of covers, their songs (album by album, oldest first), and the
 * songs of others that they are on, with Shuffle / Play for all of these. Long-press a song to
 * start selecting songs across the albums.
 *
 * [artist] is null while the library is still loading or if the artist is gone; see
 * [DetailScaffold].
 *
 * Extension points: more sections (singles, ...) are more items in the list.
 */
@Composable
fun ArtistScreen(
    artist: Artist?,
    loading: Boolean,
    currentTrackId: String?,
    onBack: () -> Unit,
    onAlbumClick: (Album) -> Unit,
    onTrackClick: (index: Int) -> Unit,
    onShufflePlay: () -> Unit,
    onPlayAll: () -> Unit,
    modifier: Modifier = Modifier,
    /** The library [artist] belongs to; its songs show their album's artwork from it. */
    library: MusicLibrary = MusicLibrary.EMPTY,
    contentPadding: PaddingValues = PaddingValues(),
    trackActions: TrackActions = TrackActions.None,
    onQueueArtist: (() -> Unit)? = null,
    favorites: FavoriteSongs = FavoriteSongs(),
) {
    val listState = rememberLazyListState()
    val selection = rememberDetailTrackSelection(artist?.tracks, loading)
    DetailScaffold(
        title = artist?.name.orEmpty(),
        loading = loading,
        onBack = onBack,
        selection = selection,
        onPlaySelected = trackActions.playSelected,
        onQueueSelected = trackActions.queueSelected,
        modifier = modifier,
        contentPadding = contentPadding,
        favorites = favorites,
        onSetFavorite = trackActions.setFavorite,
        content = artist?.let {
            {
                ArtistContent(
                    artist = artist,
                    library = library,
                    currentTrackId = currentTrackId,
                    onAlbumClick = onAlbumClick,
                    onTrackClick = onTrackClick,
                    onShufflePlay = onShufflePlay,
                    onPlayAll = onPlayAll,
                    contentPadding = contentPadding,
                    trackActions = trackActions,
                    onQueueArtist = onQueueArtist,
                    listState = listState,
                    selection = selection,
                    favorites = favorites,
                )
            }
        },
    )
}

@Composable
@OptIn(ExperimentalFoundationApi::class)
private fun ArtistContent(
    artist: Artist,
    library: MusicLibrary,
    currentTrackId: String?,
    onAlbumClick: (Album) -> Unit,
    onTrackClick: (Int) -> Unit,
    onShufflePlay: () -> Unit,
    onPlayAll: () -> Unit,
    contentPadding: PaddingValues,
    trackActions: TrackActions,
    onQueueArtist: (() -> Unit)?,
    listState: LazyListState,
    selection: DetailTrackSelection,
    favorites: FavoriteSongs,
) {
    val unknownAlbum = stringResource(R.string.library_unknown_album)
    // No letters here: the songs are in album order, not alphabetical.
    FastScrollbar(
        target = rememberFastScrollTarget(listState),
        modifier = Modifier.fillMaxSize(),
        contentPadding = contentPadding,
    ) {
        LazyColumn(state = listState, modifier = Modifier.fillMaxSize(), contentPadding = contentPadding) {
            item(key = "artist header", contentType = "artist header") {
                ArtistHeader(artist)
            }
            item(key = "counts", contentType = "counts") {
                Text(
                    artistCounts(artist),
                    style = MaterialTheme.typography.titleSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp),
                )
            }
            if (!selection.isActive) {
                stickyHeader(key = "buttons", contentType = "buttons") {
                    PlayButtons(
                        onShufflePlay = onShufflePlay,
                        onPlay = onPlayAll,
                        modifier = Modifier.fillMaxWidth().background(MaterialTheme.colorScheme.surface),
                    )
                }
                if (onQueueArtist != null) {
                    item(key = "queue_artist", contentType = "queue_artist") {
                        DetailQueueButton(R.string.artist_queue_artist, onQueueArtist)
                    }
                }
            }
            /** Songs of [Artist.tracks] from [first] on. */
            fun songs(tracks: List<Track>, first: Int, subtitle: @Composable (Track) -> String) =
                itemsIndexed(tracks, key = { _, t -> t.id }, contentType = { _, _ -> "track" }) { index, track ->
                    TrackRow(
                        track = track,
                        isCurrent = track.id == currentTrackId,
                        onClick = { if (selection.isActive) selection.toggle(track.id) else onTrackClick(first + index) },
                        onLongClick = { selection.toggle(track.id) },
                        onSwipe = { action -> trackActions.onSwipe(track, action) },
                        swipeLeftAction = trackActions.swipeLeft,
                        swipeRightAction = trackActions.swipeRight,
                        selected = track.id in selection.selectedIds,
                        selectionMode = selection.isActive,
                        isFavorite = track.id in favorites,
                        subtitle = subtitle(track),
                        // Each song shows its album's artwork, shared with the album covers above.
                        artwork = library.albumOf(track)?.artwork ?: track.artwork,
                        modifier = Modifier.animateItem(),
                    )
                }
            if (artist.albums.isNotEmpty()) {
                item(key = "albums title", contentType = "section") { SectionTitle(stringResource(R.string.artist_section_albums)) }
                item(key = "albums", contentType = "albums") {
                    LazyRow(contentPadding = PaddingValues(horizontal = 8.dp)) {
                        items(artist.albums, key = { it.id }) { album ->
                            AlbumCard(
                                album = album,
                                onClick = {
                                    selection.clear()
                                    onAlbumClick(album)
                                },
                                subtitle = album.year?.toString().orEmpty(),
                                modifier = Modifier.width(150.dp),
                            )
                        }
                    }
                }
                item(key = "songs title", contentType = "section") { SectionTitle(stringResource(R.string.artist_section_songs)) }
                songs(artist.tracks.dropLast(artist.appearances.size), first = 0) { it.album ?: unknownAlbum }
            }
            if (artist.appearances.isNotEmpty()) {
                item(key = "appearances title", contentType = "section") { SectionTitle(stringResource(R.string.artist_section_appearances)) }
                // Whose songs they are says more here than whose page it is.
                songs(artist.appearances, first = artist.tracks.size - artist.appearances.size) { defaultSubtitle(it) }
            }
        }
    }
}

/** The image source is selected by [Artist.artwork], so its selection policy can evolve in one place. */
@Composable
private fun ArtistHeader(artist: Artist) {
    Column(
        modifier = Modifier.fillMaxWidth().padding(horizontal = 24.dp, vertical = 12.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        artist.artwork?.let { artwork ->
            Artwork(
                model = artwork,
                modifier = Modifier.size(220.dp).clip(RoundedCornerShape(12.dp)),
                contentDescription = stringResource(R.string.player_artwork),
            )
        }
    }
}

@Composable
private fun SectionTitle(text: String) {
    Text(
        text,
        style = MaterialTheme.typography.titleLarge,
        modifier = Modifier.padding(start = 16.dp, end = 16.dp, top = 16.dp, bottom = 4.dp),
    )
}

@Preview(showBackground = true)
@Composable
private fun ArtistScreenPreview() {
    val tracks = listOf(
        Track("1", Uri.EMPTY, "Opening", "Sample Artist", "First Album", 200_000, year = 2001, path = "a/1.mp3"),
        Track("2", Uri.EMPTY, "Later", "Sample Artist", "Second Album", 245_000, year = 2008, path = "b/1.mp3"),
    )
    val library = MusicLibrary(tracks)
    PbmTheme {
        ArtistScreen(library.artists.first(), false, null, {}, {}, {}, {}, {}, library = library)
    }
}
