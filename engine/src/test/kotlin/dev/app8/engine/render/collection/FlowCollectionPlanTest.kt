package dev.app8.engine.render.collection

import dev.app8.engine.core.layout.FlowLineAlignment
import dev.app8.engine.core.model.CollectionLayout
import dev.app8.engine.core.model.EdgeInsets
import org.junit.Test
import kotlin.test.assertEquals

/** `layout.type: "flow"` in the collection plan (collections.md, "Flow"). */
class FlowCollectionPlanTest {
    private fun flow(
        itemSpacing: Double? = 8.0,
        lineSpacing: Double? = null,
        lineAlignment: CollectionLayout.LineAlignment? = null,
        insets: EdgeInsets? = EdgeInsets(10.0, 16.0, 20.0, 16.0),
        hasHeader: Boolean = false,
    ) = CollectionPlan.topLevelStyle(
        CollectionLayout(type = CollectionLayout.LayoutType.flow, itemSpacing = itemSpacing, lineSpacing = lineSpacing, lineAlignment = lineAlignment, contentInsets = insets, itemHeight = 36.0),
        hasHeader,
    )

    @Test
    fun `flow style takes the spacing, line spacing defaulting to it, and the alignment`() {
        val st = flow()
        assertEquals(SectionKind.FLOW, st.kind)
        assertEquals(8.0, st.itemSpacing)
        assertEquals(8.0, st.lineSpacing)
        assertEquals(36.0, st.itemHeight)
        assertEquals(FlowLineAlignment.LEADING, st.lineAlignment)
        // Left / right / bottom are section insets; top is the list's content padding.
        assertEquals(Insets(0.0, 16.0, 20.0, 16.0), st.insets)
        assertEquals(12.0, flow(lineSpacing = 12.0).lineSpacing)
        assertEquals(0.0, flow(itemSpacing = null).lineSpacing)
        assertEquals(FlowLineAlignment.CENTER, flow(lineAlignment = CollectionLayout.LineAlignment.center).lineAlignment)
        assertEquals(FlowLineAlignment.TRAILING, flow(lineAlignment = CollectionLayout.LineAlignment.trailing).lineAlignment)
    }

    @Test
    fun `flow is not a section layout`() {
        val st = CollectionPlan.mixedStyle(CollectionLayout(type = CollectionLayout.LayoutType.flow, itemSpacing = 8.0), null, false, null to null)
        assertEquals(SectionKind.VERTICAL, st.kind)
    }

    @Test
    fun `the line is the width minus the left and right insets`() {
        assertEquals(343.0, CollectionPlan.flowLineWidth(375.0, flow()))
        assertEquals(0.0, CollectionPlan.flowLineWidth(20.0, flow()))
    }

    @Test
    fun `lines break by measured widths and hidden items take no room`() {
        // 60 + 8 + 80 + 8 + 100 = 256; + 8 + 90 = 354 > 343.
        assertEquals(listOf(0..2, 3..4), CollectionPlan.flowLines(listOf(60.0, 80.0, 100.0, 90.0, 70.0), 343.0, 8.0))
        // Item 1 hidden (null): 60 + 8 + 100 + 8 + 90 + 8 + 60 = 334 fits, it stays in its line, no spacing.
        assertEquals(listOf(0..4), CollectionPlan.flowLines(listOf(60.0, null, 100.0, 90.0, 60.0), 343.0, 8.0))
        // A hidden item between lines joins the line before it.
        assertEquals(listOf(0..3, 4..4), CollectionPlan.flowLines(listOf(160.0, 170.0, null, null, 50.0), 343.0, 8.0))
        // Wider than the line: capped, on its own line.
        assertEquals(listOf(0..0, 1..1, 2..2), CollectionPlan.flowLines(listOf(30.0, 900.0, 30.0), 343.0, 8.0))
        assertEquals(emptyList(), CollectionPlan.flowLines(emptyList(), 343.0, 8.0))
        assertEquals(listOf(0..1), CollectionPlan.flowLines(listOf(null, null), 343.0, 8.0))
    }

    @Test
    fun `line offsets start at the leading inset and follow the alignment and direction`() {
        val ws = listOf(60.0, null, 80.0)
        // Leading: from the left inset; the hidden item sits at the origin, drawn nowhere.
        assertEquals(listOf(16.0, 16.0, 84.0), CollectionPlan.flowLineXs(ws, 375.0, flow(), rtl = false))
        // Center: (343 - 148) / 2 = 97.5 on each side.
        assertEquals(listOf(113.5, 16.0, 181.5), CollectionPlan.flowLineXs(ws, 375.0, flow(lineAlignment = CollectionLayout.LineAlignment.center), rtl = false))
        // Trailing: the line ends at the right inset.
        assertEquals(listOf(211.0, 16.0, 279.0), CollectionPlan.flowLineXs(ws, 375.0, flow(lineAlignment = CollectionLayout.LineAlignment.trailing), rtl = false))
        // Right to left: the first item at the right edge (inside the leading inset, `left`).
        val rtl = CollectionPlan.flowLineXs(ws, 375.0, flow(insets = EdgeInsets(0.0, 20.0, 0.0, 4.0)), rtl = true)
        assertEquals(375.0 - 20 - 60, rtl[0])
        assertEquals(375.0 - 20 - 60 - 8 - 80, rtl[2])
    }

    @Test
    fun `flow rows are lines under the section header with line spacing and insets`() {
        val st = flow(lineSpacing = 6.0, hasHeader = true)
        val lines = mapOf(0 to listOf(0..2, 3..4), 1 to listOf(0..0))
        val r = CollectionPlan.rows(
            listOf(5, 1), listOf(st, st), sectionKey = { "s$it" }, itemKey = { s, i -> "$s/$i" }, contentType = { _, _ -> "t" },
            flowLines = { lines.getValue(it) },
        )
        assertEquals(listOf("h:0:s0", "f:0/0", "f:0/3", "h:1:s1", "f:1/0"), r.map { it.key })
        assertEquals(listOf(0..2, 3..4), r.filterIsInstance<RowSpec.Items>().filter { it.section == 0 }.map { it.items })
        // Each section starts a new line below its header; lines are 6 apart, the bottom inset after the last.
        assertEquals(listOf(0.0, 0.0, 6.0, 0.0, 0.0), r.map { it.padTop })
        assertEquals(listOf(0.0, 0.0, 20.0, 0.0, 20.0), r.map { it.padBottom })
    }
}
