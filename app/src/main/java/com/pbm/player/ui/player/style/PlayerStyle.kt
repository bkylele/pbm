package com.pbm.player.ui.player.style

import androidx.annotation.StringRes
import com.pbm.player.R

/**
 * How Now Playing looks and moves. The defaults are the plain player; the user picks others under
 * Settings → Appearance → Player style. Saved by name (see `SettingsPreferences`), so an option
 * can be removed, and options can be reordered, without breaking anyone's settings.
 *
 * Extension point: a new option is a new enum entry plus the function that draws it:
 * [SkipAnimation.pose], `StyledCover`, `drawSeekTrack` or `PlayerBackdrop`.
 */
data class PlayerStyle(
    val cover: CoverShape = CoverShape.Rounded,
    val skip: SkipAnimation = SkipAnimation.Slide,
    val seekBar: SeekBarStyle = SeekBarStyle.Standard,
    val background: PlayerBackground = PlayerBackground.Gradient,
) {
    companion object {
        val Default = PlayerStyle()
    }
}

/** What the album cover is shown as (see `StyledCover`). */
enum class CoverShape(
    @param:StringRes val label: Int,
    /** Drawn differently from frame to frame while music plays: it spins, or its edge moves. */
    val animated: Boolean = false,
    /** Round, so the jukebox can roll it. */
    val round: Boolean = false,
) {
    Rounded(R.string.cover_rounded),
    Square(R.string.cover_square),
    Circle(R.string.cover_circle, round = true),
    Vinyl(R.string.cover_vinyl, animated = true, round = true),
    Sleeve(R.string.cover_sleeve, animated = true),
    CompactDisc(R.string.cover_cd, animated = true, round = true),
    Cassette(R.string.cover_cassette, animated = true),
    WavySquare(R.string.cover_wavy_square, animated = true),
    Cookie(R.string.cover_cookie, animated = true, round = true),
    Morphing(R.string.cover_morphing, animated = true, round = true),
}

/** The seek bar's track (see `drawSeekTrack`). */
enum class SeekBarStyle(@param:StringRes val label: Int) {
    Standard(R.string.seek_standard),
    Squiggle(R.string.seek_squiggle),
    Waveform(R.string.seek_waveform),
    Slim(R.string.seek_slim),
    Dots(R.string.seek_dots),
    Liquid(R.string.seek_liquid),
    GuitarString(R.string.seek_string),
}

/** What is behind the player (see `PlayerBackdrop`). */
enum class PlayerBackground(@param:StringRes val label: Int) {
    Gradient(R.string.background_gradient),
    BlurredCover(R.string.background_blur),
    Aurora(R.string.background_aurora),
    Plain(R.string.background_plain),
}
