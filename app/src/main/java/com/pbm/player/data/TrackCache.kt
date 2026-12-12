package com.pbm.player.data

import android.content.Context
import android.net.Uri
import android.util.AtomicFile
import android.util.Log
import androidx.core.net.toUri
import java.io.File
import java.io.IOException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONException
import org.json.JSONObject

/**
 * Remembers the result of the last folder scan so the library shows up instantly on the next
 * launch while a fresh scan runs in the background. Scanning reads the tags of every file, which
 * takes seconds for large libraries.
 *
 * One folder is cached at a time. The file is plain JSON in the app's private storage and is
 * written atomically, so a crash mid-write leaves the previous cache intact.
 *
 * Extension point: when the library grows features (play counts, ratings, ...) this is a natural
 * place to grow into a real database (e.g. Room).
 */
class TrackCache(context: Context) {

    private val file = AtomicFile(File(context.applicationContext.filesDir, FILE_NAME))

    /** A cached scan of one folder. */
    data class Entry(val folderName: String?, val tracks: List<Track>)

    /** The cached scan of [folder], or null if there is none (or it is unreadable). Main-safe. */
    suspend fun load(folder: Uri): Entry? = withContext(Dispatchers.IO) {
        try {
            val json = JSONObject(file.readFully().decodeToString())
            if (json.optInt(KEY_VERSION) != VERSION || json.optString(KEY_FOLDER) != folder.toString()) {
                return@withContext null
            }
            val array = json.getJSONArray(KEY_TRACKS)
            val tracks = List(array.length()) { i -> array.getJSONObject(i).toTrack() }
            Entry(json.optStringOrNull(KEY_FOLDER_NAME), tracks)
        } catch (_: java.io.FileNotFoundException) {
            null
        } catch (e: IOException) {
            Log.w(TAG, "Could not read the library cache", e)
            null
        } catch (e: JSONException) {
            Log.w(TAG, "Ignoring a corrupt library cache", e)
            null
        }
    }

    /** Replaces the cache with [tracks] scanned from [folder]. Main-safe. */
    suspend fun save(folder: Uri, folderName: String?, tracks: List<Track>) = withContext(Dispatchers.IO) {
        val json = JSONObject()
            .put(KEY_VERSION, VERSION)
            .put(KEY_FOLDER, folder.toString())
            .put(KEY_FOLDER_NAME, folderName)
            .put(KEY_TRACKS, JSONArray().apply { tracks.forEach { put(it.toJson()) } })
        val stream = try {
            file.startWrite()
        } catch (e: IOException) {
            Log.w(TAG, "Could not write the library cache", e)
            return@withContext
        }
        try {
            stream.write(json.toString().encodeToByteArray())
            file.finishWrite(stream)
        } catch (e: IOException) {
            Log.w(TAG, "Could not write the library cache", e)
            file.failWrite(stream)
        }
    }

    /** Forgets the cached scan (for example when the folder can no longer be read). */
    suspend fun clear() = withContext(Dispatchers.IO) { file.delete() }

    private fun Track.toJson() = JSONObject()
        .put("id", id)
        .put("uri", uri.toString())
        .put("title", title)
        .put("artist", artist)
        .put("album", album)
        .put("durationMs", durationMs)

    private fun JSONObject.toTrack() = Track(
        id = getString("id"),
        uri = getString("uri").toUri(),
        title = getString("title"),
        artist = optStringOrNull("artist"),
        album = optStringOrNull("album"),
        durationMs = optLong("durationMs", 0L),
    )

    /** org.json's optString turns a missing or null value into "" or "null"; keep it null. */
    private fun JSONObject.optStringOrNull(key: String): String? =
        if (isNull(key)) null else optString(key)

    private companion object {
        const val TAG = "TrackCache"
        const val FILE_NAME = "library_cache.json"
        /** Bump when the format changes; older caches are then ignored and rebuilt. */
        const val VERSION = 1
        const val KEY_VERSION = "version"
        const val KEY_FOLDER = "folder"
        const val KEY_FOLDER_NAME = "folderName"
        const val KEY_TRACKS = "tracks"
    }
}
