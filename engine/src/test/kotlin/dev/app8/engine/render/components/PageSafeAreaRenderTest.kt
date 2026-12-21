package dev.app8.engine.render.components

import android.graphics.Bitmap
import android.os.Looper
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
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
import kotlin.test.assertEquals

/**
 * A full-page list (`itemHeight: "fill"`, collections.md "Vertical Paging") adds no safe-area
 * insets, so its pages clear the bars with `safeArea` pins: the page's safe area is the part of
 * the screen's it reaches under, tab bar included.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "w800dp-h1200dp-mdpi")
class PageSafeAreaRenderTest {
    private val density = Density(2f)

    private fun line(id: String, color: String, edge: String, constant: Int) = """{"type":"view","id":"$id","content":{
        "style":{"material":[{"id":"$id-fill","type":"fill","content":{"solid":"$color"}}]},
        "layout":{"height":4,"constraints":[
          {"type":"leading","target":"superview"},{"type":"trailing","target":"superview"},
          {"type":"$edge","target":"safeArea","constant":$constant}]}}}"""

    private fun screen(paging: Boolean, listBottom: String) = """{"type":"screen","id":"s","content":{
      "variables":{"pages":{"type":"array","initialValue":[{"id":"a"},{"id":"b"}]}},
      "style":{"backgroundColor":"#FFFFFF"},
      "children":[{"type":"collection","id":"feed","content":{
        "properties":{"data":"{{pages}}","layout":{"type":"vertical",${if (paging) "\"pagingStyle\":\"paging\"," else ""}"itemHeight":"fill"}},
        "layout":{"constraints":[
          {"type":"top","target":"superview"},{"type":"leading","target":"superview"},
          {"type":"trailing","target":"superview"},{"type":"bottom","target":"$listBottom"}]},
        "template":{"type":"view","content":{"children":[
          ${line("head", "#FF0000", "top", 10)},${line("foot", "#0000FF", "bottom", -20)}]}}}}]}}"""

    private fun render(json: String, insets: EdgeInsets): Bitmap {
        val rt = runtime(mapOf("s" to json))
        val session = session(rt)
        val fonts = createFontFamilyResolver(RuntimeEnvironment.getApplication())
        val provider = App8FontProvider { name, _ -> if (name == "system") FontFamily.Default else null }
        val env = RenderEnv(rt, App8Appearance.Light, density, TextMeasurer(fonts, density, LayoutDirection.Ltr), provider, TextSizer.FollowSystem, LayoutDirection.Ltr)
        val dispatcher = ActionDispatcher(rt, RecordingNavigator(), RecordingHost())
        val activity = Robolectric.buildActivity(ComponentActivity::class.java).setup().get()
        activity.setContent {
            CompositionLocalProvider(LocalDensity provides density, LocalRenderEnv provides env, LocalDispatcher provides dispatcher) {
                Box(Modifier.size(375.dp, 500.dp)) { ScreenCanvas(session, insets) }
            }
        }
        repeat(5) { shadowOf(Looper.getMainLooper()).idleFor(java.time.Duration.ofMillis(50)) }
        return Bitmap.createBitmap(750, 1000, Bitmap.Config.ARGB_8888).also {
            activity.findViewById<android.view.ViewGroup>(android.R.id.content).getChildAt(0).draw(android.graphics.Canvas(it))
        }
    }

    /** Top and bottom of the first band of [color], in dp. */
    private fun band(b: Bitmap, color: Int): Pair<Double, Double> {
        val rows = (0 until b.height).filter { b.getPixel(b.width / 2, it) == color }
        val first = rows.first()
        val last = generateSequence(first) { y -> (y + 1).takeIf { it in rows } }.last()
        return first / 2.0 to (last + 1) / 2.0
    }

    /**
     * Each safe area in a render of its own: after another test class, Robolectric's shared main
     * looper no longer recomposes a running composition, so a live change cannot be shown here.
     */
    private fun check(paging: Boolean) {
        for (bar in listOf(83.0, 120.0)) {
            val b = render(screen(paging, "superview"), EdgeInsets(top = 50.0, bottom = bar))
            assertEquals(60.0, band(b, RED).first, "10 below the status bar")
            assertEquals(500.0 - bar - 20, band(b, BLUE).second, "20 above a bar of $bar")
        }
    }

    @Test
    fun `a pager's page clears the bars`() = check(paging = true)

    @Test
    fun `a full-height list's item clears the bars`() = check(paging = false)

    @Test
    fun `a list that ends above the bars has nothing to clear at the bottom`() {
        val b = render(screen(paging = true, listBottom = "safeArea"), EdgeInsets(top = 50.0, bottom = 83.0))
        assertEquals(500.0 - 83 - 20, band(b, BLUE).second)
    }

    private companion object {
        const val RED = 0xFFFF0000.toInt()
        const val BLUE = 0xFF0000FF.toInt()
    }
}
