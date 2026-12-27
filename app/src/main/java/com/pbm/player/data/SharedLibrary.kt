package com.pbm.player.data

import android.content.Context
import java.util.UUID
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.updateAndGet
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext

/**
 * The music library for those who show it outside the app's screens, such as a car: the one on
 * screen or, when only the playback service runs, the last scan.
 */
class SharedLibrary(context: Context) {
    private val preferences = LibraryPreferences(context)
    private val cache = TrackCache(context)
    private val _state = MutableStateFlow<MusicLibrary?>(null)

    /** Null until the app showed its library or someone asked for [current]. */
    val state: StateFlow<MusicLibrary?> = _state.asStateFlow()
    private val loading = Mutex()

    /** The app shows [library] now. */
    fun show(library: MusicLibrary) {
        _state.value = library
    }

    /** The library; empty when no folder was picked yet. Main-safe. */
    suspend fun current(): MusicLibrary = _state.value ?: loading.withLock {
        _state.value ?: withContext(Dispatchers.Default) {
            val tracks = preferences.folderUri?.let { cache.load(it) }?.tracks.orEmpty()
            val library = if (tracks.isEmpty()) MusicLibrary.EMPTY else MusicLibrary(tracks)
            // Unless the app came up with its own meanwhile.
            _state.updateAndGet { it ?: library }!!
        }
    }
}

/**
 * A short name for the song, made from [Track.id]. Song ids are long addresses, and what is sent
 * to a car or a widget at once is limited.
 */
val Track.key: String get() = UUID.nameUUIDFromBytes(id.toByteArray()).toString()
