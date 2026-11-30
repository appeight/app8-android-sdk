package dev.app8.engine.runtime

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import kotlin.test.assertEquals
import kotlin.test.assertNull

/**
 * `subject: "faces"` (photos.md#subject): the detector path (scaling, RGB_565, even width) on
 * real bitmaps. Robolectric stubs the detector's native code (it finds nothing), so face
 * positions are covered by [PhotoStoreTest]'s union-box test and on the emulator.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35])
class FaceFinderTest {
    private fun picture(w: Int, h: Int): Bitmap = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888).also { b ->
        val c = Canvas(b)
        c.drawColor(Color.rgb(200, 210, 220))
        c.drawRect(w * 0.1f, h * 0.6f, w * 0.5f, h * 0.9f, Paint().apply { color = Color.rgb(40, 90, 60) })
    }

    @Test
    fun `an image without a face gives no focus`() {
        // Odd width, larger than the detector's size: scaled down to an even-width RGB_565 copy.
        assertNull(FaceFinder.find(picture(1201, 801)))
        assertNull(FaceFinder.find(picture(1, 1)))
    }

    @Test
    fun `no face found keeps the centre crop and a null focus`() {
        val encoded = PhotoProcessing.encode(picture(1200, 800), PhotoProcessing.Options(aspectRatio = 1.0, subject = PhotoProcessing.Subject.faces))
        assertEquals(800, encoded.width)
        assertEquals(800, encoded.height)
        assertNull(encoded.focusX)
        assertNull(encoded.focusY)
        // hands / salient: not supported on Android, null focus.
        val hands = PhotoProcessing.encode(picture(600, 400), PhotoProcessing.Options(subject = PhotoProcessing.Subject.hands))
        assertNull(hands.focusX)
    }
}
