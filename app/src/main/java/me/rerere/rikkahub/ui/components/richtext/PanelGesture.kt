package me.rerere.rikkahub.ui.components.richtext

import kotlin.math.abs
import kotlin.math.sign

/** Directions use Android scroll coordinates (+1 reads further down). One instance per inline view. */
internal class PanelGesture(private val slop: Int) {
    private enum class Axis { Idle, Pending, Vertical, Native }

    private var axis = Axis.Idle
    private var startX = 0f
    private var lastY = 0f
    private val pendingUp = PendingDrag()
    private val pendingDown = PendingDrag()
    private var lastDirection = 0
    private var sequence = 0
    private var dom: Dom? = null

    private data class Dom(val up: Boolean, val down: Boolean, val excludeRoot: Boolean)

    // Keep opposite moves separate until the DOWN hit arrives. A reachable root could
    // already have consumed a move. Only a CSS barrier can rule that out retroactively.
    private class PendingDrag {
        private var atEdge = 0f
        private var withRootRoom = 0f

        fun add(dy: Float, rootHasRoom: Boolean) {
            if (rootHasRoom) withRootRoom += dy else atEdge += dy
        }

        fun take(innerHasRoom: Boolean, blocksRoot: Boolean): Float {
            val unused = if (innerHasRoom) 0f else atEdge + (if (blocksRoot) withRootRoom else 0f)
            clear()
            return unused
        }

        fun clear() {
            atEdge = 0f
            withRootRoom = 0f
        }
    }

    var outerDirection = 0
        private set

    fun down(x: Float, y: Float): Int {
        reset()
        axis = Axis.Pending
        startX = x
        lastY = y
        return ++sequence
    }

    fun update(
        id: Int,
        up: Boolean,
        down: Boolean,
        latched: Boolean,
        blocksRoot: Boolean = false,
    ): Float {
        if (sequence != id || axis == Axis.Idle || axis == Axis.Native) return 0f
        val first = dom == null
        dom = Dom(up, down, latched || blocksRoot)
        if (!first) return 0f
        val unused = pendingUp.take(up, blocksRoot) + pendingDown.take(down, blocksRoot)
        // A reversal back into WebView can leave an earlier, opposite drag to dispatch,
        // but that drag must not authorize a fling on UP.
        if (unused * lastDirection > 0f) outerDirection = lastDirection
        return unused
    }

    fun nativeOnly() {
        axis = Axis.Native
        outerDirection = 0
        dom = null
        pendingUp.clear()
        pendingDown.clear()
        lastDirection = 0
    }

    /** Physical screen coordinates stay stable as the list moves the panel under the finger. */
    fun move(x: Float, y: Float, rootCanScroll: (Int) -> Boolean): Float {
        // rawY increases down the screen. Finger up => positive Android dy (down
        // the document). AndroidViewHolder negates dy for Compose post-scroll.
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
            lastDirection = direction
            val pending = if (direction > 0) pendingDown else pendingUp
            pending.add(dy, rootCanScroll(direction))
            return 0f
        }
        val innerCanScroll = if (direction > 0) target.down else target.up
        val native = innerCanScroll || (!target.excludeRoot && rootCanScroll(direction))
        outerDirection = if (native) 0 else direction
        return if (native) 0f else dy
    }

    fun reset() {
        axis = Axis.Idle
        dom = null
        pendingUp.clear()
        pendingDown.clear()
        lastDirection = 0
        outerDirection = 0
    }
}
