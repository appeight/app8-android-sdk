package dev.app8.engine.core.model

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull

/** `content.menu`, `image.focus` and `capturePhoto.subject` decoding (app8-dsl 0.7.21). */
class TapMenuModelTest {
    private fun menu(json: String): TapMenu? =
        DslDecoder().decodeComponent("""{"type":"button","id":"b","content":{"properties":{"text":"Go"},"menu":$json}}""")
            .contentAs<ButtonContent>()?.menu

    @Test
    fun decodesTitleItemsAndFlags() {
        val m = assertNotNull(
            menu(
                """{"title":"Sort {{n}}","isEnabled":"{{on}}","items":[
                  {"id":"share","title":"Share","icon":"square.and.arrow.up","actions":[{"type":"haptic"}]},
                  {"title":"Duplicate","subtitle":"Makes a copy","isEnabled":false,"actions":{"type":"haptic"}},
                  {"id":"del","title":"{{label}}","destructive":true,"hidden":"{{photo == null}}","actions":[]}
                ]}""",
            ),
        )
        assertEquals("Sort {{n}}", m.title)
        assertEquals("{{on}}", m.isEnabled)
        assertEquals(listOf("share", "1", "del"), m.items.map { it.id })
        assertEquals("square.and.arrow.up", m.items[0].icon)
        assertEquals(1, m.items[0].actions.size)
        assertEquals("Makes a copy", m.items[1].subtitle)
        assertEquals("false", m.items[1].isEnabled)
        assertEquals(1, m.items[1].actions.size)
        assertEquals(true, m.items[2].destructive)
        assertEquals("{{photo == null}}", m.items[2].hidden)
    }

    @Test
    fun badItemsAreDroppedAndMistypedFlagsUnset() {
        val m = assertNotNull(
            menu(
                """{"title":7,"isEnabled":[1],"items":[
                  {"id":"a","title":"A","destructive":"yes","icon":3,"actions":"none"},
                  {"id":"noTitle"},
                  42,
                  {"id":5,"title":"B"}
                ]}""",
            ),
        )
        assertNull(m.title)
        assertNull(m.isEnabled)
        assertEquals(listOf("a", "5"), m.items.map { it.id })
        assertEquals(false, m.items[0].destructive)
        assertNull(m.items[0].icon)
        assertEquals(emptyList(), m.items[0].actions)
    }

    @Test
    fun aMenuWithoutItemsOrOfTheWrongTypeIsIgnored() {
        assertNull(menu("""{"title":"T"}"""))
        assertNull(menu("""{"items":{}}"""))
        assertNull(menu("42"))
        assertNull(menu("null"))
        // The component still decodes with its tap and context menu.
        val c = DslDecoder().decodeComponent(
            """{"type":"view","id":"v","content":{"menu":"x","actions":{"tap":{"type":"haptic"}},"contextMenu":{"items":[]}}}""",
        )
        assertNotNull(c.contentAs<ViewContent>()?.actions?.get(ActionTrigger.tap))
        assertNotNull(c.contentAs<ViewContent>()?.contextMenu)
    }

    private fun focus(json: String): ImageProperties.Focus? =
        DslDecoder().decodeComponent("""{"type":"image","id":"i","content":{"properties":{"url":"https://x/a.jpg"$json}}}""")
            .contentAs<ImageContent>()?.properties?.focus

    @Test
    fun imageFocus() {
        assertNull(focus(""))
        assertNull(focus(""","focus":null"""))
        assertNull(focus(""","focus":"centre""""))
        assertEquals(ImageProperties.Focus("0.15", "0.2"), focus(""","focus":{"x":0.15,"y":0.2}"""))
        assertEquals(ImageProperties.Focus("{{entry.fx}}", null), focus(""","focus":{"x":"{{entry.fx}}","y":null}"""))
        // Not a number: kept as written, resolved to 0.5 when drawn; a nested value is dropped.
        assertEquals(ImageProperties.Focus("true", null), focus(""","focus":{"x":true,"y":{"a":1}}"""))
    }

    @Test
    fun captureSubject() {
        val actions = DslDecoder().decode(
            """[{"type":"capturePhoto","subject":"faces"},{"type":"capturePhoto","subject":3},{"type":"capturePhoto"}]""",
            ::decodeActionList,
        )
        assertEquals(listOf("faces", null, null), actions.map { it.subject })
    }
}
