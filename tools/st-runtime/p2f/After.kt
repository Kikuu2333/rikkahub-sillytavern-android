package me.rerere.rikkahub.ui.components.richtext

import android.os.Handler
import android.os.Looper
import android.webkit.WebView
import android.widget.FrameLayout
import kotlinx.coroutines.*
import me.rerere.rikkahub.data.st.runtime.TavernRuntimeManager

private val pool = ActivePanelWebViewPool
private val scheduler = TavernPanelLoadScheduler
private val cache = DetachedPanelWebViewCache
private fun chat(id: String, mode: String = "COMPAT") = PanelRoute(id, "assistant", mode)
private var binding = me.rerere.rikkahub.data.st.runtime.RuntimeBinding()
private var isMvuActive = false
// The production binding clears the host button list when switching conversations.
private val scriptButtonsFlow = kotlinx.coroutines.flow.MutableStateFlow<List<Any>>(emptyList())
private fun bindEventInbox(owner: me.rerere.rikkahub.data.st.runtime.RuntimeBinding) {
    TavernRuntimeManager.panelLogGeneration = owner.generation
}
private fun change(conversationId: String?, assistantId: String?) {
    // BIND
}
private fun bind(route: PanelRoute): PanelSession {
    if (route.mode == "COMPAT") change(route.chat,route.assistant) else change(null,null)
    route.publish()
    return route.session!!
}
private suspend fun load(session: PanelSession, key: String = "same"): PanelLease {
    val lease = PanelLease(session, key)
    val slot = lease.enqueue("")!!
    check(slot === lease.enqueue("") && slot.awaitTurn() && lease.acquire(slot))
    check(pool.isActive(lease.key))
    return lease
}
private fun mount(session: PanelSession): PanelMountState = PanelMountState().apply {
    attach(WebView())
    simulateMountForTest("<script>1</script>")
    session.track(this)
}
private fun park(lease: PanelLease, state: PanelMountState) {
    lease.session.untrack(state)
    lease.dispose()
    check(lease.mayPark)
    cache.parkContainer(lease.key, FrameLayout(state.webView), state, lease::trace)
}
private fun bridge(state: PanelMountState, fn: (Int) -> Unit) =
    PanelBridge(Handler(Looper.getMainLooper()), state, fn)

fun main() = runBlocking {
    scheduler.hostReadyProvider = { true }
    val a = chat("A")
    val first = load(bind(a))
    first.done()
    check(pool.activeCount() == 1)
    println("T01 bound first OK")
    val b = chat("B")
    check(b.session == null)
    val held = load(a.session!!, "barrier")
    val pending = (1..3).map { PanelLease(a.session!!,"p$it").enqueue("")!! }
    val waits = pending.map { async(start = CoroutineStart.UNDISPATCHED) { it.awaitTurn() } }
    check(waits.none { it.isCompleted })
    val sb = bind(b)
    check(waits.awaitAll().none { it } && scheduler.queueSize()==0)
    check(!held.current && !first.mayPark)
    val newLease = load(sb)
    check(newLease.current)
    println("T02/T05 no new admission before bind, old pending gates exit OK")
    val granted = newLease.enqueue("")!!
    newLease.done()
    val late = PanelLease(sb,"late")
    val ticket = late.enqueue("")!!
    check(ticket.awaitTurn())
    val sa = bind(a)
    check(!late.acquire(ticket) && !ticket.usable && !granted.usable)
    println("T03 stale grant rejected OK")
    val live = load(sa)
    check(bind(a) === sa)
    check(a.session === sa && live.current && pool.isActive(live.key))
    val state = mount(sa)
    var writes = 0
    val oldBridge = bridge(state) { writes++; live.done() }
    oldBridge.panelResize(86)
    check(writes==1)
    val other = load(bind(b))
    oldBridge.panelResize(931)
    check(state.isDisposed && writes==1 && !other.enqueue("")!!.done.isCompleted)
    val again = load(bind(a))
    check(again.key != live.key)
    live.dispose()
    live.done()
    other.dispose()
    check(again.current && pool.activeCount()==1 && !again.enqueue("")!!.done.isCompleted)
    val replacement = PanelLease(again.session, "same")
    val replacementSlot = replacement.enqueue("")!!
    check(replacementSlot.awaitTurn() && replacement.acquire(replacementSlot))
    again.dispose()
    again.done()
    check(again.superseded && !again.mayPark && pool.isActive(replacement.key) && !replacementSlot.done.isCompleted)
    println("T04/T06/T07/T08 publish idempotent, old height/release, ABA and same-generation replacement OK")

    val cached = mount(replacement.session)
    var oldHeight = 0
    val callback = bridge(cached) { oldHeight=it }
    park(replacement,cached)
    val restored = load(replacement.session)
    val entry = cache.takeContainer(restored.key)!!
    check(entry.mountState === cached)
    cached.attach(entry.webView!!)
    restored.session.track(cached)
    restored.done()
    check(cached.mounted && cache.size()==0)
    callback.panelResize(667)
    check(oldHeight==667)
    println("T09 same state reused; independent old callback still writes original owner (known)")
    val lru = bind(chat("L"))
    val entries = (0..16).map { load(lru,"k$it").also { it.done() } }
    check(!pool.isActive(entries.first().key) && pool.activeCount()==16)
    entries.takeLast(3).forEach { park(it,mount(lru)) }
    check(cache.size()==2 && !cache.has(entries[14].key))
    println("T10 active 16, detached 2 OK")
    val serial = bind(chat("S"))
    val one=load(serial)
    val two=PanelLease(serial,"two")
    val second=two.enqueue("")!!
    check(!second.gate.isCompleted)
    val start=System.nanoTime()
    one.done()
    check(second.awaitTurn() && two.acquire(second))
    val ms=(System.nanoTime()-start)/1_000_000
    check(ms>=scheduler.INTER_PANEL_COOLDOWN_MS-2)
    println("T11 serial cooldown ${ms}ms OK")
    val inline=mount(serial)
    val dialog=mount(serial)
    serial.untrack(dialog)
    dialog.release()
    check(!inline.isDisposed && two.current && pool.activeCount()==2)
    println("T12 fullscreen state released independently OK")
    inline.onRendererGone()
    check(!inline.mounted && inline.webView==null)
    two.done()
    inline.retire()
    two.dispose()
    val reload=load(serial,"two")
    check(reload.current && !two.current)
    val cancelled=PanelLease(serial,"cancel")
    val pendingSlot=cancelled.enqueue("")!!
    cancelled.dispose()
    check(!pendingSlot.awaitTurn())
    println("T13 renderer loss, disposal, reload admission and cancellation OK")
    val native=chat("S","NATIVE")
    bind(native)
    val native2=chat("N","NATIVE")
    bind(native2)
    check(!serial.open && !native.session!!.open && pool.activeCount()==0)
    val compat=bind(chat("N"))
    check(!native2.session!!.open && compat.open)
    println("T14 native and compat transitions OK")
    val logs=TavernRuntimeManager.logs
    logs.clear()
    val lease=PanelLease(compat,"sensitive")
    repeat(1000){lease.trace("event")}
    check(logs.size==24 && logs.none { "sensitive" in it })
    repeat(1000){compat.trace("event")}
    check(logs.size==159) // one bind
    PanelSessions.invalidate()
    check(lease.enqueue("")==null)
    println("T15 diagnostics bounded; closed admission blocked OK")
}
