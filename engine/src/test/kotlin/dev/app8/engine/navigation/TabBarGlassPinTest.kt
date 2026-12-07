package dev.app8.engine.navigation

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import dev.app8.engine.core.model.style.GlassAppearance
import dev.app8.engine.style.App8Appearance
import dev.app8.engine.style.systemColorScheme
import org.junit.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** A tab bar screen's `content.style.glassAppearance` pins its glass bar (styles.md, "Adaptive glass"). */
class TabBarGlassPinTest {
    @Test
    fun darkAndLightPinAGlassBar() {
        for (background in listOf(null, "glass", "edgeEffect")) {
            assertEquals(App8Appearance.Dark, tabBarPinnedAppearance(GlassAppearance.dark, background), "$background")
            assertEquals(App8Appearance.Light, tabBarPinnedAppearance(GlassAppearance.light, background), "$background")
        }
    }

    @Test
    fun autoOrUnsetKeepsTheAppsAppearance() {
        assertNull(tabBarPinnedAppearance(GlassAppearance.auto, null))
        assertNull(tabBarPinnedAppearance(GlassAppearance.auto, "glass"))
        assertNull(tabBarPinnedAppearance(null, "glass"))
        assertNull(tabBarPinnedAppearance(null, "edgeEffect"))
    }

    @Test
    fun nonGlassBackgroundsIgnoreThePin() {
        for (background in listOf("solid", "#000000", "barMaterial")) {
            assertNull(tabBarPinnedAppearance(GlassAppearance.dark, background), background)
            assertNull(tabBarPinnedAppearance(GlassAppearance.light, background), background)
        }
    }

    @Test
    fun pinnedDarkBarTakesTheDarkSurfaceAndLabelColours() {
        // The scheme the pinned bar is themed with (App8ChromeTheme / ProvideAppearance).
        val dark = systemColorScheme(null, dark = true)
        val light = systemColorScheme(null, dark = false)
        assertNotEquals(dark.surfaceContainer, light.surfaceContainer)
        val (tint, unselected) = styledTabBarLabelColors(null, null, dark)
        assertEquals(dark.primary, tint)
        assertEquals(dark.onSurfaceVariant, unselected)
        // Light labels on a dark surface.
        assertTrue(tint.luminance() > 0.5f && dark.surfaceContainer.luminance() < 0.1f)
        val (lightTint, lightUnselected) = styledTabBarLabelColors(null, null, light)
        assertEquals(light.primary, lightTint)
        assertEquals(light.onSurfaceVariant, lightUnselected)
        assertTrue(lightTint.luminance() < 0.1f && light.surfaceContainer.luminance() > 0.5f)
    }

    @Test
    fun authoredColoursWinOverThePinnedScheme() {
        val accent = Color(0xFFE53935)
        val grey = Color(0xFF888888)
        assertEquals(accent to grey, styledTabBarLabelColors(accent, grey, systemColorScheme(accent, dark = true)))
    }
}
