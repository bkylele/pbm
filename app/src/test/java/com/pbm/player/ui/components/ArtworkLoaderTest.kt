package com.pbm.player.ui.components

import android.content.Context
import android.graphics.Bitmap
import android.net.Uri
import coil3.decode.DataSource
import coil3.fetch.SourceFetchResult
import coil3.request.ImageRequest
import coil3.request.Options
import coil3.request.SuccessResult
import coil3.toCoilUri
import com.pbm.player.data.ArtworkSource
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.runInterruptible
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.delay
import kotlinx.coroutines.withTimeout
import java.io.ByteArrayOutputStream
import java.util.concurrent.CountDownLatch
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class ArtworkLoaderTest {

    private val context: Context = RuntimeEnvironment.getApplication()
    private val withPicture = Uri.parse("content://docs/document/a.mp3")
    private val withoutPicture = Uri.parse("content://docs/document/b.mp3")
    private val picture = byteArrayOf(1, 2, 3, 4)
    private val reads = mutableListOf<Uri>()

    // Robolectric's MediaMetadataRetriever shadow cannot return an embedded picture, so the
    // fetcher is exercised through the EmbeddedPictures seam.
    private val pictures = EmbeddedPictures(read = { uri ->
        reads += uri
        if (uri == withPicture) picture else null
    })

    private fun fetcher(uri: Uri) = EmbeddedArtworkFetcher.Factory(pictures).create(
        ArtworkSource.Embedded(uri),
        Options(context),
        artworkImageLoader(context, pictures),
    )

    @Test
    fun filesWithAPictureYieldItsBytes() = runBlocking {
        val result = fetcher(withPicture).fetch() as SourceFetchResult
        assertArrayEquals(picture, result.source.source().readByteArray())
    }

    @Test
    @GraphicsMode(GraphicsMode.Mode.NATIVE)
    fun aTintAndThumbnailKeepThePreloadedCoverInMemoryWithoutRereadingTheAudioFile() = runBlocking {
        val image = Bitmap.createBitmap(192, 96, Bitmap.Config.ARGB_8888)
        val encoded = ByteArrayOutputStream().apply { image.compress(Bitmap.CompressFormat.PNG, 100, this) }.toByteArray()
        val loader = artworkImageLoader(context, EmbeddedPictures(read = { uri -> reads += uri; encoded }))
        val source = ArtworkSource.Embedded(withPicture)
        val cover = playerArtworkRequest(context, source).size(64).build()

        try {
            val preloaded = loader.execute(cover) as SuccessResult
            val tint = loader.execute(artworkColorRequest(context, source)) as SuccessResult
            val thumbnail = loader.execute(ImageRequest.Builder(context).data(source).size(32).build()) as SuccessResult
            val displayed = loader.execute(cover) as SuccessResult

            assertEquals(DataSource.MEMORY_CACHE, displayed.dataSource)
            assertEquals(preloaded.memoryCacheKey, displayed.memoryCacheKey)
            assertNotEquals(preloaded.memoryCacheKey, tint.memoryCacheKey)
            assertNotEquals(preloaded.memoryCacheKey, thumbnail.memoryCacheKey)
            assertEquals(listOf(withPicture), reads)
        } finally {
            loader.shutdown()
        }
    }

    @Test
    fun filesWithoutAPictureFailAndAreRememberedInsteadOfReopened() = runBlocking {
        repeat(3) {
            try {
                fetcher(withoutPicture).fetch()
                fail("expected a failure")
            } catch (expected: NoEmbeddedPictureException) {
            }
        }
        assertEquals(listOf(withoutPicture), reads)
    }

    @Test
    fun unreadableFilesCountAsHavingNoPicture() = runBlocking {
        val broken = EmbeddedPictures(read = { throw IllegalStateException("cannot open") })
        try {
            broken.load(withPicture)
            fail("expected a failure")
        } catch (expected: NoEmbeddedPictureException) {
        }
    }

    @Test
    fun cancelledRequestsReleaseTheirPermit() = runBlocking {
        val reading = CountDownLatch(1)
        val gate = CountDownLatch(1)
        val single = EmbeddedPictures(read = { reading.countDown(); gate.await(); picture }, maxConcurrent = 1)
        val running = async(Dispatchers.Default) { single.load(withPicture) }
        // Only queue the second request once the first holds the only permit: a request that is
        // already reading can't be cancelled (the read blocks), so the order must be certain.
        runInterruptible(Dispatchers.IO) { reading.await() }
        val waiting = async(Dispatchers.Default) { single.load(withPicture) }
        delay(200) // Let the second request queue behind the first.
        waiting.cancelAndJoin()
        gate.countDown()
        assertArrayEquals(picture, running.await())
        // Only possible if neither the finished nor the cancelled request kept the permit.
        assertArrayEquals(picture, withTimeout(5_000) { single.load(withPicture) })
    }

    @Test
    fun equalSourcesShareAKeyAndDifferentOnesDoNot() {
        val a = embeddedKey(ArtworkSource.Embedded(withPicture))
        assertEquals(a, embeddedKey(ArtworkSource.Embedded(Uri.parse(withPicture.toString()))))
        assertNotEquals(a, embeddedKey(ArtworkSource.Embedded(withoutPicture)))
    }

    @Test
    fun imageFilesMapToTheirUri() {
        val cover = Uri.parse("content://docs/document/cover.jpg")
        val mapped = artworkImageLoader(context, pictures).components.map(
            ArtworkSource.ImageFile(cover),
            Options(context),
        )
        assertEquals(cover.toCoilUri(), mapped)
    }

    @Test
    fun loaderKeysEmbeddedSourcesByValue() {
        val components = artworkImageLoader(context, pictures).components
        val key = components.key(ArtworkSource.Embedded(withPicture), Options(context))
        assertEquals(embeddedKey(ArtworkSource.Embedded(withPicture)), key)
        assertTrue(key!!.startsWith("embedded:"))
    }
}
