package com.pbm.player.data

import android.net.Uri

/**
 * A single playable audio file. This is the app-wide model shared by the data layer,
 * the playback layer and the UI.
 *
 * Extension point: add fields (genre, composer, rating, ...) here as features need them. Give
 * new fields default values so existing call sites keep compiling, and add them to the JSON
 * helpers (JsonFiles.kt) and MediaItems.kt so they survive the cache and the saved queue.
 */
data class Track(
    /** Stable unique id. Also used as the Media3 media id. */
    val id: String,
    /** content:// uri the player can open. */
    val uri: Uri,
    val title: String,
    val artist: String? = null,
    val album: String? = null,
    /** Duration in milliseconds, or 0 when unknown. */
    val durationMs: Long = 0L,
    /** The album's artist tag (often set on compilations); null when the file has none. */
    val albumArtist: String? = null,
    /** Position on its disc (the "3" of "3/12"), or null when untagged. */
    val trackNumber: Int? = null,
    /** Disc of a multi-disc album (the "1" of "1/2"), or null when untagged. */
    val discNumber: Int? = null,
    /** Release year, or null when untagged. */
    val year: Int? = null,
    /** Path inside the music folder, for example "Artist/Album/01 Song.mp3"; "" when unknown. */
    val path: String = "",
    /** When the song joined the library, in epoch milliseconds; 0 when unknown. */
    val dateAddedMs: Long = 0L,
    /** An image file that shows this song's album (for example the folder's cover.jpg), if any. */
    val artworkUri: Uri? = null,
    /** The `.lrc` file beside the song that holds its lyrics, if any. */
    val lyricsUri: Uri? = null,
    /**
     * The file's last-modified time (epoch ms) when its tags were read; 0 when unknown. With
     * [sizeBytes] it tells a rescan that the file is unchanged and its tags needn't be read
     * again. Scan bookkeeping only: not carried into the player's queue.
     */
    val modifiedMs: Long = 0L,
    /** The file's size in bytes when its tags were read; -1 when unknown. See [modifiedMs]. */
    val sizeBytes: Long = -1L,
) {
    /** Folder part of [path] ("Artist/Album" for "Artist/Album/01 Song.mp3"); "" at the top level. */
    val folder: String get() = path.substringBeforeLast('/', missingDelimiterValue = "")

    /**
     * The album's folder: [folder], or its parent when the song is in a "CD2"-style disc folder,
     * so the discs of one album group together.
     */
    val albumFolder: String
        get() = folder.takeUnless { FolderTrackSource.isDiscFolderName(it.substringAfterLast('/')) }
            ?: folder.substringBeforeLast('/', missingDelimiterValue = "")

    /** Which disc of its album: the tag, else a "CD2"-style folder's number, else 1. */
    val disc: Int
        get() = discNumber ?: FolderTrackSource.discFolderNumber(folder.substringAfterLast('/')) ?: 1

    /** Where this song's artwork comes from: the folder's image file, else the file's own tags. */
    val artwork: ArtworkSource
        get() = artworkUri?.let(ArtworkSource::ImageFile) ?: ArtworkSource.Embedded(uri, modifiedMs)
}
