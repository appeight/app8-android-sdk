package dev.app8.engine.core.model

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

/** 0.7.25: `wrap` / `lineSpacing` / `lineAlignment` on stacks and the `flow` collection layout. */
class FlowLayoutDecodingTest {
    private fun stack(json: String) = DslDecoder().decode(json, ::decodeStackViewProperties)
    private fun layout(json: String) = DslDecoder().decode(json, ::decodeCollectionLayout)

    @Test
    fun stackWrapProperties() {
        val p = stack("""{"axis":"horizontal","wrap":true,"spacing":8,"lineSpacing":12,"alignment":"center","lineAlignment":"trailing"}""")
        assertEquals(true, p.wrap)
        assertEquals(12.0, p.lineSpacing)
        assertEquals("trailing", p.lineAlignment)
        assertEquals(8.0, p.spacing)
        val plain = stack("""{"axis":"horizontal"}""")
        assertNull(plain.wrap)
        assertNull(plain.lineSpacing)
        assertNull(plain.lineAlignment)
    }

    @Test
    fun flowCollectionLayout() {
        val l = layout("""{"type":"flow","itemSpacing":8,"lineSpacing":6,"lineAlignment":"center","itemHeight":36,"estimatedItemWidth":56,"contentInsets":{"left":16,"right":16}}""")
        assertEquals(CollectionLayout.LayoutType.flow, l.type)
        assertEquals(CollectionLayout.LineAlignment.center, l.lineAlignment)
        assertEquals(8.0, l.itemSpacing)
        assertEquals(6.0, l.lineSpacing)
        assertEquals(36.0, l.itemHeight)
        assertEquals(56.0, l.estimatedItemWidth)
        assertEquals(16.0, l.contentInsets?.left)
        assertNull(layout("""{"type":"flow"}""").lineAlignment)
    }

    @Test
    fun flowAtContentLayoutIsTheCollectionLayout() {
        val c = DslDecoder().decode(
            """{"properties":{"data":"{{sizes}}"},"layout":{"type":"flow","itemSpacing":8}}""",
            ::decodeCollectionContent,
        )
        assertEquals(CollectionLayout.LayoutType.flow, c.properties.layout?.type)
        assertEquals(8.0, c.properties.layout?.itemSpacing)
    }
}
