package me.rerere.rikkahub.ui.components.richtext

import kotlin.math.abs
import kotlin.math.sign

/** Directions use Android scroll coordinates (+1 reads further down). One instance per inline view. */
internal class PanelGesture(private val slop: Int) {
    private enum class Axis { Idle, Pending, Vertical, Native }

    private var axis = Axis.Idle
    private var startX = 0f
    private var lastY = 0f
    private var pendingDrag = 0f
    private var sequence = 0
    private var dom: Dom? = null

    private data class Dom(val up: Boolean, val down: Boolean, val latched: Boolean)

    var outerDirection = 0
        private set

    fun down(x: Float, y: Float): Int {
        reset()
        axis = Axis.Pending
        startX = x
        lastY = y
        return ++sequence
    }

    fun update(id: Int, up: Boolean, down: Boolean, latched: Boolean): Float {
        if (sequence != id || axis == Axis.Idle || axis == Axis.Native) return 0f
        dom = Dom(up, down, latched)
        // A short panel can receive its first drag before the DOWN hit test completes.
        val unused = pendingDrag
        pendingDrag = 0f
        if (unused == 0f || up || down || latched) return 0f
        outerDirection = unused.sign.toInt()
        return unused
    }

    fun nativeOnly() {
        axis = Axis.Native
        outerDirection = 0
        dom = null
        pendingDrag = 0f
    }

    /** Physical screen coordinates stay stable as the list moves the panel under the finger. */
    fun move(x: Float, y: Float, rootCanScroll: (Int) -> Boolean): Float {
        var dy = lastY - y
        when (axis) {
            Axis.Idle, Axis.Native -> return 0f
            Axis.Pending -> {
                val dx = abs(x - startX)
                if (maxOf(dx, abs(dy)) <= slop) return 0f
                if (dx >= abs(dy)) {
                    nativeOnly()
                    return 0f
                }
                axis = Axis.Vertical
                dy -= slop * dy.sign
            }
            Axis.Vertical -> Unit
        }
        lastY = y
        if (dy == 0f) return 0f
        val direction = if (dy > 0) 1 else -1
        // Until the one DOWN hit test arrives, never steal a potentially scrollable CSS target.
        val target = dom
        if (target == null) {
            if (!rootCanScroll(1) && !rootCanScroll(-1)) pendingDrag += dy
            return 0f
        }
        val innerCanScroll = if (direction > 0) target.down else target.up
        val native = innerCanScroll || (!target.latched && rootCanScroll(direction))
        outerDirection = if (native) 0 else direction
        return if (native) 0f else dy
    }

    fun reset() {
        axis = Axis.Idle
        dom = null
        pendingDrag = 0f
        outerDirection = 0
    }
}
