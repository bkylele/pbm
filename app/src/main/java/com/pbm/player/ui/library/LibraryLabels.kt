package com.pbm.player.ui.library

import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import com.pbm.player.R
import com.pbm.player.data.Album
import com.pbm.player.data.AlbumSortKey
import com.pbm.player.data.Artist
import com.pbm.player.data.ArtistSortKey
import com.pbm.player.data.FavoriteSongs
import com.pbm.player.data.FavoriteSortKey
import com.pbm.player.data.SongSortKey
import com.pbm.player.data.Track
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.time.format.FormatStyle

// Display text for library items, in one place so every screen names things the same way.

/** The album's title, or "Unknown album". */
@Composable
fun albumTitle(album: Album): String = album.title ?: stringResource(R.string.library_unknown_album)

/** The album's artist, "Various artists" for compilations, or "Unknown artist". */
@Composable
fun albumArtist(album: Album): String = album.artist ?: stringResource(
    if (album.hasVariousArtists) R.string.library_various_artists else R.string.library_unknown_artist,
)

/** The artist's name, or "Unknown artist". */
@Composable
fun artistName(artist: Artist): String = artist.name ?: stringResource(R.string.library_unknown_artist)

/** "3 albums · 27 songs". */
@Composable
fun artistCounts(artist: Artist): String = listOf(
    pluralStringResource(R.plurals.library_album_count, artist.albums.size, artist.albums.size),
    pluralStringResource(R.plurals.library_song_count, artist.tracks.size, artist.tracks.size),
).joinToString(" · ")

/** Total length of [tracks]: "48 min" or "1 h 12 min". Empty when no duration is known. */
@Composable
fun totalDuration(tracks: List<Track>): String {
    val minutes = (tracks.sumOf { it.durationMs } / 60_000).toInt()
    return when {
        minutes <= 0 -> ""
        minutes < 60 -> stringResource(R.string.duration_minutes, minutes)
        else -> stringResource(R.string.duration_hours_minutes, minutes / 60, minutes % 60)
    }
}

@Composable
fun sortLabel(key: SongSortKey): String = stringResource(
    when (key) {
        SongSortKey.Title -> R.string.sort_title
        SongSortKey.Album -> R.string.sort_album
        SongSortKey.Artist -> R.string.sort_artist
        SongSortKey.DateAdded -> R.string.sort_date_added
        SongSortKey.Year -> R.string.sort_year
    },
)

@Composable
fun sortLabel(key: FavoriteSortKey): String = key.songKey?.let { sortLabel(it) } ?: stringResource(R.string.sort_date_hearted)

@Composable
fun sortLabel(key: AlbumSortKey): String = stringResource(
    when (key) {
        AlbumSortKey.Title -> R.string.sort_name
        AlbumSortKey.Artist -> R.string.sort_artist
        AlbumSortKey.DateAdded -> R.string.sort_date_added
        AlbumSortKey.Year -> R.string.sort_year
    },
)

@Composable
fun sortLabel(key: ArtistSortKey): String = stringResource(
    when (key) {
        ArtistSortKey.Name -> R.string.sort_name
        ArtistSortKey.SongCount -> R.string.sort_song_count
        ArtistSortKey.AlbumCount -> R.string.sort_album_count
    },
)

/** Text for the proportional scrollbar. A null formatter calls for the alphabet index. */
@Composable
internal fun scrollPreview(key: SongSortKey): ((Track) -> String)? = when (key) {
    SongSortKey.Title, SongSortKey.Album, SongSortKey.Artist -> null
    SongSortKey.Year -> yearScrollPreview(Track::year)
    SongSortKey.DateAdded -> dateAddedScrollPreview(Track::dateAddedMs)
}

@Composable
internal fun scrollPreview(key: FavoriteSortKey, favorites: FavoriteSongs): ((Track) -> String)? =
    if (key.songKey != null) scrollPreview(key.songKey) else dateAddedScrollPreview { favorites.addedMs(it.id) }

@Composable
internal fun scrollPreview(key: AlbumSortKey): ((Album) -> String)? = when (key) {
    AlbumSortKey.Title, AlbumSortKey.Artist -> null
    AlbumSortKey.Year -> yearScrollPreview(Album::year)
    AlbumSortKey.DateAdded -> dateAddedScrollPreview(Album::dateAddedMs)
}

@Composable
internal fun scrollPreview(key: ArtistSortKey): ((Artist) -> String)? {
    val resources = LocalResources.current
    return when (key) {
        ArtistSortKey.Name -> null
        ArtistSortKey.SongCount -> { artist ->
            val count = artist.tracks.size
            resources.getQuantityString(R.plurals.library_song_count, count, count)
        }
        ArtistSortKey.AlbumCount -> { artist ->
            val count = artist.albums.size
            resources.getQuantityString(R.plurals.library_album_count, count, count)
        }
    }
}

@Composable
private fun <T> yearScrollPreview(year: (T) -> Int?): (T) -> String {
    val unknown = stringResource(R.string.library_unknown_year)
    return { year(it)?.toString() ?: unknown }
}

@Composable
private fun <T> dateAddedScrollPreview(dateAddedMs: (T) -> Long): (T) -> String {
    val locale = LocalResources.current.configuration.locales[0]
    val timeZone = ZoneId.systemDefault()
    val formatter = remember(locale, timeZone) {
        DateTimeFormatter.ofLocalizedDate(FormatStyle.MEDIUM).withLocale(locale).withZone(timeZone)
    }
    val unknown = stringResource(R.string.library_unknown_date)
    return { item ->
        val date = dateAddedMs(item)
        if (date == 0L) unknown else formatter.format(Instant.ofEpochMilli(date))
    }
}
