package com.pbm.player.ui.player

/**
 * Which optional player buttons are shown. Gestures do the same jobs (swipe Now Playing down or
 * use Back to close it; tap its artwork to play or pause and swipe it to skip; swipe the mini
 * player to skip), so these start hidden, except the heart, which shows whether the song is a favorite. While hidden, screen readers still offer them as named
 * actions (on the Now Playing title, and "Next track" on the mini player), so nothing becomes
 * unreachable.
 *
 * Extension point: plain values, so each can become a user setting; pass a different value to
 * `MusicApp`'s `playerButtons`.
 */
data class PlayerButtons(
    /** The down arrow at the top left of Now Playing that closes it. */
    val nowPlayingClose: Boolean = false,
    /** The skip-to-next button at the end of the mini player. */
    val miniPlayerSkipNext: Boolean = false,
    /** Now Playing's big play/pause button (tapping the artwork does the same). */
    val nowPlayingPlayPause: Boolean = false,
    /** Now Playing's previous-track button (swiping the artwork right does the same). */
    val nowPlayingSkipPrevious: Boolean = false,
    /** Now Playing's next-track button (swiping the artwork left does the same). */
    val nowPlayingSkipNext: Boolean = false,
    /** The heart beside Now Playing's title. */
    val nowPlayingFavorite: Boolean = true,
) {
    companion object {
        val Default = PlayerButtons()

        /** Every optional button shown. */
        val All = PlayerButtons(
            nowPlayingClose = true,
            miniPlayerSkipNext = true,
            nowPlayingPlayPause = true,
            nowPlayingSkipPrevious = true,
            nowPlayingSkipNext = true,
        )
    }
}
