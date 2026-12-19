package me.rerere.rikkahub.ui.components.richtext

import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import me.rerere.rikkahub.data.st.runtime.TavernRuntimeManager

// Main-thread only. Null local is reserved for Markdown outside ChatPage.
internal val LocalPanelRoute = compositionLocalOf<PanelRoute?> { null }

internal class PanelRoute(val chat: String, val assistant: String, val mode: String) {
    var session by mutableStateOf<PanelSession?>(null)
        private set

    // Called at the end of the RESUMED page's binding effect, including native mode.
    fun publish() {
        session = PanelSessions.bind(this)
    }
}

internal object PanelSessions {
    private var serial = 0L
    var current by mutableStateOf(PanelSession(serial))
        private set
    private var route: PanelRoute? = null

    fun bind(next: PanelRoute): PanelSession {
        val old = route
        if (old != null && (old.chat != next.chat || old.assistant != next.assistant || old.mode != next.mode)) {
            invalidate() // Native → native may leave RuntimeBinding unchanged.
        }
        if (route == null) {
            route = next
            current.trace("bind mode=${next.mode} runtime=${TavernRuntimeManager.panelLogGeneration}")
        }
        return current
    }

    fun invalidate() {
        val old = current
        old.close()
        TavernPanelLoadScheduler.reset()
        ActivePanelWebViewPool.clearAll()
        DetachedPanelWebViewCache.clearAll()
        route = null
        current = PanelSession(++serial)
        old.trace("cleared next=$serial")
    }
}

internal class PanelSession(val generation: Long) {
    var open by mutableStateOf(true)
        private set
    val leases = mutableMapOf<String, PanelLease>()
    private val attached = mutableSetOf<PanelMountState>()
    private var events = 0

    fun trace(event: String) {
        if (events >= 160) return
        TavernRuntimeManager.appendLog("debug", "[P2F] g=$generation n=${++events} $event")
    }

    fun track(state: PanelMountState) {
        if (open) attached.add(state) else state.retire()
    }

    fun untrack(state: PanelMountState) {
        attached.remove(state)
    }

    fun close() {
        open = false
        trace("closing leases=${leases.size} views=${attached.size} queued=${TavernPanelLoadScheduler.queueSize()}")
        attached.forEach { it.retire() }
        attached.clear()
        leases.clear()
    }
}

internal class PanelLease(val session: PanelSession, messageKey: String) {
    // Internal resource key only. The JS message key remains byte-for-byte unchanged.
    val key = "${session.generation}:$messageKey"
    private var slot: TavernPanelLoadScheduler.Slot? = null
    private var disposed = false
    var superseded by mutableStateOf(false)
        private set
    private var events = 0
    val current get() = session.open && !disposed && session.leases[key] === this
    val mayPark get() = session.open && !superseded && (session.leases[key] ?: this) === this

    fun trace(event: String) {
        if (events >= 24) return
        events++
        session.trace("p=${key.hashCode()} req=${System.identityHashCode(this)} $event")
    }

    fun enqueue(title: String): TavernPanelLoadScheduler.Slot? {
        if (!session.open || disposed) return null
        slot?.let { return it }
        session.leases[key]?.let { previous ->
            previous.superseded = true
            previous.dispose()
        }
        session.leases[key] = this
        trace("enqueue")
        return TavernPanelLoadScheduler.enqueue(key, title).also { slot = it }
    }

    fun acquire(grant: TavernPanelLoadScheduler.Slot): Boolean {
        if (!current || slot !== grant || !grant.usable) return false
        trace("grant")
        ActivePanelWebViewPool.acquire(key)
        trace("acquire")
        return true
    }

    fun done() {
        if (current) slot?.let { TavernPanelLoadScheduler.markDone(it) }
    }

    fun dispose() {
        if (current) {
            session.leases.remove(key)
            slot?.let { TavernPanelLoadScheduler.cancel(it) }
            ActivePanelWebViewPool.release(key)
            trace("release")
        }
        disposed = true
    }
}
