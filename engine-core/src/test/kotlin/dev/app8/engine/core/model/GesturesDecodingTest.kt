package dev.app8.engine.core.model

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** `content.gestures.pan` (app8-dsl `docs/gestures.md`): bare variable names per quantity. */
class GesturesDecodingTest {
    private fun gestures(json: String) = DslDecoder().decode(json, ::decodeGestures)

    @Test
    fun panDecodesEveryBinding() {
        val p = gestures(
            """{"pan":{"translationX":"tx","translationY":"ty","velocityX":"vx","velocityY":"vy","locationX":"lx","locationY":"ly"}}""",
        ).pan!!
        assertEquals(Gestures.Pan("tx", "ty", "vx", "vy", "lx", "ly"), p)
        assertTrue(p.hasBindings)
    }

    @Test
    fun aPanWithoutBindingsHasNone() {
        assertFalse(gestures("""{"pan":{}}""").pan!!.hasBindings)
        assertNull(gestures("""{}""").pan)
    }

    @Test
    fun aViewCarriesItsGestures() {
        val c = DslDecoder().decode(
            """{"type":"view","id":"v","content":{"gestures":{"pan":{"locationX":"split"}},"actions":{"tap":[{"type":"haptic"}]}}}""",
            ::decodeComponent,
        ) as ComponentEntity<*>
        assertEquals("split", c.content.gestures?.pan?.locationX)
        assertNull(c.content.gestures?.pan?.locationY)
        assertTrue(c.content.actions!!.containsKey(ActionTrigger.tap), "a pan coexists with actions.tap")
    }
}
