package com.pbm.player.data

import android.net.Uri

/**
 * A single playable audio file. This is the app-wide model shared by the data layer,
 * the playback layer and the UI.
 *
 * Extension point: add fields (track number, year, genre, artwork uri, ...) here as features
 * need them. Give new fields default values so existing call sites keep compiling.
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
)
