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
    private var pendingRootRoom = false
    private var firstDirection = 0
    private var startMask = 3
    private var serial = 0
    private var acceptedOwner = 0
    private var offeredOwner = 0
    private var reportedOwner = 0
    private var selecting = false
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

    // Bits: 1 = negative Android dy (finger down), 2 = positive (finger up).
    // A permitted start leaves both directions available, including reversals
    // while Blink's first scroll notification is still in flight.
    private fun denied() = when (firstDirection) {
        -1 -> startMask and 1 == 0
        1 -> startMask and 2 == 0
        else -> false
    }

    fun report(
        id: Int,
        seq: Int,
        start: Int,
        chain: Int,
        barrier: Boolean,
        protectedSelection: Boolean,
        owner: Int,
        room: Int,
        direction: Int,
    ): Float {
        if (id != sequence || axis == Axis.Idle || axis == Axis.Native || seq <= serial) return 0f
        if (start !in 0..3 || chain !in 0..3 || room !in 0..3 || owner !in -1..1) return 0f
        if (direction !in -1..1 || (owner == 0) != (direction == 0)) return 0f
        if (serial == 0) {
            // begin always reports an unowned baseline before listening to motion.
            if (seq != 1 || owner != 0) return 0f
            startMask = start
        }
        serial = seq
        selecting = protectedSelection
        if (selecting) {
            outerDirection = 0
            offeredOwner = 0
            pendingUp.clear()
            pendingDown.clear()
        }
        // The DOM validates the node, geometry and prior room. A grant also
        // requires an actual over-slop MOVE left to WebView on this instance.
        acceptedOwner = when {
            selecting || owner == 0 || denied() -> 0
            reportedOwner == owner -> acceptedOwner
            owner == offeredOwner && direction == lastDirection -> owner
            else -> 0
        }
        reportedOwner = owner
        val available = when (acceptedOwner) {
            1 -> room
            -1 -> 0 // document: consult only the Android root
            else -> chain
        }
        return update(id, available and 1 != 0, available and 2 != 0, acceptedOwner == 1, barrier)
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
        val blocked = denied()
        val unused = pendingUp.take(!blocked && up, blocked || blocksRoot) +
            pendingDown.take(!blocked && down, blocked || blocksRoot)
        if (!blocked && !selecting && lastDirection != 0) {
            val inner = if (lastDirection > 0) down else up
            offeredOwner = when {
                inner -> 1
                !blocksRoot && pendingRootRoom -> -1
                else -> 0
            }
        }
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
        lastDirection = direction
        if (firstDirection == 0) firstDirection = direction
        if (selecting) return 0f
        // Until the one DOWN hit test arrives, never steal a potentially scrollable CSS target.
        val target = dom
        if (target == null) {
            val pending = if (direction > 0) pendingDown else pendingUp
            pendingRootRoom = rootCanScroll(direction)
            pending.add(dy, pendingRootRoom)
            return 0f
        }
        val innerCanScroll = if (direction > 0) target.down else target.up
        offeredOwner = when {
            denied() -> 0
            innerCanScroll -> 1
            !target.excludeRoot && rootCanScroll(direction) -> -1
            else -> 0
        }
        val native = offeredOwner != 0
        outerDirection = if (native) 0 else direction
        return if (native) 0f else dy
    }

    fun reset() {
        axis = Axis.Idle
        pendingRootRoom = false
        firstDirection = 0
        startMask = 3
        serial = 0
        acceptedOwner = 0
        reportedOwner = 0
        offeredOwner = 0
        selecting = false
        dom = null
        pendingUp.clear()
        pendingDown.clear()
        lastDirection = 0
        outerDirection = 0
    }
}
