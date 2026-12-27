package com.pbm.player.data

import android.content.Context
import kotlin.math.abs
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.async
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import org.json.JSONArray
import org.json.JSONException
import org.json.JSONObject

/**
 * A hearted song. It keeps enough of the song's tags to recognize it again when its [id] (the
 * address of its file) changes: after the file was moved or renamed, another music folder was
 * picked, or the favorites were brought over to another phone.
 */
data class Favorite(
    val id: String,
    val title: String,
    val artist: String? = null,
    val album: String? = null,
    /** 0 when unknown. */
    val durationMs: Long = 0L,
    /** When it was hearted, in milliseconds since 1970. */
    val addedMs: Long = 0L,
    /** Its place among the songs hearted together with it (say, an album's), which share [addedMs]. */
    val place: Int = 0,
) {
    /** Whether [track] is this song in another place: the same tags, and as good as the same length. */
    internal fun isSameSongAs(track: Track): Boolean = songKey(title, artist, album) == songKey(track.title, track.artist, track.album) &&
        (durationMs <= 0L || track.durationMs <= 0L || abs(durationMs - track.durationMs) <= SAME_SONG_DURATION_MS)

    companion object {
        /** Re-encoding a file changes its length by a few milliseconds; another version of a song by more. */
        private const val SAME_SONG_DURATION_MS = 2_000L

        /** The one hearted last first; songs hearted together in the order they had. */
        internal val NEWEST_FIRST = compareByDescending<Favorite> { it.addedMs }.thenBy { it.place }

        fun of(track: Track, addedMs: Long, place: Int = 0) =
            Favorite(track.id, track.title, track.artist, track.album, track.durationMs, addedMs, place)
    }
}

/** The tags that tell songs apart, compared like [MusicLibrary] compares them. */
private fun songKey(title: String, artist: String?, album: String?): Triple<String, String?, String?> =
    Triple(title.trim().lowercase(), artist.cleaned()?.lowercase(), album.cleaned()?.lowercase())

/** The hearted songs, the one hearted last first. Immutable. */
class FavoriteSongs(songs: List<Favorite> = emptyList()) {
    val songs: List<Favorite> = songs.distinctBy { it.id }
    private val positions: Map<String, Int> = HashMap<String, Int>(this.songs.size * 2).also { map ->
        this.songs.forEachIndexed { index, song -> map[song.id] = index }
    }

    operator fun contains(trackId: String): Boolean = trackId in positions

    /** When the song was hearted, or 0 if it isn't. */
    fun addedMs(trackId: String): Long = positions[trackId]?.let { songs[it].addedMs } ?: 0L

    /** The favorites that [tracks] are; see [FavoritesStore.add] to put them back after an unwanted [minus]. */
    fun of(tracks: List<Track>): List<Favorite> = tracks.mapNotNull { track -> positions[track.id]?.let(songs::get) }

    fun containsAll(tracks: List<Track>): Boolean = tracks.isNotEmpty() && tracks.all { it.id in positions }

    /** The favorites among [tracks], the one hearted last first. */
    fun among(tracks: List<Track>): List<Track> =
        tracks.filter { it.id in positions }.sortedBy { positions.getValue(it.id) }

    /** Hearts [tracks]: they become the first favorites, in their own order. Ones already hearted stay where they are. */
    fun plus(tracks: List<Track>, nowMs: Long): FavoriteSongs {
        val new = tracks.filterNot { it.id in positions }
        if (new.isEmpty()) return this
        // Always after the ones before, even if the clock was set back since: the dates keep the order.
        val addedMs = songs.maxOfOrNull { it.addedMs }?.let { maxOf(nowMs, it + 1) } ?: nowMs
        return FavoriteSongs(new.mapIndexed { place, track -> Favorite.of(track, addedMs, place) } + songs)
    }

    fun minus(trackIds: Set<String>): FavoriteSongs {
        val kept = songs.filterNot { it.id in trackIds }
        return if (kept.size == songs.size) this else FavoriteSongs(kept)
    }

    /** These favorites and [others] (say, from a backup), the one hearted last first. */
    fun mergedWith(others: List<Favorite>): FavoriteSongs {
        val new = others.filterNot { it.id in positions }
        return if (new.isEmpty()) this else FavoriteSongs((songs + new).sortedWith(Favorite.NEWEST_FIRST))
    }

    /**
     * Points favorites whose file is no longer in [library] at the same song in another place, if
     * [library] has it. A favorite that isn't found is kept as it is: its file may come back (a
     * memory card, or another folder that is picked again).
     *
     * The others take over the tags their song has now. Without that, a song whose tags were
     * corrected wouldn't be recognized when its file moves later.
     */
    fun relinkedTo(library: List<Track>): FavoriteSongs = withTagsOf(library).foundAgainIn(library)

    private fun withTagsOf(library: List<Track>): FavoriteSongs {
        var changed = false
        val current = songs.toMutableList()
        for (track in library) {
            val index = positions[track.id] ?: continue
            if (track.durationMs <= 0L) continue // The file couldn't be read: these aren't its tags.
            val song = songs[index]
            val now = Favorite.of(track, song.addedMs, song.place)
            if (now == song) continue
            current[index] = now
            changed = true
        }
        return if (changed) FavoriteSongs(current) else this
    }

    private fun foundAgainIn(library: List<Track>): FavoriteSongs {
        val ids = library.mapTo(HashSet(library.size * 2)) { it.id }
        if (songs.all { it.id in ids }) return this
        val lost = songs.filterNot { it.id in ids }.mapTo(HashSet()) { songKey(it.title, it.artist, it.album) }
        val candidates = library.filter { it.id !in positions && songKey(it.title, it.artist, it.album) in lost }
            .groupByTo(HashMap()) { songKey(it.title, it.artist, it.album) }
        if (candidates.isEmpty()) return this
        val relinked = songs.map { song ->
            if (song.id in ids) return@map song
            val places = candidates[songKey(song.title, song.artist, song.album)] ?: return@map song
            // Each place once: two copies of a song that were both hearted stay two favorites.
            val track = places.firstOrNull(song::isSameSongAs) ?: return@map song
            places.remove(track)
            song.copy(id = track.id)
        }
        return FavoriteSongs(relinked)
    }

    override fun equals(other: Any?) = other is FavoriteSongs && other.songs == songs
    override fun hashCode() = songs.hashCode()
}

/**
 * The app's one list of hearted songs, kept in a file of its own (`favorites.json`). [state] is
 * null until the file has been read, a moment after the app starts; a change made before that is
 * applied to what the file holds.
 *
 * Changes run one after the other in the background and outlive the screen that asked for them.
 */
class FavoritesStore(
    context: Context,
    dispatcher: CoroutineDispatcher = Dispatchers.IO,
    private val now: () -> Long = System::currentTimeMillis,
) {
    private val file = JsonFile(context, "favorites.json")
    private val scope = CoroutineScope(SupervisorJob() + dispatcher.limitedParallelism(1))
    private val _state = MutableStateFlow<FavoriteSongs?>(null)
    val state: StateFlow<FavoriteSongs?> = _state.asStateFlow()

    init {
        scope.launch {
            _state.value = FavoriteSongs(file.read()?.let(::readFavorites).orEmpty())
        }
    }

    /** Hearts all [tracks], or takes the heart off all of them. */
    fun set(tracks: List<Track>, favorite: Boolean) = edit { songs ->
        if (favorite) songs.plus(tracks, now()) else songs.minus(tracks.mapTo(HashSet()) { it.id })
    }

    /** Hearts [track], or takes its heart off. One step, so two quick taps undo each other. */
    fun toggle(track: Track) = edit { songs -> if (track.id in songs) songs.minus(setOf(track.id)) else songs.plus(listOf(track), now()) }

    /** See [FavoriteSongs.relinkedTo]. Called with every completed scan. */
    fun relink(library: List<Track>) = edit { it.relinkedTo(library) }

    /** Adds [favorites] where their dates put them, such as ones just taken off. */
    fun add(favorites: List<Favorite>) = edit { it.mergedWith(favorites) }

    /**
     * Adds [favorites] from another phone or folder. They are looked for in [library] first: a
     * song that is hearted already must not get a second entry under its old address.
     */
    fun add(favorites: List<Favorite>, library: List<Track>) =
        edit { it.mergedWith(FavoriteSongs(favorites).relinkedTo(library).songs) }

    /** The favorites, waiting for the file to be read and for all changes so far. */
    suspend fun current(): FavoriteSongs = scope.async { checkNotNull(_state.value) }.await()

    private fun edit(change: (FavoriteSongs) -> FavoriteSongs) {
        scope.launch {
            val old = checkNotNull(_state.value) // The file is read first; see [init].
            val new = change(old)
            if (new == old) return@launch
            _state.value = new
            file.write(JSONObject().put(KEY_VERSION, VERSION).put(KEY_SONGS, new.songs.toFavoritesJson()))
        }
    }

    private companion object {
        const val VERSION = 1
    }
}

private const val KEY_VERSION = "version"
private const val KEY_SONGS = "songs"

internal fun List<Favorite>.toFavoritesJson(): JSONArray = JSONArray().also { array ->
    forEach { song ->
        array.put(
            JSONObject()
                .put("id", song.id)
                .put("title", song.title)
                .put("artist", song.artist)
                .put("album", song.album)
                .put("durationMs", song.durationMs)
                .put("addedMs", song.addedMs)
                .put("place", song.place),
        )
    }
}

/** The favorites in [json]'s "songs". Leaves out entries it can't read, rather than losing them all. */
internal fun readFavorites(json: JSONObject): List<Favorite> {
    val songs = json.optJSONArray(KEY_SONGS) ?: return emptyList()
    return (0 until songs.length()).mapNotNull { index ->
        try {
            val song = songs.getJSONObject(index)
            Favorite(
                id = song.getString("id"),
                title = song.getString("title"),
                artist = song.optStringOrNull("artist"),
                album = song.optStringOrNull("album"),
                durationMs = song.optLong("durationMs", 0L),
                addedMs = song.optLong("addedMs", 0L),
                place = song.optInt("place", 0),
            )
        } catch (_: JSONException) {
            null
        }
    }
}
