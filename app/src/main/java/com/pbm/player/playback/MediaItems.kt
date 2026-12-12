package com.pbm.player.playback

import androidx.media3.common.MediaItem
import androidx.media3.common.MediaMetadata
import com.pbm.player.data.Track

/** Builds the Media3 item for a [Track]; the media id round-trips back as [PlayerUiState.currentTrackId]. */
fun Track.toMediaItem(): MediaItem =
    MediaItem.Builder()
        .setMediaId(id)
        .setUri(uri)
        .setMediaMetadata(
            MediaMetadata.Builder()
                .setTitle(title)
                .setArtist(artist)
                .setAlbumTitle(album)
                .setDurationMs(durationMs.takeIf { it > 0 })
                .build(),
        )
        .build()

/** The [Track] a media item was built from, or null if it has no playable uri. */
fun MediaItem.toTrack(): Track? {
    val uri = localConfiguration?.uri ?: return null
    return Track(
        id = mediaId,
        uri = uri,
        title = mediaMetadata.title?.toString().orEmpty(),
        artist = mediaMetadata.artist?.toString(),
        album = mediaMetadata.albumTitle?.toString(),
        durationMs = mediaMetadata.durationMs ?: 0L,
    )
}
