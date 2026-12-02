package dev.app8.engine.render

import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.util.VelocityTracker
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.Velocity
import dev.app8.engine.core.model.Gestures

/**
 * `content.gestures.pan` (app8-dsl `docs/gestures.md`, iOS `CView.handlePanBinding` /
 * `CBaseViewModel.applyPanGesture`): a drag on a view streams raw numbers into bare-named
 * variables, in the view's own points (dp). Only the variables the block names are written,
 * all of them in one store transaction per pointer event, so dependents recompute once per
 * frame. The engine adds no animation: the values track the finger 1:1.
 *
 * A press becomes a drag once it moves past the touch slop; from then on the view owns the
 * pointer (its changes are consumed, so an enclosing scroll view or pager does not scroll and
 * an `actions.tap` on the same view does not fire), as the subview's pan wins on iOS. A press
 * released before the slop is a tap: when the pan binds a location it writes that location
 * (with zero translation and velocity, as the iOS tap binding does), and an `actions.tap`
 * still fires. Locations are clamped to the view's bounds ("touch position within the view's
 * bounds"); translation is measured from the touch-down point.
 */
internal fun Modifier.panBinding(node: RenderNode, pan: Gestures.Pan): Modifier = pointerInput(node, pan) {
    awaitEachGesture {
        val down = awaitFirstDown(requireUnconsumed = false)
        val tracker = PanTracker(pan, density, viewConfiguration.touchSlop)
        val write = PanWriter(node)
        tracker.down(down.position, down.uptimeMillis)
        while (true) {
            val event = awaitPointerEvent()
            val change = event.changes.firstOrNull { it.id == down.id } ?: break
            if (!change.pressed) {
                tracker.up(change.position, change.uptimeMillis, size)?.let(write::invoke)
                // A drag's release is ours; a tap's release is left to `actions.tap`.
                if (tracker.dragging) change.consume()
                break
            }
            // A descendant (an inner scroll view, a slider) took the move before we claimed it.
            if (!tracker.dragging && change.isConsumed) break
            val values = tracker.move(change.position, change.uptimeMillis, size)
            if (tracker.dragging) change.consume()
            values?.let(write::invoke)
        }
    }
}

/** Writes one sample's values through the node's variable store (the `bindVariable` path). */
internal class PanWriter(private val node: RenderNode) {
    private var warned = false

    operator fun invoke(values: Map<String, Double>) {
        if (values.isEmpty()) return
        runCatching { node.scope.store.setMultipleValues(values) }.onFailure {
            // iOS drops the batch silently (`try?`); warn once per gesture, not once per frame.
            if (!warned) node.runtime.diagnostics.warn("gestures.pan", "${values.keys} in ${node.key}: ${it.message}")
            warned = true
        }
    }
}

/**
 * The state of one pan gesture, free of Compose input plumbing so it can be unit tested.
 * Positions are in pixels relative to the view, times in milliseconds; [density] converts
 * the written values to dp.
 */
internal class PanTracker(
    private val pan: Gestures.Pan,
    private val density: Float,
    private val touchSlopPx: Float,
) {
    private val velocity = VelocityTracker()
    private var start = Offset.Zero

    /** True once the press has moved past the touch slop. */
    var dragging: Boolean = false
        private set

    fun down(position: Offset, timeMs: Long) {
        start = position
        dragging = false
        velocity.resetTracking()
        velocity.addPosition(timeMs, position)
    }

    /** The values to write for a move, or null while the press is still within the slop. */
    fun move(position: Offset, timeMs: Long, size: IntSize): Map<String, Double>? {
        velocity.addPosition(timeMs, position)
        if (!dragging && (position - start).getDistance() <= touchSlopPx) return null
        dragging = true
        return values(position, velocity.calculateVelocity(), size)
    }

    /**
     * The values to write on release: the drag's final sample (with its release velocity), or
     * for a tap the location (zero translation and velocity) when the pan binds one, else null.
     */
    fun up(position: Offset, timeMs: Long, size: IntSize): Map<String, Double>? {
        velocity.addPosition(timeMs, position)
        if (dragging) return values(position, velocity.calculateVelocity(), size)
        if (pan.locationX == null && pan.locationY == null) return null
        return PanValues.of(pan, Offset.Zero, Velocity.Zero, position, size, density)
    }

    private fun values(position: Offset, v: Velocity, size: IntSize) =
        PanValues.of(pan, position - start, v, position, size, density)
}

/** The value math of a pan sample: pixels in, the view's points (dp) out. */
internal object PanValues {
    /**
     * The bound variables and their values. [translation], [velocity] (px/s) and [location]
     * are in pixels; [size] is the view's size in pixels, which bounds the location.
     */
    fun of(
        pan: Gestures.Pan,
        translation: Offset,
        velocity: Velocity,
        location: Offset,
        size: IntSize,
        density: Float,
    ): Map<String, Double> {
        val out = LinkedHashMap<String, Double>(6)
        fun put(name: String?, px: Float) {
            if (!name.isNullOrEmpty()) out[name] = (px / density).toDouble().let { if (it.isNaN()) 0.0 else it }
        }
        put(pan.translationX, translation.x)
        put(pan.translationY, translation.y)
        put(pan.velocityX, velocity.x)
        put(pan.velocityY, velocity.y)
        put(pan.locationX, location.x.coerceIn(0f, size.width.toFloat().coerceAtLeast(0f)))
        put(pan.locationY, location.y.coerceIn(0f, size.height.toFloat().coerceAtLeast(0f)))
        return out
    }
}
