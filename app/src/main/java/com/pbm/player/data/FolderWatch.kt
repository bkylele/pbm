package com.pbm.player.data

import android.content.ContentProviderClient
import android.content.Context
import android.database.ContentObserver
import android.database.Cursor
import android.net.Uri
import android.os.RemoteException
import android.provider.DocumentsContract
import android.provider.MediaStore
import android.util.Log
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.callbackFlow
import kotlinx.coroutines.launch

/**
 * Tells when something changes in the SAF tree [treeUri], as far as Android tells an app that may
 * only read this one folder:
 *
 * - **Each folder** is watched by keeping a listing of it open. Android's storage provider (see
 *   `FileSystemProvider.DirectoryCursor`) then reports every file that is created, finished, moved
 *   or deleted in it; cloud drives can do the same. A listing that is never read costs no cursor
 *   window, only the query. They are opened through an unstable client: with the usual one,
 *   Android would end PBM along with a provider that crashes.
 * - **The phone's media index** covers what the storage provider can miss, such as songs copied
 *   over USB. Everyone may be told that it changed; reading it would take a permission.
 *
 * Neither says what changed, and the index also changes for songs elsewhere on the phone.
 */
internal class FolderWatch(context: Context, private val treeUri: Uri) {

    private val resolver = context.applicationContext.contentResolver

    /**
     * Emits after every change while it is collected, usually several times per file. [listings]
     * are the folders to watch, most important first, with the number of entries each had when it
     * was last listed. A folder that has another number once it is watched has changed meanwhile,
     * and one that couldn't be watched is tried again with every new list.
     */
    fun changes(listings: Flow<Map<String, Int>>): Flow<Unit> = callbackFlow {
        // Without a handler: called on whatever thread the news comes in.
        val observer = object : ContentObserver(null) {
            override fun onChange(selfChange: Boolean) {
                trySend(Unit)
            }
        }
        launch(Dispatchers.IO) {
            val provider = connect() ?: return@launch
            val open = HashMap<String, Cursor>()
            try {
                listings.collect { listing ->
                    val folders = listing.keys.take(MAX_FOLDERS)
                    (open.keys - folders.toSet()).forEach { open.remove(it)?.close() }
                    for (folder in folders) {
                        if (folder in open) continue
                        currentCoroutineContext().ensureActive()
                        val cursor = provider.openListing(folder) ?: continue
                        open[folder] = cursor
                        cursor.registerContentObserver(observer)
                        if (cursor.count != listing[folder]) trySend(Unit)
                    }
                }
            } finally {
                open.values.forEach(Cursor::close)
                provider.close()
            }
        }
        if (treeUri.authority in LOCAL_STORAGE) {
            try {
                resolver.registerContentObserver(MediaStore.Audio.Media.EXTERNAL_CONTENT_URI, true, observer)
            } catch (e: SecurityException) {
                Log.w(TAG, "The media index can't be watched", e)
            }
        }
        awaitClose { resolver.unregisterContentObserver(observer) }
    }

    private fun connect(): ContentProviderClient? = try {
        resolver.acquireUnstableContentProviderClient(treeUri)
    } catch (e: SecurityException) { // The app may not read anything from this provider any more.
        Log.w(TAG, "$treeUri can't be watched", e)
        null
    }

    private fun ContentProviderClient.openListing(folder: String): Cursor? = try {
        query(
            DocumentsContract.buildChildDocumentsUriUsingTree(treeUri, folder),
            arrayOf(DocumentsContract.Document.COLUMN_DOCUMENT_ID), null, null,
        )
    } catch (e: RuntimeException) { // Whatever the provider throws: the folder may be gone again.
        Log.w(TAG, "$folder can't be watched", e)
        null
    } catch (e: RemoteException) {
        Log.w(TAG, "$folder can't be watched: the provider is gone", e)
        null
    }

    internal companion object {
        private const val TAG = "FolderWatch"

        /** More than most libraries have. Each one costs Android's storage provider some memory. */
        const val MAX_FOLDERS = 500

        private val LOCAL_STORAGE = setOf("com.android.externalstorage.documents", "com.android.providers.downloads.documents")
    }
}
