package dev.app8.engine.navigation

import androidx.compose.ui.graphics.Color
import dev.app8.engine.core.model.TabBarStyle
import dev.app8.engine.render.BottomEdge
import dev.app8.engine.style.systemColorScheme
import org.junit.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/** `barStyle.background: "edgeEffect"` (tab-bar-screen.md, "Bar style"). */
class EdgeEffectTabBarTest {
    @Test
    fun edgeEffectIsAnEngineDrawnBackgroundNotAStyleId() {
        for (shape in TabBarStyle.Shape.entries) {
            val style = TabBarStyle(variant = TabBarStyle.Variant.text, shape = shape, background = "edgeEffect")
            assertTrue(style.isEdgeEffect)
            assertTrue(style.isEngineDrawn)
            assertFalse(style.isSystem)
            assertEquals(shape == TabBarStyle.Shape.floating, style.isInsetFloating)
        }
        // A component bar too.
        assertTrue(TabBarStyle(component = "bar", background = "edgeEffect").isEngineDrawn)
        // Never sampled as a material style's backdrop.
        assertFalse(tabBarSamplesBackdrop("edgeEffect"))
        assertTrue(tabBarSamplesBackdrop("barMaterial"))
        assertFalse(TabBarStyle(background = "glass").isEdgeEffect)
    }

    @Test
    fun transparentAtRestSurfaceContainerWithContentUnder() {
        val light = systemColorScheme(null, dark = false)
        assertEquals(Color.Transparent, edgeEffectSurface(false, light))
        assertEquals(light.surfaceContainer, edgeEffectSurface(true, light))
    }

    @Test
    fun pinnedSchemeChoosesTheSurfaceItFadesTo() {
        val dark = systemColorScheme(null, dark = true)
        assertEquals(dark.surfaceContainer, edgeEffectSurface(true, dark))
        assertEquals(Color.Transparent, edgeEffectSurface(false, dark))
    }

    @Test
    fun contentUnderFollowsTheReports() {
        val edge = BottomEdge()
        assertFalse(edge.contentUnder)
        edge.report("list@1", true)
        edge.report("scroll@2", true)
        assertTrue(edge.contentUnder)
        edge.report("list@1", false)
        assertTrue(edge.contentUnder)
        edge.report("scroll@2", false)
        assertFalse(edge.contentUnder)
    }
}
