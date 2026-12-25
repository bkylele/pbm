package com.pbm.player.ui.library

import android.net.Uri
import androidx.compose.foundation.clickable
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import com.pbm.player.R
import com.pbm.player.data.Album
import com.pbm.player.data.FavoriteSongs
import com.pbm.player.data.MusicLibrary
import com.pbm.player.data.Track
import com.pbm.player.ui.components.Artwork
import com.pbm.player.ui.components.FastScrollbar
import com.pbm.player.ui.components.FavoriteButton
import com.pbm.player.ui.components.rememberFastScrollTarget
import com.pbm.player.ui.theme.PbmTheme
import com.pbm.player.ui.player.PlayerGestureAction

/**
 * One album: its cover, title, artist and year, Shuffle / Play, and every song of the album
 * that is in the library, numbered, split by disc when there are several. Long-press a song to
 * start selecting songs in album order.
 *
 * [album] is null while the library is still loading or if the album is gone; see
 * [DetailScaffold]. [onArtistClick] is null when the album's artist has no page (e.g. "Various
 * artists").
 */
@Composable
fun AlbumScreen(
    album: Album?,
    loading: Boolean,
    currentTrackId: String?,
    onBack: () -> Unit,
    onTrackClick: (index: Int) -> Unit,
    onShufflePlay: () -> Unit,
    onPlayAll: () -> Unit,
    modifier: Modifier = Modifier,
    onArtistClick: (() -> Unit)? = null,
    contentPadding: PaddingValues = PaddingValues(),
    onTrackSwipe: (Track, PlayerGestureAction) -> Unit = { _, _ -> },
    trackSwipeLeftAction: PlayerGestureAction = PlayerGestureAction.QueueBack,
    trackSwipeRightAction: PlayerGestureAction = PlayerGestureAction.QueueFront,
    onQueueAlbum: (() -> Unit)? = null,
    onPlaySelected: (List<Track>) -> Unit = {},
    onQueueSelected: (List<Track>) -> Unit = {},
    favorites: FavoriteSongs = FavoriteSongs(),
    onSetFavorite: (List<Track>, Boolean) -> Unit = { _, _ -> },
) {
    val listState = rememberLazyListState()
    val selection = rememberDetailTrackSelection(album?.tracks, loading)
    DetailScaffold(
        title = "",
        loading = loading,
        onBack = onBack,
        selection = selection,
        onPlaySelected = onPlaySelected,
        onQueueSelected = onQueueSelected,
        modifier = modifier,
        contentPadding = contentPadding,
        favorites = favorites,
        onSetFavorite = onSetFavorite,
        actions = {
            if (album != null) {
                // Hearts every song of the album; once all of them are, takes them all off.
                val allFavorites = remember(album, favorites) { favorites.containsAll(album.tracks) }
                FavoriteButton(allFavorites, { onSetFavorite(album.tracks, !allFavorites) }, subject = album.id)
            }
        },
        content = album?.let {
            {
                AlbumContent(
                    album = album,
                    currentTrackId = currentTrackId,
                    onTrackClick = onTrackClick,
                    onShufflePlay = onShufflePlay,
                    onPlayAll = onPlayAll,
                    onArtistClick = onArtistClick,
                    contentPadding = contentPadding,
                    onTrackSwipe = onTrackSwipe,
                    trackSwipeLeftAction = trackSwipeLeftAction,
                    trackSwipeRightAction = trackSwipeRightAction,
                    onQueueAlbum = onQueueAlbum,
                    listState = listState,
                    selection = selection,
                    favorites = favorites,
                )
            }
        },
    )
}

/** A row of the album's song list: a disc heading or a song (with its index in the album). */
private sealed interface AlbumRow {
    data class Disc(val number: Int) : AlbumRow
    data class Song(val index: Int, val track: Track) : AlbumRow
}

@Composable
@OptIn(ExperimentalFoundationApi::class)
private fun AlbumContent(
    album: Album,
    currentTrackId: String?,
    onTrackClick: (Int) -> Unit,
    onShufflePlay: () -> Unit,
    onPlayAll: () -> Unit,
    onArtistClick: (() -> Unit)?,
    contentPadding: PaddingValues,
    onTrackSwipe: (Track, PlayerGestureAction) -> Unit,
    trackSwipeLeftAction: PlayerGestureAction,
    trackSwipeRightAction: PlayerGestureAction,
    onQueueAlbum: (() -> Unit)?,
    listState: LazyListState,
    selection: DetailTrackSelection,
    favorites: FavoriteSongs,
) {
    val rows = remember(album) { albumRows(album) }
    val unknownArtist = stringResource(R.string.library_unknown_artist)
    // No letters here: the songs are in album order, not alphabetical.
    FastScrollbar(
        target = rememberFastScrollTarget(listState),
        modifier = Modifier.fillMaxSize(),
        contentPadding = contentPadding,
    ) {
        LazyColumn(state = listState, modifier = Modifier.fillMaxSize(), contentPadding = contentPadding) {
            item(key = "header", contentType = "header") {
                AlbumHeader(album, onArtistClick?.let { openArtist ->
                    {
                        selection.clear()
                        openArtist()
                    }
                })
            }
            if (!selection.isActive) {
                stickyHeader(key = "buttons", contentType = "buttons") {
                    PlayButtons(
                        onShufflePlay = onShufflePlay,
                        onPlay = onPlayAll,
                        modifier = Modifier.fillMaxWidth().background(MaterialTheme.colorScheme.surface),
                    )
                }
                if (onQueueAlbum != null) {
                    item(key = "queue_album", contentType = "queue_album") {
                        DetailQueueButton(R.string.album_add_to_queue, onQueueAlbum)
                    }
                }
            }
            items(
                rows,
                key = { row -> if (row is AlbumRow.Song) row.track.id else "disc ${(row as AlbumRow.Disc).number}" },
                contentType = { it::class },
            ) { row ->
                when (row) {
                    is AlbumRow.Disc -> Text(
                        stringResource(R.string.album_disc, row.number),
                        style = MaterialTheme.typography.titleSmall,
                        color = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.padding(start = 16.dp, top = 16.dp, bottom = 4.dp),
                    )
                    is AlbumRow.Song -> TrackRow(
                        track = row.track,
                        isCurrent = row.track.id == currentTrackId,
                        onClick = { if (selection.isActive) selection.toggle(row.track.id) else onTrackClick(row.index) },
                        onLongClick = { selection.toggle(row.track.id) },
                        onSwipe = { action -> onTrackSwipe(row.track, action) },
                        swipeLeftAction = trackSwipeLeftAction,
                        swipeRightAction = trackSwipeRightAction,
                        selected = row.track.id in selection.selectedIds,
                        selectionMode = selection.isActive,
                        isFavorite = row.track.id in favorites,
                        subtitle = row.track.artist ?: unknownArtist,
                        leadingContent = { TrackNumber(row.track.trackNumber) },
                        modifier = Modifier.animateItem(),
                    )
                }
            }
        }
    }
}

/** Songs in album order, with "Disc n" headings when the album has more than one disc. */
private fun albumRows(album: Album): List<AlbumRow> {
    val discs = album.tracks.map { it.disc }
    val multiDisc = discs.distinct().size > 1
    return buildList {
        album.tracks.forEachIndexed { index, track ->
            if (multiDisc && (index == 0 || discs[index] != discs[index - 1])) add(AlbumRow.Disc(discs[index]))
            add(AlbumRow.Song(index, track))
        }
    }
}

@Composable
private fun TrackNumber(number: Int?) {
    Text(
        text = number?.toString() ?: "–",
        style = MaterialTheme.typography.titleMedium,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        textAlign = TextAlign.Center,
        modifier = Modifier.width(32.dp),
    )
}

@Composable
private fun AlbumHeader(album: Album, onArtistClick: (() -> Unit)?) {
    Column(
        modifier = Modifier.fillMaxWidth().padding(horizontal = 24.dp, vertical = 8.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        Artwork(
            model = album.artwork,
            modifier = Modifier.padding(bottom = 12.dp).size(240.dp).clip(RoundedCornerShape(12.dp)),
            contentDescription = stringResource(R.string.player_artwork),
        )
        Text(albumTitle(album), style = MaterialTheme.typography.headlineSmall, textAlign = TextAlign.Center)
        Text(
            albumArtist(album),
            style = MaterialTheme.typography.titleMedium,
            color = if (onArtistClick != null) MaterialTheme.colorScheme.primary else Color.Unspecified,
            textAlign = TextAlign.Center,
            modifier = if (onArtistClick != null) Modifier.clickable(onClick = onArtistClick) else Modifier,
        )
        Text(
            listOfNotNull(
                album.year?.toString(),
                pluralStringResource(R.plurals.library_song_count, album.tracks.size, album.tracks.size),
                totalDuration(album.tracks).ifEmpty { null },
            ).joinToString(" · "),
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            textAlign = TextAlign.Center,
        )
    }
}

@Preview(showBackground = true)
@Composable
private fun AlbumScreenPreview() {
    val tracks = listOf(
        Track("1", Uri.EMPTY, "Opening", "Sample Artist", "Sample Album", 200_000, trackNumber = 1, discNumber = 1, year = 2004),
        Track("2", Uri.EMPTY, "Middle", "Sample Artist", "Sample Album", 245_000, trackNumber = 2, discNumber = 1, year = 2004),
        Track("3", Uri.EMPTY, "Encore", "Sample Artist", "Sample Album", 180_000, trackNumber = 1, discNumber = 2, year = 2004),
    )
    PbmTheme {
        AlbumScreen(MusicLibrary(tracks).albums.first(), false, "2", {}, {}, {}, {}, onArtistClick = {})
    }
}
