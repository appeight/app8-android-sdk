package dev.app8.engine.runtime

import android.content.Context
import android.graphics.Bitmap
import android.graphics.ImageDecoder
import android.net.Uri
import java.io.File
import java.util.UUID
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow

/**
 * Photos (app8-dsl `docs/photos.md`): JPEG files `capturePhoto` stored, named by the id in their
 * `photo://<id>` reference. Storage: `filesDir/app8/<appId>/photos/<id>.jpg` (app-private).
 */
internal object PhotoStore {
    const val SCHEME: String = "photo://"

    /** Photos younger than this survive the launch cleanup even when nothing mentions them. */
    const val SWEEP_MIN_AGE_MS: Long = 60L * 60 * 1000

    private val ID = Regex("^[0-9a-f]{8}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{12}$")

    /** Bumped on every delete, so images showing a deleted photo reload (and draw nothing). */
    private val _generation = MutableStateFlow(0)
    val generation: StateFlow<Int> = _generation

    /** The id of a `photo://` reference, or null. */
    fun photoId(value: Any?): String? {
        val s = value as? String ?: return null
        if (!s.startsWith(SCHEME)) return null
        return s.removePrefix(SCHEME).takeIf { ID.matches(it) }
    }

    fun reference(id: String): String = SCHEME + id

    fun root(context: Context): File = File(context.applicationContext.filesDir, "app8")

    fun directory(context: Context, appId: String): File = directory(root(context), appId)

    fun directory(root: File, appId: String): File = File(File(root, sanitized(appId)), "photos")

    fun file(context: Context, appId: String, id: String): File = File(directory(context, appId), "$id.jpg")

    private fun sanitized(appId: String): String =
        appId.map { if (it.isLetterOrDigit() || it in "-_.") it else '_' }.joinToString("")
            .takeUnless { it.isEmpty() || it == "." || it == ".." } ?: "default"

    fun save(context: Context, appId: String, jpeg: ByteArray): String = save(root(context), appId, jpeg)

    /** Writes a JPEG under [root] and returns its new id. */
    fun save(root: File, appId: String, jpeg: ByteArray): String {
        val dir = directory(root, appId).apply { mkdirs() }
        val id = UUID.randomUUID().toString()
        val tmp = File(dir, "$id.tmp")
        tmp.writeBytes(jpeg)
        check(tmp.renameTo(File(dir, "$id.jpg"))) { "could not store the photo" }
        return id
    }

    fun delete(context: Context, appId: String, id: String) = delete(root(context), appId, id)

    fun delete(root: File, appId: String, id: String) {
        File(directory(root, appId), "$id.jpg").delete()
        _generation.value++
    }

    fun sweep(context: Context, appId: String, persistedJson: Collection<String>): List<String> =
        sweep(root(context), appId, persistedJson)

    /**
     * The launch cleanup: removes photos older than an hour whose id appears in none of
     * [persistedJson] (the app's stored persisted values). Returns the removed ids.
     */
    fun sweep(root: File, appId: String, persistedJson: Collection<String>, now: Long = System.currentTimeMillis()): List<String> {
        val files = directory(root, appId).listFiles { f: File -> f.name.endsWith(".jpg") } ?: return emptyList()
        val text = persistedJson.joinToString("\n")
        val removed = files.filter { now - it.lastModified() >= SWEEP_MIN_AGE_MS && !text.contains(it.nameWithoutExtension) }
        removed.forEach { it.delete() }
        if (removed.isNotEmpty()) _generation.value++
        return removed.map { it.nameWithoutExtension }
    }

    /** `App8.clearPersistedData`: every app's photos. */
    fun clearAll(context: Context) = clearAll(root(context))

    fun clearAll(root: File) {
        root.listFiles()?.forEach { File(it, "photos").deleteRecursively() }
        _generation.value++
    }
}

/** Downscale, crop (centred on the subject when one is found) and JPEG-encode a captured photo (docs/photos.md). */
internal object PhotoProcessing {
    /** `capturePhoto.subject` (0.7.21). Android looks only for faces; the others give a null focus. */
    @Suppress("EnumEntryName")
    enum class Subject {
        hands, faces, salient;

        companion object {
            fun of(raw: String?): Subject? = entries.firstOrNull { it.name == raw }
        }
    }

    data class Options(
        val maxDimension: Int = 1600,
        val quality: Double = 0.8,
        val aspectRatio: Double? = null,
        val subject: Subject? = null,
    ) {
        companion object {
            /** `maxDimension` clamped to 256…4096, `quality` to 0.1…1; numbers given as strings accepted. */
            fun of(maxDimension: Any?, quality: Any?, aspectRatio: Any?, subject: Subject? = null): Options {
                fun num(v: Any?): Double? = when (v) {
                    is Number -> v.toDouble().takeIf { it.isFinite() }
                    is String -> v.trim().toDoubleOrNull()
                    else -> null
                }
                return Options(
                    maxDimension = num(maxDimension)?.let { min(4096, max(256, it.roundToInt())) } ?: 1600,
                    quality = num(quality)?.let { min(1.0, max(0.1, it)) } ?: 0.8,
                    aspectRatio = num(aspectRatio)?.takeIf { it > 0 },
                    subject = subject,
                )
            }
        }
    }

    /** A point in an image, 0…1 from the top-left corner. */
    data class Focus(val x: Double, val y: Double)

    data class Geometry(val cropX: Int, val cropY: Int, val cropW: Int, val cropH: Int, val width: Int, val height: Int) {
        /** [focus] (in the w×h image) measured in the cropped image, 0…1; null stays null. */
        fun inCrop(focus: Focus?, w: Int, h: Int): Focus? = focus?.let {
            Focus(
                ((it.x * w - cropX) / cropW).coerceIn(0.0, 1.0),
                ((it.y * h - cropY) / cropH).coerceIn(0.0, 1.0),
            )
        }
    }

    /**
     * The crop (in upright pixels) and the output size for a w×h image. With [focus], the
     * `aspectRatio` crop is centred on it as far as the image's edges allow; else on the centre.
     */
    fun geometry(w: Int, h: Int, o: Options, focus: Focus? = null): Geometry {
        var sw = w.toDouble()
        var sh = h.toDouble()
        o.aspectRatio?.let { r -> if (w.toDouble() / h > r) sw = Math.round(h * r).toDouble() else sh = Math.round(w / r).toDouble() }
        val scale = min(1.0, o.maxDimension / max(sw, sh))
        fun origin(size: Int, crop: Double, f: Double?): Int {
            val slack = (size - crop).coerceAtLeast(0.0)
            if (f == null) return Math.round(slack / 2).toInt()
            return Math.round((f * size - crop / 2).coerceIn(0.0, slack)).toInt()
        }
        return Geometry(
            cropX = origin(w, sw, focus?.x), cropY = origin(h, sh, focus?.y),
            cropW = sw.toInt(), cropH = sh.toInt(),
            width = max(1, Math.round(sw * scale).toInt()), height = max(1, Math.round(sh * scale).toInt()),
        )
    }

    /** Decodes [uri] upright (ImageDecoder applies the EXIF orientation), crops, scales and encodes. */
    fun encode(context: Context, uri: Uri, o: Options): Encoded {
        val source = ImageDecoder.createSource(context.contentResolver, uri)
        val bitmap = ImageDecoder.decodeBitmap(source) { decoder, info, _ ->
            decoder.allocator = ImageDecoder.ALLOCATOR_SOFTWARE
            val g = geometry(info.size.width, info.size.height, o)
            // Decode at most twice the output size, never larger than the image.
            val sample = max(1.0, min(g.cropW.toDouble() / (g.width * 2), g.cropH.toDouble() / (g.height * 2)))
            if (sample > 1.0) decoder.setTargetSize((info.size.width / sample).roundToInt(), (info.size.height / sample).roundToInt())
        }
        return encode(bitmap, o)
    }

    /**
     * Finds the subject in the (downscaled, uncropped) upright bitmap, crops on it and scales,
     * then encodes (JPEG carries no metadata from a Bitmap). Call off the main thread.
     */
    fun encode(bitmap: Bitmap, o: Options): Encoded {
        val focus = when (o.subject) {
            Subject.faces -> FaceFinder.find(bitmap)
            Subject.hands, Subject.salient, null -> null
        }
        val g = geometry(bitmap.width, bitmap.height, o, focus)
        val cropped = Bitmap.createBitmap(bitmap, g.cropX, g.cropY, g.cropW, g.cropH)
        val scaled = if (g.width == g.cropW && g.height == g.cropH) cropped else Bitmap.createScaledBitmap(cropped, g.width, g.height, true)
        val out = java.io.ByteArrayOutputStream()
        scaled.compress(Bitmap.CompressFormat.JPEG, (o.quality * 100).roundToInt(), out)
        val f = g.inCrop(focus, bitmap.width, bitmap.height)
        return Encoded(out.toByteArray(), g.width, g.height, f?.x, f?.y)
    }

    class Encoded(val jpeg: ByteArray, val width: Int, val height: Int, val focusX: Double? = null, val focusY: Double? = null)
}

/**
 * `subject: "faces"` with the platform [android.media.FaceDetector] (no extra library): the
 * centre of the box around every face found, 0…1 in the bitmap, or null.
 */
internal object FaceFinder {
    /** Longest side the detector looks at: faces stay large enough, detection stays fast. */
    const val MAX_SIDE: Int = 640
    private const val MAX_FACES = 8

    fun find(bitmap: Bitmap): PhotoProcessing.Focus? = try {
        detect(bitmap)
    } catch (e: Throwable) {
        // A detector that cannot run here (no native support) finds nothing.
        if (e is InterruptedException) throw e
        null
    }

    private fun detect(bitmap: Bitmap): PhotoProcessing.Focus? {
        if (bitmap.width < 2 || bitmap.height < 2) return null
        val scale = min(1.0, MAX_SIDE.toDouble() / max(bitmap.width, bitmap.height))
        // The detector needs RGB_565 and an even width.
        val w = max(2, (bitmap.width * scale).roundToInt()).let { it - it % 2 }
        val h = max(1, (bitmap.height * scale).roundToInt())
        val small = androidx.core.graphics.createBitmap(w, h, Bitmap.Config.RGB_565)
        android.graphics.Canvas(small).drawBitmap(bitmap, null, android.graphics.Rect(0, 0, w, h), android.graphics.Paint(android.graphics.Paint.FILTER_BITMAP_FLAG))
        val faces = arrayOfNulls<android.media.FaceDetector.Face>(MAX_FACES)
        val count = android.media.FaceDetector(w, h, MAX_FACES).findFaces(small, faces)
        small.recycle()
        val boxes = faces.take(count).filterNotNull().map { face ->
            val mid = android.graphics.PointF().also { face.getMidPoint(it) }
            val eyes = face.eyesDistance().toDouble()
            // The face around the eyes: about two eye distances wide, from one above the eyes to 1.5 below.
            doubleArrayOf(mid.x - eyes, mid.y - eyes, mid.x + eyes, mid.y + 1.5 * eyes)
        }
        return unionCentre(boxes, w, h)
    }

    /** The centre of the union of [boxes] (left, top, right, bottom in a w×h image), 0…1; null without boxes. */
    fun unionCentre(boxes: List<DoubleArray>, w: Int, h: Int): PhotoProcessing.Focus? {
        if (boxes.isEmpty() || w <= 0 || h <= 0) return null
        val left = boxes.minOf { it[0] }.coerceIn(0.0, w.toDouble())
        val top = boxes.minOf { it[1] }.coerceIn(0.0, h.toDouble())
        val right = boxes.maxOf { it[2] }.coerceIn(0.0, w.toDouble())
        val bottom = boxes.maxOf { it[3] }.coerceIn(0.0, h.toDouble())
        return PhotoProcessing.Focus(((left + right) / 2 / w).coerceIn(0.0, 1.0), ((top + bottom) / 2 / h).coerceIn(0.0, 1.0))
    }
}
