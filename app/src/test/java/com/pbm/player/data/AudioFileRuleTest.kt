package com.pbm.player.data

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class AudioFileRuleTest {

    @Test
    fun mp3WithAudioMime() {
        assertTrue(FolderTrackSource.isAudioFile("song.mp3", "audio/mpeg"))
    }

    @Test
    fun flacWithNullMimeUsesExtension() {
        assertTrue(FolderTrackSource.isAudioFile("song.flac", null))
    }

    @Test
    fun extensionIsCaseInsensitive() {
        assertTrue(FolderTrackSource.isAudioFile("song.OGG", "application/ogg"))
    }

    @Test
    fun imageIsNotAudio() {
        assertFalse(FolderTrackSource.isAudioFile("cover.jpg", "image/jpeg"))
    }

    @Test
    fun textWithNullMimeIsNotAudio() {
        assertFalse(FolderTrackSource.isAudioFile("notes.txt", null))
    }

    @Test
    fun m3uPlaylistExcludedEvenWithAudioMime() {
        assertFalse(FolderTrackSource.isAudioFile("list.m3u", "audio/x-mpegurl"))
    }

    @Test
    fun m3u8PlaylistExcluded() {
        assertFalse(FolderTrackSource.isAudioFile("list.m3u8", "audio/mpegurl"))
    }

    @Test
    fun noExtensionWithAudioMimeIsAudio() {
        assertTrue(FolderTrackSource.isAudioFile("noextension", "audio/mpeg"))
    }

    @Test
    fun noExtensionWithNullMimeIsNotAudio() {
        assertFalse(FolderTrackSource.isAudioFile("noextension", null))
    }
}
