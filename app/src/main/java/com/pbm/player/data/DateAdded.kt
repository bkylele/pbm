package com.pbm.player.data

/**
 * Fills in [Track.dateAddedMs] for a fresh scan, given the songs the library had before it ([previous]):
 * songs already known keep their earlier date; songs new since the last scan get [nowMs]; on a
 * first scan ([previous] empty) every song keeps the date the scan gave it (the file's
 * last-modified time), so the first library still has a meaningful order.
 */
fun List<Track>.withDatesAddedFrom(previous: List<Track>, nowMs: Long): List<Track> {
    if (previous.isEmpty()) return this
    // Every previous song with its date; 0 means "unknown", which a known date of the same song beats.
    val known = HashMap<String, Long>(previous.size * 2)
    for (track in previous) if (track.dateAddedMs != 0L || track.id !in known) known[track.id] = track.dateAddedMs
    return map { track ->
        when (val earlier = known[track.id]) {
            null -> track.copy(dateAddedMs = nowMs)
            0L, track.dateAddedMs -> track // keep the scanned date, and the same object when unchanged (cheap to compare)
            else -> track.copy(dateAddedMs = earlier)
        }
    }
}
