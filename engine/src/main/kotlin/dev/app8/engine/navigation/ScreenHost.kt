package dev.app8.engine.navigation

import dev.app8.engine.render.hexColor
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.setValue
import androidx.compose.ui.unit.dp
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.text.BasicText
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.CenterAlignedTopAppBar
import androidx.compose.material3.MediumTopAppBar
import androidx.compose.material3.LargeTopAppBar
import androidx.compose.material3.TopAppBarScrollBehavior
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.input.pointer.pointerInput
import dev.app8.engine.render.bool
import dev.app8.engine.style.dslMaterial
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.foundation.layout.windowInsetsTopHeight
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.wrapContentSize
import androidx.compose.foundation.layout.height
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.sp
import dev.app8.engine.actions.ActionDispatcher
import dev.app8.engine.actions.HostEffects
import dev.app8.engine.core.layout.EdgeInsets
import dev.app8.engine.core.model.BarAction
import dev.app8.engine.core.model.NavigationBar
import dev.app8.engine.core.model.style.ColorHex
import dev.app8.engine.events.App8AnalyticsEvent
import dev.app8.engine.icons.MaterialSymbols
import dev.app8.engine.render.LocalDispatcher
import dev.app8.engine.render.LocalRenderEnv
import dev.app8.engine.render.Scope
import dev.app8.engine.render.ScreenCanvas
import dev.app8.engine.render.ScreenSession
import dev.app8.engine.render.padDp
import dev.app8.engine.render.warnNegativeInsets
import dev.app8.engine.render.string
import dev.app8.engine.style.App8BackdropSource
import dev.app8.engine.style.rememberApp8Backdrop

internal val LocalAppScope = staticCompositionLocalOf<Scope> { error("No app scope") }
internal val LocalHostEffects = staticCompositionLocalOf<HostEffects> { error("No HostEffects") }

/** Material 3 small / center-aligned top app bar height (AppBarSmallTokens.ContainerHeight). */
internal const val TOP_BAR_HEIGHT = 64.0

/** Material 3 medium top app bar expanded height (AppBarMediumTokens.ContainerHeight). */
internal const val MEDIUM_TOP_BAR_HEIGHT = 112.0

/** Material 3 large top app bar expanded height (AppBarLargeTokens.ContainerHeight). */
internal const val LARGE_TOP_BAR_HEIGHT = 152.0

/**
 * Loads a screen (decode, datasources, params) and draws it: a `tabBarScreen` as a tab
 * host, any other screen with its top app bar.
 */
@Composable
internal fun ScreenHost(route: Route, navigator: StackNavigator, flow: FlowController, layer: Layer, stack: StackState, chrome: Chrome) {
    val env = LocalRenderEnv.current
    val runtime = env.runtime
    val appScope = LocalAppScope.current
    // The session usually loaded before the push or tab switch (SessionCache): the screen then
    // draws its content on the first frame of the transition.
    val sessions = flow.sessions
    val cacheScope = androidx.compose.runtime.rememberCoroutineScope()
    val result by produceState(sessions.peek(route.id), route) {
        if (value == null) {
            val load = sessions.prepare(route, flow.scopeOr(cacheScope)) { r ->
                flow.createSession?.invoke(r) ?: run {
                    runtime.beginWork()
                    try { ScreenSession.create(runtime, appScope, r.screenId, r.params) } finally { runtime.endWork() }
                }
            }
            value = load.await().onFailure { runtime.diagnostics.critical("screen.load.failed", "'${route.screenId}': ${it.message}") }
        }
        // `streaming: true`: live datasource / screen / style updates while shown.
        val initial = value?.getOrNull()
        if (initial != null && initial.isStreaming) {
            dev.app8.engine.render.runScreenStreams(runtime, appScope, route.screenId, route.params, initial) { next ->
                val old = value?.getOrNull()
                sessions.replace(route.id, next, cacheScope)
                value = Result.success(next)
                if (old != null && old !== next) old.dispose()
            }
        }
    }
    val session = result?.getOrNull()
    DisposableEffect(route.id) {
        sessions.acquire(route.id)
        // A covered screen or an unselected tab keeps its session for the return.
        onDispose { sessions.release(route.id, stillOnStack = route in stack.entries && stack.isLive) }
    }
    // `userInterfaceStyle` (iOS `overrideUserInterfaceStyle` on the screen's view controller):
    // the screen's content, top app bar and dialogs draw in it. A `tabBarScreen` and its tab
    // bar keep the app's style; the screens in its tabs set their own.
    val own = if (session?.tabBar != null) null else
        dev.app8.engine.style.appearanceOf((session?.content as? dev.app8.engine.core.model.ComponentContent<*, *>)?.userInterfaceStyle)
    val depth = LocalScreenDepth.current + 1
    // The system bar icons, alerts and presented layers follow the screen on top.
    val onTop by remember(flow, layer, stack, route) {
        androidx.compose.runtime.derivedStateOf { flow.layers.lastOrNull() === layer && stack.entries.lastOrNull() == route }
    }
    val styled = own ?: layer.appearance
    DisposableEffect(flow, route.id, onTop, depth, styled) {
        if (onTop) flow.claimTop(route.id, depth, styled)
        onDispose { flow.releaseTop(route.id) }
    }
    CompositionLocalProvider(LocalScreenDepth provides depth) {
    dev.app8.engine.style.ProvideAppearance(own) {
    // Default screen background: the app scheme's `surface`; in a bottom sheet the sheet's own
    // `surfaceContainerLow`, so the drag handle strip and the screen are one surface (M3).
    // A screen's own `backgroundColor` (brand content) draws over it.
    val scheme = MaterialTheme.colorScheme
    val background = if (layer.presentation.isBottomSheet) scheme.surfaceContainerLow else scheme.surface
    val visible = rememberScreenVisible(flow, layer, stack, route)
    CompositionLocalProvider(LocalScreenVisible provides visible) {
    when {
        result == null -> Box(Modifier.fillMaxSize().background(background))
        // A screen that fails to load: the error (already in diagnostics) is shown only in a
        // debuggable app; a release build shows the empty screen, never the message.
        session == null -> Box(Modifier.fillMaxSize().background(background), contentAlignment = Alignment.Center) {
            val debuggable = androidx.compose.ui.platform.LocalContext.current.applicationInfo.flags and android.content.pm.ApplicationInfo.FLAG_DEBUGGABLE != 0
            if (debuggable) BasicText(result?.exceptionOrNull()?.message ?: "Failed to load screen", style = TextStyle(color = Color.Red))
        }
        session.tabBar != null -> TabBarHost(session, flow, layer)
        else -> {
            val host = LocalHostEffects.current
            val dispatcher = remember(session, navigator) { ActionDispatcher(runtime, navigator, host) }
            val hides = chrome.inTabs && (session.content as? dev.app8.engine.core.model.ComponentContent<*, *>)?.hidesTabBar == true
            DisposableEffect(route.id, hides) {
                if (hides) stack.hidesTabBar[route.id] = true
                onDispose { stack.hidesTabBar.remove(route.id) }
            }
            // iOS hidesBottomBarWhenPushed: the screen's safe area ends at the window edge.
            val screenChrome = if (hides) chrome.copy(bottom = null) else chrome
            CompositionLocalProvider(LocalDispatcher provides dispatcher) {
                Screen(session, screenChrome, canGoBack = stack.entries.size > 1 && stack.entries.lastOrNull() == route, background, isRoot = stack.entries.firstOrNull() == route)
            }
        }
    }
    }
    }
    }
}

/** How many screens enclose this one (a `tabBarScreen`'s tab screens are one deeper). */
internal val LocalScreenDepth = staticCompositionLocalOf { 0 }

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun Screen(session: ScreenSession, chrome: Chrome, canGoBack: Boolean, background: Color, isRoot: Boolean = false) {
    val env = LocalRenderEnv.current
    val content = session.content
    // A root screen's bar with nothing to show (no title, title view, items or search) is not
    // drawn on Android: no empty 64dp band, only the status bar inset (Material: no app bar
    // without content). iOS keeps its empty bar.
    val bar = content?.navigationBar?.takeIf { it.hidden != true && !(isRoot && isEmptyBar(it, session)) }
    val window = WindowInsets.safeDrawing.asPaddingValues()
    val ld = LocalLayoutDirection.current
    val extra = (content as? dev.app8.engine.core.model.ComponentContent<*, *>)?.additionalSafeAreaInsets
    val barTitle = bar?.title?.let { session.root.string(it, session.scope.untracked) }
    val searchRow = bar != null && searchSlot(bar, barTitle) == SearchSlot.Row
    // Material 3 scroll behavior: small bars change color when content scrolls under them;
    // medium / large bars collapse to the small height first (exitUntilCollapsed).
    val style = bar?.topAppBar ?: NavigationBar.TopAppBarStyle.small
    val barState = androidx.compose.material3.rememberTopAppBarState()
    // `hidesWhenScrolling: true` on a search app bar (search in place of the title): it
    // scrolls away with the content and comes back on any upward scroll (M3 enterAlways,
    // Gmail / Photos / Play). Default false, as on iOS: pinned, with the on-scroll color.
    val hidesOnScroll = bar != null && style == NavigationBar.TopAppBarStyle.small && bar.search?.hidesWhenScrolling == true &&
        searchSlot(bar, barTitle) == SearchSlot.Title
    val behavior = when {
        style.collapses -> TopAppBarDefaults.exitUntilCollapsedScrollBehavior(barState)
        hidesOnScroll -> TopAppBarDefaults.enterAlwaysScrollBehavior(barState)
        else -> TopAppBarDefaults.pinnedScrollBehavior(barState)
    }
    val density = androidx.compose.ui.platform.LocalDensity.current.density
    // A collapsing bar's current height feeds the safe area (like a Scaffold's content
    // padding), in whole dp so the layout re-solves at most once per dp of collapse.
    val barHeight = when {
        bar == null -> 0.0
        style.collapses -> kotlin.math.round(style.expandedHeight + barState.heightOffset / density).coerceAtLeast(TOP_BAR_HEIGHT)
        hidesOnScroll -> kotlin.math.round(TOP_BAR_HEIGHT + barState.heightOffset / density).coerceAtLeast(0.0)
        else -> style.expandedHeight
    }
    val top = (chrome.top ?: window.calculateTopPadding().value.toDouble()) +
        barHeight + (if (searchRow) SEARCH_ROW_HEIGHT else 0.0)
    val bottom = chrome.bottom ?: window.calculateBottomPadding().value.toDouble()
    val windowLeft = window.calculateLeftPadding(ld).value.toDouble()
    val windowRight = window.calculateRightPadding(ld).value.toDouble()
    val bottomBar = (content as? dev.app8.engine.core.model.ComponentContent<*, *>)?.bottomBar
    val baseSafe = EdgeInsets(
        top = top + (extra?.top ?: 0.0),
        left = windowLeft + (extra?.left ?: 0.0),
        bottom = bottom + (extra?.bottom ?: 0.0),
        right = windowRight + (extra?.right ?: 0.0),
    )
    // Content under the bar (`topEdgeEffect: hidden`, e.g. a hero image): the bar stays
    // transparent until the hero has scrolled out from under it (Play Store app details).
    val overContent = bar?.topEdgeEffect == NavigationBar.EdgeEffect.hidden
    // Any other edge effect over a hero that is drawn under the bar: the bar keeps its usual
    // behavior, but at rest its icons sit on the same legibility circles.
    val heroAware = bar != null && !overContent
    var heroScroll by remember { androidx.compose.runtime.mutableDoubleStateOf(0.0) }
    val solid = if (overContent) -barState.contentOffset / density >= heroScroll.coerceAtLeast(1.0)
    else barState.overlappedFraction > 0.01f
    val flow = LocalFlow.current
    LaunchedEffect(solid) { flow.chromeEpoch++ }
    ScreenAnalytics(session, bar)
    val backdrop = rememberApp8Backdrop()
    // A navigation bar or search tint re-themes this screen's chrome (pickers, dialogs).
    val accent = session.root.hexColor(bar?.tintColor ?: bar?.search?.tintColor, session.scope.untracked)
    dev.app8.engine.style.App8ChromeTheme(accent, env.appearance.isDark) {
        var m = Modifier.fillMaxSize().background(background)
        if (bar != null) m = m.nestedScroll(behavior.nestedScrollConnection)
        val body: @Composable androidx.compose.foundation.layout.BoxScope.(Double?) -> Unit = { width ->
            // `bottomBar`: its height (animated while it hides or shows) adds to the bottom safe area.
            val bottomBarState = if (bottomBar != null && width != null) {
                rememberBottomBar(session, bottomBar, width, windowLeft, windowRight)
            } else {
                null
            }
            val safe = if (bottomBarState == null) baseSafe else baseSafe.copy(bottom = baseSafe.bottom + bottomBarState.safeAreaHeight)
            CompositionLocalProvider(
                dev.app8.engine.render.LocalBottomEdge provides bottomBarState?.edge,
                // A screen's own bottom bar covers its content: an `edgeEffect` tab bar below it stays at rest.
                dev.app8.engine.render.LocalTabBarEdge provides (if (bottomBar != null) null else dev.app8.engine.render.LocalTabBarEdge.current),
            ) {
                App8BackdropSource(backdrop) { mm -> ScreenCanvas(session, safe, mm, onSolved = if (overContent || heroAware) ({ heroScroll = heroScrollDistance(it, safe.top, keysOutsideAdjustingScrolls(session.root), it.absolute[session.screenId]?.width) }) else null) }
            }
            if (bar != null) {
                val heroCircles = heroAware && heroScroll > 0.0 && !solid
                TopBar(session, bar, style, behavior, canGoBack, chrome.top == null, screenBackground(session, background), overContent, solid, heroCircles)
            }
            if (bottomBarState != null) {
                BottomBarView(session, bottomBarState, bottom, screenBackground(session, background), Modifier.align(Alignment.BottomCenter))
            }
        }
        if (bottomBar == null) {
            Box(m) { body(null) }
        } else {
            androidx.compose.foundation.layout.BoxWithConstraints(m) { body(maxWidth.value.toDouble()) }
        }
    }
}

/** `bottomBar` hide / show: slide down by its height while fading, cubic ease-out (app8-dsl navigation.md). */
internal const val BOTTOM_BAR_HIDE_MS = 330
private val BottomBarEasing = androidx.compose.animation.core.CubicBezierEasing(0.33f, 1f, 0.68f, 1f)

/** A laid-out `bottomBar`: its cell, content insets and how much of it is shown. */
internal class BottomBarState(
    val bar: dev.app8.engine.core.model.BottomBar,
    val cell: dev.app8.engine.render.collection.Cell,
    val solved: androidx.compose.runtime.State<dev.app8.engine.render.Solved>,
    val insets: EdgeInsets,
    /** From the bar's top edge to the bottom safe area, in points. */
    val height: Double,
    /** 1 shown, 0 hidden (animated). */
    val shown: Float,
    val edge: dev.app8.engine.render.BottomEdge,
) {
    /** What the bar adds to the bottom safe area: its height while shown, in whole dp while animating. */
    val safeAreaHeight: Double get() = kotlin.math.round(height * shown)
}

@Composable
private fun rememberBottomBar(
    session: ScreenSession,
    bar: dev.app8.engine.core.model.BottomBar,
    width: Double,
    windowLeft: Double,
    windowRight: Double,
): BottomBarState? {
    val env = LocalRenderEnv.current
    val cell = remember(session, bar) { dev.app8.engine.render.collection.Cell.inParentScope(session.root, bar.component) } ?: return null
    DisposableEffect(cell) { onDispose { cell.dispose() } }
    val edge = remember(session, bar) { dev.app8.engine.render.BottomEdge() }
    val i = bar.insets
    i?.let { session.root.warnNegativeInsets("bottomBar.insets", it.top, it.left, it.bottom, it.right) }
    val insets = EdgeInsets(
        top = i?.top ?: dev.app8.engine.core.model.BottomBar.DEFAULT_INSET_TOP,
        left = (i?.left ?: dev.app8.engine.core.model.BottomBar.DEFAULT_INSET_SIDE) + windowLeft,
        bottom = i?.bottom ?: dev.app8.engine.core.model.BottomBar.DEFAULT_INSET_BOTTOM,
        right = (i?.right ?: dev.app8.engine.core.model.BottomBar.DEFAULT_INSET_SIDE) + windowRight,
    )
    val solved = cell.layout(env, width = (width - insets.left - insets.right).coerceAtLeast(0.0), height = null)
    val height = insets.top + solved.value.contentHeight + insets.bottom
    // A bar that starts hidden appears without animation the first time (the initial value).
    val hidden = session.root.bool(bar.hidden) == true
    val shown by androidx.compose.animation.core.animateFloatAsState(
        if (hidden) 0f else 1f,
        androidx.compose.animation.core.tween(BOTTOM_BAR_HIDE_MS, easing = BottomBarEasing),
        label = "bottomBar",
    )
    return BottomBarState(bar, cell, solved, insets, height, shown, edge)
}

/**
 * The `bottomBar` above [safeBottom] (the window's bottom inset or the tab bar). `"system"`
 * background: the Material 3 bottom app bar surface, transparent at rest and
 * `surfaceContainer` once content scrolls under it, animated like the top app bar, no shadow.
 * A `material` / `fill` style fills the bar down to the screen's bottom edge (or the tab bar).
 * The bar takes the touches over it, so nothing under it is tapped through.
 */
@Composable
private fun BottomBarView(session: ScreenSession, state: BottomBarState, safeBottom: Double, under: Color, modifier: Modifier) {
    val env = LocalRenderEnv.current
    val custom = state.bar.style?.background
    val material = custom?.let { bottomBarMaterial(it, env, session.root) }
    val dark = env.appearance.isDark
    val scrolled = remember(under, dark) { dev.app8.engine.style.systemColorScheme(null, dark, under).surfaceContainer }
    val surface by androidx.compose.animation.animateColorAsState(
        if (custom == null && state.edge.contentUnder) scrolled else Color.Transparent,
        androidx.compose.animation.core.tween(dev.app8.engine.navigation.transitions.MaterialTransitions.COLOR_MS),
        label = "bottomBarSurface",
    )
    val density = androidx.compose.ui.platform.LocalDensity.current.density
    val shown = state.shown
    var m = modifier.fillMaxWidth()
        .graphicsLayer {
            translationY = ((1f - shown) * (state.height + safeBottom) * density).toFloat()
            alpha = shown
        }
        .pointerInput(Unit) { awaitPointerEventScope { while (true) awaitPointerEvent() } }
    m = if (material != null) m.dslMaterial(material) else m.background(surface)
    Box(m.padding(start = state.insets.left.padDp, end = state.insets.right.padDp, top = state.insets.top.padDp, bottom = (state.insets.bottom + safeBottom).padDp)) {
        dev.app8.engine.render.collection.CellView(state.cell, state.solved, Modifier.fillMaxWidth())
    }
}

/** A bar background style entity as a material: a `material` as is, a `fill` (entity or pointer) as its only layer. */
private fun bottomBarMaterial(style: dev.app8.engine.core.model.style.StyleAny, env: dev.app8.engine.render.RenderEnv, node: dev.app8.engine.render.RenderNode): dev.app8.engine.core.model.style.Material? {
    val material = when (style) {
        is dev.app8.engine.core.model.style.StyleEntity<*> -> style.content as? dev.app8.engine.core.model.style.Material
        is dev.app8.engine.core.model.style.StylePointer -> env.runtime.styles.content(style.id) as? dev.app8.engine.core.model.style.Material
    } ?: dev.app8.engine.core.model.style.Material(listOf(style))
    return env.material(dev.app8.engine.core.model.style.Wrapped.of(material), node)
}

/**
 * How far content must scroll before the top bar turns opaque over a hero: the bottom of
 * the tallest full-width view that starts at the top edge, minus the bar's bottom (0 when
 * there is none: opaque as soon as anything scrolls under).
 */
internal fun heroScrollDistance(
    solved: dev.app8.engine.render.Solved,
    barBottom: Double,
    keys: Set<String>? = null,
    /** The screen's width: content wider than the screen (a horizontal row's content) is not the reference. */
    screenWidth: Double? = null,
): Double {
    val frames = if (keys == null) solved.absolute.values else solved.absolute.filterKeys { it in keys }.values
    val width = screenWidth ?: frames.maxOfOrNull { it.width } ?: return 0.0
    val height = frames.maxOfOrNull { it.height } ?: return 0.0
    val hero = frames.filter { it.y <= 0.5 && it.x <= 0.5 && it.width >= width - 1 && it.height > barBottom && it.height < height * 0.9 }
        .maxOfOrNull { it.y + it.height } ?: return 0.0
    return (hero - barBottom).coerceAtLeast(0.0)
}

/**
 * Keys of the nodes whose solved frame is where they draw at rest: everything except the
 * content of a vertical scroll view that insets itself by the safe area (its frames are in
 * content coordinates, so a header at y 0 there really sits below the bar).
 */
internal fun keysOutsideAdjustingScrolls(root: dev.app8.engine.render.RenderNode): Set<String> {
    val out = HashSet<String>()
    fun visit(n: dev.app8.engine.render.RenderNode) {
        out += n.key
        val p = n.content.properties as? dev.app8.engine.core.model.ScrollViewProperties
        val adjusting = (n.type as? dev.app8.engine.core.model.ComponentType.Known)?.key == dev.app8.engine.core.model.ComponentType.Key.scrollView &&
            p?.direction != dev.app8.engine.core.model.ScrollViewProperties.Direction.horizontal &&
            (p?.contentInsetAdjustment ?: dev.app8.engine.core.model.ScrollViewProperties.ContentInsetAdjustment.automatic).adjustsTop
        if (!adjusting) n.children.forEach(::visit)
    }
    visit(root)
    return out
}

/** A bar that would draw nothing but its container: no title or title view, no items, no search. */
internal fun isEmptyBar(bar: NavigationBar, session: ScreenSession): Boolean =
    bar.titleView == null && bar.search == null && bar.leftAction == null && bar.rightAction == null &&
        bar.rightActions.isNullOrEmpty() && bar.title?.let { session.root.string(it) }.isNullOrEmpty()

/** Bottom sheet presentations (Material 3 modal bottom sheet). */
internal val dev.app8.engine.core.model.Action.PresentationStyle?.isBottomSheet: Boolean
    get() = this == dev.app8.engine.core.model.Action.PresentationStyle.sheet ||
        this == dev.app8.engine.core.model.Action.PresentationStyle.formSheet ||
        this == dev.app8.engine.core.model.Action.PresentationStyle.pageSheet

/** The color under the top app bar at rest: the screen root's opaque background, else the system background. */
private fun screenBackground(session: ScreenSession, fallback: Color): Color {
    val props = session.root.content.properties as? dev.app8.engine.core.model.ViewProperties
    val c = session.root.hexColor(props?.backgroundColor?.value, session.scope.untracked)
    return if (c != null && c.alpha >= 0.99f) c else fallback
}

/** Material 3 top app bar heights (AppBarSmallTokens / AppBarMediumTokens / AppBarLargeTokens). */
internal val NavigationBar.TopAppBarStyle.expandedHeight: Double
    get() = when (this) {
        NavigationBar.TopAppBarStyle.small, NavigationBar.TopAppBarStyle.centerAligned -> TOP_BAR_HEIGHT
        NavigationBar.TopAppBarStyle.medium -> MEDIUM_TOP_BAR_HEIGHT
        NavigationBar.TopAppBarStyle.large -> LARGE_TOP_BAR_HEIGHT
    }

internal val NavigationBar.TopAppBarStyle.collapses: Boolean
    get() = this == NavigationBar.TopAppBarStyle.medium || this == NavigationBar.TopAppBarStyle.large

/** `app8.screen.appeared` / `app8.screen.dismissed` (with `dwell_ms`). */
@Composable
private fun ScreenAnalytics(session: ScreenSession, bar: NavigationBar?) {
    val runtime = session.runtime
    DisposableEffect(session) {
        val start = System.currentTimeMillis()
        // `now()` / `today()` re-evaluate when a screen appears.
        runtime.tickClock()
        if (runtime.analyticsConfig.autoScreenEvents) {
            val title = bar?.title?.let { session.root.string(it, session.scope.untracked) }
            runtime.analyticsBus.dispatch(
                App8AnalyticsEvent(
                    name = App8AnalyticsEvent.Auto.SCREEN_APPEARED,
                    screenId = session.screenId,
                    locale = runtime.translations.activeLocaleTag,
                    properties = if (title != null) mapOf("title" to title) else emptyMap(),
                ),
            )
        }
        onDispose {
            if (runtime.analyticsConfig.autoScreenEvents) {
                runtime.analyticsBus.dispatch(
                    App8AnalyticsEvent(
                        name = App8AnalyticsEvent.Auto.SCREEN_DISMISSED,
                        screenId = session.screenId,
                        locale = runtime.translations.activeLocaleTag,
                        properties = mapOf("dwell_ms" to (System.currentTimeMillis() - start)),
                    ),
                )
            }
        }
    }
}

/**
 * The DSL `navigationBar` as a Material 3 top app bar (app8-dsl platforms.md): title or
 * `titleView`, arrow back button when the stack can pop, left / right bar items.
 * `topAppBar` picks the variant. At rest the bar is transparent over the screen, as on
 * iOS; when content scrolls under it the container turns `surfaceContainer` (a neutral
 * step from the screen's own background), never a shadow, per Material 3. With
 * `topEdgeEffect: hidden` (content under the bar, e.g. a hero image) the bar stays
 * transparent with its icons on legibility circles and the title hidden until the hero
 * has scrolled out from under it, then turns opaque with the title.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun TopBar(
    session: ScreenSession,
    bar: NavigationBar,
    style: NavigationBar.TopAppBarStyle,
    behavior: TopAppBarScrollBehavior,
    canGoBack: Boolean,
    statusBarInset: Boolean,
    under: Color,
    overContent: Boolean,
    solid: Boolean,
    /** A hero under a bar that is not `hidden`: icons on legibility circles while at rest over it. */
    heroCircles: Boolean = false,
) {
    val env = LocalRenderEnv.current
    val dispatcher = LocalDispatcher.current
    val root = session.root
    fun hex(s: String?) = root.hexColor(s)
    val titleColor = hex(bar.titleColor) ?: MaterialTheme.colorScheme.onSurface
    val tint = hex(bar.tintColor) ?: titleColor
    val title = bar.title?.let { root.string(it) }.orEmpty()
    val search = bar.search
    val slot = searchSlot(bar, title)
    var searchOpen by androidx.compose.runtime.saveable.rememberSaveable { androidx.compose.runtime.mutableStateOf(false) }
    val dark = env.appearance.isDark
    val scrolled = remember(under, dark) { dev.app8.engine.style.systemColorScheme(null, dark, under).surfaceContainer }
    // Over a hero: transparent, icons on legibility circles, title hidden; opaque with the
    // title once the hero has scrolled away.
    val overlay by androidx.compose.animation.core.animateFloatAsState(
        if (overContent && !solid) 1f else 0f,
        androidx.compose.animation.core.tween(dev.app8.engine.navigation.transitions.MaterialTransitions.COLOR_MS), label = "barOverlay",
    )
    val overContentColor = androidx.compose.ui.graphics.lerp(scrolled, Color.Transparent, overlay)
    val circles by androidx.compose.animation.core.animateFloatAsState(
        if ((overContent && !solid) || heroCircles) 1f else 0f,
        androidx.compose.animation.core.tween(dev.app8.engine.navigation.transitions.MaterialTransitions.COLOR_MS), label = "barIconCircles",
    )
    val iconContainer = MaterialTheme.colorScheme.surfaceContainerLowest.copy(alpha = OVER_CONTENT_ICON_ALPHA * circles)
    val colors = TopAppBarDefaults.topAppBarColors(
        containerColor = if (overContent) overContentColor else Color.Transparent,
        scrolledContainerColor = if (overContent) overContentColor else scrolled,
        navigationIconContentColor = tint,
        titleContentColor = titleColor,
        actionIconContentColor = tint,
    )
    val titleSlot: @Composable () -> Unit = {
        val titleView = bar.titleView
        when {
            search != null && slot == SearchSlot.Title ->
                NavSearchField(session, search, Modifier.fillMaxWidth().padding(end = 16.dp))
            search != null && slot == SearchSlot.Button && searchOpen ->
                NavSearchField(session, search, Modifier.fillMaxWidth().padding(end = 16.dp), autoFocus = true, onClose = { searchOpen = false })
            titleView != null -> TitleView(session, titleView)
            else -> Text(
                title, color = titleColor, maxLines = 1, overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis,
                modifier = Modifier.graphicsLayer { alpha = 1f - overlay },
            )
        }
    }
    val navigationIcon: @Composable () -> Unit = {
        // A left-aligned titleView replaces the left item (iOS); the back arrow stays: it is chrome.
        val left = bar.leftAction?.takeIf { bar.titleAlignment != "left" || bar.titleView == null }
        when {
            left != null -> BarItem(root, left, root.hexColor(left.color) ?: tint, iconContainer) { dispatcher.run(root, left.actions) }
            canGoBack && bar.hidesBackButton != true -> IconButton(
                onClick = { dispatcher.execute(root, BACK) },
                modifier = Modifier.semantics { contentDescription = dev.app8.engine.icons.SymbolLabels.NAVIGATE_UP },
                colors = iconColors(iconContainer),
            ) { Symbol("arrow_back", tint) }
        }
    }
    val actions: @Composable androidx.compose.foundation.layout.RowScope.() -> Unit = {
        val items = bar.rightActions ?: listOfNotNull(bar.rightAction)
        for (item in items) BarItem(root, item, root.hexColor(item.color) ?: tint, iconContainer) { dispatcher.run(root, item.actions) }
        if (slot == SearchSlot.Button && !searchOpen) {
            IconButton(onClick = { searchOpen = true }, modifier = Modifier.semantics { contentDescription = dev.app8.engine.icons.SymbolLabels.of("magnifyingglass") }) {
                Symbol("magnifyingglass", tint)
            }
        }
    }
    val insets = if (statusBarInset) WindowInsets.statusBars else WindowInsets(0, 0, 0, 0)
    androidx.compose.foundation.layout.Column {
        when {
            search != null && slot == SearchSlot.Title && style == NavigationBar.TopAppBarStyle.small ->
                SearchAppBar(session, search, behavior, statusBarInset, scrolled, navigationIcon, actions)
            else -> when (style) {
            NavigationBar.TopAppBarStyle.small ->
                TopAppBar(titleSlot, navigationIcon = navigationIcon, actions = actions, windowInsets = insets, colors = colors, scrollBehavior = behavior)
            NavigationBar.TopAppBarStyle.centerAligned ->
                CenterAlignedTopAppBar(titleSlot, navigationIcon = navigationIcon, actions = actions, windowInsets = insets, colors = colors, scrollBehavior = behavior)
            NavigationBar.TopAppBarStyle.medium ->
                MediumTopAppBar(titleSlot, navigationIcon = navigationIcon, actions = actions, windowInsets = insets, colors = colors, scrollBehavior = behavior)
            NavigationBar.TopAppBarStyle.large ->
                LargeTopAppBar(titleSlot, navigationIcon = navigationIcon, actions = actions, windowInsets = insets, colors = colors, scrollBehavior = behavior)
            }
        }
        if (search != null && slot == SearchSlot.Row) {
            // The search row continues the bar: same container color as it scrolls.
            val fraction = if (overContent) (if (solid) 1f else 0f) else if (style.collapses) behavior.state.collapsedFraction else behavior.state.overlappedFraction
            val rowColor by androidx.compose.animation.animateColorAsState(
                if (fraction > 0.01f) scrolled else Color.Transparent, label = "searchRow",
            )
            Box(Modifier.background(rowColor)) { NavSearchRow(session, search) }
        }
    }
}

/** M3 app bar with search: vertical padding around the 56dp field (SearchBar.kt `AppBarWithSearchVerticalPadding`). */
internal const val SEARCH_APP_BAR_VERTICAL_PADDING = 4

/** Horizontal padding around the field (`SearchBarAsTopBarPadding` 8dp + the bar's 4dp edge inset). */
internal const val SEARCH_APP_BAR_FIELD_INSET = 12

/**
 * `navigationBar.search` with no title (`integrated`, `inline`, `automatic` without a
 * title): the Material 3 app bar with search (Compose `AppBarWithSearch`). A 56dp
 * full-pill field with 4dp above and below (a 64dp bar) and 12dp from the screen edges,
 * the back arrow and actions beside it. Transparent at rest; once content scrolls under
 * it the bar turns `surfaceContainer` and the field `surfaceContainerHighest`. With an
 * enterAlways [behavior] the whole bar slides away with the content and returns on any
 * upward scroll; the status bar strip keeps the bar color.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun SearchAppBar(
    session: ScreenSession,
    search: dev.app8.engine.core.model.SearchBar,
    behavior: TopAppBarScrollBehavior,
    statusBarInset: Boolean,
    scrolled: Color,
    navigationIcon: @Composable () -> Unit,
    actions: @Composable androidx.compose.foundation.layout.RowScope.() -> Unit,
) {
    val state = behavior.state
    val density = androidx.compose.ui.platform.LocalDensity.current
    val heightPx = with(density) { TOP_BAR_HEIGHT.toFloat().dp.toPx() }
    // The bar owns its offset range, like TopAppBar does in its own layout.
    androidx.compose.runtime.SideEffect { if (state.heightOffsetLimit != -heightPx) state.heightOffsetLimit = -heightPx }
    val isScrolled = state.overlappedFraction > 0.01f
    val motion = androidx.compose.animation.core.tween<Color>(dev.app8.engine.navigation.transitions.MaterialTransitions.COLOR_MS)
    val barColor by androidx.compose.animation.animateColorAsState(if (isScrolled) scrolled else Color.Transparent, motion, label = "searchBar")
    val scheme = MaterialTheme.colorScheme
    val fieldColor by androidx.compose.animation.animateColorAsState(
        if (isScrolled) scheme.surfaceContainerHighest else scheme.surfaceContainerHigh, motion, label = "searchField",
    )
    androidx.compose.foundation.layout.Column(Modifier.fillMaxWidth().background(barColor)) {
        if (statusBarInset) androidx.compose.foundation.layout.Spacer(Modifier.fillMaxWidth().windowInsetsTopHeight(WindowInsets.statusBars))
        // Visible height shrinks with the offset; the row slides up inside it.
        androidx.compose.ui.layout.Layout(
            content = {
                androidx.compose.foundation.layout.Row(
                    Modifier.fillMaxWidth().height(TOP_BAR_HEIGHT.dp).padding(horizontal = 4.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    navigationIcon()
                    NavSearchField(
                        session, search,
                        Modifier.weight(1f).padding(horizontal = (SEARCH_APP_BAR_FIELD_INSET - 4).dp, vertical = SEARCH_APP_BAR_VERTICAL_PADDING.dp),
                        container = fieldColor,
                    )
                    actions()
                }
            },
            modifier = Modifier.fillMaxWidth().clipToBounds(),
        ) { measurables, constraints ->
            val p = measurables.first().measure(constraints.copy(minHeight = 0))
            val offset = state.heightOffset.coerceIn(-p.height.toFloat(), 0f)
            val h = (p.height + offset).roundToIntSafe()
            layout(p.width, h) { p.place(0, offset.roundToIntSafe()) }
        }
    }
}

private fun Float.roundToIntSafe(): Int = kotlin.math.round(this).toInt()

/**
 * `navigationBar.titleView`: a DSL component (brand content, identical to iOS) at its
 * fitting size, like iOS `systemLayoutSizeFitting`, in the bar's title slot.
 */
@Composable
private fun TitleView(session: ScreenSession, component: dev.app8.engine.core.model.Component) {
    val env = LocalRenderEnv.current
    val cell = remember(session, component) { dev.app8.engine.render.collection.Cell.inParentScope(session.root, component) } ?: return
    DisposableEffect(cell) { onDispose { cell.dispose() } }
    val solved = cell.layout(env, width = 0.0, height = null, selfSizingWidth = true)
    dev.app8.engine.render.collection.CellView(cell, solved)
}

private val BACK = dev.app8.engine.core.model.Action(dev.app8.engine.core.model.Action.Type.navigation, isBack = true)

/** Opacity of the circle behind bar icons over a hero (surfaceContainerLowest): legible on any image. */
internal const val OVER_CONTENT_ICON_ALPHA = 0.9f

@Composable
private fun iconColors(container: Color) =
    if (container.alpha > 0f) androidx.compose.material3.IconButtonDefaults.iconButtonColors(containerColor = container)
    else androidx.compose.material3.IconButtonDefaults.iconButtonColors()

@Composable
private fun BarItem(root: dev.app8.engine.render.RenderNode, item: BarAction, color: Color, iconContainer: Color = Color.Transparent, onClick: () -> Unit) {
    // `icon` and `label` are expressions like the title (navigation.md, Bar Action), read in
    // composition so a change to their variables recomposes just this item.
    if (item.icon != null) {
        val icon = root.string(item.icon).orEmpty()
        // TalkBack: the item's label when it has one (iOS reads the title), else the symbol's name.
        val spoken = item.label?.let { root.string(it) }?.takeIf { it.isNotBlank() } ?: dev.app8.engine.icons.SymbolLabels.of(icon)
        IconButton(onClick = onClick, modifier = Modifier.semantics { contentDescription = spoken }, colors = iconColors(iconContainer)) {
            if (icon.isNotEmpty()) Symbol(icon, color)
        }
    } else {
        TextButton(onClick = onClick) { Text(root.string(item.label).orEmpty(), color = color) }
    }
}

/**
 * A Material Symbol by SF or Material name, [size] dp (24dp in chrome). Chrome icons are
 * dp, like Material's `Icon`: they do not grow with the user's font scale.
 */
@Composable
internal fun Symbol(name: String, color: Color, size: Float = 24f) {
    val glyph = MaterialSymbols.resolve(androidx.compose.ui.platform.LocalContext.current, name, LocalRenderEnv.current.runtime.diagnostics, "bar item")
        ?: return
    val fontSize = with(androidx.compose.ui.platform.LocalDensity.current) { size.dp.toSp() }
    // Exactly size × size like Material's Icon: the font's line box is taller than its em.
    Box(Modifier.size(size.dp), contentAlignment = Alignment.Center) {
        BasicText(
            glyph.text,
            style = TextStyle(color = color, fontSize = fontSize, lineHeight = fontSize, fontFamily = MaterialSymbols.family(glyph.filled, 400, size)),
            maxLines = 1,
            softWrap = false,
            // The glyph is a Private Use Area character: never read it; the button carries the label.
            modifier = Modifier.wrapContentSize(unbounded = true).clearAndSetSemantics { },
        )
    }
}
