package com.pbm.player.ui.player

/**
 * Which optional player buttons are shown. Gestures do the same jobs (swipe Now Playing down or
 * use Back to close it; swipe the mini player to skip), so these start hidden. While hidden, screen
 * readers still offer them as named actions ("Collapse player" on the Now Playing title, "Next
 * track" on the mini player), so nothing becomes unreachable.
 *
 * Extension point: plain values, so each can become a user setting; pass a different value to
 * `MusicApp`'s `playerButtons`.
 */
data class PlayerButtons(
    /** The down arrow at the top left of Now Playing that closes it. */
    val nowPlayingClose: Boolean = false,
    /** The skip-to-next button at the end of the mini player. */
    val miniPlayerSkipNext: Boolean = false,
) {
    companion object {
        val Default = PlayerButtons()
    }
}
