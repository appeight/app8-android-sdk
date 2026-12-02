package dev.app8.engine.render

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.Velocity
import dev.app8.engine.core.model.Gestures
import org.junit.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** `content.gestures.pan`: value math, drag/tap recognition, and writes through the store. */
class PanBindingTest {
    private val all = Gestures.Pan("tx", "ty", "vx", "vy", "lx", "ly")
    private val size = IntSize(600, 300) // 200 × 100 dp at density 3

    @Test
    fun valuesAreInTheViewsPoints() {
        val v = PanValues.of(all, Offset(30f, -60f), Velocity(300f, 900f), Offset(150f, 90f), size, density = 3f)
        assertEquals(mapOf("tx" to 10.0, "ty" to -20.0, "vx" to 100.0, "vy" to 300.0, "lx" to 50.0, "ly" to 30.0), v)
    }

    @Test
    fun locationsAreClampedToTheViewsBounds() {
        val v = PanValues.of(all, Offset.Zero, Velocity.Zero, Offset(-90f, 450f), size, density = 3f)
        assertEquals(0.0, v["lx"])
        assertEquals(100.0, v["ly"])
        // Translation is not clamped: it follows the finger past the edge.
        assertEquals(-40.0, PanValues.of(all, Offset(-120f, 0f), Velocity.Zero, Offset(-90f, 0f), size, 3f)["tx"])
    }

    @Test
    fun onlyNamedVariablesAreWritten() {
        val v = PanValues.of(Gestures.Pan(locationY = "dragY"), Offset(3f, 3f), Velocity(1f, 1f), Offset(3f, 6f), size, 3f)
        assertEquals(mapOf("dragY" to 2.0), v)
    }

    @Test
    fun aDragStartsPastTheSlopAndTracksTheFinger1to1() {
        val t = PanTracker(all, density = 2f, touchSlopPx = 16f)
        t.down(Offset(100f, 100f), 0)
        assertNull(t.move(Offset(110f, 100f), 16, size), "within the slop nothing is written")
        assertFalse(t.dragging)
        val v = t.move(Offset(140f, 100f), 32, size)!!
        assertTrue(t.dragging)
        // Measured from the touch-down point: no jump by the slop.
        assertEquals(20.0, v["tx"])
        assertEquals(0.0, v["ty"])
        assertEquals(70.0, v["lx"])
        assertTrue(v.getValue("vx") > 0.0, "moving right has a positive velocity")
        val end = t.up(Offset(160f, 100f), 48, size)!!
        assertEquals(30.0, end["tx"])
        assertEquals(80.0, end["lx"])
    }

    @Test
    fun aTapSetsTheLocationWithZeroTranslationAndVelocity() {
        val t = PanTracker(all, density = 2f, touchSlopPx = 16f)
        t.down(Offset(40f, 60f), 0)
        val v = t.up(Offset(42f, 60f), 80, size)!!
        assertFalse(t.dragging)
        assertEquals(mapOf("tx" to 0.0, "ty" to 0.0, "vx" to 0.0, "vy" to 0.0, "lx" to 21.0, "ly" to 30.0), v)
    }

    @Test
    fun aTapWritesNothingWithoutALocationBinding() {
        val t = PanTracker(Gestures.Pan(translationX = "tx"), density = 2f, touchSlopPx = 16f)
        t.down(Offset(40f, 60f), 0)
        assertNull(t.up(Offset(40f, 60f), 80, size))
    }

    private val screen = """{"id":"s","type":"screen","content":{
      "variables":{
        "split":{"type":"number","initialValue":100},
        "ratio":{"type":"number","computed":"{{ split / 200 }}"}
      },
      "children":[
        {"id":"compare","type":"view","content":{"gestures":{"pan":{"locationX":"split"}},
          "layout":{"constraints":[{"type":"width","constant":200},{"type":"height","constant":100}]}}},
        {"id":"broken","type":"view","content":{"gestures":{"pan":{"locationX":"nope"}}}}
      ]}}"""

    @Test
    fun aDragWritesTheBoundVariableAndItsDependents() {
        val rt = runtime(mapOf("s" to screen))
        val s = session(rt)
        val node = s.root.find("compare")!!
        val write = PanWriter(node)
        val t = PanTracker(node.content.gestures!!.pan!!, density = 1f, touchSlopPx = 8f)
        t.down(Offset(100f, 50f), 0)
        t.move(Offset(150f, 50f), 16, IntSize(200, 100))?.let(write::invoke)
        assertEquals(150.0, (node.scope.store.getValue("split") as Number).toDouble())
        assertEquals(0.75, (node.scope.store.getValue("ratio") as Number).toDouble())
        t.up(Offset(260f, 50f), 32, IntSize(200, 100))?.let(write::invoke)
        assertEquals(200.0, (node.scope.store.getValue("split") as Number).toDouble(), "clamped to the view's width")
    }

    @Test
    fun anUndefinedVariableWarnsOncePerGesture() {
        val rt = runtime(mapOf("s" to screen))
        val node = session(rt).root.find("broken")!!
        val write = PanWriter(node)
        repeat(5) { write(mapOf("nope" to it.toDouble())) }
        assertEquals(1, rt.diagnostics.snapshot().count { it.startsWith("gestures.pan") }, rt.diagnostics.snapshot().toString())
    }
}
