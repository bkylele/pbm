package com.pbm.player.ui.settings

import android.content.Context
import android.content.res.Resources
import android.net.Uri
import android.util.Log
import com.pbm.player.PbmApplication
import com.pbm.player.R
import com.pbm.player.data.Favorite
import com.pbm.player.data.LibraryPreferences
import com.pbm.player.data.readFavorites
import com.pbm.player.data.toFavoritesJson
import java.io.ByteArrayOutputStream
import java.io.IOException
import java.io.InputStream
import java.time.LocalDate
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.withContext
import org.json.JSONException
import org.json.JSONObject

/**
 * The settings, how the library is sorted, and the favorites, in one file that the user keeps
 * wherever they like. The music folder isn't in it: Android's permission to read it can't be
 * taken along, so on another phone it is picked again. The favorites find their songs there by
 * their tags.
 *
 * Reading takes over what it knows and ignores the rest, so files of older and (as long as
 * [VERSION] is the same) newer versions of PBM work too.
 */
internal class Backup(private val settings: SettingsPreferences, private val library: LibraryPreferences) {
    constructor(context: Context) : this((context.applicationContext as PbmApplication).settings, LibraryPreferences(context))

    fun toJson(favorites: List<Favorite>): JSONObject = JSONObject()
        .put(KEY_APP, APP)
        .put(KEY_VERSION, VERSION)
        .put(KEY_SETTINGS, settings.toJson())
        .put(KEY_SORTING, library.sortingToJson())
        .put(KEY_FAVORITES, JSONObject().put("songs", favorites.toFavoritesJson()))

    /** Takes over the settings, and returns the favorites for the caller to add. */
    fun restore(text: String): List<Favorite> {
        val json = try {
            JSONObject(text)
        } catch (e: JSONException) {
            throw NotABackup(R.string.backup_unknown_file, e)
        }
        if (json.optString(KEY_APP) != APP) throw NotABackup(R.string.backup_unknown_file)
        if (json.optInt(KEY_VERSION) !in 1..VERSION) throw NotABackup(R.string.backup_too_new)
        json.optJSONObject(KEY_SETTINGS)?.let(settings::restore)
        json.optJSONObject(KEY_SORTING)?.let(library::restoreSorting)
        return json.optJSONObject(KEY_FAVORITES)?.let(::readFavorites).orEmpty()
    }

    class NotABackup(val reason: Int, cause: Exception? = null) : IOException(cause)

    /** What to tell the user in the end. */
    sealed interface Result {
        fun message(resources: Resources): String
    }

    data class Saved(val favorites: Int) : Result {
        override fun message(resources: Resources) = resources.getQuantityString(R.plurals.backup_saved, favorites, favorites)
    }

    data class Restored(val favorites: Int) : Result {
        override fun message(resources: Resources) = resources.getQuantityString(R.plurals.backup_restored, favorites, favorites)
    }

    data class Failed(val reason: Int) : Result {
        override fun message(resources: Resources) = resources.getString(reason)
    }

    companion object {
        private const val TAG = "Backup"
        private const val APP = "PBM"
        private const val VERSION = 1
        private const val KEY_APP = "app"
        private const val KEY_VERSION = "version"
        private const val KEY_SETTINGS = "settings"
        private const val KEY_SORTING = "sorting"
        private const val KEY_FAVORITES = "favorites"

        const val MIME_TYPE = "application/json"

        /** Any file can be picked, a film too. Tens of thousands of favorites are far smaller than this. */
        private const val MAX_BYTES = 32 * 1024 * 1024

        fun fileName(today: LocalDate = LocalDate.now()) = "pbm-backup-$today.json"

        suspend fun save(context: Context, file: Uri): Result = working(R.string.backup_not_written) {
            val favorites = (context.applicationContext as PbmApplication).favorites.current().songs
            val text = Backup(context).toJson(favorites).toString(2)
            // "t" empties a file that is overwritten, or the rest of a longer one would stay.
            val output = context.contentResolver.openOutputStream(file, "wt") ?: throw IOException("Nothing to write to")
            output.use { it.write(text.toByteArray()) }
            Saved(favorites.size)
        }

        suspend fun restore(context: Context, file: Uri): Result = working(R.string.backup_not_read) {
            val input = context.contentResolver.openInputStream(file) ?: throw IOException("Nothing to read")
            val text = input.use { it.readUpTo(MAX_BYTES) } ?: throw NotABackup(R.string.backup_unknown_file)
            val favorites = Backup(context).restore(text.decodeToString())
            val app = context.applicationContext as PbmApplication
            // Not what is on screen: PBM may just have been started again after the file picker,
            // with its library still to come.
            app.favorites.add(favorites, app.library.current().tracks)
            Restored(favorites.size)
        }

        /** Once begun it is finished, even if the screen goes away: half a file would be of no use. */
        private suspend fun working(failure: Int, work: suspend () -> Result): Result = withContext(Dispatchers.IO + NonCancellable) {
            try {
                work()
            } catch (e: NotABackup) {
                Failed(e.reason)
            } catch (e: Exception) {
                // Whatever the app that keeps the file does: a cloud drive can throw anything.
                Log.w(TAG, "The backup failed", e)
                Failed(failure)
            }
        }

        /** Null if there is more. */
        private fun InputStream.readUpTo(limit: Int): ByteArray? {
            val bytes = ByteArrayOutputStream()
            val buffer = ByteArray(64 * 1024)
            while (true) {
                val count = read(buffer)
                if (count < 0) return bytes.toByteArray()
                bytes.write(buffer, 0, count)
                if (bytes.size() > limit) return null
            }
        }
    }
}
