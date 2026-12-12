package com.pbm.player.data

/**
 * Fills in [Track.dateAddedMs] for a fresh scan, given the songs the library had before it ([previous]):
 * songs already known keep their earlier date; songs new since the last scan get [nowMs]; on a
 * first scan ([previous] empty) every song keeps the date the scan gave it (the file's
 * last-modified time), so the first library still has a meaningful order.
 */
fun List<Track>.withDatesAddedFrom(previous: List<Track>, nowMs: Long): List<Track> {
    if (previous.isEmpty()) return this
    // A previous date of 0 means "unknown", so it does not count as known.
    val known = HashMap<String, Long>(previous.size * 2)
    for (track in previous) if (track.dateAddedMs != 0L) known[track.id] = track.dateAddedMs
    val previousIds = previous.mapTo(HashSet(previous.size * 2)) { it.id }
    return map { track ->
        val earlier = known[track.id]
        when {
            earlier == track.dateAddedMs -> track // unchanged: keep the same object (cheap to compare)
            earlier != null -> track.copy(dateAddedMs = earlier)
            track.id in previousIds -> track // known song without a date: keep the scanned one
            else -> track.copy(dateAddedMs = nowMs)
        }
    }
}
