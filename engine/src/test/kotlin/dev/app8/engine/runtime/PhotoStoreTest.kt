package dev.app8.engine.runtime

import java.io.File
import java.nio.file.Files
import org.junit.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

/**
 * Photos (app8-dsl docs/photos.md): references, options, geometry, store, cleanup, reset.
 * Decoding and the JPEG encode use Android graphics: they run on the emulator (PhotoLog E2E).
 */
class PhotoStoreTest {
    private val id = "3f2b9c1e-6a4d-4e2f-9b1a-7c8d9e0f1a2b"
    private val root: File = Files.createTempDirectory("app8-photos").toFile()

    @Test
    fun references() {
        assertEquals(id, PhotoStore.photoId("photo://$id"))
        for (v in listOf(null, 1, "", "photo://${id.uppercase()}", "photo://$id.jpg", "https://x/$id", "photo://abc")) assertNull(PhotoStore.photoId(v))
    }

    @Test
    fun `options default and clamp`() {
        assertEquals(PhotoProcessing.Options(1600, 0.8, null), PhotoProcessing.Options.of(null, null, null))
        assertEquals(PhotoProcessing.Options(256, 1.0, null), PhotoProcessing.Options.of(10L, 3.0, 0L))
        assertEquals(PhotoProcessing.Options(4096, 0.1, 0.75), PhotoProcessing.Options.of("9000", "0.01", "0.75"))
    }

    @Test
    fun `crop centred on a focus, clamped to the edges, and the focus in the crop`() {
        val square = PhotoProcessing.Options(aspectRatio = 1.0)
        // 4032×3024, focus at the top left (0.15, 0.2): the square crop starts at the left edge.
        val left = PhotoProcessing.Focus(0.15, 0.2)
        val g = PhotoProcessing.geometry(4032, 3024, square, left)
        assertEquals(PhotoProcessing.Geometry(0, 0, 3024, 3024, 1600, 1600), g)
        val leftInCrop = g.inCrop(left, 4032, 3024)!!
        assertEquals(0.2, leftInCrop.x, 1e-9)
        assertEquals(0.2, leftInCrop.y, 1e-9)
        // Focus at x 0.6: crop centred on it (0.6 × 4032 − 1512 = 907.2 → 907).
        val mid = PhotoProcessing.Focus(0.6, 0.5)
        val g2 = PhotoProcessing.geometry(4032, 3024, square, mid)
        assertEquals(907, g2.cropX)
        val inCrop = g2.inCrop(mid, 4032, 3024)!!
        assertEquals(0.5, inCrop.x, 0.001)
        assertEquals(0.5, inCrop.y, 0.001)
        // Right edge: clamped to w − crop.
        assertEquals(1008, PhotoProcessing.geometry(4032, 3024, square, PhotoProcessing.Focus(1.0, 1.0)).cropX)
        // Portrait 3:4 crop of a tall image, focus near the bottom.
        val tall = PhotoProcessing.geometry(1000, 2000, square, PhotoProcessing.Focus(0.5, 0.9))
        assertEquals(PhotoProcessing.Geometry(0, 1000, 1000, 1000, 1000, 1000), tall)
        assertEquals(0.8, tall.inCrop(PhotoProcessing.Focus(0.5, 0.9), 1000, 2000)!!.y, 0.001)
        // Without a focus: the centre crop as before; without aspectRatio the focus is unchanged.
        assertEquals(PhotoProcessing.geometry(4032, 3024, square), PhotoProcessing.geometry(4032, 3024, square, null))
        assertNull(g.inCrop(null, 4032, 3024))
        val whole = PhotoProcessing.geometry(800, 600, PhotoProcessing.Options(), left)
        assertEquals(PhotoProcessing.Geometry(0, 0, 800, 600, 800, 600), whole)
        assertEquals(0.15, whole.inCrop(left, 800, 600)!!.x, 1e-9)
        assertEquals(0.2, whole.inCrop(left, 800, 600)!!.y, 1e-9)
    }

    @Test
    fun `subject values and the faces union box`() {
        assertEquals(PhotoProcessing.Subject.faces, PhotoProcessing.Subject.of("faces"))
        assertEquals(PhotoProcessing.Subject.hands, PhotoProcessing.Subject.of("hands"))
        assertNull(PhotoProcessing.Subject.of("Faces"))
        assertNull(PhotoProcessing.Subject.of(null))
        assertEquals(PhotoProcessing.Subject.salient, PhotoProcessing.Options.of(null, null, null, PhotoProcessing.Subject.salient).subject)
        assertNull(FaceFinder.unionCentre(emptyList(), 100, 100))
        assertEquals(PhotoProcessing.Focus(0.3, 0.25), FaceFinder.unionCentre(listOf(doubleArrayOf(20.0, 10.0, 40.0, 40.0)), 100, 100))
        // Two faces: the centre of the box around both; a box past the edge is clamped.
        assertEquals(PhotoProcessing.Focus(0.5, 0.5), FaceFinder.unionCentre(listOf(doubleArrayOf(-10.0, 0.0, 20.0, 50.0), doubleArrayOf(80.0, 50.0, 120.0, 100.0)), 100, 100))
    }

    @Test
    fun geometry() {
        assertEquals(PhotoProcessing.Geometry(504, 0, 3024, 3024, 1600, 1600), PhotoProcessing.geometry(4032, 3024, PhotoProcessing.Options(aspectRatio = 1.0)))
        assertEquals(PhotoProcessing.Geometry(875, 0, 2250, 3000, 1200, 1600), PhotoProcessing.geometry(4000, 3000, PhotoProcessing.Options(aspectRatio = 0.75)))
        assertEquals(PhotoProcessing.Geometry(0, 500, 1000, 1000, 1000, 1000), PhotoProcessing.geometry(1000, 2000, PhotoProcessing.Options(aspectRatio = 1.0)))
        assertEquals(PhotoProcessing.Geometry(0, 0, 800, 600, 800, 600), PhotoProcessing.geometry(800, 600, PhotoProcessing.Options()))
    }

    @Test
    fun `save, sweep, delete and the account reset`() {
        val app = "photo-test"
        val jpeg = byteArrayOf(0xFF.toByte(), 0xD8.toByte(), 1, 2, 3)
        val kept = PhotoStore.save(root, app, jpeg)
        val orphan = PhotoStore.save(root, app, jpeg)
        val recent = PhotoStore.save(root, app, jpeg)
        val other = PhotoStore.save(root, "other-app", jpeg)
        val dir = PhotoStore.directory(root, app)
        val old = System.currentTimeMillis() - 2 * PhotoStore.SWEEP_MIN_AGE_MS
        File(dir, "$kept.jpg").setLastModified(old)
        File(dir, "$orphan.jpg").setLastModified(old)

        val removed = PhotoStore.sweep(root, app, listOf("""[{"photo":"photo://$kept"}]"""))
        assertEquals(listOf(orphan), removed)
        assertTrue(File(dir, "$kept.jpg").exists())
        assertTrue(File(dir, "$recent.jpg").exists())

        val before = PhotoStore.generation.value
        PhotoStore.delete(root, app, recent)
        assertFalse(File(dir, "$recent.jpg").exists())
        assertTrue(PhotoStore.generation.value > before)

        // Account switch: clearPersistedData removes every app's photos.
        PhotoStore.clearAll(root)
        assertFalse(dir.exists())
        assertFalse(File(PhotoStore.directory(root, "other-app"), "$other.jpg").exists())
    }
}
