package me.rerere.rikkahub.data.st.runtime

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first
import kotlin.uuid.Uuid
import me.rerere.rikkahub.data.repository.IncompleteHistory
import me.rerere.rikkahub.data.repository.StaleHistory

/** Single consumer per live session. Re-dirtying a node during I/O creates another batch. */
internal class MessageFlush {
    private val pending = mutableSetOf<Uuid>()
    private var running = false
    private var content = false
    private var writing = emptySet<Uuid>()
    private val progress = MutableStateFlow(0L)

    @Synchronized
    fun busy(node: Uuid) = node in pending || node in writing

    // Wait for the node, including any newer publication queued during I/O.
    // Wake outside the monitor: a reader may re-enter its session immediately.
    suspend fun awaitSaved(node: Uuid) {
        progress.first { !busy(node) }
    }

    @Synchronized
    fun hasWork() = running || pending.isNotEmpty()

    @Synchronized
    fun enqueue(nodes: Set<Uuid>, withContent: Boolean): Boolean {
        pending += nodes
        content = content || withContent
        if (running || pending.isEmpty()) return false
        running = true
        return true
    }

    suspend fun drain(
        onFailure: (Exception) -> Unit,
        persist: suspend (Set<Uuid>, Boolean) -> Unit,
    ) {
        var backoff = 250L
        while (true) {
            val (batch, withContent) = synchronized(this) {
                if (pending.isEmpty()) {
                    running = false
                    return
                }
                writing = pending.toSet()
                (writing to content).also {
                    pending.clear()
                    content = false
                }
            }
            try {
                persist(batch, withContent)
                synchronized(this) { writing = emptySet() }
                progress.value++
                backoff = 250L
            } catch (e: Exception) {
                if (e is IncompleteHistory || e is StaleHistory) {
                    onFailure(e)
                    synchronized(this) {
                        writing = emptySet()
                        pending.clear()
                        content = false
                        running = false
                    }
                    progress.value++
                    return
                }
                enqueue(batch, withContent)
                if (e is CancellationException) throw e
                onFailure(e)
                delay(backoff)
                backoff = (backoff * 2).coerceAtMost(30_000L)
            }
        }
    }
}
