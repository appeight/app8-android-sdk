package dev.app8.engine.core.model

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertNull

/** Screen `dismissKeyboardOnTap`: a boolean, or a text that never rejects the screen (0.7.29). */
class ScreenDismissKeyboardOnTapTest {
    private fun decoded(field: String): Boolean? {
        val json = """{"type":"screen","id":"s","content":{$field"navigationBar":{"title":"T"},"children":[{"type":"view","id":"v","content":{}}]}}"""
        val entity = assertIs<ComponentEntity<*>>(DslDecoder().decodeComponent(json))
        val content = assertIs<ComponentContent<*, *>>(entity.content)
        assertEquals(1, content.children.size)
        return content.dismissKeyboardOnTap
    }

    @Test
    fun `a boolean decodes`() {
        assertEquals(true, decoded(""""dismissKeyboardOnTap":true,"""))
        assertEquals(false, decoded(""""dismissKeyboardOnTap":false,"""))
        assertNull(decoded(""))
    }

    @Test
    fun `a text or another type is read as the default and the screen still decodes`() {
        assertNull(decoded(""""dismissKeyboardOnTap":"outsideControls","""))
        assertNull(decoded(""""dismissKeyboardOnTap":3,"""))
        assertNull(decoded(""""dismissKeyboardOnTap":{"a":1},"""))
    }
}
