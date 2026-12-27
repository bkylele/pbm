package com.pbm.player.data

import android.content.Context
import android.content.SharedPreferences
import android.util.AtomicFile
import android.util.Log
import androidx.core.content.edit
import androidx.core.net.toUri
import java.io.File
import java.io.FileNotFoundException
import java.io.IOException
import java.util.concurrent.ConcurrentHashMap
import org.json.JSONArray
import org.json.JSONException
import org.json.JSONObject

/**
 * One of the app's own files (library, queue, favorites), holding a JSON object. A write is atomic:
 * if it fails or the phone dies, the old content is still there.
 *
 * Reads and writes of a file take turns, also between two instances. [AtomicFile] takes a write
 * that isn't finished for one that was cut off, so a read in the middle would throw it away.
 *
 * Blocking: use it on a background dispatcher.
 */
internal class JsonFile(context: Context, private val name: String) {
    private val file = AtomicFile(File(context.applicationContext.filesDir, name))
    private val lock = locks.computeIfAbsent(name) { Any() }

    /** The content, or null if the file is missing, unreadable or corrupt. */
    fun read(): JSONObject? = try {
        JSONObject(synchronized(lock) { file.readFully() }.decodeToString())
    } catch (_: FileNotFoundException) {
        null
    } catch (e: IOException) {
        Log.w(TAG, "Could not read $name", e)
        null
    } catch (e: JSONException) {
        Log.w(TAG, "Ignoring corrupt $name", e)
        null
    }

    fun write(json: JSONObject) {
        val content = json.toString().encodeToByteArray()
        synchronized(lock) {
            try {
                val stream = file.startWrite()
                try {
                    stream.write(content)
                    file.finishWrite(stream)
                } catch (e: IOException) {
                    file.failWrite(stream)
                    throw e
                }
            } catch (e: IOException) {
                Log.w(TAG, "Could not write $name", e)
            }
        }
    }

    fun delete() = synchronized(lock) { file.delete() }

    internal companion object {
        private const val TAG = "JsonFile"

        /** By file name. A test holds one to act as slow storage. */
        val locks = ConcurrentHashMap<String, Any>()
    }
}

internal fun List<Track>.toJsonArray(): JSONArray = JSONArray().also { array ->
    forEach { track ->
        array.put(
            JSONObject()
                .put("id", track.id)
                // Usually the id is the uri itself; store it once to keep big libraries small.
                .put("uri", track.uri.toString().takeIf { it != track.id })
                .put("title", track.title)
                .put("artist", track.artist)
                .put("album", track.album)
                .put("durationMs", track.durationMs)
                // Newer fields: null / default values are left out to keep big libraries small.
                .put("albumArtist", track.albumArtist)
                .put("trackNumber", track.trackNumber)
                .put("discNumber", track.discNumber)
                .put("year", track.year)
                .put("path", track.path.takeIf { it.isNotEmpty() })
                .put("dateAddedMs", track.dateAddedMs.takeIf { it != 0L })
                .put("artworkUri", track.artworkUri?.toString())
                .put("lyricsUri", track.lyricsUri?.toString())
                .put("modifiedMs", track.modifiedMs.takeIf { it != 0L })
                .put("sizeBytes", track.sizeBytes.takeIf { it != -1L }),
        )
    }
}

/** @throws JSONException if an entry is malformed. */
internal fun JSONArray.toTracks(): List<Track> = List(length()) { i ->
    val json = getJSONObject(i)
    Track(
        id = json.getString("id"),
        uri = (json.optStringOrNull("uri") ?: json.getString("id")).toUri(),
        title = json.getString("title"),
        artist = json.optStringOrNull("artist"),
        album = json.optStringOrNull("album"),
        durationMs = json.optLong("durationMs", 0L),
        // Absent in files written by older versions: fall back to the defaults.
        albumArtist = json.optStringOrNull("albumArtist"),
        trackNumber = json.optIntOrNull("trackNumber"),
        discNumber = json.optIntOrNull("discNumber"),
        year = json.optIntOrNull("year"),
        path = json.optStringOrNull("path").orEmpty(),
        dateAddedMs = json.optLong("dateAddedMs", 0L),
        artworkUri = json.optStringOrNull("artworkUri")?.toUri(),
        lyricsUri = json.optStringOrNull("lyricsUri")?.toUri(),
        modifiedMs = json.optLong("modifiedMs", 0L),
        sizeBytes = json.optLong("sizeBytes", -1L),
    )
}

/** org.json's optString turns a missing or null value into "" or "null"; keep it null. */
internal fun JSONObject.optStringOrNull(key: String): String? = if (isNull(key)) null else optString(key)

private fun JSONObject.optIntOrNull(key: String): Int? = if (isNull(key)) null else optInt(key)

/** The values saved under [keys]. */
internal fun SharedPreferences.toJson(keys: Set<String>): JSONObject = JSONObject().also { json ->
    all.filterKeys { it in keys }.forEach { (key, value) -> json.put(key, value) }
}

/**
 * Takes over the values that [json] has for [keys]. A value has to be of the same type as the one
 * that is saved now: any other would crash whoever reads it.
 */
internal fun SharedPreferences.putAll(json: JSONObject, keys: Set<String>) = edit {
    all.filterKeys { it in keys }.forEach { (key, current) ->
        val value = json.opt(key)
        when {
            value is Boolean && current is Boolean -> putBoolean(key, value)
            value is Int && current is Int -> putInt(key, value)
            value is String && current is String -> putString(key, value)
        }
    }
}
