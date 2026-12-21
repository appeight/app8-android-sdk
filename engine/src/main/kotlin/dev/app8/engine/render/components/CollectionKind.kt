package dev.app8.engine.render.components

import dev.app8.engine.render.hexColor
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.snapping.SnapPosition
import androidx.compose.foundation.gestures.snapping.rememberSnapFlingBehavior
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.PageSize
import androidx.compose.foundation.pager.PagerDefaults
import androidx.compose.foundation.pager.PagerSnapDistance
import androidx.compose.foundation.pager.VerticalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.remember
import dev.app8.engine.render.Coerce
import dev.app8.engine.render.padDp
import dev.app8.engine.render.sizeDp
import dev.app8.engine.render.warnNegativeInsets
import dev.app8.engine.render.resolve
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.dp
import dev.app8.engine.actions.ActionDispatcher
import dev.app8.engine.core.layout.EdgeInsets
import dev.app8.engine.core.layout.IntrinsicMeasure
import dev.app8.engine.core.layout.Size
import dev.app8.engine.core.model.ActionTrigger
import dev.app8.engine.core.model.CollectionContent
import dev.app8.engine.core.model.CollectionLayout
import dev.app8.engine.core.model.CollectionProperties
import dev.app8.engine.core.model.style.ColorHex
import dev.app8.engine.debug.Recompositions
import dev.app8.engine.render.LayoutTraits
import dev.app8.engine.render.LocalDispatcher
import dev.app8.engine.render.LocalInteractionEnabled
import dev.app8.engine.render.LocalRenderEnv
import dev.app8.engine.render.LocalSolved
import dev.app8.engine.render.RenderEnv
import dev.app8.engine.render.RenderNode
import dev.app8.engine.render.collection.Cell
import dev.app8.engine.render.collection.CellView
import dev.app8.engine.render.collection.CollectionItem
import dev.app8.engine.render.collection.CollectionModel
import dev.app8.engine.render.collection.CollectionPlan
import dev.app8.engine.render.collection.CollectionSection
import dev.app8.engine.render.collection.PageVariableSync
import dev.app8.engine.render.collection.Paging
import dev.app8.engine.render.collection.RowSpec
import dev.app8.engine.render.collection.SectionKind
import dev.app8.engine.render.collection.SectionStyle
import dev.app8.engine.render.collection.SwipeActionsBox
import dev.app8.engine.render.collection.cellHeight
import dev.app8.engine.render.string
import java.util.WeakHashMap
import kotlin.math.roundToInt
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.isActive

/**
 * `collection` (iOS `CCollectionView`, a compositional-layout `UICollectionView`).
 *
 * Vertical lists, grids and mixed sections are one [LazyColumn] whose rows come from
 * [CollectionPlan.rows] (header, item, grid row, or a horizontally scrolling section); a
 * top-level horizontal collection is a [LazyRow], or a [HorizontalPager] when it pages. Every
 * cell is its own layout root ([Cell]) solved by the Cassowary solver at the width the layout
 * gives it, cached by signature, and keyed by item id (or index) with the template as content
 * type, so Compose reuses cell compositions of the same template.
 */
internal object CollectionKind : ComponentKind {
    /** Shared by [traits] (self-sizing height, computed in the screen's layout pass) and [Render]. */
    private val models = WeakHashMap<RenderNode, CollectionModel>()

    private fun model(node: RenderNode): CollectionModel = synchronized(models) { models.getOrPut(node) { CollectionModel(node) } }

    private fun content(node: RenderNode) = node.content as CollectionContent

    /**
     * A vertical, grid or flow collection that does not scroll itself is as tall as its content (iOS
     * self-sizing height constraint): `scrollEnabled: false`, or inside a vertical scroll view
     * with no height of its own (the outer scroll view scrolls instead).
     */
    internal fun sizesToContent(node: RenderNode): Boolean {
        val config = content(node).properties.layout
        val vertical = config?.type == null || config.type == CollectionLayout.LayoutType.vertical ||
            config.type == CollectionLayout.LayoutType.grid || config.type == CollectionLayout.LayoutType.flow
        if (!vertical) return false
        if (config?.scrollEnabled == false) return true
        return node.inVerticalScroll && !hasOwnHeight(node.content.layout)
    }

    /**
     * The safe-area part of a vertical collection's adjustedContentInset (top, bottom), as
     * UIKit's `.automatic` computes it. A self-sizing collection does not scroll on the
     * vertical axis, so it gets none (UIKit adjusts only the scrollable axes). In a vertical
     * scroll view the collection's solved frame is in the scroll content's coordinates; on
     * screen it sits below the scroll view's own adjusted top inset, so the overlap is
     * measured from there: the safe area is never counted twice.
     */
    internal fun automaticInsets(node: RenderNode, s: dev.app8.engine.render.Solved, selfSizing: Boolean): Pair<Double, Double> {
        if (selfSizing) return 0.0 to 0.0
        val self = s.absolute[node.key] ?: return 0.0 to 0.0
        val root = s.absolute[node.session.screenId] ?: return 0.0 to 0.0
        val shift = if (node.inVerticalScroll) enclosingScrollTopInset(node, s) else 0.0
        val y = self.y + shift
        val maxY = self.maxY + shift
        return (root.y + s.safeArea.top - y).coerceIn(0.0, self.height) to
            (maxY - (root.maxY - s.safeArea.bottom)).coerceIn(0.0, self.height)
    }

    /**
     * The safe area of one page of a full-page list (`itemHeight: "fill"`), at rest: the bars the
     * page reaches under, tab bar included. The list adds no insets, so the template keeps clear
     * with `safeArea` pins (collections.md, "Vertical Paging"). The same for every page and while
     * a page is on its way in or out: its content does not slide.
     */
    @Composable
    private fun pageSafeArea(node: RenderNode, p: CollectionProperties): EdgeInsets {
        if (p.layout?.itemHeightFill != true) return EdgeInsets.ZERO
        val solved = LocalSolved.current
        val (top, bottom) = remember(node, solved) { derivedStateOf { automaticInsets(node, solved.value, selfSizing = false) } }.value
        val insets = p.layout?.contentInsets
        return EdgeInsets(top = (top - (insets?.top ?: 0.0)).coerceAtLeast(0.0), bottom = (bottom - (insets?.bottom ?: 0.0)).coerceAtLeast(0.0))
    }

    /** The adjusted top content inset of the nearest vertical scroll view around [node] (ScrollKind's own rule). */
    private fun enclosingScrollTopInset(node: RenderNode, s: dev.app8.engine.render.Solved): Double {
        var p = node.parent
        while (p != null) {
            val props = p.content.properties as? dev.app8.engine.core.model.ScrollViewProperties
            if ((p.type as? dev.app8.engine.core.model.ComponentType.Known)?.key == dev.app8.engine.core.model.ComponentType.Key.scrollView &&
                props?.direction != dev.app8.engine.core.model.ScrollViewProperties.Direction.horizontal
            ) {
                // A scroll view in a scroll view: its own frame is shifted by the outer inset too.
                val outer = enclosingScrollTopInset(p, s)
                var top = props?.contentInset?.top ?: 0.0
                val frame = s.absolute[p.key]
                val root = s.absolute[node.session.screenId]
                if ((props?.contentInsetAdjustment ?: dev.app8.engine.core.model.ScrollViewProperties.ContentInsetAdjustment.automatic).adjustsTop && frame != null && root != null) {
                    top += (root.y + s.safeArea.top - (frame.y + outer)).coerceIn(0.0, frame.height)
                }
                return top + outer
            }
            p = p.parent
        }
        return 0.0
    }

    private fun hasOwnHeight(layout: dev.app8.engine.core.model.Layout?): Boolean {
        layout ?: return false
        if (layout.height != null || (layout.top != null && layout.bottom != null)) return true
        val types = layout.constraints.orEmpty().map { it.type }
        return dev.app8.engine.core.model.Layout.Attribute.height in types ||
            (dev.app8.engine.core.model.Layout.Attribute.top in types && dev.app8.engine.core.model.Layout.Attribute.bottom in types)
    }

    override fun traits(node: RenderNode, env: RenderEnv): LayoutTraits {
        val p = content(node).properties
        p.layout?.contentInsets?.let { node.warnNegativeInsets("contentInsets", it.top, it.left, it.bottom, it.right) }
        if (!sizesToContent(node)) return LayoutTraits(opaque = true)
        val model = model(node)
        return LayoutTraits(
            opaque = true,
            intrinsic = IntrinsicMeasure { maxWidth ->
                Size(Size.NO_INTRINSIC_METRIC, contentHeight(model, env, maxWidth, p))
            },
            signature = "collection-self-sizing@${model.sections.value.hashCode()}" + flowSignature(model, env, p),
        )
    }

    /**
     * A self-sizing flow collection's height depends on its items' sizes: their natural sizes
     * and visibility join the signature, so a chip whose text or `isHidden` changes re-solves
     * the screen (a cached solve would keep the old height).
     */
    private fun flowSignature(model: CollectionModel, env: RenderEnv, p: CollectionProperties): String {
        val layout = p.layout?.takeIf { it.type == CollectionLayout.LayoutType.flow } ?: return ""
        val out = StringBuilder("|flow")
        for (s in model.sections.value) {
            out.append('[')
            for (i in s.items.indices) {
                val item = s.items[i]
                val cell = model.template(item)?.let { model.cell(s.keys[i], item, it) }
                when {
                    cell == null -> out.append("-,")
                    ComponentRegistry.kind(cell.root).isHidden(cell.root) -> out.append("h,")
                    else -> naturalLayout(cell, env, layout.itemHeight).value.let { r ->
                        out.append(r.absolute[Cell.ROOT]?.width).append('x').append(r.cellHeight(layout.itemHeight)).append(',')
                    }
                }
            }
            out.append(']')
        }
        return out.toString()
    }

    /** The self-sizing collection's content height at [width] (estimated before the width is known). */
    private fun contentHeight(model: CollectionModel, env: RenderEnv, width: Double?, p: CollectionProperties): Double {
        val sections = model.sections.value
        val config = p.layout
        val insets = config?.contentInsets
        val pad = (insets?.top ?: 0.0) + (insets?.bottom ?: 0.0)
        if (width == null) {
            val n = sections.sumOf { it.items.size }
            return n * (config?.estimatedItemHeight ?: 44.0) + (n - 1).coerceAtLeast(0) * (config?.itemSpacing ?: 0.0) + pad
        }
        val styles = styles(model, sections, p)
        val rows = rows(model, env, sections, styles, width)
        var total = pad
        for (row in rows) {
            total += row.padTop + row.padBottom
            total += rowHeight(model, env, sections, styles, row, width)
        }
        return total
    }

    private fun rowHeight(model: CollectionModel, env: RenderEnv, sections: List<CollectionSection>, styles: List<SectionStyle>, row: RowSpec, width: Double): Double {
        val st = styles[row.section]
        val s = sections[row.section]
        return when (row) {
            is RowSpec.Header -> model.headerTemplate(s.key)?.let { t -> model.header(row.section, s.key, t, s.items.map { it.value })?.layout(env, width - st.insets.left - st.insets.right, null)?.value?.contentHeight } ?: 0.0
            is RowSpec.Strip -> st.rows * (st.itemHeight ?: 0.0) + (st.rows - 1) * st.lineSpacing
            is RowSpec.Items -> if (st.kind == SectionKind.FLOW) {
                // Items sit at the top of their line: the line is as tall as its tallest item.
                row.items.maxOfOrNull { i ->
                    val f = flowItem(model, env, s, i, st, width) ?: return@maxOfOrNull 0.0
                    f.cell?.let { f.layout(env, st.itemHeight)?.value?.cellHeight(st.itemHeight) } ?: (st.itemHeight ?: 0.0)
                } ?: 0.0
            } else {
                val (w, fixed) = itemSize(st, width)
                val minRow = if (st.kind == SectionKind.GRID) CollectionPlan.grid(width, st).rowHeight else 0.0
                row.items.maxOfOrNull { i ->
                    val item = s.items[i]
                    val t = model.template(item) ?: return@maxOfOrNull 0.0
                    model.cell(s.keys[i], item, t)?.layout(env, w, fixed)?.value?.cellHeight(fixed) ?: 0.0
                }?.coerceAtLeast(minRow) ?: 0.0
            }
        }
    }

    private fun itemSize(st: SectionStyle, width: Double): Pair<Double, Double?> = when (st.kind) {
        SectionKind.GRID -> CollectionPlan.grid(width, st).let { it.cellWidth to it.cellHeight }
        else -> (width - st.insets.left - st.insets.right).coerceAtLeast(0.0) to st.itemHeight
    }

    private fun isMixed(c: CollectionContent): Boolean =
        c.properties.defaultSectionLayout != null || c.properties.sectionLayouts != null || c.sectionHeaders != null

    private fun styles(model: CollectionModel, sections: List<CollectionSection>, p: CollectionProperties): List<SectionStyle> {
        val c = content(model.node)
        if (isMixed(c) && p.layout?.type.let { it == null || it == CollectionLayout.LayoutType.vertical }) {
            return sections.map { s ->
                val cfg = p.sectionLayouts?.get(s.key) ?: p.defaultSectionLayout
                val hasHeader = c.defaultSectionHeader != null || c.sectionHeaders?.get(s.key) != null
                CollectionPlan.mixedStyle(cfg, p.layout, hasHeader, model.templateSize(s.items.firstOrNull()))
            }
        }
        // A section has a header when there is a default header or one for its key.
        return sections.map { s -> CollectionPlan.topLevelStyle(p.layout, c.defaultSectionHeader != null || c.sectionHeaders?.get(s.key) != null) }
    }

    /**
     * The outer list's rows at [width]. Flow sections break into lines by their items' measured
     * widths: read here, so a caller in composition (or a derived state) follows a cell whose
     * width changes.
     */
    private fun rows(model: CollectionModel, env: RenderEnv, sections: List<CollectionSection>, styles: List<SectionStyle>, width: Double): List<RowSpec> =
        CollectionPlan.rows(
            counts = sections.map { it.items.size },
            styles = styles,
            sectionKey = { sections[it].key },
            itemKey = { s, i -> sections[s].keys[i] },
            contentType = { s, i -> model.template(sections[s].items[i])?.id ?: "none" },
            flowLines = { s -> flowLines(model, env, sections[s], styles[s], width) },
        )

    private fun flowLines(model: CollectionModel, env: RenderEnv, s: CollectionSection, st: SectionStyle, width: Double): List<IntRange> =
        CollectionPlan.flowLines(s.items.indices.map { flowItem(model, env, s, it, st, width)?.width }, CollectionPlan.flowLineWidth(width, st), st.itemSpacing)

    /**
     * A flow item's cell and [width] on its line: as wide as its content ([selfSizing], laid out
     * by [naturalLayout]) or capped at the line's width ([layoutWidth]), its label wrapping there.
     */
    private class FlowItem(val cell: Cell?, val width: Double, val selfSizing: Boolean, val layoutWidth: Double) {
        fun layout(env: RenderEnv, height: Double?): androidx.compose.runtime.State<dev.app8.engine.render.Solved>? =
            cell?.layout(env, layoutWidth, height, selfSizing)
    }

    /**
     * A flow item at its natural size (a fitting-size trailing edge, as a self-sizing horizontal
     * item). The width argument only keys the cached layout: a self-sizing cell measures its own,
     * so the natural size does not depend on the collection's width.
     */
    private fun naturalLayout(cell: Cell, env: RenderEnv, height: Double?) =
        cell.layout(env, NATURAL_KEY_WIDTH, height, selfSizingWidth = true)

    private const val NATURAL_KEY_WIDTH = 0.0

    /**
     * Item [i] of a flow section at collection [width]; null when its template root is hidden
     * (it takes no room on the line, like a hidden child of a wrapping stack).
     */
    private fun flowItem(model: CollectionModel, env: RenderEnv, s: CollectionSection, i: Int, st: SectionStyle, width: Double): FlowItem? {
        val lineWidth = CollectionPlan.flowLineWidth(width, st)
        val item = s.items[i]
        val template = model.template(item) ?: return FlowItem(null, 0.0, false, 0.0)
        val cell = model.cell(s.keys[i], item, template) ?: return FlowItem(null, 0.0, false, 0.0)
        if (ComponentRegistry.kind(cell.root).isHidden(cell.root)) return null
        val natural = naturalLayout(cell, env, st.itemHeight).value.absolute[Cell.ROOT]?.width ?: 0.0
        return if (natural <= lineWidth) FlowItem(cell, natural, true, NATURAL_KEY_WIDTH) else FlowItem(cell, lineWidth, false, lineWidth)
    }

    @Composable
    override fun Render(node: RenderNode, modifier: Modifier) {
        val model = remember(node) { model(node) }
        DisposableEffect(model) {
            onDispose {
                model.dispose()
                synchronized(models) { models.remove(node) }
            }
        }
        val c = content(node)
        val p = c.properties
        val sections = model.sections.value
        SideEffect { model.sync(sections) }

        var m = modifier
        if (p.clipsToBounds ?: true) m = m.clipToBounds()
        node.hexColor(c.style?.backgroundColor)?.let { m = m.background(it) }

        BoxWithConstraints(m) {
            val width = maxWidth.value.toDouble()
            val height = maxHeight.value.toDouble()
            val empty = c.emptyState
            if (empty != null && sections.all { it.items.isEmpty() }) {
                EmptyState(model, width, height)
                return@BoxWithConstraints
            }
            if (p.layout?.type == CollectionLayout.LayoutType.horizontal) {
                TopLevelHorizontal(model, sections, p, width)
            } else if (CollectionPlan.usesVerticalPaging(p.layout, isMixed(c), p.swipeActions != null)) {
                VerticalFeed(model, sections, p, width, height)
            } else {
                Vertical(model, sections, p, width, height)
            }
        }
    }

    // region empty state

    @Composable
    private fun EmptyState(model: CollectionModel, width: Double, height: Double) {
        val env = LocalRenderEnv.current
        val template = content(model.node).emptyState ?: return
        val cell = remember(model, template) { Cell.inParentScope(model.node, template) } ?: return
        DisposableEffect(cell) { onDispose { cell.dispose() } }
        CellView(cell, cell.layout(env, width, height, edges = false), Modifier.fillMaxSize(), fixedHeight = height)
    }

    // endregion

    // region vertical (lists, grids, mixed sections)

    @OptIn(ExperimentalFoundationApi::class, ExperimentalMaterial3Api::class)
    @Composable
    private fun Vertical(model: CollectionModel, sections: List<CollectionSection>, p: CollectionProperties, width: Double, height: Double) {
        val node = model.node
        Recompositions.Count("${node.key}#vertical")
        val env = LocalRenderEnv.current
        val c = content(node)
        val config = p.layout
        // `itemHeight: "fill"` on a plain vertical list: every item is the frame minus the
        // vertical insets, and the list adds no safe-area insets (templates handle them).
        val fullFrame = CollectionPlan.verticalFullFrame(config, isMixed(c), p.swipeActions != null)
        val fillHeight = if (fullFrame && config?.itemHeightFill == true && height.isFinite()) {
            (height - (config.contentInsets?.top ?: 0.0) - (config.contentInsets?.bottom ?: 0.0)).coerceAtLeast(1.0)
        } else null
        val styles = remember(sections, p, fillHeight) {
            styles(model, sections, p).let { all -> if (fillHeight == null) all else all.map { it.copy(itemHeight = fillHeight) } }
        }
        // Flow lines depend on the measured item widths: computed in composition, so a cell that
        // changes width re-breaks the lines (other layouts only depend on the sections).
        val flowKey = if (styles.any { it.kind == SectionKind.FLOW }) {
            sections.indices.map { flowLines(model, env, sections[it], styles[it], width) }
        } else null
        val rows = remember(sections, styles, width, flowKey) { rows(model, env, sections, styles, width) }
        val insets = config?.contentInsets
        // adjustedContentInset: contentInset + the part of the safe area the collection covers.
        val solved = LocalSolved.current
        val selfSizing = sizesToContent(node)
        val auto = remember(node, solved, selfSizing) {
            derivedStateOf { automaticInsets(node, solved.value, selfSizing) }
        }.value
        val pageSafe = if (fillHeight != null) pageSafeArea(node, p) else EdgeInsets.ZERO
        val inverted = p.inverted == true
        var top = (insets?.top ?: 0.0)
        var bottom = (insets?.bottom ?: 0.0)
        var autoTop = if (fullFrame) 0.0 else auto.first
        var autoBottom = if (fullFrame) 0.0 else auto.second
        // iOS flips the whole collection view (transform scaleY -1), so both contentInset and
        // the safe-area adjustment swap ends: the bottom safe area pads the visual top.
        if (inverted) {
            top = bottom.also { bottom = top }
            autoTop = autoBottom.also { autoBottom = autoTop }
        }
        val padding = PaddingValues(top = (top + autoTop).padDp, bottom = (bottom + autoBottom).padDp)
        val state = rememberLazyListState()
        val sticky = p.stickyHeaders == true
        val dispatcher = LocalDispatcher.current
        val swipe = p.swipeActions?.takeIf { !isMixed(c) && config?.type != CollectionLayout.LayoutType.grid && config?.type != CollectionLayout.LayoutType.flow }

        ScrollEffects(model, p, state, rows, if (inverted) autoBottom else autoTop)
        if (config?.scrollEnabled != false) {
            dev.app8.engine.navigation.RegisterScrollToTop(node.key, node.session.treeOrder[node.key] ?: Int.MAX_VALUE) {
                state.animateScrollToItem(0)
            }
        }
        val coveredBottom = androidx.compose.runtime.rememberUpdatedState(auto.second)
        dev.app8.engine.render.ReportContentUnderBottomBar(node.key) {
            coveredBottom.value > 0.5 && (if (inverted) state.canScrollBackward else state.canScrollForward)
        }

        val list: @Composable () -> Unit = {
            LazyColumn(
                state = state,
                modifier = Modifier.fillMaxSize(),
                contentPadding = padding,
                reverseLayout = inverted,
                userScrollEnabled = config?.scrollEnabled != false && !sizesToContent(node),
            ) {
                for (row in rows) {
                    val content: @Composable () -> Unit = {
                        RowContent(model, env, sections, styles, row, width, swipe, dispatcher, pageSafe)
                    }
                    if (row is RowSpec.Header && sticky) {
                        stickyHeader(key = row.key, contentType = row.contentType) { content() }
                    } else {
                        item(key = row.key, contentType = row.contentType) {
                            Box(if (swipe != null) Modifier.animateItem() else Modifier) { content() }
                        }
                    }
                }
            }
        }
        if (p.pullToRefresh == true) {
            PullToRefreshBox(isRefreshing = false, onRefresh = { dispatcher.dispatchTrigger(node, ActionTrigger.onRefresh) }, modifier = Modifier.fillMaxSize()) {
                list()
            }
        } else {
            list()
        }
    }

    @Composable
    private fun RowContent(
        model: CollectionModel,
        env: RenderEnv,
        sections: List<CollectionSection>,
        styles: List<SectionStyle>,
        row: RowSpec,
        width: Double,
        swipe: CollectionProperties.SwipeActions?,
        dispatcher: ActionDispatcher,
        pageSafe: EdgeInsets,
    ) {
        Recompositions.Count("${model.node.key}#row")
        val st = styles.getOrNull(row.section) ?: return
        val s = sections.getOrNull(row.section) ?: return
        val pad = Modifier.padding(top = row.padTop.padDp, bottom = row.padBottom.padDp)
        when (row) {
            is RowSpec.Header -> {
                val template = model.headerTemplate(s.key) ?: return
                val cell = model.header(row.section, s.key, template, s.items.map { it.value }) ?: return
                val w = (width - st.insets.left - st.insets.right).coerceAtLeast(0.0)
                Box(pad.padding(start = st.insets.left.padDp)) { CellView(cell, cell.layout(env, w, null)) }
            }
            is RowSpec.Strip -> Box(pad) {
                HorizontalStrip(model, s.items, s.keys, st, width, pageVariable = null)
            }
            is RowSpec.Items -> if (st.kind == SectionKind.FLOW) {
                FlowLine(model, env, s, st, row, width, pad)
            } else if (st.kind == SectionKind.GRID) {
                val g = CollectionPlan.grid(width, st)
                // Self-sizing grid: the row is as tall as its tallest item and
                // every item is laid out at that height (UIKit's estimated
                // horizontal group stretches its items the same way).
                val rowFill = CollectionPlan.gridRowFill(
                    g,
                    if (g.cellHeight != null) emptyList() else row.items.map { i ->
                        val item = s.items[i]
                        val t = model.template(item) ?: return@map 0.0
                        model.cell(s.keys[i], item, t)?.layout(env, g.cellWidth, null)?.value?.cellHeight(null) ?: 0.0
                    },
                )
                Layout(
                    content = {
                        for (i in row.items) ItemCell(model, env, s.items[i], s.keys[i], g.cellWidth, rowFill, Modifier, stretch = g.cellHeight == null)
                    },
                    modifier = pad.fillMaxWidth(),
                ) { measurables, constraints ->
                    val placeables = measurables.map { it.measure(Constraints()) }
                    val h = maxOf(placeables.maxOfOrNull { it.height } ?: 0, (g.rowHeight * density).roundToInt())
                    layout(constraints.maxWidth, h) {
                        placeables.forEachIndexed { j, pl -> pl.place((g.xs[j] * density).roundToInt(), 0) }
                    }
                }
            } else {
                val i = row.items.first
                val (w, fixed) = itemSize(st, width)
                val cellModifier = Modifier.padding(start = st.insets.left.padDp)
                if (swipe != null) {
                    val item = s.items[i]
                    SwipeActionsBox(
                        swipe, pad.fillMaxWidth(),
                        onAction = { action -> runSwipe(model, s.keys[i], item, action, dispatcher) },
                        colorOf = { raw -> (model.template(item)?.let { t -> model.cell(s.keys[i], item, t)?.root } ?: model.node).hexColor(raw) },
                    ) {
                        ItemCell(model, env, item, s.keys[i], w, fixed, cellModifier, safeArea = pageSafe)
                    }
                } else {
                    Box(pad) { ItemCell(model, env, s.items[i], s.keys[i], w, fixed, cellModifier, safeArea = pageSafe) }
                }
            }
        }
    }

    /**
     * One line of a flow section: its items at their measured widths, placed from the leading
     * edge by `lineAlignment` (right to left in an RTL layout), at the top of the line, which
     * is as tall as its tallest item.
     */
    @Composable
    private fun FlowLine(model: CollectionModel, env: RenderEnv, s: CollectionSection, st: SectionStyle, row: RowSpec.Items, width: Double, pad: Modifier) {
        val flow = row.items.map { flowItem(model, env, s, it, st, width) }
        val xs = CollectionPlan.flowLineXs(flow.map { it?.width }, width, st, env.isRtl)
        val shown = row.items.withIndex().filter { flow[it.index] != null }
        Layout(
            content = {
                for ((j, i) in shown) {
                    val f = flow[j]!!
                    ItemCell(model, env, s.items[i], s.keys[i], f.layoutWidth, st.itemHeight, Modifier, selfSizingWidth = f.selfSizing)
                }
            },
            modifier = pad.fillMaxWidth(),
        ) { measurables, constraints ->
            val placeables = measurables.map { it.measure(Constraints()) }
            val h = placeables.maxOfOrNull { it.height } ?: 0
            layout(constraints.maxWidth, h) {
                placeables.forEachIndexed { k, pl -> pl.place((xs[shown[k].index] * density).roundToInt(), 0) }
            }
        }
    }

    /** iOS `handleSwipeAction`: the action runs in the swiped item's cell scope. */
    private fun runSwipe(model: CollectionModel, key: String, item: CollectionItem, action: CollectionProperties.SwipeAction, dispatcher: ActionDispatcher) {
        val a = action.action ?: return
        val template = model.template(item) ?: return
        val cell = model.cell(key, item, template) ?: return
        dispatcher.execute(model.node, a, cell.scope.untracked, cell.scope.store)
    }

    @Composable
    private fun ItemCell(model: CollectionModel, env: RenderEnv, item: CollectionItem, key: String, width: Double, fixedHeight: Double?, modifier: Modifier, selfSizingWidth: Boolean = false, stretch: Boolean = false, safeArea: EdgeInsets = EdgeInsets.ZERO) {
        Recompositions.Count("${model.node.key}#cell")
        val template = model.template(item)
        if (template == null) {
            // No template for this item: an empty cell (iOS dequeues the plain reuse cell).
            Box(modifier.width(width.sizeDp).height((fixedHeight ?: 0.0).sizeDp))
            return
        }
        val cell = model.cell(key, item, template) ?: return
        val solved = cell.layout(env, width, fixedHeight, selfSizingWidth, stretch = stretch, safeArea = safeArea)
        CellView(cell, solved, modifier.then(tapModifier(model, cell, item)), fixedHeight)
    }

    /** `onItemTap` (through the dispatcher, for analytics) then selection, like `didSelectItemAt`. */
    @Composable
    private fun tapModifier(model: CollectionModel, cell: Cell, item: CollectionItem): Modifier {
        val node = model.node
        val c = content(node)
        val selection = c.properties.selection?.takeIf { (it.mode ?: CollectionProperties.Selection.Mode.none) != CollectionProperties.Selection.Mode.none }
        val tappable = c.actions?.containsKey(ActionTrigger.onItemTap) == true || c.analytics?.containsKey(ActionTrigger.onItemTap) == true || selection != null
        if (!tappable || !LocalInteractionEnabled.current) return Modifier
        val dispatcher = LocalDispatcher.current
        val current = rememberUpdatedState(item)
        // Press feedback on the cell, clipped to its root's corners (unless the cell has its own touch state).
        val root = cell.root
        val indication = if (dev.app8.engine.render.PressFeedback.wanted(root.content)) {
            val style = root.content.style as? dev.app8.engine.core.model.style.BaseStyle
            val props = root.content.properties as? dev.app8.engine.core.model.ViewProperties
            dev.app8.engine.render.pressIndication(dev.app8.engine.render.cornerOf(root, style, props, LocalRenderEnv.current))
        } else null
        return Modifier.clickable(interactionSource = remember { MutableInteractionSource() }, indication = indication) {
            dispatcher.dispatchTrigger(node, ActionTrigger.onItemTap, cell.scope.untracked, cell.scope.store)
            if (selection != null) select(node, selection, current.value)
        }
    }

    /** iOS `handleSelectionChange`: single sets the binding to the item id, multiple toggles it. */
    private fun select(node: RenderNode, selection: CollectionProperties.Selection, item: CollectionItem) {
        val id = (item.value as? Map<*, *>)?.get("id") ?: return
        val name = selection.binding?.replace("{{", "")?.replace("}}", "")?.trim()?.takeIf { it.isNotEmpty() } ?: return
        val store = node.scope.store
        runCatching {
            when (selection.mode ?: CollectionProperties.Selection.Mode.single) {
                CollectionProperties.Selection.Mode.single -> store.setValue(name, id)
                CollectionProperties.Selection.Mode.multiple -> {
                    val currentSelection = store.getValue(name) as? List<*> ?: return
                    CollectionPlan.toggled(currentSelection, id)?.let { store.setValue(name, it) }
                }
                CollectionProperties.Selection.Mode.none -> Unit
            }
        }.onFailure { node.runtime.diagnostics.warn("collection.selection", "${node.key}: ${it.message}") }
    }

    /** `scrollOffsetVariable` (0 at rest, adjusted for contentInset) and `onLoadMore` (pagination). */
    @Composable
    private fun ScrollEffects(model: CollectionModel, p: CollectionProperties, state: LazyListState, rows: List<RowSpec>, autoTop: Double) {
        val node = model.node
        val offsetVar = p.scrollOffsetVariable
        val pagination = p.pagination?.takeIf { it.enabled == true }
        if (offsetVar == null && pagination == null) return
        val dispatcher = LocalDispatcher.current
        val density = LocalDensity.current.density
        val rowCount = rows.size
        LaunchedEffect(state, rowCount) {
            val sizes = HashMap<Int, Int>()
            var armed = true
            snapshotFlow { state.layoutInfo }.collect { info ->
                val visible = info.visibleItemsInfo
                if (visible.isEmpty()) return@collect
                for (v in visible) sizes[v.index] = v.size
                if (offsetVar != null) {
                    val avg = visible.sumOf { it.size } / visible.size
                    val px = CollectionPlan.absoluteOffset(state.firstVisibleItemIndex, state.firstVisibleItemScrollOffset, sizes::get, avg)
                    // UIKit: contentOffset.y + contentInset.top; the safe-area part of the inset stays negative at rest.
                    val value = px / density - autoTop
                    runCatching { node.scope.store.setValue(offsetVar, value) }
                }
                if (pagination != null) {
                    val last = visible.last()
                    val avg = visible.sumOf { it.size } / visible.size
                    val remaining = CollectionPlan.remaining(last.index, last.offset + last.size, info.viewportEndOffset, info.afterContentPadding, info.totalItemsCount, avg)
                    val near = CollectionPlan.nearEnd(remaining / density.toDouble(), pagination.threshold)
                    // Fires once each time the end comes near; re-arms when the data grows (rowCount key) or the user scrolls away.
                    if (near && armed) dispatcher.dispatchTrigger(node, ActionTrigger.onLoadMore)
                    armed = !near
                }
            }
        }
    }

    // endregion

    // region vertical paging

    /**
     * A vertical feed (`pagingStyle: paging` on a plain vertical list): one item per page, a
     * fling turns at most one page. Pages are the item height (the frame minus the vertical
     * insets for `"fill"`, the frame for self-sizing items) plus spacing, and the collection
     * adds no safe-area insets. `currentPageVariable` is two-way, as for horizontal pagers.
     */
    @Composable
    private fun VerticalFeed(model: CollectionModel, sections: List<CollectionSection>, p: CollectionProperties, width: Double, height: Double) {
        val env = LocalRenderEnv.current
        val config = p.layout
        val items = remember(sections) { sections.flatMap { it.items } }
        val keys = remember(sections) { sections.flatMap { it.keys } }
        val insets = config?.contentInsets
        val top = insets?.top ?: 0.0
        val bottom = insets?.bottom ?: 0.0
        val left = insets?.left ?: 0.0
        val right = insets?.right ?: 0.0
        val spacing = config?.itemSpacing ?: 0.0
        // From the frame of this very pass: a frame that changes later (insets arriving after
        // the first composition, a sibling above growing) resizes every page with it.
        val itemH = CollectionPlan.feedPageHeight(config, height)
        val safeArea = pageSafeArea(model.node, p)
        val pageVariable = config?.currentPageVariable
        val state = rememberPagerState(initialPage = initialPage(model, pageVariable, items.size)) { items.size }
        PageVariable(
            model, pageVariable,
            pageCount = { state.pageCount },
            scrollTo = { target, animate ->
                val t = target.coerceIn(0, (state.pageCount - 1).coerceAtLeast(0))
                if (animate) state.animateScrollToPage(t) else state.scrollToPage(t)
            },
        ) { CollectionPlan.pageIndex(state.currentPage + state.currentPageOffsetFraction.toDouble(), 1.0) }
        val w = (width - left - right).coerceAtLeast(0.0)
        VerticalPager(
            state = state,
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(top = top.padDp, bottom = bottom.padDp),
            pageSize = PageSize.Fixed(itemH.sizeDp),
            pageSpacing = spacing.dp,
            beyondViewportPageCount = 1,
            userScrollEnabled = config?.scrollEnabled != false,
            flingBehavior = PagerDefaults.flingBehavior(state, pagerSnapDistance = PagerSnapDistance.atMost(1)),
            key = { keys.getOrElse(it) { "$it" } },
        ) { page ->
            val item = items.getOrNull(page) ?: return@VerticalPager
            Box(Modifier.fillMaxWidth().padding(start = left.padDp)) {
                ItemCell(model, env, item, keys[page], w, itemH, Modifier, safeArea = safeArea)
            }
        }
    }

    // endregion

    // region horizontal

    @Composable
    private fun TopLevelHorizontal(model: CollectionModel, sections: List<CollectionSection>, p: CollectionProperties, width: Double) {
        val config = p.layout
        val base = CollectionPlan.topLevelStyle(config, false)
        val items = remember(sections) { sections.flatMap { it.items } }
        val keys = remember(sections) { sections.flatMap { it.keys } }
        val top = config?.contentInsets?.top ?: 0.0
        androidx.compose.foundation.layout.BoxWithConstraints(Modifier.fillMaxSize().padding(top = top.padDp)) {
            // `itemHeight: "fill"`: each item is as tall as the frame minus the vertical insets.
            val st = if (config?.itemHeightFill == true && constraints.hasBoundedHeight) {
                base.copy(itemHeight = (maxHeight.value.toDouble() - (config.contentInsets?.bottom ?: 0.0)).coerceAtLeast(0.0))
            } else base
            if (CollectionPlan.usesNativePaging(config)) {
                NativePager(model, items, keys, st, width, config?.currentPageVariable)
            } else {
                HorizontalStrip(model, items, keys, st, width, config?.currentPageVariable, topLevel = true)
            }
        }
    }

    /** A full-width pager (iOS `isPagingEnabled` on the collection view). */
    @Composable
    private fun NativePager(model: CollectionModel, items: List<CollectionItem>, keys: List<String>, st: SectionStyle, width: Double, pageVariable: String?) {
        val env = LocalRenderEnv.current
        val state = rememberPagerState(initialPage = initialPage(model, pageVariable, items.size)) { items.size }
        PageVariable(
            model, pageVariable,
            pageCount = { state.pageCount },
            scrollTo = { target, animate ->
                val t = target.coerceIn(0, (state.pageCount - 1).coerceAtLeast(0))
                if (animate) state.animateScrollToPage(t) else state.scrollToPage(t)
            },
        ) { CollectionPlan.pageIndex((state.currentPage + state.currentPageOffsetFraction) * width, width) }
        val w = (width - st.insets.left - st.insets.right).coerceAtLeast(0.0)
        HorizontalPager(
            state = state,
            modifier = Modifier.fillMaxSize(),
            key = { keys.getOrElse(it) { "$it" } },
            beyondViewportPageCount = 1,
        ) { page ->
            val item = items.getOrNull(page) ?: return@HorizontalPager
            Box(Modifier.fillMaxSize().padding(start = st.insets.left.padDp)) {
                ItemCell(model, env, item, keys[page], w, st.itemHeight, Modifier)
            }
        }
    }

    /**
     * A horizontally scrolling row of items (top-level horizontal collection or an orthogonal
     * section): continuous scrolling in a [LazyRow]; group paging in a [HorizontalPager] with
     * fixed page size (one group per swipe, leading or centered), or snap flinging for
     * self-sizing widths. `rows > 1` stacks items in columns (vertical groups).
     */
    @Composable
    private fun HorizontalStrip(
        model: CollectionModel,
        items: List<CollectionItem>,
        keys: List<String>,
        st: SectionStyle,
        width: Double,
        pageVariable: String?,
        topLevel: Boolean = false,
    ) {
        val env = LocalRenderEnv.current
        Recompositions.Count("${model.node.key}#strip")
        val itemW = if (topLevel) CollectionPlan.horizontalItemWidth(width, st) else st.itemWidth
        val itemH = st.itemHeight
        val rows = st.rows.coerceAtLeast(1)
        val groups = remember(items, rows) { items.indices.chunked(rows) }
        val stripHeight = itemH?.let { rows * it + (rows - 1) * st.lineSpacing }
        val contentPadding = PaddingValues(start = st.insets.left.padDp, end = st.insets.right.padDp)
        var modifier = Modifier.fillMaxWidth()
        modifier = if (stripHeight != null) modifier.height(stripHeight.sizeDp) else modifier
        val group: @Composable (Int) -> Unit = { g ->
            val indices = groups[g]
            if (indices.size == 1) {
                ItemCell(model, env, items[indices[0]], keys[indices[0]], itemW ?: 0.0, itemH, Modifier, selfSizingWidth = itemW == null)
            } else {
                Column(verticalArrangement = Arrangement.spacedBy(st.lineSpacing.dp)) {
                    for (i in indices) ItemCell(model, env, items[i], keys[i], itemW ?: 0.0, itemH, Modifier, selfSizingWidth = itemW == null)
                }
            }
        }
        val groupKey: (Int) -> String = { g -> "c:" + keys[groups[g][0]] }
        if (st.paging != Paging.CONTINUOUS && itemW != null) {
            val state = rememberPagerState(initialPage = initialPage(model, pageVariable, groups.size)) { groups.size }
            PageVariable(
                model, pageVariable,
                pageCount = { state.pageCount },
                scrollTo = { target, animate ->
                    val t = target.coerceIn(0, (state.pageCount - 1).coerceAtLeast(0))
                    if (animate) state.animateScrollToPage(t) else state.scrollToPage(t)
                },
            ) {
                CollectionPlan.pageIndex((state.currentPage + state.currentPageOffsetFraction) * (itemW + st.itemSpacing), width)
            }
            HorizontalPager(
                state = state,
                modifier = modifier,
                contentPadding = contentPadding,
                pageSize = PageSize.Fixed(itemW.dp),
                pageSpacing = st.itemSpacing.dp,
                beyondViewportPageCount = 1,
                snapPosition = if (st.paging == Paging.CENTERED) SnapPosition.Center else SnapPosition.Start,
                flingBehavior = PagerDefaults.flingBehavior(state, pagerSnapDistance = PagerSnapDistance.atMost(1)),
                key = groupKey,
            ) { g -> group(g) }
        } else {
            val state = rememberLazyListState()
            val fling = if (st.paging == Paging.CONTINUOUS) androidx.compose.foundation.gestures.ScrollableDefaults.flingBehavior()
            else rememberSnapFlingBehavior(state, if (st.paging == Paging.CENTERED) SnapPosition.Center else SnapPosition.Start)
            if (pageVariable != null) {
                val density = LocalDensity.current.density
                PageVariable(
                    model, pageVariable,
                    pageCount = { groups.size },
                    scrollTo = { target, animate ->
                        val t = target.coerceIn(0, (groups.size - 1).coerceAtLeast(0))
                        if (animate) state.animateScrollToItem(t) else state.scrollToItem(t)
                    },
                ) {
                    val step = (itemW ?: 0.0) + st.itemSpacing
                    val offset = if (itemW != null) state.firstVisibleItemIndex * step + state.firstVisibleItemScrollOffset / density
                    else state.firstVisibleItemIndex.toDouble() * width
                    CollectionPlan.pageIndex(offset, width)
                }
            }
            LazyRow(
                state = state,
                modifier = modifier,
                contentPadding = contentPadding,
                horizontalArrangement = Arrangement.spacedBy(st.itemSpacing.dp),
                flingBehavior = fling,
            ) {
                itemsIndexed(groups, key = { g, _ -> groupKey(g) }, contentType = { g, _ -> model.template(items[groups[g][0]])?.id ?: "none" }) { g, _ -> group(g) }
            }
        }
    }

    /** The page the `currentPageVariable` holds when the collection first composes. */
    private fun initialPage(model: CollectionModel, name: String?, count: Int): Int {
        name ?: return 0
        val v = runCatching { model.node.scope.store.getValue(name) }.getOrNull()
        return (Coerce.double(v)?.toInt() ?: 0).coerceIn(0, (count - 1).coerceAtLeast(0))
    }

    /**
     * `currentPageVariable`, two-way: written when the page under the offset changes (iOS
     * `handlePageChange`), and a write from elsewhere scrolls to that page: without animation
     * on the first sync (the collection was off screen), animated afterwards. Pagers that share
     * the variable must not fight over it; [PageVariableSync] holds the rules.
     */
    @Composable
    private fun PageVariable(
        model: CollectionModel,
        name: String?,
        pageCount: () -> Int,
        scrollTo: (suspend (Int, Boolean) -> Unit)? = null,
        page: () -> Int,
    ) {
        if (name == null) return
        val node = model.node
        val current = rememberUpdatedState(page)
        val count = rememberUpdatedState(pageCount)
        val sync = remember(node, name) {
            PageVariableSync(
                read = { Coerce.double(runCatching { node.scope.store.getValue(name) }.getOrNull())?.toInt() },
                write = { p -> runCatching { node.scope.store.setValue(name, p.toLong()) } },
            )
        }
        // snapshotFlow emits only when the page really changes, never for a mere layout pass.
        LaunchedEffect(sync) {
            snapshotFlow { current.value() }.collect { p -> sync.report(p) }
        }
        if (scrollTo == null) return
        LaunchedEffect(sync) {
            var first = true
            snapshotFlow { Coerce.double(node.resolve("{{$name}}"))?.toInt() }.collect { target ->
                val t = target?.let { sync.follow(it, count.value()) }
                if (t != null) {
                    val token = sync.beginScroll()
                    try {
                        scrollTo(t, !first)
                    } catch (e: CancellationException) {
                        // A user drag cancels the animation and takes over at once; only a
                        // cancelled effect rethrows.
                        if (!currentCoroutineContext().isActive) throw e
                    } catch (_: Exception) {
                    } finally {
                        sync.endScroll(token)
                    }
                }
                first = false
            }
        }
    }

    // endregion
}
