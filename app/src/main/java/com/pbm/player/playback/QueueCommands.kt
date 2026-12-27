package com.pbm.player.playback

import android.os.Bundle
import androidx.media3.session.SessionCommand
import com.pbm.player.data.Track
import com.pbm.player.data.toJsonArray

/**
 * What the app can ask of the queue that a `MediaController` has no words for: [PlayerViewModel]
 * sends these, and [ManualQueue.run] does them. Only PBM itself may ([SessionCallback]).
 * Rows go by their occurrence id ([occurrenceId]), as an index can be out of date on arrival.
 */
internal object QueueCommands {
    /** Adds [TRACKS] as one block at the [FRONT] or end of the requests. */
    val add = command("ADD")

    /** Puts a copy of [ENTRY] (the current song), or [ENTRY] itself, at the [FRONT] or end of the requests. */
    val queueEntry = command("QUEUE_ENTRY")

    /** Gives [ENTRY] the place of [DESTINATION], both in [SECTION]. */
    val move = command("MOVE")

    /** Puts [ENTRY] from another section into [SECTION], before or [AFTER] [DESTINATION] (null: all of them). */
    val transfer = command("TRANSFER")

    /** Moves [ENTRIES] from anywhere to the end of the requests, in the order they are shown. */
    val moveToEnd = command("MOVE_TO_END")

    /** Removes [ENTRIES], from anywhere. */
    val remove = command("REMOVE")

    /** Removes all requests, and the history. */
    val clear = command("CLEAR")

    /** Plays [ENTRY], from anywhere. */
    val seek = command("SEEK")

    /**
     * What the Previous button does. `MediaController.seekToPrevious` does the same, but shows the
     * song before this one in the playlist until it hears where the player really went.
     */
    val previous = command("PREVIOUS")

    val all = listOf(add, queueEntry, move, transfer, moveToEnd, remove, clear, seek, previous)

    const val TRACKS = "tracks"
    const val FRONT = "front"
    const val ENTRY = "entry"
    const val ENTRIES = "entries"
    const val DESTINATION = "destination"
    const val SECTION = "section"
    const val AFTER = "after"

    fun addArgs(tracks: List<Track>, atFront: Boolean) = Bundle().apply {
        putString(TRACKS, tracks.toJsonArray().toString())
        putBoolean(FRONT, atFront)
    }

    private fun command(name: String) = SessionCommand("com.pbm.player.queue.$name", Bundle.EMPTY)
}
