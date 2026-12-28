package me.rerere.rikkahub.data.st.runtime

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withTimeoutOrNull
import me.rerere.ai.provider.TextGenerationParams
import me.rerere.ai.ui.UIMessage
import me.rerere.ai.ui.UIMessagePart
import java.util.concurrent.ConcurrentHashMap
import kotlin.time.TimeSource
import kotlin.uuid.Uuid

internal enum class HookStatus {
    UNAVAILABLE, NO_LISTENERS, UNCHANGED, MODIFIED, INVALID, LISTENER_ERROR, BRIDGE_ERROR,
    TIMEOUT, STALE, ABORTED, CANCELLED,
}

internal data class HookRequest(val messages: List<UIMessage>, val params: TextGenerationParams)
internal data class HookResult(val status: HookStatus, val request: HookRequest, val extensionEjs: Boolean = false)

/** One main-host document AND one ready chat run. A logical generation captures this object once. */
class GenerationHooks internal constructor(
    internal val key: String,
    private val owner: RuntimeBinding,
    private val current: () -> Boolean,
    private val dispatch: (String) -> Boolean,
    private val timeoutMs: Long = 5_000,
    private val messageMacros: Boolean = false,
) {
    private class Pending(val payload: String) {
        val started = TimeSource.Monotonic.markNow()
        val reply = CompletableDeferred<String>()
    }

    private val pending = ConcurrentHashMap<String, Pending>()
    @Volatile private var closed = false
    @Volatile internal var listening: Boolean? = null

    internal val injections = InjectionDocument(key, owner, ::valid)
    internal fun valid() = !closed && current()
    internal fun active(id: String) = valid() && pending[id]?.let {
        it.reply.isActive && it.started.elapsedNow().inWholeMilliseconds < timeoutMs
    } == true
    internal fun read(id: String): String? = pending[id]?.takeIf { active(id) }?.payload
    internal val size get() = pending.size + injections.pendingCount

    internal fun complete(id: String, result: String) {
        if (active(id)) pending[id]?.reply?.complete(result)
    }

    internal fun close() {
        closed = true
        injections.close()
        pending.values.forEach { it.reply.complete("STALE") }
        pending.clear()
    }

    internal fun abortAll() {
        injections.abort()
        pending.values.forEach { it.reply.complete("ABORTED") }
    }

    internal suspend fun runGenerationHooks(
        original: HookRequest,
        assistant: String,
        stream: Boolean,
        type: String,
        redactions: List<String>,
        protectedIds: Set<Uuid> = emptySet(),
    ): HookResult {
        currentCoroutineContext().ensureActive()
        fun fallback(status: HookStatus) = HookResult(status, original)
        if (!valid() || owner.chatId == null || owner.chatId != original.params.sessionId ||
            owner.assistantId != assistant
        ) return fallback(HookStatus.STALE)
        when (listening) {
            null -> return fallback(HookStatus.UNAVAILABLE)
            // Only the main, ready ST document offers built-in floor macros.
            // Keep unrelated requests on the no-projection/no-dispatch fast path.
            false -> if (!messageMacros || original.messages.none { row ->
                row.id !in protectedIds && row.parts.any { part ->
                    part is UIMessagePart.Text && ("{{" in part.text) &&
                        (part.text.contains("{{get_message_variable::", ignoreCase = true) ||
                            part.text.contains("{{format_message_variable::", ignoreCase = true))
                }
            }) return fallback(HookStatus.NO_LISTENERS)
            true -> Unit
        }
        val id = Uuid.random().toString()
        val projection = GenerationHookProjection(original, redactions, protectedIds)
        val task = Pending(projection.encode(stream, type))
        currentCoroutineContext().ensureActive()
        pending[id] = task
        try {
            if (!valid()) return fallback(HookStatus.STALE)
            val result = withTimeoutOrNull(timeoutMs) {
                if (!dispatch(id)) return@withTimeoutOrNull "BRIDGE_ERROR"
                task.reply.await()
            } ?: run {
                // A completed abort wins even if the waiting dispatcher woke past its deadline.
                task.reply.complete("TIMEOUT")
                task.reply.await()
            }
            if (result == "ABORTED") return fallback(HookStatus.ABORTED)
            // A completed JSON reply may already declare EJS ownership, even if
            // the document closed before this coroutine resumed. Keep that fact.
            when (result) {
                "TIMEOUT", "STALE", "INVALID", "NO_LISTENERS", "LISTENER_ERROR", "BRIDGE_ERROR" ->
                    return fallback(if (valid()) HookStatus.valueOf(result) else HookStatus.STALE)
            }
            val updated = try {
                projection.apply(result)
            } catch (e: IllegalArgumentException) {
                return HookResult(if (valid()) HookStatus.INVALID else HookStatus.STALE, original, projection.extensionEjs)
            }
            currentCoroutineContext().ensureActive()
            if (!valid()) return HookResult(HookStatus.STALE, original, projection.extensionEjs)
            val status = if (updated == original) HookStatus.UNCHANGED else HookStatus.MODIFIED
            return HookResult(status, updated, projection.extensionEjs)
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            return fallback(HookStatus.BRIDGE_ERROR)
        } finally {
            pending.remove(id)
            task.reply.cancel()
        }
    }
}
