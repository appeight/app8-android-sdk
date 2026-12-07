package dev.app8.engine.core.layout

import kotlin.math.max
import kotlin.math.min

/** Where each line of a wrapping stack or `flow` collection sits along the axis (stack-view.md, "Wrapping"). */
public enum class FlowLineAlignment {
    LEADING, CENTER, TRAILING;

    public companion object {
        /** `"leading"` (default, also for unknown values), `"center"`, `"trailing"`. */
        public fun parse(raw: String?): FlowLineAlignment = when (raw) {
            "center" -> CENTER
            "trailing" -> TRAILING
            else -> LEADING
        }
    }
}

/**
 * Line breaking shared by wrapping stacks (solved by the layout solver) and `flow` collections
 * (laid out by the renderer): items in order, a new line when the next item does not fit,
 * an item never split, each item capped at the line's width.
 */
public object FlowLayout {
    /** Rounding slack: frames are snapped to the pixel grid, so a sum can overshoot by a fraction. */
    private const val SLACK = 0.01

    /** [width] capped at the line's [available] width (never negative). */
    public fun capped(width: Double, available: Double): Double = max(0.0, min(width, max(0.0, available)))

    /** Index ranges of the lines for items of [widths] in a line [available] points wide. */
    public fun lines(widths: List<Double>, available: Double, spacing: Double): List<IntRange> {
        val out = ArrayList<IntRange>()
        var start = 0
        var x = 0.0
        for ((i, raw) in widths.withIndex()) {
            val w = capped(raw, available)
            if (i > start && x + spacing + w > available + SLACK) {
                out += start until i
                start = i
                x = w
            } else {
                x = if (i == start) w else x + spacing + w
            }
        }
        if (widths.isNotEmpty()) out += start until widths.size
        return out
    }

    /**
     * The left x of each item of one line (relative to the line's left edge), items of
     * [widths] in flow order. Right to left ([rtl]) the first item sits at the right and
     * `leading` lines hug the right edge.
     */
    public fun lineOffsets(
        widths: List<Double>,
        available: Double,
        spacing: Double,
        alignment: FlowLineAlignment,
        rtl: Boolean = false,
    ): List<Double> {
        if (widths.isEmpty()) return emptyList()
        val ws = widths.map { capped(it, available) }
        val used = ws.sum() + spacing * (ws.size - 1)
        val spare = available - used
        // Spare room before the line's first item, measured from its leading edge.
        val lead = when (alignment) {
            FlowLineAlignment.LEADING -> 0.0
            FlowLineAlignment.CENTER -> spare / 2
            FlowLineAlignment.TRAILING -> spare
        }
        val out = ArrayList<Double>(ws.size)
        var cursor = lead
        for (w in ws) {
            out += if (rtl) available - cursor - w else cursor
            cursor += w + spacing
        }
        return out
    }
}
