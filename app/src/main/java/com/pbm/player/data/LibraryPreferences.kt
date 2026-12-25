package com.pbm.player.data

import android.content.Context
import android.content.SharedPreferences
import android.net.Uri
import androidx.core.content.edit
import androidx.core.net.toUri

/**
 * Persists library settings: the picked music folder and how each library tab is sorted.
 * Extension point: future library settings (filters, the last open tab, ...) become more
 * properties here.
 */
class LibraryPreferences(context: Context) {
    private val prefs = context.applicationContext
        .getSharedPreferences("library", Context.MODE_PRIVATE)

    /** Tree uri of the folder the user picked, or null if none has been chosen. */
    var folderUri: Uri?
        get() = prefs.getString(KEY_FOLDER_URI, null)?.toUri()
        set(value) = prefs.edit {
            if (value == null) remove(KEY_FOLDER_URI) else putString(KEY_FOLDER_URI, value.toString())
        }

    var songSort: SortOrder<SongSortKey>
        get() = prefs.getSortOrder("song_sort", SongSortKey.Title)
        set(value) = prefs.putSortOrder("song_sort", value)

    var albumSort: SortOrder<AlbumSortKey>
        get() = prefs.getSortOrder("album_sort", AlbumSortKey.Title)
        set(value) = prefs.putSortOrder("album_sort", value)

    var artistSort: SortOrder<ArtistSortKey>
        get() = prefs.getSortOrder("artist_sort", ArtistSortKey.Name)
        set(value) = prefs.putSortOrder("artist_sort", value)

    /** Songs hearted last come first, until the user picks another order. */
    var favoriteSort: SortOrder<FavoriteSortKey>
        get() = prefs.getSortOrder("favorite_sort", FavoriteSortKey.DateHearted, reversedByDefault = true)
        set(value) = prefs.putSortOrder("favorite_sort", value)

    private companion object {
        const val KEY_FOLDER_URI = "folder_uri"

        /** Reads an order saved by [putSortOrder]; an unknown key (e.g. a removed one) gives [default]. */
        inline fun <reified K : Enum<K>> SharedPreferences.getSortOrder(
            name: String,
            default: K,
            reversedByDefault: Boolean = false,
        ): SortOrder<K> {
            val key = enumValues<K>().firstOrNull { it.name == getString(name, null) } ?: default
            return SortOrder(key, reversed = getBoolean("${name}_reversed", reversedByDefault))
        }

        fun <K : Enum<K>> SharedPreferences.putSortOrder(name: String, order: SortOrder<K>) = edit {
            putString(name, order.key.name)
            putBoolean("${name}_reversed", order.reversed)
        }
    }
}
