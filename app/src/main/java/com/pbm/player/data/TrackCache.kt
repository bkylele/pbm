package com.pbm.player.data

import android.content.Context
import android.net.Uri
import android.util.AtomicFile
import java.io.File
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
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
        val json = file.readJson() ?: return@withContext null
        if (json.optInt(KEY_VERSION) != VERSION || json.optString(KEY_FOLDER) != folder.toString()) {
            return@withContext null
        }
        try {
            Entry(json.optStringOrNull(KEY_FOLDER_NAME), json.getJSONArray(KEY_TRACKS).toTracks())
        } catch (_: JSONException) {
            null
        }
    }

    /** Replaces the cache with [tracks] scanned from [folder]. Main-safe. */
    suspend fun save(folder: Uri, folderName: String?, tracks: List<Track>) = withContext(Dispatchers.IO) {
        file.writeJson(
            JSONObject()
                .put(KEY_VERSION, VERSION)
                .put(KEY_FOLDER, folder.toString())
                .put(KEY_FOLDER_NAME, folderName)
                .put(KEY_TRACKS, tracks.toJsonArray()),
        )
    }

    /** Forgets the cached scan. */
    suspend fun clear() = withContext(Dispatchers.IO) { file.delete() }

    private companion object {
        const val FILE_NAME = "library_cache.json"
        /**
         * Bump when the format changes, or when FolderTrackSource starts reading tags it didn't
         * before: older caches are then ignored and every file is read again. (Rescans reuse the
         * cached tags of unchanged files, so new tags would otherwise never be read for them.)
         */
        const val VERSION = 2
        const val KEY_VERSION = "version"
        const val KEY_FOLDER = "folder"
        const val KEY_FOLDER_NAME = "folderName"
        const val KEY_TRACKS = "tracks"
    }
}
