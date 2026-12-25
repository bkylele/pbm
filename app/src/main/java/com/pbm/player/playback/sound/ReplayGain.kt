package com.pbm.player.playback.sound

import androidx.annotation.OptIn
import androidx.media3.common.Metadata
import androidx.media3.common.util.UnstableApi
import androidx.media3.extractor.metadata.id3.InternalFrame
import androidx.media3.extractor.metadata.id3.TextInformationFrame
import androidx.media3.extractor.metadata.vorbis.VorbisComment
import androidx.media3.extractor.mp3.Mp3InfoReplayGain
import kotlin.math.pow

/**
 * How much louder or quieter a song has to be played to be as loud as others, measured beforehand
 * by a tagging program and stored in the file. Gains are in decibels; a peak is the song's loudest
 * sample, where 1 is the loudest a file can hold.
 */
internal data class ReplayGain(
    val songDb: Float? = null,
    val songPeak: Float? = null,
    val albumDb: Float? = null,
    val albumPeak: Float? = null,
) {
    /**
     * What to multiply the song with. A song without the wanted value uses the other one, and is
     * left alone without either. A song is never made so loud that its peaks would be cut off;
     * without a known peak it isn't made louder at all.
     */
    fun factor(leveling: VolumeLeveling): Float {
        val (gainDb, peak) = when (leveling) {
            VolumeLeveling.Off -> return 1f
            VolumeLeveling.Song -> if (songDb != null) songDb to songPeak else albumDb to albumPeak
            VolumeLeveling.Album -> if (albumDb != null) albumDb to albumPeak else songDb to songPeak
        }
        if (gainDb == null) return 1f
        val loudest = if (peak != null && peak > 0f) maxOf(1f / peak, 0f) else 1f
        return minOf(10f.pow(gainDb / 20f), loudest)
    }
}

/** The ReplayGain among a file's tags, or null if it has none. */
@OptIn(UnstableApi::class)
internal fun Metadata.replayGain(): ReplayGain? {
    var tags = ReplayGain()
    var header = ReplayGain()
    for (index in 0 until length()) {
        when (val entry = get(index)) {
            is TextInformationFrame -> entry.description?.let { tags = tags.with(it, entry.values.first()) } // MP3
            is VorbisComment -> tags = tags.with(entry.key, entry.value) // FLAC, Ogg, Opus
            is InternalFrame -> tags = tags.with(entry.description, entry.text) // M4A
            is Mp3InfoReplayGain -> header = entry.toReplayGain()
        }
    }
    // The tags are usually newer than what the encoder wrote into the MP3 header.
    return listOf(tags, header).firstOrNull { it.songDb != null || it.albumDb != null }
}

private fun ReplayGain.with(name: String, value: String): ReplayGain = when (name.lowercase()) {
    "replaygain_track_gain" -> copy(songDb = value.number() ?: songDb)
    "replaygain_track_peak" -> copy(songPeak = value.number() ?: songPeak)
    "replaygain_album_gain" -> copy(albumDb = value.number() ?: albumDb)
    "replaygain_album_peak" -> copy(albumPeak = value.number() ?: albumPeak)
    // Opus: in 1/256 dB, and measured against a level 5 dB quieter than ReplayGain's.
    "r128_track_gain" -> copy(songDb = songDb ?: value.number()?.let { it / 256f + R128_OFFSET_DB })
    "r128_album_gain" -> copy(albumDb = albumDb ?: value.number()?.let { it / 256f + R128_OFFSET_DB })
    else -> this
}

/** The number at the start of a value such as "-6.48 dB" or "+1,2 dB". */
private fun String.number(): Float? = NUMBER.find(this)?.value?.replace(',', '.')?.toFloatOrNull()?.takeIf { it.isFinite() }

@OptIn(UnstableApi::class)
private fun Mp3InfoReplayGain.toReplayGain(): ReplayGain {
    fun gain(name: Int) = listOfNotNull(field1, field2).firstOrNull { it.name == name }?.gain
    val peak = peak.takeIf { it > 0f }
    return ReplayGain(gain(Mp3InfoReplayGain.GainField.NAME_RADIO), peak, gain(Mp3InfoReplayGain.GainField.NAME_AUDIOPHILE), peak)
}

private val NUMBER = Regex("""^\s*[+-]?\d+([.,]\d+)?""")
private const val R128_OFFSET_DB = 5f
