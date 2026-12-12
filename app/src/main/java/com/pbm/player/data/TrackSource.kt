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
     */
    suspend fun loadTracks(): List<Track>
}
