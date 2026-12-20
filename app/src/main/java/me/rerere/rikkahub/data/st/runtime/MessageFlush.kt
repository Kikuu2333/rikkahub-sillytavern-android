package me.rerere.rikkahub.data.st.runtime

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.delay
import kotlin.uuid.Uuid
import me.rerere.rikkahub.data.repository.IncompleteHistory
import me.rerere.rikkahub.data.repository.StaleHistory

/** Single consumer per live session. Re-dirtying a node during I/O creates another batch. */
internal class MessageFlush {
    private val pending = mutableSetOf<Uuid>()
    private var running = false
    private var content = false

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
                (pending.toSet() to content).also {
                    pending.clear()
                    content = false
                }
            }
            try {
                persist(batch, withContent)
                backoff = 250L
            } catch (e: Exception) {
                if (e is IncompleteHistory || e is StaleHistory) {
                    onFailure(e)
                    synchronized(this) {
                        pending.clear()
                        content = false
                        running = false
                    }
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
