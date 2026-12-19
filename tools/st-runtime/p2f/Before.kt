package me.rerere.rikkahub.ui.components.richtext
import kotlinx.coroutines.*
private fun switchChat() {
    // RESET
}
fun main() = runBlocking {
    val s = TavernPanelLoadScheduler
    val pool = ActivePanelWebViewPool
    val panelKey = "same"
    s.hostReadyProvider = { true }
    val held = s.enqueue("held","")
    check(held.awaitTurn())
    val pending = listOf(panelKey,"second").map { s.enqueue(it,"") }
    switchChat()
    check(pending.all { !it.gate.isCompleted && s.positionOf(it.key)==null })
    println("BEFORE T02/T05 FAIL: both removed gates incomplete")
    val granted = s.enqueue(panelKey,"")
    check(granted.awaitTurn())
    switchChat()
    check(granted.awaitTurn())
    pool.acquire(panelKey)
    check(pool.isActive(panelKey))
    println("BEFORE T03 FAIL: stale grant usable")
    switchChat()
    val slot = s.enqueue(panelKey,"")
    check(slot.awaitTurn())
    pool.acquire(panelKey)
    val slotGranted = true
    switchChat()
    val activeKeys = pool.activeKeys.value
    // HIBERNATE
    check(hibernated && s.queueSize()==0)
    println("BEFORE T04 FAIL: granted but hibernated, queue empty")
    val newSlot=s.enqueue(panelKey,"")
    check(newSlot.awaitTurn())
    pool.acquire(panelKey)
    s.markDone(panelKey)
    pool.release(panelKey)
    check(newSlot.done.isCompleted && !pool.isActive(panelKey))
    println("BEFORE T06/T07 FAIL: old key can finish/release replacement")
    switchChat()
}
