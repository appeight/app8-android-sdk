package dev.app8.engine.render.components

import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.LayoutDirection
import dev.app8.engine.render.MemoryDataSource
import dev.app8.engine.render.runtime
import dev.app8.engine.render.session
import dev.app8.engine.core.model.ImageProperties
import org.junit.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

/** `image.focus` for `scaleAspectFill` (app8-dsl docs/components/image.md#focus). */
class ImageFocusTest {
    @Test
    fun `offset follows the formula in the overflowing direction`() {
        // image.md: a 4:3 photo scaled to 213 × 160 in a 160 frame, focus x 0.15 → offset 0.
        assertEquals(0, focusOffset(0.15f, 213, 160))
        // Centre: half the overflow.
        assertEquals(-27, focusOffset(0.5f, 213, 160))
        // clamp(0.8 × 213 − 80, 0, 53) = 53 (90.4 clamped).
        assertEquals(-53, focusOffset(0.8f, 213, 160))
        // clamp(0.6 × 213 − 80, 0, 53) = 47.8 → 48.
        assertEquals(-48, focusOffset(0.6f, 213, 160))
        assertEquals(-53, focusOffset(1f, 213, 160))
        // Not overflowing: centred whatever the focus.
        assertEquals(0, focusOffset(0.1f, 160, 160))
        assertEquals(10, focusOffset(0.9f, 140, 160))
    }

    @Test
    fun `alignment offsets each axis on its own and ignores the layout direction`() {
        val a = FocusAlignment(0.15f, 0.2f)
        // Landscape image in a square frame: only x overflows.
        assertEquals(IntOffset(0, 0), a.align(IntSize(240, 160), IntSize(160, 160), LayoutDirection.Ltr))
        assertEquals(IntOffset(0, 0), a.align(IntSize(240, 160), IntSize(160, 160), LayoutDirection.Rtl))
        // Wide frame: only y overflows; y 0.2 keeps the top (clamp(0.2 × 100 − 30, 0, 40) = 0).
        assertEquals(IntOffset(0, 0), a.align(IntSize(150, 100), IntSize(150, 60), LayoutDirection.Ltr))
        assertEquals(IntOffset(0, -40), FocusAlignment(1f, 1f).align(IntSize(150, 100), IntSize(150, 60), LayoutDirection.Ltr))
        assertEquals(IntOffset(-40, -20), FocusAlignment(0.5f, 0.5f).align(IntSize(240, 100), IntSize(160, 60), LayoutDirection.Ltr))
    }

    @Test
    fun `values are clamped and anything that is not a number is the centre`() {
        assertEquals(0.15f, focusValue(0.15))
        assertEquals(0.3f, focusValue(" 0.3 "))
        assertEquals(1f, focusValue(7L))
        assertEquals(0f, focusValue(-2.0))
        for (v in listOf(null, "", "left", true, Double.NaN, Double.POSITIVE_INFINITY, listOf(1), mapOf("x" to 1))) {
            assertEquals(0.5f, focusValue(v), "value $v")
        }
    }

    @Test
    fun `focus resolves in the image's scope and follows its variables`() {
        val app = """{"title":"T","navigation":{"startFlow":"f","flows":[{"id":"f","startScreen":"s"}]}}"""
        val screen = """{"type":"screen","id":"s","content":{
          "variables":{"fx":{"type":"number","initialValue":0.25},"fy":{"type":"string","initialValue":null}},
          "children":[
            {"type":"image","id":"img","content":{"properties":{"url":"https://x/a.jpg","focus":{"x":"{{fx}}","y":"{{fy}}"}}}},
            {"type":"image","id":"plain","content":{"properties":{"url":"https://x/a.jpg"}}},
            {"type":"image","id":"lit","content":{"properties":{"url":"https://x/a.jpg","focus":{"x":1.5,"y":true}}}}
          ]}}"""
        val rt = runtime(MemoryDataSource(app, mapOf("s" to screen)))
        val s = session(rt)
        fun focus(id: String) = s.root.find(id)!!.let { it.focusAlignment((it.content.properties as ImageProperties).focus) }
        assertEquals(FocusAlignment(0.25f, 0.5f), focus("img"))
        s.scope.store.setValue("fx", 0.9)
        s.scope.store.setValue("fy", "0.1")
        assertEquals(FocusAlignment(0.9f, 0.1f), focus("img"))
        assertNull(focus("plain"))
        assertEquals(FocusAlignment(1f, 0.5f), focus("lit"))
    }
}
