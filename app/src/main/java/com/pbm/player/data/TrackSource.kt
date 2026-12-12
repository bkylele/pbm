package com.pbm.player.data

/**
 * Something that produces a list of playable [Track]s.
 *
 * The app currently ships one implementation, [FolderTrackSource], which scans a folder the user
 * picked. Extension point: other sources (MediaStore, playlists, network, ...) implement this
 * interface and can be swapped in without touching the UI or the playback layer.
 */
interface TrackSource {
    /**
     * Loads every track this source provides, in a stable order.
     * Implementations must be main-safe: do blocking work on a background dispatcher.
     *
     * @param previous what the last load returned (for example from the cache), so work for
     *   tracks that haven't changed since can be skipped; empty when there was none.
     * @param onProgress optionally reports how far a slow load has come; may be called from any
     *   thread. Counts only the tracks that need slow work.
     */
    suspend fun loadTracks(
        previous: List<Track> = emptyList(),
        onProgress: (ScanProgress) -> Unit = {},
    ): List<Track>

    /** Name to show for this source (for example the folder's name), or null if unknown. */
    suspend fun name(): String? = null
}

/** [done] of [total] tracks have been read so far. */
data class ScanProgress(val done: Int, val total: Int)
