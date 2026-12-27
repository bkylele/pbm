package com.pbm.player.data

import android.app.Application
import java.io.File
import java.util.concurrent.atomic.AtomicBoolean
import kotlin.concurrent.thread
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class JsonFileTest {
    private val app: Application = RuntimeEnvironment.getApplication()

    /** The app's screens save the library while a car that just connected loads it. */
    @Test
    fun readingWhileItIsWrittenThrowsNothingAway() {
        val file = JsonFile(app, "test.json")
        val reading = AtomicBoolean(true)
        val reader = thread { while (reading.get()) JsonFile(app, "test.json").read() }
        try {
            repeat(100) { n ->
                file.write(JSONObject().put("n", n).put("much", "x".repeat(200_000)))
                assertEquals(n, file.read()?.getInt("n"))
            }
        } finally {
            reading.set(false)
            reader.join()
        }
    }

    @Test
    fun aMissingOrDamagedFileIsNothing() {
        val file = JsonFile(app, "damaged.json")
        assertNull(file.read())
        for (content in listOf("", "{\"n\": 1", "[1]", "\u0000\u0000")) {
            File(app.filesDir, "damaged.json").writeText(content)
            assertNull("<$content>", file.read())
        }
        file.write(JSONObject().put("n", 1))
        assertEquals(1, file.read()?.getInt("n"))
        file.delete()
        assertNull(file.read())
    }
}
