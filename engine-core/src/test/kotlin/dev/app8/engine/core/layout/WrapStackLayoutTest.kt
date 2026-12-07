package dev.app8.engine.core.layout

import dev.app8.engine.core.layout.LayoutAttribute.BOTTOM
import dev.app8.engine.core.layout.LayoutAttribute.LEADING
import dev.app8.engine.core.layout.LayoutAttribute.TOP
import dev.app8.engine.core.layout.LayoutAttribute.TRAILING
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/** `wrap: true` on a horizontal stack (stack-view.md, "Wrapping"), and the shared line math. */
class WrapStackLayoutTest {

    // region line math

    @Test
    fun linesBreakWhenTheNextItemDoesNotFit() {
        assertEquals(listOf(0..1, 2..2), FlowLayout.lines(listOf(40.0, 50.0, 30.0), 100.0, 10.0))
        // Exactly full: 40 + 10 + 50 = 100 stays on one line.
        assertEquals(listOf(0..1), FlowLayout.lines(listOf(40.0, 50.0), 100.0, 10.0))
        // A wide item gets its own line, capped.
        assertEquals(listOf(0..0, 1..1, 2..2), FlowLayout.lines(listOf(30.0, 500.0, 30.0), 100.0, 10.0))
        assertEquals(emptyList(), FlowLayout.lines(emptyList(), 100.0, 10.0))
    }

    @Test
    fun lineOffsetsFollowAlignmentAndDirection() {
        val ws = listOf(20.0, 30.0)
        assertEquals(listOf(0.0, 30.0), FlowLayout.lineOffsets(ws, 100.0, 10.0, FlowLineAlignment.LEADING))
        assertEquals(listOf(20.0, 50.0), FlowLayout.lineOffsets(ws, 100.0, 10.0, FlowLineAlignment.CENTER))
        assertEquals(listOf(40.0, 70.0), FlowLayout.lineOffsets(ws, 100.0, 10.0, FlowLineAlignment.TRAILING))
        // Right to left: the first item at the right edge; trailing lines hug the left.
        assertEquals(listOf(80.0, 40.0), FlowLayout.lineOffsets(ws, 100.0, 10.0, FlowLineAlignment.LEADING, rtl = true))
        assertEquals(listOf(60.0, 20.0), FlowLayout.lineOffsets(ws, 100.0, 10.0, FlowLineAlignment.CENTER, rtl = true))
        assertEquals(listOf(40.0, 0.0), FlowLayout.lineOffsets(ws, 100.0, 10.0, FlowLineAlignment.TRAILING, rtl = true))
    }

    @Test
    fun lineAlignmentParsing() {
        assertEquals(FlowLineAlignment.LEADING, FlowLineAlignment.parse(null))
        assertEquals(FlowLineAlignment.LEADING, FlowLineAlignment.parse("nope"))
        assertEquals(FlowLineAlignment.CENTER, FlowLineAlignment.parse("center"))
        assertEquals(FlowLineAlignment.TRAILING, FlowLineAlignment.parse("trailing"))
    }

    // endregion

    // region solver

    /** A chip: a plain view with a label pinned 14 from its sides and 8 from top and bottom. */
    private fun chip(key: String, textWidth: Double, hidden: Boolean = false, measure: IntrinsicMeasure = fixedSize(textWidth, 20.0)) = LayoutNode(
        key = key,
        hidden = hidden,
        children = listOf(
            LayoutNode(
                key = "$key.label",
                intrinsicSize = measure,
                hugging = LABEL_HUGGING,
                layout = Layout(
                    constraints = listOf(
                        c(LEADING, "superview", constant = 14), c(TRAILING, "superview", constant = -14),
                        c(TOP, "superview", constant = 8), c(BOTTOM, "superview", constant = -8),
                    ),
                ),
            ),
        ),
    )

    private fun wrapStack(
        children: List<LayoutNode>,
        lineAlignment: FlowLineAlignment = FlowLineAlignment.LEADING,
        rtl: Boolean = false,
        alignment: StackAlignment = StackAlignment.FILL,
        lineSpacing: Double? = null,
        margins: StackMargins = StackMargins.ZERO,
        layout: Layout = Layout(leading = fixed(16), trailing = fixed(-16), top = fixed(100)),
    ) = LayoutNode(
        "stack",
        stack = StackSpec(StackAxis.HORIZONTAL, 8.0, alignment, wrap = true, lineSpacing = lineSpacing, lineAlignment = lineAlignment, rtl = rtl, margins = margins),
        layout = layout,
        children = children,
    )

    /** 375 wide: a stack pinned 16 from both sides is 343 wide. */
    private val NARROW = LayoutBounds(375.0, 874.0)

    // Chip widths 28 + text: 60, 80, 100, 90, 70 in a 343pt stack (402 - 2 × 16).
    private val texts = listOf(32.0, 52.0, 72.0, 62.0, 42.0)

    @Test
    fun chipsHugAndWrapLeading() {
        val r = solveLayout(screen(wrapStack(texts.mapIndexed { i, w -> chip("c$i", w) })), NARROW)
        // Line 1: 60 + 8 + 80 + 8 + 100 + 8 = 264, + 90 = 354 > 343 → c3 wraps.
        assertFrame(frame(16, 100, 60, 36), r["c0"], "c0")
        assertFrame(frame(84, 100, 80, 36), r["c1"], "c1")
        assertFrame(frame(172, 100, 100, 36), r["c2"], "c2")
        assertFrame(frame(16, 144, 90, 36), r["c3"], "c3")
        assertFrame(frame(114, 144, 70, 36), r["c4"], "c4")
        // The stack hugs its two lines: 36 + 8 + 36.
        assertFrame(frame(16, 100, 343, 80), r["stack"], "stack")
        assertFrame(frame(30, 108, 32, 20), r["c0.label"], "label in chip")
    }

    @Test
    fun centerAndTrailingLines() {
        val center = solveLayout(screen(wrapStack(texts.mapIndexed { i, w -> chip("c$i", w) }, FlowLineAlignment.CENTER)), NARROW)
        // Line 1 is 256 wide: (343 - 256) / 2 = 43.5 spare on each side.
        assertNear(16 + 43.5, center["c0"]!!.x, "center c0")
        // Line 2 is 168 wide: 87.5 each side.
        assertNear(16 + 87.5, center["c3"]!!.x, "center c3")
        val trailing = solveLayout(screen(wrapStack(texts.mapIndexed { i, w -> chip("c$i", w) }, FlowLineAlignment.TRAILING)), NARROW)
        assertNear(16 + 343.0, trailing["c2"]!!.maxX, "trailing c2")
        assertNear(16 + 343.0, trailing["c4"]!!.maxX, "trailing c4")
    }

    @Test
    fun rightToLeftFlowsFromTheRightEdge() {
        val r = solveLayout(screen(wrapStack(texts.mapIndexed { i, w -> chip("c$i", w) }, rtl = true)), NARROW)
        assertFrame(frame(359 - 60, 100, 60, 36), r["c0"], "c0")
        assertFrame(frame(359 - 60 - 8 - 80, 100, 80, 36), r["c1"], "c1")
        assertFrame(frame(359 - 90, 144, 90, 36), r["c3"], "c3")
    }

    @Test
    fun hiddenChildrenTakeNoSpace() {
        val kids = texts.mapIndexed { i, w -> chip("c$i", w, hidden = i == 1) }
        val r = solveLayout(screen(wrapStack(kids)), NARROW)
        // Without c1: 60 + 8 + 100 + 8 + 90 = 266, + 8 + 70 = 344 > 343 → c4 wraps.
        assertFrame(frame(84, 100, 100, 36), r["c2"], "c2 moves into c1's place")
        assertFrame(frame(192, 100, 90, 36), r["c3"], "c3")
        assertFrame(frame(16, 144, 70, 36), r["c4"], "c4")
        assertNear(80.0, r["stack"]!!.height)
    }

    @Test
    fun aWideChildIsCappedAtTheStackWidth() {
        val r = solveLayout(screen(wrapStack(listOf(chip("a", 30.0), chip("b", 600.0, measure = text(600.0)), chip("c", 30.0)))), NARROW)
        val b = r["b"]!!
        assertNear(343.0, b.width, "capped")
        assertNear(16.0, b.x)
        assertTrue(r["c"]!!.y > b.maxY, "c on the line after b")
        // The label wraps at its capped width (2 lines of 20).
        assertNear(315.0, r["b.label"]!!.width)
        assertNear(56.0, b.height)
    }

    @Test
    fun itemAlignmentInsideALine() {
        val kids = listOf(chip("a", 30.0), chip("b", 30.0, measure = fixedSize(30.0, 40.0)))
        val fill = solveLayout(screen(wrapStack(kids)), NARROW)
        assertNear(56.0, fill["a"]!!.height, "fill stretches to the tallest")
        val center = solveLayout(screen(wrapStack(kids, alignment = StackAlignment.CENTER)), NARROW)
        assertFrame(frame(16, 110, 58, 36), center["a"], "centered")
        val bottom = solveLayout(screen(wrapStack(kids, alignment = StackAlignment.TRAILING)), NARROW)
        assertNear(120.0, bottom["a"]!!.y, "bottom")
    }

    @Test
    fun lineSpacingAndMarginsShapeTheHeight() {
        val r = solveLayout(
            screen(wrapStack(texts.mapIndexed { i, w -> chip("c$i", w) }, lineSpacing = 20.0, margins = StackMargins(10.0, 12.0, 6.0, 12.0))),
            NARROW,
        )
        // Inner width 319: 60 + 8 + 80 + 8 + 100 = 256, + 8 + 90 = 354 → wraps as before.
        assertFrame(frame(28, 110, 60, 36), r["c0"], "c0 inside the margins")
        assertFrame(frame(28, 166, 90, 36), r["c3"], "c3 after 20 line spacing")
        assertNear(10 + 36 + 20 + 36 + 6.0, r["stack"]!!.height)
    }

    @Test
    fun aStackWithoutAWidthIsAsWideAsItsItemsCappedByItsContainer() {
        val free = Layout(leading = fixed(16), top = fixed(100))
        val short = solveLayout(screen(wrapStack(listOf(chip("a", 32.0), chip("b", 52.0)), layout = free)), NARROW)
        assertFrame(frame(16, 100, 148, 36), short["stack"], "one line")
        val long = solveLayout(screen(wrapStack(texts.mapIndexed { i, w -> chip("c$i", w) }, layout = free)), NARROW)
        // At most 359 wide (375 - 16): 60 + 80 + 100 + 90 + 3 × 8 = 354 fit, the last chip wraps,
        // and the stack is as wide as that first line.
        assertFrame(frame(16, 100, 354, 80), long["stack"], "two lines")
        assertFrame(frame(16, 144, 70, 36), long["c4"], "c4")
    }

    @Test
    fun theStackHeightFollowsTextAndWidthChanges() {
        val kids = { w2: Double -> texts.mapIndexed { i, w -> chip("c$i", if (i == 4) w2 else w) } }
        val shortText = solveLayout(screen(wrapStack(kids(42.0))), NARROW)
        assertNear(80.0, shortText["stack"]!!.height)
        // A longer last title moves it to a third line.
        val longText = solveLayout(screen(wrapStack(kids(300.0))), NARROW)
        assertNear(124.0, longText["stack"]!!.height)
        assertNear(188.0, longText["c4"]!!.y)
        // A wider window puts everything on one line: 60+80+100+90+70 + 4 × 8 = 432.
        val wide = solveLayout(screen(wrapStack(kids(42.0))), LayoutBounds(500.0, 874.0))
        assertNear(36.0, wide["stack"]!!.height)
    }

    @Test
    fun aVerticalStackParentSizesAroundTheWrappedLines() {
        val wrap = wrapStack(texts.mapIndexed { i, w -> chip("c$i", w) }, layout = Layout())
        val column = LayoutNode(
            "column",
            stack = StackSpec(StackAxis.VERTICAL, 10.0),
            layout = Layout(leading = fixed(16), trailing = fixed(-16), top = fixed(0)),
            children = listOf(label("title", 100.0), wrap, label("after", 100.0)),
        )
        val r = solveLayout(screen(column), NARROW)
        assertFrame(frame(16, 30, 343, 80), r["stack"], "stack")
        assertNear(120.0, r["after"]!!.y)
    }

    @Test
    fun linesBreakOnUnsnappedWidths() {
        // Chips 111.6, 111.6 and 103.8 wide: 327 + 2 × 8 = 343 fits exactly. Snapped to whole
        // points one by one (112 + 112 + 104) they would not, and the last chip would wrap.
        val kids = listOf(83.6, 83.6, 75.8).mapIndexed { i, w -> chip("c$i", w) }
        val r = solveLayout(screen(wrapStack(kids)), NARROW, scale = 1.0)
        assertNear(100.0, r["c2"]!!.y, "c2 on the first line")
        assertNear(36.0, r["stack"]!!.height)
    }

    @Test
    fun aVerticalStackIgnoresWrap() {
        val node = LayoutNode(
            "stack",
            stack = StackSpec(StackAxis.VERTICAL, 8.0, wrap = true),
            layout = Layout(leading = fixed(0), top = fixed(0), width = fixed(100)),
            children = listOf(label("a", 40.0), label("b", 40.0)),
        )
        val r = solveLayout(screen(node), NARROW)
        assertNear(28.0, r["b"]!!.y)
    }

    // endregion
}
