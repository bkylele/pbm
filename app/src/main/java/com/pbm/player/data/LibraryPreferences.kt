package com.pbm.player.data

import android.content.Context
import android.net.Uri
import androidx.core.content.edit
import androidx.core.net.toUri

/**
 * Persists library settings. Currently only the picked music folder; add future library
 * settings (e.g. sort order, last played track) here as more properties.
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

    private companion object {
        const val KEY_FOLDER_URI = "folder_uri"
    }
}
