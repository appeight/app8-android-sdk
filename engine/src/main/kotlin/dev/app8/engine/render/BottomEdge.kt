package dev.app8.engine.render

import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.State
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.snapshotFlow
import androidx.compose.runtime.staticCompositionLocalOf

/**
 * Whether scroll content currently rests under a screen's `bottomBar` (DSL 0.6.1): vertical
 * scroll views and collections that reach under the bar report whether they can still scroll
 * toward it. The bar takes its Material 3 surface color while any does.
 */
@Stable
internal class BottomEdge {
    private val under = mutableStateMapOf<String, Boolean>()

    val contentUnder: Boolean get() = under.isNotEmpty()

    fun report(key: String, value: Boolean) {
        if (value) under[key] = true else under.remove(key)
    }
}

/** The enclosing screen's [BottomEdge]; null when the screen has no bottom bar. */
internal val LocalBottomEdge = staticCompositionLocalOf<BottomEdge?> { null }

/**
 * The selected tab's [BottomEdge] under a tab bar with `barStyle.background: "edgeEffect"`
 * (one per tab); null otherwise, and inside a screen with its own `bottomBar` (that bar
 * covers the content, not the tab bar).
 */
internal val LocalTabBarEdge = staticCompositionLocalOf<BottomEdge?> { null }

/**
 * Reports [under] (read in a snapshot: scroll and layout state) for [key] while composed, to
 * the screen's `bottomBar` and to an `edgeEffect` tab bar.
 */
@Composable
internal fun ReportContentUnderBottomBar(key: String, under: () -> Boolean) {
    val bar = LocalBottomEdge.current
    val tabBar = LocalTabBarEdge.current
    if (bar == null && tabBar == null) return
    // A tab's edge gathers every screen of its stack: the key also names this reporter.
    val tabKey = if (tabBar != null) remember(key) { "$key@${System.identityHashCode(Any())}" } else key
    LaunchedEffect(bar, tabBar, key) {
        snapshotFlow(under).collect {
            bar?.report(key, it)
            tabBar?.report(tabKey, it)
        }
    }
    DisposableEffect(bar, tabBar, key) {
        onDispose {
            bar?.report(key, false)
            tabBar?.report(tabKey, false)
        }
    }
}

/** Points of [nodeKey]'s frame that reach into the screen's bottom safe area (where the bar is). */
internal fun State<Solved>.coveredBottom(nodeKey: String, screenKey: String): Double {
    val s = value
    val self = s.absolute[nodeKey] ?: return 0.0
    val root = s.absolute[screenKey] ?: return 0.0
    return (self.maxY - (root.maxY - s.safeArea.bottom)).coerceIn(0.0, self.height)
}
