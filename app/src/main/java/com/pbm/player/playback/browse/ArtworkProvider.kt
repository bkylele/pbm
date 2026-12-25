package com.pbm.player.playback.browse

import android.content.ContentProvider
import android.content.ContentValues
import android.content.Context
import android.content.Intent
import android.database.Cursor
import android.graphics.Bitmap
import android.net.Uri
import android.os.ParcelFileDescriptor
import android.util.Log
import coil3.SingletonImageLoader
import coil3.request.ImageRequest
import coil3.request.SuccessResult
import coil3.request.allowHardware
import coil3.size.Scale
import coil3.toBitmap
import com.pbm.player.PbmApplication
import java.io.FileNotFoundException
import java.io.FileOutputStream
import java.io.IOException
import kotlinx.coroutines.runBlocking

/**
 * Hands covers to a car's screen, which can't open the music folder itself: only PBM was allowed
 * to. Not open to every app: PBM lets those that may browse the library read from here ([allow]).
 */
class ArtworkProvider : ContentProvider() {

    override fun onCreate() = true

    override fun getType(uri: Uri) = MIME_TYPE

    /** Runs on a thread of the caller's, so it may take its time. */
    override fun openFile(uri: Uri, mode: String): ParcelFileDescriptor {
        if (mode != "r") throw FileNotFoundException("$uri can only be read")
        val app = checkNotNull(context).applicationContext as PbmApplication
        val cover = runBlocking {
            val track = uri.lastPathSegment?.let { app.browsing.tree().track(it) } ?: return@runBlocking null
            val request = ImageRequest.Builder(app)
                .data(track.artwork)
                .size(COVER_PX)
                .scale(Scale.FILL)
                .allowHardware(false) // Its pixels are read below.
                .build()
            (SingletonImageLoader.get(app).execute(request) as? SuccessResult)?.image?.toBitmap()
        } ?: throw FileNotFoundException("No cover for $uri")
        return openPipeHelper(uri, MIME_TYPE, null, cover) { output, _, _, _, bitmap ->
            try {
                FileOutputStream(output.fileDescriptor).use { bitmap?.compress(Bitmap.CompressFormat.JPEG, QUALITY, it) }
            } catch (e: IOException) {
                Log.i(TAG, "The cover was no longer wanted", e)
            }
        }
    }

    override fun query(uri: Uri, projection: Array<out String>?, selection: String?, args: Array<out String>?, order: String?): Cursor? = null
    override fun insert(uri: Uri, values: ContentValues?): Uri? = null
    override fun delete(uri: Uri, selection: String?, args: Array<out String>?) = 0
    override fun update(uri: Uri, values: ContentValues?, selection: String?, args: Array<out String>?) = 0

    companion object {
        private const val TAG = "ArtworkProvider"
        private const val MIME_TYPE = "image/jpeg"

        /** Small enough for the copies the image loader keeps, see `THUMBNAIL_PX`. */
        private const val COVER_PX = 512
        private const val QUALITY = 85

        private fun root(context: Context) = Uri.Builder().scheme("content").authority(context.packageName + ".artwork").appendPath("cover").build()

        internal fun uriFor(context: Context, trackKey: String): Uri = root(context).buildUpon().appendPath(trackKey).build()

        /** Lets the app [packageName] read every cover, until the phone restarts. */
        internal fun allow(context: Context, packageName: String) {
            try {
                context.grantUriPermission(
                    packageName, root(context), Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_PREFIX_URI_PERMISSION,
                )
            } catch (e: RuntimeException) {
                // It then shows no covers. Thrown for an app that is gone or that PBM may not see.
                Log.w(TAG, "Could not share covers with $packageName", e)
            }
        }
    }
}
