package com.pbm.player.playback

import android.content.Context
import android.util.AtomicFile
import androidx.core.content.edit
import androidx.media3.common.Player
import com.pbm.player.data.Track
import com.pbm.player.data.readJson
import com.pbm.player.data.toJsonArray
import com.pbm.player.data.toTracks
import com.pbm.player.data.writeJson
import java.io.File
import org.json.JSONArray
import org.json.JSONException
import org.json.JSONObject

/**
 * Saves the play queue so it survives the app being closed or killed; [PlaybackService] restores
 * it when it starts again. The track list (possibly long) is written only when the queue
 * changes; the position is small and saved often.
 *
 * Extension point: more playback state to remember (speed, sleep timer, ...) goes here.
 */
class QueueStore(context: Context) {

    private val file = AtomicFile(File(context.applicationContext.filesDir, FILE_NAME))
    private val prefs = context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

    data class SavedQueue(
        val tracks: List<Track>,
        val index: Int,
        val positionMs: Long,
        val shuffle: Boolean,
        val repeatMode: Int,
        /** The shuffled play order (indices into [tracks]), or null if none was saved. */
        val shuffleOrder: List<Int>? = null,
    )

    /**
     * Saves the queue's tracks and its shuffled play order, so a restored shuffle continues
     * without repeating songs already played. Blocking: call off the main thread.
     */
    fun saveTracks(tracks: List<Track>, shuffleOrder: List<Int>? = null) {
        val json = JSONObject().put(KEY_VERSION, VERSION).put(KEY_TRACKS, tracks.toJsonArray())
        if (shuffleOrder != null) json.put(KEY_SHUFFLE_ORDER, JSONArray(shuffleOrder))
        file.writeJson(json)
    }

    /**
     * Saves where playback is. [mediaId] identifies the current track, so the position still
     * matches if the track list is saved a moment later or not at all (process killed in between).
     * Cheap and safe on the main thread (written asynchronously).
     */
    fun savePosition(mediaId: String, index: Int, positionMs: Long, shuffle: Boolean, repeatMode: Int) {
        prefs.edit {
            putString(KEY_MEDIA_ID, mediaId)
            putInt(KEY_INDEX, index)
            putLong(KEY_POSITION, positionMs)
            putBoolean(KEY_SHUFFLE, shuffle)
            putInt(KEY_REPEAT, repeatMode)
        }
    }

    /** The saved queue, or null if there is none or it is unreadable. Blocking: call off the main thread. */
    fun load(): SavedQueue? {
        val json = file.readJson() ?: return null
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
        val repeatMode = prefs.getInt(KEY_REPEAT, Player.REPEAT_MODE_OFF)
        // Trust the saved index only if it still points at the saved track; otherwise look the
        // track up, and start from the top if it is gone.
        val mediaId = prefs.getString(KEY_MEDIA_ID, null)
        val savedIndex = prefs.getInt(KEY_INDEX, 0)
        val index = when {
            mediaId == null -> savedIndex.coerceIn(tracks.indices)
            tracks.getOrNull(savedIndex)?.id == mediaId -> savedIndex
            else -> tracks.indexOfFirst { it.id == mediaId }
        }
        return SavedQueue(
            tracks = tracks,
            index = index.coerceAtLeast(0),
            positionMs = if (index >= 0) prefs.getLong(KEY_POSITION, 0L).coerceAtLeast(0L) else 0L,
            shuffle = prefs.getBoolean(KEY_SHUFFLE, false),
            repeatMode = repeatMode.takeIf { it in VALID_REPEAT_MODES } ?: Player.REPEAT_MODE_OFF,
            shuffleOrder = shuffleOrder,
        )
    }

    private companion object {
        const val FILE_NAME = "queue.json"
        const val PREFS_NAME = "playback"
        const val VERSION = 1
        const val KEY_VERSION = "version"
        const val KEY_TRACKS = "tracks"
        const val KEY_SHUFFLE_ORDER = "shuffleOrder"
        const val KEY_MEDIA_ID = "mediaId"
        const val KEY_INDEX = "index"
        const val KEY_POSITION = "positionMs"
        const val KEY_SHUFFLE = "shuffle"
        const val KEY_REPEAT = "repeatMode"
        val VALID_REPEAT_MODES = setOf(Player.REPEAT_MODE_OFF, Player.REPEAT_MODE_ONE, Player.REPEAT_MODE_ALL)
    }
}
