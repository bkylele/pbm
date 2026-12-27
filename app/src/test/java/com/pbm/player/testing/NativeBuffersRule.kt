package com.pbm.player.testing

import android.graphics.Bitmap
import java.nio.ByteBuffer
import org.junit.rules.ExternalResource

/**
 * Robolectric's native graphics looks up its java.nio buffer classes on first use; if that is on
 * the thread that frees discarded drawings, the test process aborts ("JniConstants: Class not
 * found: java/nio/ShortBuffer"). This looks them up first, on the main thread, for tests that draw
 * (`GraphicsMode.NATIVE`).
 */
class NativeBuffersRule : ExternalResource() {
    override fun before() {
        Bitmap.createBitmap(2, 2, Bitmap.Config.ARGB_8888).copyPixelsToBuffer(ByteBuffer.allocate(16))
    }
}
