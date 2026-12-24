package com.pbm.player.ui.player.style

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Shader
import android.graphics.Typeface
import android.net.Uri
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.test.SemanticsNodeInteraction
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.junit4.ComposeContentTestRule
import com.pbm.player.data.ArtworkSource
import com.pbm.player.data.Waveform
import com.pbm.player.playback.PlayerUiState
import com.pbm.player.playback.QueueEntry
import com.pbm.player.playback.SkipDirection
import java.io.File
import org.robolectric.RuntimeEnvironment

/** Sample covers, a queue of them, and contact sheets of what a test sees over time. */
internal object StyleLab {

    private class Look(val from: Int, val to: Int, val ink: Int, val name: String)

    private val looks = listOf(
        Look(0xFF1B3A6B.toInt(), 0xFF38D9A9.toInt(), 0xFFFFFFFF.toInt(), "AURORA"),
        Look(0xFFFF6D00.toInt(), 0xFF7B1FA2.toInt(), 0xFFFFE082.toInt(), "NIGHT"),
        Look(0xFFF2E8CF.toInt(), 0xFFE9A15B.toInt(), 0xFF7F3B16.toInt(), "PAPER"),
        Look(0xFFEF476F.toInt(), 0xFFFFD166.toInt(), 0xFF3D0C1E.toInt(), "SUMMER"),
        Look(0xFF0B0D17.toInt(), 0xFF37474F.toInt(), 0xFF80DEEA.toInt(), "ORBIT"),
        Look(0xFF2E7D32.toInt(), 0xFFC5E1A5.toInt(), 0xFFFFFFFF.toInt(), "MOSS"),
    )

    /** Abstract covers that show at a glance which way up they are and which one is which. */
    fun covers(size: Int = 480): List<Uri> = looks.mapIndexed { i, look ->
        val bitmap = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bitmap)
        val s = size.toFloat()
        val paint = Paint(Paint.ANTI_ALIAS_FLAG)
        paint.shader = LinearGradient(0f, 0f, s, s, look.from, look.to, Shader.TileMode.CLAMP)
        canvas.drawRect(0f, 0f, s, s, paint)
        paint.shader = null
        paint.color = look.ink
        when (i % 3) {
            0 -> { paint.alpha = 200; canvas.drawCircle(s * 0.70f, s * 0.30f, s * 0.15f, paint) }
            1 -> for (k in 0..4) { paint.alpha = 220 - 40 * k; canvas.drawRect(s * 0.08f, s * (0.10f + 0.09f * k), s * (0.9f - 0.15f * k), s * (0.14f + 0.09f * k), paint) }
            else -> { paint.alpha = 210; val p = android.graphics.Path(); p.moveTo(s * 0.15f, s * 0.6f); p.lineTo(s * 0.45f, s * 0.12f); p.lineTo(s * 0.8f, s * 0.6f); p.close(); canvas.drawPath(p, paint) }
        }
        paint.alpha = 255
        paint.typeface = Typeface.DEFAULT_BOLD
        paint.textSize = s * 0.13f
        canvas.drawText(look.name, s * 0.08f, s * 0.82f, paint)
        paint.textSize = s * 0.07f
        canvas.drawText("side ${i + 1}", s * 0.08f, s * 0.91f, paint)
        val file = File(RuntimeEnvironment.getApplication().cacheDir, "lab-$i-$size.png")
        file.outputStream().use { bitmap.compress(Bitmap.CompressFormat.PNG, 100, it) }
        Uri.fromFile(file)
    }

    /** Playing song [index] of an endless queue of the sample covers. */
    fun state(covers: List<Uri>, index: Int, direction: SkipDirection = SkipDirection.Forward, playing: Boolean = true): PlayerUiState {
        fun entry(i: Int) = QueueEntry("e$i", "t$i", "Song $i", "Artist $i", ArtworkSource.ImageFile(covers[i.mod(covers.size)]))
        return PlayerUiState(
            currentTrackId = "t$index", currentEntryId = "e$index", title = "Song $index", artist = "Artist $index",
            currentArtwork = entry(index).artwork, isPlaying = playing, positionMs = 60_000, durationMs = 200_000,
            skipDirection = direction, next = entry(index + 1), previous = entry(index - 1),
            upcomingContext = List(6) { entry(index + 1 + it) },
        )
    }

    /** A song with a quiet start, verses, louder choruses and a fade at the end. */
    val waveform = Waveform(
        FloatArray(160) { i ->
            val t = i / 159f
            val part = when {
                t < 0.08f -> 0.15f + 3f * t
                t < 0.28f -> 0.45f
                t < 0.42f -> 0.85f
                t < 0.58f -> 0.5f
                t < 0.74f -> 0.95f
                t < 0.82f -> 0.35f
                t < 0.93f -> 1f
                else -> (1f - t) * 12f
            }
            val beat = 0.72f + 0.28f * kotlin.math.abs(kotlin.math.sin(i * 1.9f)) * kotlin.math.cos(i * 0.7f)
            (part * beat).coerceIn(0f, 1f)
        },
    )

    /** Lets the images load, which happens on other threads with nothing to wait for. */
    fun ComposeContentTestRule.loadImages(root: SemanticsNodeInteraction) {
        repeat(12) {
            Thread.sleep(30)
            mainClock.advanceTimeBy(50)
        }
        root.captureToImage()
        Thread.sleep(250)
    }

    /** Saves [frames] as one picture, [columns] to a row, each with its caption. */
    fun sheet(name: String, frames: List<Pair<String, Bitmap>>, columns: Int, scale: Float = 1f, background: Int = 0xFF808080.toInt()) {
        val w = (frames.maxOf { it.second.width } * scale).toInt()
        val h = (frames.maxOf { it.second.height } * scale).toInt()
        val gap = 8
        val caption = 26
        val rows = (frames.size + columns - 1) / columns
        val out = Bitmap.createBitmap(columns * (w + gap) + gap, rows * (h + gap + caption) + gap, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(out)
        canvas.drawColor(background)
        val text = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = 0xFFFFFFFF.toInt(); textSize = 20f }
        val smooth = Paint(Paint.FILTER_BITMAP_FLAG)
        frames.forEachIndexed { i, (label, bitmap) ->
            val x = gap + (i % columns) * (w + gap)
            val y = gap + (i / columns) * (h + gap + caption)
            canvas.drawText(label, x + 2f, y + 19f, text)
            val target = android.graphics.Rect(x, y + caption, x + (bitmap.width * scale).toInt(), y + caption + (bitmap.height * scale).toInt())
            canvas.drawBitmap(bitmap, null, target, smooth)
        }
        val dir = File("build/screenshots/styles").apply { mkdirs() }
        File(dir, "$name.png").outputStream().use { out.compress(Bitmap.CompressFormat.PNG, 100, it) }
    }

    fun SemanticsNodeInteraction.bitmap(): Bitmap = captureToImage().asAndroidBitmap()
}
