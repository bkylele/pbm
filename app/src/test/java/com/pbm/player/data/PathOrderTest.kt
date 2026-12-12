package com.pbm.player.data

import org.junit.Assert.assertEquals
import org.junit.Test

class PathOrderTest {

    @Test
    fun ordersFolderBeforeSimilarlyNamedFolderLikeAFileBrowser() {
        val paths = listOf("Album 2/x.mp3", "b.mp3", "album/z.mp3", "Album/y.mp3", "Album/Disc 1/a.mp3")
        assertEquals(
            listOf("Album/Disc 1/a.mp3", "Album/y.mp3", "album/z.mp3", "Album 2/x.mp3", "b.mp3"),
            paths.sortedWith(FolderTrackSource.PATH_ORDER),
        )
    }

    @Test
    fun isCaseInsensitive() {
        assertEquals(listOf("a.mp3", "B.mp3", "c.mp3"), listOf("c.mp3", "B.mp3", "a.mp3").sortedWith(FolderTrackSource.PATH_ORDER))
    }
}
