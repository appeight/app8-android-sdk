package dev.app8.engine.core.model

import dev.app8.engine.core.model.style.Font
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** `label` `properties.spans`: range spans and symbol spans (0.7.20). */
class LabelSpansDecodeTest {
    private fun spans(json: String): List<LabelProperties.Span>? {
        val root = DslDecoder(DecodeOptions()).decodeComponent(
            """{"type":"screen","id":"s","content":{"children":[
              {"type":"label","id":"l","content":{"properties":{"text":"Added","spans":$json}}}]}}""",
        ) as ComponentEntity<*>
        return ((root.content.children.single() as ComponentEntity<*>).content.properties as LabelProperties).spans
    }

    @Test
    fun `a range span decodes as before`() {
        val s = spans("""[{"from":1,"to":3,"color":"#FF0000","fontFamily":"Menlo"}]""")!!.single()
        assertEquals(LabelProperties.Span(1, 3, "Menlo", "#FF0000"), s)
        assertFalse(s.isSymbol)
    }

    @Test
    fun `a symbol span decodes with all its fields`() {
        val s = spans("""[{"symbol":"checkmark","at":5,"scale":1.5,"color":"#00FF00","weight":"bold","spacing":0}]""")!!.single()
        assertTrue(s.isSymbol)
        assertEquals("checkmark", s.symbol)
        assertEquals(5, s.at)
        assertEquals(1.5, s.scale)
        assertEquals("#00FF00", s.color)
        assertEquals(Font.Weight.bold, s.weight)
        assertEquals(0.0, s.spacing)
        assertNull(s.from)
        assertNull(s.to)
    }

    @Test
    fun `a symbol span needs only its symbol`() {
        val s = spans("""[{"symbol":"star.fill"}]""")!!.single()
        assertEquals(LabelProperties.Span(symbol = "star.fill"), s)
        assertNull(s.at)
        assertNull(s.scale)
        assertNull(s.weight)
        assertNull(s.spacing)
    }

    @Test
    fun `an expression symbol is kept raw`() {
        val s = spans("""[{"symbol":"{{done ? 'checkmark' : ''}}","at":0}]""")!!.single()
        assertEquals("{{done ? 'checkmark' : ''}}", s.symbol)
    }

    @Test
    fun `both shapes decode in order, and a span with neither is ignored`() {
        val list = spans("""[{"from":0,"to":5,"color":"#1E7D32"},{"color":"#000000"},{"from":2},{"symbol":"checkmark","at":5}]""")!!
        assertEquals(2, list.size)
        assertFalse(list[0].isSymbol)
        assertTrue(list[1].isSymbol)
    }

    @Test
    fun `a symbol span with from and to is still a symbol span`() {
        val s = spans("""[{"symbol":"checkmark","from":0,"to":2}]""")!!.single()
        assertTrue(s.isSymbol)
    }
}
