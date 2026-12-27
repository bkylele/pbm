package com.pbm.player.data

import org.junit.Assert.assertEquals
import org.junit.Test

class AudioFileRuleTest {

    private data class Case(val rule: String, val file: String, val mime: String?, val isAudio: Boolean)

    @Test
    fun audioIsToldByTheMimeTypeOrTheExtensionButNeverForPlaylists() {
        listOf(
            Case("an audio mime type", "song.mp3", "audio/mpeg", true),
            Case("no mime type, so the extension decides", "song.flac", null, true),
            Case("an extension in capitals", "song.OGG", "application/ogg", true),
            Case("no extension, but an audio mime type", "noextension", "audio/mpeg", true),
            Case("no extension and no mime type", "noextension", null, false),
            Case("an image", "cover.jpg", "image/jpeg", false),
            Case("a text file without a mime type", "notes.txt", null, false),
            Case("an m3u playlist with an audio mime type", "list.m3u", "audio/x-mpegurl", false),
            Case("an m3u8 playlist", "list.m3u8", "audio/mpegurl", false),
        ).forEach { assertEquals(it.rule, it.isAudio, FolderTrackSource.isAudioFile(it.file, it.mime)) }
    }
}
