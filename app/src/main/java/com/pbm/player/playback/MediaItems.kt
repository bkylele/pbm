package com.pbm.player.playback

import android.net.Uri
import android.os.Bundle
import androidx.annotation.OptIn
import androidx.media3.common.MediaItem
import androidx.media3.common.MediaMetadata
import androidx.media3.common.util.UnstableApi
import com.pbm.player.data.ArtworkSource
import com.pbm.player.data.Track
import java.util.UUID

/** Builds the Media3 item for a [Track]; the media id round-trips back as [PlayerUiState.currentTrackId]. */
@OptIn(UnstableApi::class)
fun Track.toMediaItem(entryId: String? = null, contextEntryId: String? = null): MediaItem {
    val playbackId = UUID.randomUUID().toString()
    return MediaItem.Builder()
        .setMediaId(id)
        .setUri(uri)
        // Keep cached bytes tied to this playlist occurrence, even if a later scan or restore
        // selects a different version of the same file URI.
        .setCustomCacheKey(playbackId.takeIf { uri.scheme == "content" || uri.scheme == "file" })
        .setRequestMetadata(requestMetadata(uri.takeIf { entryId != null }))
        .setMediaMetadata(
            MediaMetadata.Builder()
                .setTitle(title)
                .setArtist(artist)
                .setAlbumTitle(album)
                .setDurationMs(durationMs.takeIf { it > 0 })
                .setAlbumArtist(albumArtist)
                .setTrackNumber(trackNumber)
                .setDiscNumber(discNumber)
                .setRecordingYear(year)
                // Wins over the picture ExoPlayer extracts from the file: folder covers are intended.
                .setArtworkUri(artworkUri)
                .setExtras(extras(entryId, contextEntryId ?: "context:$playbackId"))
                .build(),
        )
        .build()
}

/** A manual queue occurrence keeps its ID across edits, shuffle and service restarts. */
internal val MediaItem.queueEntryId: String? get() = mediaMetadata.extras?.getString(EXTRA_QUEUE_ENTRY)
internal val MediaItem.contextEntryId: String? get() = mediaMetadata.extras?.getString(EXTRA_CONTEXT_ENTRY)

/** Retag an existing source without discarding its cache key or media configuration. */
internal fun MediaItem.withOccurrenceId(id: String, manual: Boolean): MediaItem = buildUpon()
    .setRequestMetadata(requestMetadata(localConfiguration?.uri.takeIf { manual }))
    .setMediaMetadata(mediaMetadata.buildUpon().setExtras(Bundle(mediaMetadata.extras ?: Bundle.EMPTY).apply {
        remove(if (manual) EXTRA_CONTEXT_ENTRY else EXTRA_QUEUE_ENTRY)
        putString(if (manual) EXTRA_QUEUE_ENTRY else EXTRA_CONTEXT_ENTRY, id)
    }).build())
    .build()

// Media3 compares the request URI when publishing timeline edits. Metadata extras alone
// compare equal, so moving a request into the playlist at the same index could go unnoticed.
private fun requestMetadata(uri: Uri?): MediaItem.RequestMetadata =
    MediaItem.RequestMetadata.Builder().setMediaUri(uri).build()

/** Carries the reset with the selected item through Media3's playlist command. */
internal fun MediaItem.withQueueClearRequest(): MediaItem = buildUpon()
    .setRequestMetadata(MediaItem.RequestMetadata.Builder()
        .setExtras(Bundle().apply { putBoolean(EXTRA_QUEUE_CLEAR_REQUEST, true) })
        .build())
    .build()

internal fun MediaItem.withoutQueueClearRequest(): MediaItem =
    buildUpon().setRequestMetadata(MediaItem.RequestMetadata.EMPTY).build()

internal val MediaItem.requestsQueueClear: Boolean
    get() = requestMetadata.extras?.getBoolean(EXTRA_QUEUE_CLEAR_REQUEST) == true

/** An occurrence, even when two songs have the same media ID. Untagged external items use a guarded index. */
internal fun MediaItem.occurrenceId(index: Int): String =
    queueEntryId ?: contextEntryId ?: "external:$index:$mediaId"

internal fun MediaItem.toQueueEntry(index: Int) = QueueEntry(
    entryId = occurrenceId(index),
    trackId = mediaId,
    title = mediaMetadata.title?.toString().orEmpty(),
    artist = mediaMetadata.artist?.toString(),
    artwork = artworkSource(),
)

internal fun MediaItem.artworkSource(): ArtworkSource? =
    mediaMetadata.artworkUri?.let(ArtworkSource::ImageFile)
        ?: localConfiguration?.uri?.let(ArtworkSource::Embedded)

private fun Track.extras(entryId: String?, contextEntryId: String): Bundle {
    return Bundle().apply {
        if (entryId != null) {
            putString(EXTRA_QUEUE_ENTRY, entryId)
        } else {
            putString(EXTRA_CONTEXT_ENTRY, contextEntryId)
        }
        if (path.isNotEmpty()) putString(EXTRA_PATH, path)
        if (dateAddedMs != 0L) putLong(EXTRA_DATE_ADDED_MS, dateAddedMs)
    }
}

private const val EXTRA_QUEUE_ENTRY = "com.pbm.player.queueEntry"
private const val EXTRA_CONTEXT_ENTRY = "com.pbm.player.contextEntry"
private const val EXTRA_QUEUE_CLEAR_REQUEST = "com.pbm.player.clearQueueOnReplacement"
private const val EXTRA_PATH = "path"
private const val EXTRA_DATE_ADDED_MS = "dateAddedMs"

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
        albumArtist = mediaMetadata.albumArtist?.toString(),
        trackNumber = mediaMetadata.trackNumber,
        discNumber = mediaMetadata.discNumber,
        year = mediaMetadata.recordingYear,
        path = mediaMetadata.extras?.getString(EXTRA_PATH).orEmpty(),
        dateAddedMs = mediaMetadata.extras?.getLong(EXTRA_DATE_ADDED_MS) ?: 0L,
        artworkUri = mediaMetadata.artworkUri,
    )
}
