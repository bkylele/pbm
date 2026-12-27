package com.pbm.player.playback

import android.content.Context
import android.content.SharedPreferences
import androidx.core.content.edit
import androidx.media3.common.Player
import com.pbm.player.data.JsonFile
import com.pbm.player.data.Track
import com.pbm.player.data.optStringOrNull
import com.pbm.player.data.toJsonArray
import com.pbm.player.data.toTracks
import org.json.JSONArray
import org.json.JSONException
import org.json.JSONObject

/**
 * Saves the play queue so it survives the app being closed or killed; [QueueKeeper] restores
 * it when the service starts again. The track list (possibly long) is written only when the queue
 * changes; the position is small and saved often.
 *
 * Extension point: more playback state to remember (speed, sleep timer, ...) goes here.
 */
class QueueStore(context: Context) {

    private val file = JsonFile(context, "queue.json")
    private val historyFile = JsonFile(context, "queue_history.json")
    private val prefs = context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

    /** How the player goes through its songs. Remembered without a queue too. */
    data class Modes(val shuffle: Boolean = false, val repeatMode: Int = Player.REPEAT_MODE_OFF)

    data class SavedQueue(
        val tracks: List<Track>,
        val index: Int,
        val positionMs: Long,
        /** The shuffled play order (indices into [tracks]), or null if none was saved. */
        val shuffleOrder: List<Int>? = null,
        val entryIds: Map<Int, String> = emptyMap(),
        val contextEntryIds: Map<Int, String> = emptyMap(),
        /** Where the songs are from, see `PbmApplication.playbackContextName`. */
        val contextName: String? = null,
    )

    /**
     * Saves the queue's tracks and its shuffled play order, so a restored shuffle continues
     * without repeating songs already played. Blocking: call off the main thread.
     */
    fun saveTracks(
        tracks: List<Track>,
        shuffleOrder: List<Int>? = null,
        entryIds: Map<Int, String> = emptyMap(),
        contextEntryIds: Map<Int, String> = emptyMap(),
    ) {
        val json = JSONObject().put(KEY_VERSION, VERSION).put(KEY_TRACKS, tracks.toJsonArray())
        if (shuffleOrder != null) json.put(KEY_SHUFFLE_ORDER, JSONArray(shuffleOrder))
        if (entryIds.isNotEmpty()) json.put(KEY_ENTRIES, entryIds.toJson())
        if (contextEntryIds.isNotEmpty()) json.put(KEY_CONTEXT_ENTRIES, contextEntryIds.toJson())
        file.write(json)
    }

    /** History is stored separately so a track transition never rewrites the whole playlist. */
    internal fun saveHistory(visits: List<HistoryVisit>) {
        if (visits.isEmpty()) {
            historyFile.delete()
            return
        }
        val rows = visits.map { it.track }.toJsonArray()
        visits.forEachIndexed { index, visit ->
            rows.getJSONObject(index).put(KEY_VISIT_ID, visit.entryId).put(KEY_ORIGINAL_ENTRY_ID, visit.originalEntryId)
        }
        val json = JSONObject().put(KEY_VERSION, VERSION).put(KEY_TRACKS, rows)
        historyFile.write(json)
    }

    internal fun loadHistory(): List<HistoryVisit> {
        val json = historyFile.read() ?: return emptyList()
        if (json.optInt(KEY_VERSION) != VERSION) return emptyList()
        val rows = json.optJSONArray(KEY_TRACKS) ?: return emptyList()
        return try {
            val seen = mutableSetOf<String>()
            rows.toTracks().mapIndexedNotNull { index, track ->
                val row = rows.getJSONObject(index)
                val id = row.optStringOrNull(KEY_VISIT_ID)
                val original = row.optStringOrNull(KEY_ORIGINAL_ENTRY_ID)
                if (id.isNullOrBlank() || original.isNullOrBlank() || !seen.add(id)) null else HistoryVisit(id, original, track)
            }
        } catch (_: JSONException) {
            emptyList()
        }
    }

    /**
     * Saves where playback is. [entryId] identifies a tagged playlist occurrence across edits.
     * [mediaId] identifies an untagged track when the playlist and position are saved separately.
     * Cheap and safe on the main thread (written asynchronously).
     */
    fun savePosition(
        mediaId: String,
        index: Int,
        positionMs: Long,
        modes: Modes = Modes(),
        entryId: String? = null,
        contextName: String? = null,
    ) {
        prefs.edit {
            putString(KEY_MEDIA_ID, mediaId)
            putString(KEY_ENTRY_ID, entryId)
            putInt(KEY_INDEX, index)
            putLong(KEY_POSITION, positionMs)
            putString(KEY_CONTEXT_NAME, contextName)
            put(modes)
        }
    }

    /** Like [savePosition], for a player without songs. */
    fun saveModes(modes: Modes) = prefs.edit { put(modes) }

    private fun SharedPreferences.Editor.put(modes: Modes) {
        putBoolean(KEY_SHUFFLE, modes.shuffle)
        putInt(KEY_REPEAT, modes.repeatMode)
    }

    fun loadModes() = Modes(
        shuffle = prefs.getBoolean(KEY_SHUFFLE, false),
        repeatMode = prefs.getInt(KEY_REPEAT, Player.REPEAT_MODE_OFF).takeIf { it in VALID_REPEAT_MODES } ?: Player.REPEAT_MODE_OFF,
    )

    /** The saved queue, or null if there is none or it is unreadable. Blocking: call off the main thread. */
    fun load(): SavedQueue? {
        val json = file.read() ?: return null
        if (json.optInt(KEY_VERSION) != VERSION) return null
        val tracks = try {
            json.getJSONArray(KEY_TRACKS).toTracks()
        } catch (_: JSONException) {
            return null
        }
        // Only an exact permutation of the tracks is usable.
        val shuffleOrder = json.optJSONArray(KEY_SHUFFLE_ORDER)
            ?.let { array -> List(array.length()) { array.optInt(it, -1) } }
            ?.takeIf { it.sorted() == tracks.indices.toList() }
        if (tracks.isEmpty()) return null
        val entryIds = json.optJSONObject(KEY_ENTRIES).readEntryIds(tracks.indices)
        val contextEntryIds = json.optJSONObject(KEY_CONTEXT_ENTRIES).readEntryIds(tracks.indices)
        // A playlist edit can shift the current item's index even while playback is paused.
        // Occurrence IDs distinguish repeats of a track and work with either saved playlist order.
        val mediaId = prefs.getString(KEY_MEDIA_ID, null)
        val savedIndex = prefs.getInt(KEY_INDEX, 0)
        val entryId = prefs.getString(KEY_ENTRY_ID, null)
        val index = when {
            entryId != null -> entryIds.entries.firstOrNull { it.value == entryId }?.key
                ?: contextEntryIds.entries.firstOrNull { it.value == entryId }?.key
                ?: -1
            mediaId == null -> savedIndex.coerceIn(tracks.indices)
            tracks.getOrNull(savedIndex)?.id == mediaId && savedIndex !in entryIds -> savedIndex
            else -> tracks.indices.firstOrNull { tracks[it].id == mediaId && it !in entryIds } ?: -1
        }
        return SavedQueue(
            tracks = tracks,
            index = index.coerceAtLeast(0),
            positionMs = if (index >= 0) prefs.getLong(KEY_POSITION, 0L).coerceAtLeast(0L) else 0L,
            shuffleOrder = shuffleOrder,
            entryIds = entryIds,
            contextEntryIds = contextEntryIds,
            contextName = prefs.getString(KEY_CONTEXT_NAME, null),
        )
    }

    private fun Map<Int, String>.toJson() = JSONObject().also { json ->
        forEach { (index, id) -> json.put(index.toString(), id) }
    }

    private fun JSONObject?.readEntryIds(indices: IntRange): Map<Int, String> = buildMap {
        val source = this@readEntryIds ?: return@buildMap
        val seen = mutableSetOf<String>()
        source.keys().forEach { key ->
            val index = key.toIntOrNull()
            val id = source.optStringOrNull(key)
            if (index != null && index in indices && !id.isNullOrBlank() && seen.add(id)) put(index, id)
        }
    }

    private companion object {
        const val PREFS_NAME = "playback"
        const val VERSION = 1
        const val KEY_VERSION = "version"
        const val KEY_TRACKS = "tracks"
        const val KEY_ENTRIES = "queueEntries"
        const val KEY_CONTEXT_ENTRIES = "contextEntries"
        const val KEY_VISIT_ID = "visitId"
        const val KEY_ORIGINAL_ENTRY_ID = "originalEntryId"
        const val KEY_SHUFFLE_ORDER = "shuffleOrder"
        const val KEY_ENTRY_ID = "entryId"
        const val KEY_MEDIA_ID = "mediaId"
        const val KEY_INDEX = "index"
        const val KEY_POSITION = "positionMs"
        const val KEY_SHUFFLE = "shuffle"
        const val KEY_REPEAT = "repeatMode"
        const val KEY_CONTEXT_NAME = "contextName"
        val VALID_REPEAT_MODES = setOf(Player.REPEAT_MODE_OFF, Player.REPEAT_MODE_ONE, Player.REPEAT_MODE_ALL)
    }
}
