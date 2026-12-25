package com.pbm.player.playback.sound

import androidx.annotation.OptIn
import androidx.media3.common.Metadata
import androidx.media3.common.util.UnstableApi
import androidx.media3.extractor.metadata.id3.InternalFrame
import androidx.media3.extractor.metadata.id3.TextInformationFrame
import androidx.media3.extractor.metadata.vorbis.VorbisComment
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@OptIn(UnstableApi::class)
@RunWith(RobolectricTestRunner::class)
class ReplayGainTest {
    private fun mp3(name: String, value: String) = TextInformationFrame("TXXX", name, listOf(value))

    @Test
    fun readsTheTagsOfEveryKindOfFile() {
        val expected = ReplayGain(songDb = -6.5f, songPeak = 0.98f, albumDb = -7.25f, albumPeak = 1.02f)
        val tags = listOf(
            "replaygain_track_gain" to "-6.50 dB", "REPLAYGAIN_TRACK_PEAK" to "0.980000",
            "replaygain_album_gain" to "-7.25 dB", "REPLAYGAIN_ALBUM_PEAK" to " 1.02",
        )
        assertEquals(expected, Metadata(tags.map { (name, value) -> mp3(name, value) }).replayGain())
        assertEquals(expected, Metadata(tags.map { (name, value) -> VorbisComment(name, value) }).replayGain())
        assertEquals(expected, Metadata(tags.map { (name, value) -> InternalFrame("com.apple.iTunes", name, value) }).replayGain())
    }

    @Test
    fun readsOpusGainsWhichAreMeasuredAgainstAQuieterLevel() {
        val gain = Metadata(VorbisComment("R128_TRACK_GAIN", "-1280"), VorbisComment("R128_ALBUM_GAIN", "256")).replayGain()
        assertEquals(ReplayGain(songDb = 0f, albumDb = 6f), gain)
    }

    @Test
    fun ignoresWhatIsNotAGain() {
        assertNull(Metadata().replayGain())
        assertNull(Metadata(mp3("replaygain_track_gain", "loud"), mp3("mood", "-3 dB")).replayGain())
        assertNull("a peak alone says nothing", Metadata(mp3("replaygain_track_peak", "0.5")).replayGain())
    }

    @Test
    fun readsNumbersAsTheyAreWritten() {
        fun gain(text: String) = Metadata(mp3("replaygain_track_gain", text)).replayGain()?.songDb
        assertEquals(1.2f, gain("+1,2 dB"))
        assertEquals(-3f, gain("-3dB"))
    }

    @Test
    fun eachModeUsesItsOwnGainAndTheOtherOneInstead() {
        val both = ReplayGain(songDb = -20f, albumDb = -6.0206f)
        assertEquals(1f, both.factor(VolumeLeveling.Off))
        assertEquals(0.1f, both.factor(VolumeLeveling.Song), 1e-4f)
        assertEquals(0.5f, both.factor(VolumeLeveling.Album), 1e-4f)
        assertEquals(0.1f, ReplayGain(songDb = -20f).factor(VolumeLeveling.Album), 1e-4f)
        assertEquals(0.1f, ReplayGain(albumDb = -20f).factor(VolumeLeveling.Song), 1e-4f)
        assertEquals(1f, ReplayGain().factor(VolumeLeveling.Song))
    }

    @Test
    fun aQuietSongIsOnlyMadeAsLoudAsItsPeaksAllow() {
        assertEquals(1.9953f, ReplayGain(songDb = 6f, songPeak = 0.4f).factor(VolumeLeveling.Song), 1e-3f)
        assertEquals(1.25f, ReplayGain(songDb = 6f, songPeak = 0.8f).factor(VolumeLeveling.Song), 1e-3f)
        assertEquals("unknown peak", 1f, ReplayGain(songDb = 6f).factor(VolumeLeveling.Song))
        // A file whose peaks are above the maximum already is made quieter even by less than its gain.
        assertEquals(0.8f, ReplayGain(songDb = -1f, songPeak = 1.25f).factor(VolumeLeveling.Song), 1e-3f)
    }
}
