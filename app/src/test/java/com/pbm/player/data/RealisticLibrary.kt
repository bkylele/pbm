package com.pbm.player.data

import android.net.Uri

/**
 * A deterministic library shaped like a real one, for speed checks: about 300 artists ("The"
 * names, accents, band names with "&" or ","), each with a few albums of 8–14 songs, an album
 * artist tag on half the albums, and guests on some songs ("X feat. Y", "X (ft. Y)", "X & Y",
 * "X, Y", "X; Y"). Song titles are mostly distinct; artist and album tags repeat a lot, as
 * they do in a real library.
 */
internal fun realisticLibrary(songCount: Int, artistCount: Int = 300): List<Track> {
    val random = java.util.Random(7)
    val words = listOf(
        "Love", "Night", "Blue", "Fire", "River", "Golden", "Echo", "Velvet", "Stone", "Summer", "Ghost",
        "Electric", "Silver", "Wild", "Heart", "Paper", "Glass", "Ocean", "Midnight", "Shadow", "Light",
        "Dream", "Rain", "Thunder", "Sugar", "Neon", "Crystal", "Desert", "Winter", "Rose", "Árbol", "Été",
    )
    fun phrase(min: Int, max: Int) = List(min + random.nextInt(max - min + 1)) { words[random.nextInt(words.size)] }.joinToString(" ")
    val artists = List(artistCount) { i ->
        val base = phrase(1, 2) + " $i"
        when (i % 10) {
            0 -> "The $base"
            1 -> "$base & The ${words[i % words.size]}s"
            2 -> "$base, ${words[(i + 3) % words.size]}"
            3 -> "Ñ$base"
            else -> base
        }
    }
    val songs = ArrayList<Track>(songCount)
    var albumNo = 0
    while (songs.size < songCount) {
        // Every artist gets an album before any gets a second.
        val artist = artists[if (albumNo < artists.size) albumNo else random.nextInt(artists.size)]
        val album = "${phrase(1, 3)} ${albumNo++}"
        val albumArtist = if (random.nextBoolean()) artist else null
        val year = if (random.nextInt(10) == 0) null else 1960 + random.nextInt(65)
        val trackCount = 8 + random.nextInt(7)
        for (number in 1..trackCount) {
            if (songs.size == songCount) break
            val guest = artists[random.nextInt(artists.size)]
            val songArtist = when (random.nextInt(100)) {
                in 0..9 -> "$artist feat. $guest"
                in 10..12 -> "$artist (ft. $guest)"
                in 13..16 -> "$artist & $guest"
                in 17..18 -> "$artist, $guest"
                19 -> "$artist; $guest"
                else -> artist
            }
            val path = "$artist/$album/${number.toString().padStart(2, '0')} song.mp3"
            songs += Track(
                id = "content://docs/${songs.size}",
                uri = Uri.parse("content://docs/${songs.size}"),
                title = phrase(1, 4) + " " + songs.size,
                artist = songArtist,
                album = album,
                albumArtist = albumArtist,
                trackNumber = number,
                year = year,
                path = path,
                dateAddedMs = 1_600_000_000_000L + random.nextInt(1_000_000_000),
            )
        }
    }
    return songs
}

/** Median of [runs] timed runs of [block] in milliseconds, after [warmUp] untimed ones. */
internal fun medianMs(warmUp: Int = 3, runs: Int = 9, block: () -> Unit): Double {
    repeat(warmUp) { block() }
    val times = List(runs) {
        val start = System.nanoTime()
        block()
        (System.nanoTime() - start) / 1e6
    }
    return times.sorted()[runs / 2]
}
