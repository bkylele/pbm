package com.pbm.player.ui.components

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.net.Uri
import coil3.ImageLoader
import coil3.decode.DataSource
import coil3.fetch.SourceFetchResult
import coil3.request.ErrorResult
import coil3.request.ImageRequest
import coil3.request.Options
import coil3.request.SuccessResult
import coil3.request.allowHardware
import coil3.size.Precision
import coil3.toBitmap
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
import java.io.File
import java.util.concurrent.CountDownLatch
import kotlin.random.Random
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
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

    /** A detailed square cover, [px] wide, as audio files embed them. */
    private fun cover(px: Int, seed: Int = 0): ByteArray {
        val image = Bitmap.createBitmap(px, px, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(image)
        val random = Random(seed)
        repeat(400) {
            val x = random.nextFloat() * px
            val y = random.nextFloat() * px
            val color = Color.rgb(random.nextInt(256), random.nextInt(256), random.nextInt(256))
            canvas.drawCircle(x, y, px * random.nextFloat() / 8, Paint().apply { this.color = color })
        }
        image.setHasAlpha(false)
        return ByteArrayOutputStream().apply { image.compress(Bitmap.CompressFormat.JPEG, 90, this) }.toByteArray()
    }

    /** Runs [block] with a new loader, as after an app restart: only the disk cache is kept. */
    private fun <T> withNewLoader(picture: (Uri) -> ByteArray?, block: suspend (ImageLoader) -> T): T {
        val loader = artworkImageLoader(context, EmbeddedPictures(read = { uri -> synchronized(reads) { reads += uri }; picture(uri) }))
        return try {
            runBlocking { block(loader) }
        } finally {
            loader.shutdown()
        }
    }

    private suspend fun ImageLoader.load(source: ArtworkSource, px: Int): Bitmap {
        // Inexact, like AsyncImage: a larger picture in memory is good enough, and so is one that looks complete.
        val request = ImageRequest.Builder(context).data(source).size(px).precision(Precision.INEXACT).allowHardware(false).build()
        return when (val result = execute(request)) {
            is SuccessResult -> result.image.toBitmap()
            is ErrorResult -> throw AssertionError("no image", result.throwable)
        }
    }

    @Test
    @GraphicsMode(GraphicsMode.Mode.NATIVE)
    fun afterARestartListCoversComeFromDiskInsteadOfTheAudioFiles() {
        val cover = cover(1_000)
        val sources = List(50) { ArtworkSource.Embedded(Uri.parse("content://docs/document/$it.mp3"), modifiedMs = 1_000L + it) }

        withNewLoader({ cover }) { loader -> sources.forEach { loader.load(it, 160) } }
        assertEquals(sources.map { it.audioUri }, reads)

        reads.clear()
        withNewLoader({ cover }) { loader -> sources.forEach { assertEquals(160, loader.load(it, 160).width) } }
        assertEquals("audio files opened after a restart", emptyList<Uri>(), reads)
    }

    @Test
    @GraphicsMode(GraphicsMode.Mode.NATIVE)
    fun aLargeCoverIsNeverShownFromTheSmallCopy() {
        val source = ArtworkSource.Embedded(withPicture, modifiedMs = 1_000)
        withNewLoader({ cover(1_400) }) { loader ->
            assertEquals(THUMBNAIL_PX, loader.load(source, THUMBNAIL_PX).width)
            assertEquals(1_200, loader.load(source, 1_200).width)
        }
        withNewLoader({ cover(1_400) }) { loader ->
            // Decoded whole from the small copy, which must not count as the complete picture.
            assertEquals(THUMBNAIL_PX, loader.load(source, THUMBNAIL_PX).width)
            assertEquals(1_200, loader.load(source, 1_200).width)
        }
    }

    @Test
    @GraphicsMode(GraphicsMode.Mode.NATIVE)
    fun anEditedCoverReplacesTheSmallCopy() {
        val before = ArtworkSource.Embedded(withPicture, modifiedMs = 1_000)
        val old = withNewLoader({ cover(1_000, seed = 1) }) { it.load(before, 160) }
        withNewLoader({ cover(1_000, seed = 2) }) { loader ->
            assertTrue("unchanged file", loader.load(before, 160).sameAs(old))
            assertFalse("edited file", loader.load(before.copy(modifiedMs = 2_000), 160).sameAs(old))
        }
        assertEquals(2, reads.size)
    }

    @Test
    @GraphicsMode(GraphicsMode.Mode.NATIVE)
    fun aFileWithoutAKnownModifiedTimeIsAlwaysRead() {
        repeat(2) { withNewLoader({ cover(1_000) }) { it.load(ArtworkSource.Embedded(withPicture), 160) } }
        assertEquals(2, reads.size)
    }

    /** After power loss, files can come back empty or full of zeros. */
    @Test
    @GraphicsMode(GraphicsMode.Mode.NATIVE)
    fun aDamagedSmallCopyIsMadeAgain() {
        val source = ArtworkSource.Embedded(withPicture, modifiedMs = 1_000)
        val image = withNewLoader({ cover(1_000) }) { it.load(source, 160) }
        for (damage in listOf<(ByteArray) -> ByteArray>({ ByteArray(0) }, { ByteArray(it.size) }, { it.copyOf(it.size / 2) })) {
            val copy = File(context.cacheDir, "artwork-thumbnails").listFiles()!!.maxBy { it.length() }
            assertTrue("a small copy is stored", copy.length() > 10_000)
            copy.writeBytes(damage(copy.readBytes()))
            reads.clear()
            withNewLoader({ cover(1_000) }) { assertTrue(it.load(source, 160).sameAs(image)) }
            assertEquals("read again", 1, reads.size)
            withNewLoader({ cover(1_000) }) { assertTrue(it.load(source, 160).sameAs(image)) }
            assertEquals("and stored again", 1, reads.size)
        }
    }

    @Test
    fun aChangedFileIsReadAgainAndAnUnknownTimeAcceptsWhatWasRead() = runBlocking {
        pictures.load(withPicture, modifiedMs = 1)
        pictures.load(withPicture, modifiedMs = 1)
        pictures.load(withPicture) // The player doesn't know the file's time.
        assertEquals(listOf(withPicture), reads)
        pictures.load(withPicture, modifiedMs = 2)
        assertEquals(listOf(withPicture, withPicture), reads)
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
        fun key(source: ArtworkSource.Embedded) = embeddedKey(source, Options(context))
        val a = key(ArtworkSource.Embedded(withPicture))
        assertEquals(a, key(ArtworkSource.Embedded(Uri.parse(withPicture.toString()))))
        assertNotEquals(a, key(ArtworkSource.Embedded(withoutPicture)))
        assertNotEquals(a, key(ArtworkSource.Embedded(withPicture, modifiedMs = 1)))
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
        assertEquals(embeddedKey(ArtworkSource.Embedded(withPicture), Options(context)), key)
        assertTrue(key!!.startsWith("embedded:"))
    }
}
