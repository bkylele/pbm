package com.pbm.player.playback.sound

import com.pbm.player.data.FolderTrackSource
import com.pbm.player.data.Track
import com.pbm.player.data.albumKey

/**
 * What happens when the song with the id [fromUid] ends. There is a plan for every song while
 * crossfading is on, so that "no crossfade here" can be told from "not decided yet".
 */
internal data class CrossfadePlan(
    /** The current song's place in the player's playlist. */
    val fromUid: Any,
    /** How long that song is, in microseconds. */
    val durationUs: Long = 0,
    /** The song to blend into, or null if the next one follows without a crossfade. */
    val toUid: Any? = null,
    val fadeUs: Long = 0,
)

/**
 * How long the end of one song and the start of the next overlap, in milliseconds, or 0 for no
 * crossfade. Neither song gives away more than half of itself.
 */
internal fun crossfadeMs(seconds: Int, fromDurationMs: Long, toDurationMs: Long): Long {
    val fadeMs = minOf(seconds * 1_000L, fromDurationMs / 2, toDurationMs / 2)
    return if (fadeMs >= MIN_CROSSFADE_MS) fadeMs else 0
}

/**
 * Whether [next] comes right after [this] on their album. Such songs may run into each other, so
 * they are played one after the other without a crossfade.
 *
 * Without track numbers only [inPlaylistOrder] tells that they belong together: songs of an album
 * that shuffle happened to put next to each other don't.
 */
internal fun Track.isFollowedOnAlbumBy(next: Track, inPlaylistOrder: Boolean): Boolean {
    if (album.isNullOrBlank() || albumKey(this) != albumKey(next)) return false
    val number = trackNumber
    val nextNumber = next.trackNumber
    return if (number != null && nextNumber != null) {
        if (disc == next.disc) nextNumber == number + 1 else next.disc == disc + 1 && nextNumber == 1
    } else {
        inPlaylistOrder && disc <= next.disc && FolderTrackSource.PATH_ORDER.compare(path, next.path) < 0
    }
}

/** Shorter overlaps sound like a mistake. */
internal const val MIN_CROSSFADE_MS = 500L
