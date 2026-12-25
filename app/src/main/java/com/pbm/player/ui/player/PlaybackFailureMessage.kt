package com.pbm.player.ui.player

import android.content.res.Resources
import com.pbm.player.R
import com.pbm.player.playback.PlaybackFailure
import com.pbm.player.playback.PlaybackProblem

/** What to tell the user: which song and why, or how many when several failed. */
internal fun PlaybackFailure.message(resources: Resources): String {
    val name = title ?: resources.getString(R.string.player_unknown_title)
    val reason = when (problem) {
        PlaybackProblem.Phone -> return resources.getString(R.string.playback_failed_phone)
        PlaybackProblem.Missing -> R.string.playback_problem_missing
        PlaybackProblem.Damaged -> R.string.playback_problem_damaged
        PlaybackProblem.Unsupported -> R.string.playback_problem_unsupported
    }
    if (songs == 1) return resources.getString(R.string.playback_failed_song, name, resources.getString(reason))
    val more = if (stopped) resources.getString(R.string.playback_failed_stopped) else resources.getString(R.string.playback_failed_last, name)
    return resources.getQuantityString(R.plurals.playback_failed_songs, songs, songs, more)
}
