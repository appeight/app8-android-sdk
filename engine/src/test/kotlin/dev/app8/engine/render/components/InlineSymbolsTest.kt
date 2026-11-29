package dev.app8.engine.render.components

import android.graphics.Bitmap
import android.os.Looper
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.TextMeasurer
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.createFontFamilyResolver
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.LayoutDirection
import dev.app8.engine.App8Config
import dev.app8.engine.core.model.LabelProperties
import dev.app8.engine.core.model.style.Font
import dev.app8.engine.icons.MaterialSymbols
import dev.app8.engine.render.LocalRenderEnv
import dev.app8.engine.render.MemoryDataSource
import dev.app8.engine.render.RenderEnv
import dev.app8.engine.render.RenderNode
import dev.app8.engine.render.APP_JSON
import dev.app8.engine.render.session
import dev.app8.engine.runtime.App8Runtime
import dev.app8.engine.style.App8Appearance
import dev.app8.engine.style.App8FontProvider
import dev.app8.engine.style.TextSizer
import kotlinx.coroutines.Dispatchers
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.File
import kotlin.math.ceil
import kotlin.test.assertEquals
import kotlin.test.assertNotEquals
import kotlin.test.assertTrue

/** Symbol spans of a label (app8-dsl `components/label.md` "Inline symbols"). */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "w800dp-h1200dp-mdpi")
class InlineSymbolsTest {
    private val wj = InlineSymbols.WORD_JOINER
    private val ph = InlineSymbols.PLACEHOLDER
    private val check = MaterialSymbols.Glyph("check", 0xE5CA, false)

    private fun build(
        raw: String,
        vararg spans: LabelProperties.Span,
        base: Color = Color.Black,
        weight: Int = 400,
    ) = InlineSymbols.build(
        raw, spans.toList(), base, weight, capHeight = 0.7f,
        symbolName = { it },
        glyph = { if (it == "checkmark" || it == "star") check else null },
        color = { it?.let { c -> Color(android.graphics.Color.parseColor(c)) } },
    )

    private fun sym(at: Int? = null, name: String = "checkmark", color: String? = null, weight: Font.Weight? = null, scale: Double? = null, spacing: Double? = null) =
        LabelProperties.Span(symbol = name, at = at, color = color, weight = weight, scale = scale, spacing = spacing)

    // --- Building the text ---

    @Test
    fun `a symbol at the end follows the word, joined to it`() {
        val l = build("Added", sym(5))
        assertEquals("Added$wj$ph", l.text.text)
        assertEquals(1, l.placeholders.size)
        assertEquals(6, l.placeholders.single().start)
        assertEquals("Added", l.plain)
    }

    @Test
    fun `at is clamped to the text and defaults to its end`() {
        assertEquals("$ph${wj}Added", build("Added", sym(-3)).text.text)
        assertEquals("Added$wj$ph", build("Added", sym(999)).text.text)
        assertEquals("Added$wj$ph", build("Added", sym(null)).text.text)
    }

    @Test
    fun `no word joiner next to a space`() {
        assertEquals("Add $ph more", build("Add  more", sym(4)).text.text)
        assertEquals("Add ${ph}${wj}more", build("Add more", sym(4)).text.text)
        assertEquals("Add$wj$ph more", build("Add more", sym(3)).text.text)
    }

    @Test
    fun `symbols at one offset keep spans order, joined to each other`() {
        val l = build("ab", sym(1, color = "#FF0000"), sym(1, name = "star", color = "#00FF00"))
        assertEquals("a$wj$ph$wj$ph${wj}b", l.text.text)
        assertEquals(listOf(Color.Red, Color.Green), l.symbols.map { it.color })
        assertEquals(listOf(2, 4), l.placeholders.map { it.start })
    }

    @Test
    fun `an empty or unmapped symbol inserts nothing`() {
        assertEquals("Added", build("Added", sym(5, name = "")).text.text)
        assertEquals("Added", build("Added", sym(5, name = "   ")).text.text)
        assertEquals("Added", build("Added", sym(5, name = "no.such.symbol")).text.text)
        assertTrue(build("Added", sym(5, name = "")).placeholders.isEmpty())
    }

    @Test
    fun `range offsets count the text alone`() {
        val l = build(
            "Total 42",
            sym(0), LabelProperties.Span(6, 8, color = "#00FF00"), sym(7),
        )
        assertEquals("$ph${wj}Total 4$wj$ph${wj}2", l.text.text)
        val range = l.text.spanStyles.single()
        assertEquals(Color.Green, range.item.color)
        // "42" with the symbol between its digits.
        assertEquals("4$wj$ph${wj}2", l.text.text.substring(range.start, range.end))
    }

    @Test
    fun `a symbol takes the text color before it, its own color winning`() {
        val green = LabelProperties.Span(0, 5, color = "#00FF00")
        assertEquals(Color.Green, build("Added", green, sym(5)).symbols.single().color)
        assertEquals(Color.Black, build("Added more", green, sym(10)).symbols.single().color)
        // At 0: the first character's color.
        assertEquals(Color.Green, build("Added", green, sym(0)).symbols.single().color)
        assertEquals(Color.Red, build("Added", green, sym(5, color = "#FF0000")).symbols.single().color)
        assertEquals(Color.Blue, build("Added", sym(5), base = Color.Blue).symbols.single().color)
    }

    @Test
    fun `a symbol takes the font weight unless it has its own`() {
        assertEquals(400, build("Added", sym(5)).symbols.single().weight)
        assertEquals(600, build("Added", sym(5), weight = 600).symbols.single().weight)
        assertEquals(700, build("Added", sym(5, weight = Font.Weight.bold)).symbols.single().weight)
        assertEquals(100, build("Added", sym(5, weight = Font.Weight.ultraLight)).symbols.single().weight)
        // The symbol font's weight axis ends at 700.
        assertEquals(700, build("Added", sym(5, weight = Font.Weight.black)).symbols.single().weight)
    }

    @Test
    fun `a symbol's glyph is 1_2 scale em, its box scale wide, centred on the cap height`() {
        val one = build("Added", sym(5)).symbols.single()
        assertEquals(1.2f, one.em, 1e-5f)
        assertEquals(1f, one.box, 1e-5f)
        // Glyph centre (half an em above its baseline) at half the cap height above the text's.
        assertEquals(0.35f, one.height - (one.glyphBaseline - one.em / 2f), 1e-5f)
        val big = build("Added", sym(5, scale = 2.0)).symbols.single()
        assertEquals(2.4f, big.em, 1e-5f)
        assertEquals(0.35f, big.height - (big.glyphBaseline - big.em / 2f), 1e-5f)
        assertTrue(big.height > one.height)
    }

    @Test
    fun `spacing is added on the sides that touch a non-space character`() {
        fun sides(l: LabelText) = l.symbols.map { it.left to it.right }
        fun width(l: LabelText) = l.placeholders.map { it.item.width.value }
        assertEquals(listOf(0.25f to 0f), sides(build("Added", sym(5))))
        assertEquals(listOf(1.25f), width(build("Added", sym(5))))
        assertEquals(listOf(0f to 0.25f), sides(build("Added", sym(0))))
        assertEquals(listOf(0.25f to 0.25f), sides(build("Added", sym(2))))
        // Next to white space, or alone: none.
        assertEquals(listOf(0f to 0f), sides(build("Add  more", sym(4))))
        assertEquals(listOf(0f to 0.25f), sides(build("Add more", sym(4))))
        assertEquals(listOf(0.25f to 0f), sides(build("Add more", sym(3))))
        assertEquals(listOf(0f to 0f), sides(build("", sym())))
        assertEquals(listOf(1f), width(build("", sym())))
        // Glued, or wider; the box is scale wide.
        assertEquals(listOf(0f to 0f), sides(build("Added", sym(2, spacing = 0.0))))
        assertEquals(listOf(1f), width(build("Added", sym(5, spacing = 0.0))))
        assertEquals(listOf(2f + 0.5f), width(build("Added", sym(5, scale = 2.0, spacing = 0.5))))
        // Two symbols touching: both spacings, 0.5 em between them.
        assertEquals(listOf(0.25f to 0.25f, 0.25f to 0.25f), sides(build("ab", sym(1), sym(1, name = "star"))))
        assertEquals(listOf(0f to 0.25f, 0.25f to 0f), sides(build("", sym(), sym(name = "star"))))
        // The glyph is centred in the box, after the space before it.
        assertEquals(0.25f + 0.5f, build("Added", sym(5)).symbols.single().centre, 1e-5f)
    }

    @Test
    fun `the word joiner has no width and is not drawn`() {
        val m = TextMeasurer(fonts, density, LayoutDirection.Ltr)
        val style = androidx.compose.ui.text.TextStyle(fontSize = androidx.compose.ui.unit.TextUnit(17f, androidx.compose.ui.unit.TextUnitType.Sp))
        val plain = m.measure("Added", style).size
        assertEquals(plain, m.measure("Added$wj", style).size)
        assertEquals(plain, m.measure("Ad${wj}ded", style).size)
    }

    // --- The label, measured and drawn ---

    private val density = Density(3f)
    private val app = RuntimeEnvironment.getApplication()
    private val fonts = createFontFamilyResolver(app)
    private val provider = App8FontProvider { name, _ ->
        when (name) {
            "system" -> FontFamily.Default
            "Georgia" -> FontFamily.Serif
            else -> null
        }
    }

    private fun label(id: String, text: String, spans: String, style: String = """{"fontSize":17}""", props: String = "") =
        """{"type":"label","id":"$id","content":{"properties":{"text":"$text","spans":$spans$props},"style":{"text":$style}}}"""

    private val screen = """{"type":"screen","id":"s","content":{
      "variables":{"done":{"type":"boolean","initialValue":true}},
      "children":[
        ${label("plain", "Added", "[]")},
        ${label("added", "Added", """[{"symbol":"checkmark","at":5}]""")},
        ${label("expr", "Added", """[{"symbol":"{{done ? 'checkmark' : ''}}"}]""")},
        ${label("s15", "Added", """[{"from":0,"to":5,"color":"#1E7D32"},{"symbol":"checkmark","at":5}]""", """{"fontFamily":"Georgia","fontSize":15}""")},
        ${label("s28", "Added", """[{"from":0,"to":5,"color":"#1E7D32"},{"symbol":"checkmark","at":5}]""", """{"fontFamily":"Georgia","fontSize":28}""")},
        ${label("r28", "Added", """[{"symbol":"checkmark","at":5}]""", """{"fontSize":28}""")},
        ${label("wrap", "Added to your bag", """[{"symbol":"checkmark"}]""", """{"fontSize":17,"alignment":"center"}""", ""","numberOfLines":2""")},
        ${label("only", "", """[{"symbol":"checkmark"}]""")},
        ${label("stock", "In stock", """[{"from":0,"to":2,"color":"#1E7D32"},{"symbol":"checkmark.circle.fill","at":2}]""", """{"fontFamily":"Georgia","fontSize":28}""")},
        ${label("gap15", "Added", """[{"symbol":"checkmark","color":"#FF0000"}]""", """{"fontSize":15}""")},
        ${label("gap28", "Added", """[{"symbol":"checkmark","color":"#FF0000"}]""", """{"fontSize":28}""")},
        ${label("gap28glued", "Added", """[{"symbol":"checkmark","color":"#FF0000","spacing":0}]""", """{"fontSize":28}""")},
        ${label("cap28", "HHH", """[{"symbol":"checkmark","color":"#FF0000"}]""", """{"fontSize":28}""")},
        ${label("cap15", "HHH", """[{"symbol":"checkmark","color":"#FF0000"}]""", """{"fontSize":15}""")},
        ${label("capSerif", "HHH", """[{"symbol":"checkmark","color":"#FF0000"}]""", """{"fontFamily":"Georgia","fontSize":28}""")},
        ${label("under", "HHH", """[{"symbol":"checkmark","color":"#FF0000"}]""", """{"fontSize":28,"underline":true}""")},
        ${label("capBig", "HHH", """[{"symbol":"checkmark","color":"#FF0000","scale":2}]""", """{"fontSize":28}""")}
      ]}}"""

    private val rt = App8Runtime(app, MemoryDataSource(APP_JSON, mapOf("s" to screen)), App8Config(), Dispatchers.Unconfined, Dispatchers.Unconfined)
    private val session = session(rt)
    private val env = RenderEnv(rt, App8Appearance.Light, density, TextMeasurer(fonts, density, LayoutDirection.Ltr), provider, TextSizer.FollowSystem)
    private fun node(id: String): RenderNode = session.root.find(id)!!
    private fun measure(id: String, maxWidth: Double? = null) = LabelKind.traits(node(id), env).intrinsic!!.measure(maxWidth)!!

    @Test
    fun `the symbol is part of the label's size, and the line keeps its height`() {
        val plain = measure("plain")
        val added = measure("added")
        // The symbol's em is 1.2 × 17pt wide, plus nothing for the joiner.
        // The live-area box (scale × 17pt) plus 0.25 em before it, touching the word.
        assertEquals(17 + 0.25 * 17, added.width - plain.width, 0.5)
        assertEquals(plain.height, added.height, 0.01)
        assertEquals(added, measure("expr"))
    }

    @Test
    fun `an empty expression draws nothing and the signature follows the symbol`() {
        val before = LabelKind.traits(node("expr"), env).signature
        session.scope.store.setValue("done", false)
        val after = LabelKind.traits(node("expr"), env)
        assertNotEquals(before, after.signature)
        assertEquals(measure("plain"), after.intrinsic!!.measure(null))
    }

    @Test
    fun `a symbol alone is a line of text`() {
        val only = measure("only")
        assertEquals(17.0, only.width, 0.5)
        assertEquals(measure("plain").height, only.height, 0.01)
    }

    @Test
    fun `a wrapped label keeps the symbol with its word`() {
        val one = measure("wrap")
        val narrow = measure("wrap", wrapWidth)
        assertEquals(2 * measure("plain").height, narrow.height, 1.0)
        assertTrue(narrow.width < one.width)
        // The symbol is on the last line, with "bag".
        val l = LabelText("wrap")
        val layout = TextMeasurer(fonts, density, LayoutDirection.Ltr).measure(
            l.text, androidx.compose.ui.text.TextStyle(fontSize = androidx.compose.ui.unit.TextUnit(17f, androidx.compose.ui.unit.TextUnitType.Sp)),
            placeholders = l.placeholders, maxLines = 2,
            constraints = Constraints(maxWidth = ceil(wrapWidth * density.density).toInt()),
        )
        assertEquals(2, layout.lineCount)
        val symbolAt = l.placeholders.single().start
        assertEquals(1, layout.getLineForOffset(symbolAt))
        assertEquals(1, layout.getLineForOffset(l.text.text.indexOf("bag")))
    }

    private val wrapWidth: Double get() = measure("wrap").width * 0.7

    private fun LabelText(id: String): LabelText {
        val n = node(id)
        return InlineSymbols.build(
            "Added to your bag", (n.content.properties as LabelProperties).spans, Color.Black, 400, env.capHeightEm(androidx.compose.ui.text.TextStyle()),
            symbolName = { it }, glyph = { MaterialSymbols.resolve(app, it, null, id) }, color = { null },
        )
    }

    /** Draws the labels [ids] one under the other, centred, at their measured size (wrapped ones at [wrapWidth]). */
    private fun render(ids: List<String>, w: Int, gap: Int = 12, background: Color = Color(0xFFEFEFEF)): Bitmap {
        val px = { pt: Double -> ceil(pt * density.density - 0.01).toInt() }
        val sizes = ids.associateWith { if (it == "wrap") measure(it, wrapWidth) else measure(it) }
        val h = sizes.values.sumOf { px(it.height) + gap } + gap
        val activity = Robolectric.buildActivity(ComponentActivity::class.java).setup().get()
        activity.setContent {
            CompositionLocalProvider(LocalDensity provides density, LocalRenderEnv provides env) {
                Layout(
                    modifier = Modifier.background(Color.White),
                    content = {
                        for (id in ids) {
                            Box(Modifier.background(background), contentAlignment = androidx.compose.ui.Alignment.CenterStart) { LabelKind.Text(node(id)) }
                        }
                    },
                ) { measurables, _ ->
                    val placeables = measurables.mapIndexed { i, m ->
                        val s = sizes.getValue(ids[i])
                        m.measure(Constraints.fixed(if (ids[i] == "wrap") px(wrapWidth) else px(s.width), px(s.height)))
                    }
                    layout(w, h) {
                        var y = gap
                        for (p in placeables) {
                            p.place((w - p.width) / 2, y)
                            y += p.height + gap
                        }
                    }
                }
            }
        }
        shadowOf(Looper.getMainLooper()).idle()
        val content = activity.findViewById<android.view.ViewGroup>(android.R.id.content).getChildAt(0)
        val bitmap = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
        content.draw(android.graphics.Canvas(bitmap))
        return bitmap
    }

    private fun save(bitmap: Bitmap, name: String) {
        System.getenv("A8_SCREENSHOT_DIR")?.let { dir ->
            File(dir).mkdirs()
            File(dir, name).outputStream().use { bitmap.compress(Bitmap.CompressFormat.PNG, 100, it) }
        }
    }

    @Test
    fun `screenshot - symbols sized to the text`() {
        val bitmap = render(listOf("s15", "s28", "r28", "stock", "wrap"), 640)
        save(bitmap, "android-inline-symbols.png")
        val w = bitmap.width
        val pixels = IntArray(w * bitmap.height).also { bitmap.getPixels(it, 0, w, 0, 0, w, bitmap.height) }
        assertTrue(pixels.any { it != android.graphics.Color.WHITE && it != 0xFFEFEFEF.toInt() })
    }

    @Test
    fun `the symbol's middle is half the cap height above the baseline`() {
        for (id in listOf("cap28", "capSerif", "cap15", "capBig", "under")) {
            val bitmap = render(listOf(id), 600, background = Color.White)
            save(bitmap, "android-inline-symbols-$id.png")
            val w = bitmap.width
            val pixels = IntArray(w * bitmap.height).also { bitmap.getPixels(it, 0, w, 0, 0, w, bitmap.height) }
            fun rows(red: Boolean) = (0 until bitmap.height).filter { y ->
                (0 until w).any { x ->
                    val p = pixels[y * w + x]
                    val r = (p shr 16) and 0xFF
                    val g = (p shr 8) and 0xFF
                    if ((p ushr 24) < 128) false else if (red) r - g > 120 else r < 120 && g < 120
                }
            }
            // Underlined: the caps are the black rows above the underline.
            val caps = rows(red = false).let { r -> if (id == "under") r.takeWhile { it < r.last() - 3 } else r }
            val symbol = rows(red = true)
            val capMiddle = (caps.first() + caps.last() + 1) / 2f
            val symbolMiddle = (symbol.first() + symbol.last() + 1) / 2f
            assertEquals(capMiddle, symbolMiddle, 1.5f, "$id: caps ${caps.first()}..${caps.last()}, symbol ${symbol.first()}..${symbol.last()}")
        }
    }

    /** The ink gap between the word's last glyph (black) and the symbol (red), in em of [pt]. */
    private fun inkGap(id: String, pt: Double): Double {
        val bitmap = render(listOf(id), 600, background = Color.White)
        save(bitmap, "android-inline-symbols-$id.png")
        val w = bitmap.width
        val pixels = IntArray(w * bitmap.height).also { bitmap.getPixels(it, 0, w, 0, 0, w, bitmap.height) }
        fun ink(red: Boolean) = (0 until w).filter { x ->
            (0 until bitmap.height).any { y ->
                val p = pixels[y * w + x]
                val r = (p shr 16) and 0xFF
                val g = (p shr 8) and 0xFF
                (p ushr 24) >= 128 && if (red) r - g > 120 else r < 120 && g < 120
            }
        }
        val gapPx = ink(red = true).first() - ink(red = false).last() - 1
        return gapPx / (pt * density.density)
    }

    @Test
    fun `the gap between the word and the symbol is the spacing plus the glyphs' own bearings`() {
        val g15 = inkGap("gap15", 15.0)
        val g28 = inkGap("gap28", 28.0)
        val glued = inkGap("gap28glued", 28.0)
        println("inline symbol ink gap: 15pt %.3f em, 28pt %.3f em, 28pt spacing 0 %.3f em".format(g15, g28, glued))
        // 0.25 em of spacing, plus the check's bearing inside its live area and the "d"'s (about
        // 0.19 em together at 28pt; 15pt rounds to whole pixels of a 45 px em).
        assertEquals(0.25, g28 - glued, 0.03)
        assertTrue(g28 in 0.3..0.5, "gap at 28pt: $g28 em")
        assertTrue(g15 in 0.3..0.55, "gap at 15pt: $g15 em")
    }
}
