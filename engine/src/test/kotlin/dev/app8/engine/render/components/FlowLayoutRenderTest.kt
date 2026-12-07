package dev.app8.engine.render.components

import android.graphics.Bitmap
import android.os.Looper
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.text.TextMeasurer
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.createFontFamilyResolver
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import dev.app8.engine.actions.ActionDispatcher
import dev.app8.engine.core.layout.EdgeInsets
import dev.app8.engine.render.LocalDispatcher
import dev.app8.engine.render.LocalRenderEnv
import dev.app8.engine.render.RecordingHost
import dev.app8.engine.render.RecordingNavigator
import dev.app8.engine.render.RenderEnv
import dev.app8.engine.render.ScreenCanvas
import dev.app8.engine.render.ScreenSession
import dev.app8.engine.render.Solved
import dev.app8.engine.render.runtime
import dev.app8.engine.render.session
import dev.app8.engine.style.App8Appearance
import dev.app8.engine.style.App8FontProvider
import dev.app8.engine.style.TextSizer
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.File
import kotlin.math.abs
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/**
 * A wrapping `stackView` (stack-view.md, "Wrapping") and a `flow` collection (collections.md,
 * "Flow") drawn on a canvas: twelve size chips in a 343dp column. Both draw the same chips at
 * the same places. Set `A8_SCREENSHOT_DIR` to keep the PNGs.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "w800dp-h1200dp-mdpi")
class FlowLayoutRenderTest {
    private val titles = listOf("XS", "S", "M", "L", "XL", "XXL", "3XL", "One size", "EU 36", "EU 38", "EU 40", "EU 42")

    private val density = Density(2f)
    private val app = RuntimeEnvironment.getApplication()
    private val fonts = createFontFamilyResolver(app)
    private val provider = App8FontProvider { name, _ -> if (name == "system") FontFamily.Default else null }

    /** The chip: a light grey view with rounded corners, its label pinned 14 / 8 inside. */
    private fun chip(text: String, hidden: String = "false") = """{"type":"view","content":{
        "properties":{"isHidden":$hidden},
        "style":{"material":[{"id":"bg","type":"fill","content":{"solid":"#E5E5EA"}},{"id":"r","type":"corner","content":{"radius":6}}]},
        "children":[{"type":"label","content":{
          "properties":{"text":"$text","numberOfLines":1},
          "style":{"text":{"fontSize":15,"color":"#1C1C1E"}},
          "layout":{"constraints":[
            {"type":"leading","target":"superview","constant":14},{"type":"trailing","target":"superview","constant":-14},
            {"type":"top","target":"superview","constant":8},{"type":"bottom","target":"superview","constant":-8}]}}}]}}"""

    private fun wrapStack(lineAlignment: String, hide: String?) = """{"type":"stackView","id":"chips","content":{
        "properties":{"axis":"horizontal","wrap":true,"spacing":8,"lineSpacing":8,"alignment":"center","lineAlignment":"$lineAlignment"},
        "children":[${titles.joinToString(",") { chip(if (it == "EU 42") "{{lastTitle}}" else it, if (it == hide) "true" else "false") }}]}}"""

    private fun flowCollection(lineAlignment: String) = """{"type":"collection","id":"chips","content":{
        "properties":{"data":"{{sizes}}"},
        "layout":{"type":"flow","itemSpacing":8,"lineSpacing":8,"lineAlignment":"$lineAlignment","estimatedItemWidth":56},
        "template":${chip("{{item.title}}{{suffix}}", "\"{{item.hidden || (hideEU && item.group == 'eu')}}\"")}}}"""

    /** A scrolling page: a heading, the chips and a line under them (which moves with their height). */
    private fun screen(chips: String, hide: String?) = """{"type":"screen","id":"s","content":{
      "variables":{
        "lastTitle":{"type":"string","initialValue":"EU 42"},
        "suffix":{"type":"string","initialValue":""},
        "hideEU":{"type":"boolean","initialValue":false},
        "sizes":{"type":"array","initialValue":[${titles.joinToString(",") { """{"id":"$it","title":"$it","hidden":${it == hide},"group":"${if (it.startsWith("EU")) "eu" else "x"}"}""" }}]}},
      "style":{"backgroundColor":"#FFFFFF"},
      "children":[{"type":"scrollView","content":{"layout":{"leading":0,"trailing":0,"top":0,"bottom":0},"children":[
        {"type":"stackView","content":{
          "properties":{"axis":"vertical","spacing":12},
          "layout":{"leading":16,"trailing":-16,"top":16,"bottom":-16},
          "children":[
            {"type":"label","content":{"properties":{"text":"Size"},"style":{"text":{"fontSize":17,"fontWeight":"semibold"}}}},
            $chips,
            {"type":"view","id":"below","content":{"properties":{},"style":{"material":[{"id":"bar","type":"fill","content":{"solid":"#007AFF"}}]},"layout":{"height":4}}}
          ]}}]}}]}}"""

    private class Rendered(val bitmap: Bitmap, val session: ScreenSession, val solved: () -> Solved, val width: androidx.compose.runtime.MutableState<Int>)

    private fun render(chips: String, hide: String? = null, rtl: Boolean = false, widthDp: Int = 375, heightDp: Int = 300): Rendered {
        val rt = runtime(mapOf("s" to screen(chips, hide)))
        val session = session(rt)
        val dir = if (rtl) LayoutDirection.Rtl else LayoutDirection.Ltr
        val env = RenderEnv(rt, App8Appearance.Light, density, TextMeasurer(fonts, density, dir), provider, TextSizer.FollowSystem, dir)
        val dispatcher = ActionDispatcher(rt, RecordingNavigator(), RecordingHost())
        val width = mutableStateOf(widthDp)
        val activity = Robolectric.buildActivity(ComponentActivity::class.java).setup().get()
        activity.setContent {
            CompositionLocalProvider(LocalDensity provides density, LocalLayoutDirection provides dir, LocalRenderEnv provides env, LocalDispatcher provides dispatcher) {
                Box(Modifier.size(width.value.dp, heightDp.dp).background(Color.White)) {
                    ScreenCanvas(session, EdgeInsets.ZERO)
                }
            }
        }
        settle()
        val bitmap = snapshot(activity, widthDp, heightDp)
        // The screen's solve, as ScreenCanvas makes it (through the solve cache), at the current width.
        val solved = {
            val (tree, signature) = dev.app8.engine.render.LayoutTree.build(session.root, env, isRoot = true)
            rt.solveCache.solve(tree, signature, dev.app8.engine.core.layout.LayoutBounds(width.value.toDouble(), heightDp.toDouble()), EdgeInsets.ZERO, density.density.toDouble())
        }
        return Rendered(bitmap, session, solved, width)
    }

    /** Lets recomposition, layout and a frame run after a state change. */
    private fun settle() = repeat(5) { androidx.compose.runtime.snapshots.Snapshot.sendApplyNotifications(); shadowOf(Looper.getMainLooper()).idleFor(java.time.Duration.ofMillis(50)) }

    private fun snapshot(activity: ComponentActivity, widthDp: Int, heightDp: Int): Bitmap {
        val content = activity.findViewById<android.view.ViewGroup>(android.R.id.content).getChildAt(0)
        val bitmap = Bitmap.createBitmap((widthDp * density.density).toInt(), (heightDp * density.density).toInt(), Bitmap.Config.ARGB_8888)
        content.draw(android.graphics.Canvas(bitmap))
        return bitmap
    }

    private fun save(bitmap: Bitmap, name: String) {
        System.getenv("A8_SCREENSHOT_DIR")?.let { dir ->
            File(dir).mkdirs()
            File(dir, name).outputStream().use { bitmap.compress(Bitmap.CompressFormat.PNG, 100, it) }
        }
    }

    /** One chip on screen, in dp. */
    private data class Span(val left: Double, val right: Double)

    /**
     * The chips' lines, read from the pixels: bands of rows holding the chip grey, and in each
     * band the grey spans 6dp below its top (past the corner, above the text).
     */
    private fun lines(b: Bitmap): List<Pair<Double, List<Span>>> {
        val w = b.width
        val px = IntArray(w * b.height).also { b.getPixels(it, 0, w, 0, 0, w, b.height) }
        fun grey(p: Int) = abs(((p shr 16) and 0xFF) - 0xE5) <= 2 && abs(((p shr 8) and 0xFF) - 0xE5) <= 2 && abs((p and 0xFF) - 0xEA) <= 2
        val rows = (0 until b.height).filter { y -> (0 until w).count { grey(px[y * w + it]) } > 4 }
        val bands = ArrayList<IntRange>()
        for (y in rows) if (bands.isNotEmpty() && bands.last().last == y - 1) bands[bands.size - 1] = bands.last().first..y else bands += y..y
        val d = density.density.toDouble()
        return bands.map { band ->
            val y = band.first + (6 * d).toInt()
            val spans = ArrayList<Span>()
            var x = 0
            while (x < w) {
                if (grey(px[y * w + x])) {
                    val start = x
                    while (x < w && grey(px[y * w + x])) x++
                    spans += Span(start / d, x / d)
                } else x++
            }
            band.first / d to spans
        }
    }

    private fun assertClose(expected: Double, actual: Double, message: String, tolerance: Double = 1.0) =
        assertTrue(abs(expected - actual) <= tolerance, "$message: expected $expected, was $actual")

    private fun checkLines(lines: List<Pair<Double, List<Span>>>, count: Int, align: String, rtl: Boolean = false) {
        assertEquals(count, lines.sumOf { it.second.size }, "chips drawn: $lines")
        assertTrue(lines.size >= 2, "the chips wrap: $lines")
        for ((n, line) in lines.withIndex()) {
            val spans = line.second
            val left = spans.first().left
            val right = spans.last().right
            assertTrue(right - left <= 343.5, "line $n fits the 343dp column")
            // 8dp between neighbours.
            for (i in 1 until spans.size) assertClose(8.0, spans[i].left - spans[i - 1].right, "gap in line $n")
            when {
                align == "center" -> assertClose(16 + 343 / 2.0, (left + right) / 2, "line $n centred")
                rtl -> assertClose(359.0, right, "line $n from the right edge")
                else -> assertClose(16.0, left, "line $n from the left edge")
            }
            if (n > 0) {
                // Chips are 8 + text + 8 tall, 8dp apart: line tops at a fixed pitch.
                val pitch = lines[1].first - lines[0].first
                assertClose(lines[0].first + n * pitch, line.first, "line $n top")
            }
        }
        if (lines.size < 2) return
        // A line breaks only when the next chip does not fit after it.
        for (n in 0 until lines.size - 1) {
            val spans = lines[n].second
            val next = lines[n + 1].second.let { if (rtl) it.last() else it.first() }
            assertTrue((spans.last().right - spans.first().left) + 8 + (next.right - next.left) > 343 - 1, "line $n could hold the next chip")
        }
    }

    private fun variant(kind: String, name: String, align: String = "leading", hide: String? = null, rtl: Boolean = false): List<Pair<Double, List<Span>>> {
        val chips = if (kind == "stack") wrapStack(align, hide) else flowCollection(align)
        val r = render(chips, hide, rtl)
        save(r.bitmap, "$kind-$name.png")
        val lines = lines(r.bitmap)
        checkLines(lines, if (hide == null) 12 else 11, align, rtl)
        return lines
    }

    @Test
    fun `wrapping stack and flow collection draw the same chips`() {
        val stack = variant("stack", "leading")
        val flow = variant("flow", "leading")
        assertEquals(stack.map { l -> l.second.size }, flow.map { l -> l.second.size }, "same lines")
        for ((a, b) in stack.flatMap { it.second }.zip(flow.flatMap { it.second })) {
            assertClose(a.left, b.left, "chip left")
            assertClose(a.right, b.right, "chip right")
        }
    }

    @Test
    fun `center lines`() {
        variant("stack", "center", align = "center")
        variant("flow", "center", align = "center")
    }

    @Test
    fun `a hidden chip takes no room`() {
        val stack = variant("stack", "hidden", hide = "XL")
        val flow = variant("flow", "hidden", hide = "XL")
        // "XXL" moves into the hidden chip's place: same left edge as "XL" had, 8dp after "L".
        val full = lines(render(wrapStack("leading", null)).bitmap).first().second
        assertClose(full[4].left, stack.first().second[4].left, "stack: XXL in XL's place")
        assertClose(full[4].left, flow.first().second[4].left, "flow: XXL in XL's place")
    }

    @Test
    fun `right to left flows from the right edge`() {
        val stack = variant("stack", "rtl", rtl = true)
        val flow = variant("flow", "rtl", rtl = true)
        // The first chip ("XS", the narrowest of the first line's start) sits at the right.
        val ltr = lines(render(wrapStack("leading", null)).bitmap)
        assertEquals(ltr.map { it.second.size }, stack.map { it.second.size })
        assertClose(ltr[0].second[0].right - ltr[0].second[0].left, stack[0].second.last().right - stack[0].second.last().left, "XS is the rightmost")
        assertEquals(stack.map { it.second.size }, flow.map { it.second.size })
    }

    @Test
    fun `the stack hugs its lines and follows text and width changes`() {
        val r = render(wrapStack("leading", null))
        val chips = { r.solved().absolute.entries.firstOrNull { it.key.endsWith("chips") }?.value ?: error("no chips in ${r.solved().absolute.keys}") }
        val below = { r.solved().absolute.entries.first { it.key.endsWith("below") }.value }
        val before = chips()
        // The view under the stack sits 12dp under its last line.
        assertClose(before.maxY + 12, below().y, "below the stack")
        assertTrue(before.height > 2 * 30, "several lines tall: $before")
        // A long last title: one more line.
        r.session.scope.store.setValue("lastTitle", "EU 42 and a much longer title than the rest")
        settle()
        val longer = chips()
        assertTrue(longer.height > before.height + 20, "taller after the text change: $before -> $longer")
        assertClose(longer.maxY + 12, below().y, "below moves down")
        // A narrower window: more lines.
        r.session.scope.store.setValue("lastTitle", "EU 42")
        r.width.value = 300
        settle()
        val narrow = chips()
        assertClose(300.0 - 32, narrow.width, "the stack follows its column")
        assertTrue(narrow.height > before.height, "more lines when narrower: $before -> $narrow")
    }

    @Test
    fun `the flow collection sizes to its lines and follows text and visibility changes`() {
        val r = render(flowCollection("leading"))
        val chips = { r.solved().absolute.entries.firstOrNull { it.key.endsWith("chips") }?.value ?: error("no chips in ${r.solved().absolute.keys}") }
        val below = { r.solved().absolute.entries.first { it.key.endsWith("below") }.value }
        val lineCount = lines(r.bitmap).size
        val before = chips()
        // As tall as its lines: n chips of equal height and n - 1 line gaps of 8.
        val chipHeight = (before.height - 8 * (lineCount - 1)) / lineCount
        assertTrue(chipHeight in 30.0..40.0, "chip height $chipHeight from $before over $lineCount lines")
        assertClose(before.maxY + 12, below().y, "below the collection")
        // A longer text on every chip (a screen variable, not the data): more lines, taller.
        r.session.scope.store.setValue("suffix", " long")
        settle()
        val longer = chips()
        assertTrue(longer.height > before.height + 20, "taller after the text change: $before -> $longer")
        assertClose(longer.maxY + 12, below().y, "below moves down")
        // Hiding chips (`isHidden` bound to a screen variable): they leave their lines, the collection gets shorter.
        r.session.scope.store.setValue("suffix", "")
        r.session.scope.store.setValue("hideEU", true)
        settle()
        val fewer = chips()
        assertTrue(fewer.height < before.height - 20, "shorter with four chips hidden: $before -> $fewer")
    }
}
