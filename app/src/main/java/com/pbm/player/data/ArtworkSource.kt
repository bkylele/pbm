package com.pbm.player.data

import android.net.Uri

/**
 * Where a picture of an album comes from. The UI hands these to the image loader (see
 * ui/components/Artwork.kt), which knows how to load each kind and caches the results by value.
 *
 * Extension point: new kinds (an online lookup, a user-chosen picture, ...) are new subclasses
 * plus a loader for them.
 */
sealed interface ArtworkSource {
    /** An image file, such as the cover.jpg next to an album's songs. */
    data class ImageFile(val uri: Uri) : ArtworkSource

    /**
     * The picture stored inside the tags of the audio file at [audioUri], if it has one.
     * [modifiedMs] is the file's last-modified time, or 0 when unknown: with it, a small copy of
     * the picture is kept on disk until the file changes.
     */
    data class Embedded(val audioUri: Uri, val modifiedMs: Long = 0L) : ArtworkSource
}
