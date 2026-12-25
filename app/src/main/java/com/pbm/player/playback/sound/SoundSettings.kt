package com.pbm.player.playback.sound

/** How music sounds, as chosen in the settings. */
data class SoundSettings(
    /** How long a song's end and the next one's start overlap, up to [MAX_CROSSFADE_SECONDS]. 0 turns it off. */
    val crossfadeSeconds: Int = 0,
    val leveling: VolumeLeveling = VolumeLeveling.Off,
    val equalizer: EqualizerSettings = EqualizerSettings(),
) {
    companion object {
        const val MAX_CROSSFADE_SECONDS = 12
    }
}

/** Which of a file's ReplayGain values evens out its volume. */
enum class VolumeLeveling {
    Off,

    /** Every song is equally loud. */
    Song,

    /** Every album is equally loud; its quiet songs stay quieter than its loud ones. */
    Album,
}

/**
 * What the playback service tells the sound code. Written on the main thread and read on the
 * playback thread, so each value is replaced as a whole.
 */
internal class SoundControls(@Volatile var settings: SoundSettings = SoundSettings()) {
    /** The crossfade at the end of the current song, or null if there is none. */
    @Volatile var plan: CrossfadePlan? = null
}
