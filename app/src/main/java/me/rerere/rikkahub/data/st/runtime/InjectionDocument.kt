package me.rerere.rikkahub.data.st.runtime

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withTimeoutOrNull
import kotlinx.serialization.json.*
import me.rerere.rikkahub.data.st.runtime.InjectedPromptStore as Store
import java.util.concurrent.ConcurrentHashMap
import kotlin.time.TimeSource
import kotlin.uuid.Uuid

/** Owned by exactly one openTavernEvents token. No prompt text is interpolated into JS. */
internal class InjectionDocument(
    val key: String,
    private val owner: RuntimeBinding,
    private val current: () -> Boolean,
    private val timeout: Long = 1500,
) {
    val chat get() = checkNotNull(owner.chatId)
    @Volatile var listening = false
    @Volatile var wake: (String) -> Boolean = { false }
    @Volatile var settled: (String, Boolean) -> Unit = { _, _ -> }
    @Volatile var release: (List<String>) -> Unit = {}
    @Volatile private var closed = false
    private val frames = ConcurrentHashMap<String, Store.Frame>()
    private class Request(val payload: String) {
        val start = TimeSource.Monotonic.markNow()
        val reply = CompletableDeferred<String>()
    }
    private val operations = ConcurrentHashMap.newKeySet<DynamicPrompts>()
    private val requests = ConcurrentHashMap<String, Request>()
    val pendingCount get() = requests.size

    fun valid() = !closed && current()
    fun matches(id: String, assistant: String) = valid() && owner.chatId == id && owner.assistantId == assistant

    @Synchronized
    fun open(): String {
        if (!valid() || owner.chatId.isNullOrBlank() || owner.assistantId.isNullOrBlank()) return ""
        val id = Uuid.random().toString()
        frames[id] = Store.Frame(this, id)
        return id
    }

    fun detach(id: String) = frames.remove(id)?.let { Store.detach(it) }

    @Synchronized
    fun close() {
        closed = true
        frames.keys.toList().forEach { detach(it) }
        abort()
        operations.toList().forEach { it.close() }
    }

    fun abort() {
        requests.values.forEach { it.reply.cancel() }
    }

    fun track(operation: DynamicPrompts) {
        operations.add(operation)
        if (!valid()) operation.close()
    }

    fun forget(operation: DynamicPrompts) {
        operations.remove(operation)
    }

    private fun decode(input: String) = Json.parseToJsonElement(input).jsonArray.map {
        val obj = it.jsonObject
        fun field(name: String) = obj.getValue(name).jsonPrimitive.content
        val frame = frames.getValue(field("frame"))
        val id = field("id")
        val token = field("token")
        val prompt = if (obj["content"] == null) null else {
            require(token.isNotBlank())
            Store.InjectedPrompt(
                id, field("position"), field("depth").toInt(), field("role"), field("content"),
                field("shouldScan").toBooleanStrict(), field("once").toBooleanStrict(),
                field("hasFilter").toBooleanStrict(),
            )
        }
        Store.Edit(frame, id, token, prompt)
    }

    fun edit(input: String): Boolean {
        val edits = runCatching { decode(input) }.getOrNull() ?: return false
        val retired = mutableListOf<String>()
        if (!Store.applyEdits(this, edits, retired)) return false
        if (retired.isNotEmpty()) release(retired)
        return true
    }

    fun read(id: String): String? = requests[id]?.takeIf {
        valid() && it.reply.isActive && it.start.elapsedNow().inWholeMilliseconds < timeout
    }?.payload

    fun complete(id: String, result: String): Boolean =
        read(id) != null && requests[id]?.reply?.complete(result) == true

    // A valid frame can stage filters in a batch rejected because another
    // frame detached, or because the coroutine was cancelled after JS replied.
    private fun discardStaged(result: String) {
        val tokens = runCatching {
            Json.parseToJsonElement(result).jsonArray.mapNotNull {
                val row = it.jsonObject
                if (row["hasFilter"] == JsonPrimitive(true)) row["token"]?.jsonPrimitive?.content else null
            }
        }.getOrNull() ?: return
        if (tokens.isNotEmpty()) release(tokens)
    }

    @OptIn(kotlinx.coroutines.ExperimentalCoroutinesApi::class)
    private suspend fun exchange(payload: JsonObject, id: String = Uuid.random().toString()): String? {
        val request = Request(payload.toString())
        var delivered = false
        requests[id] = request
        try {
            if (!valid() || !wake(id)) return null
            val result = withTimeoutOrNull(timeout) { request.reply.await() } ?: return null
            if (!valid()) return null
            delivered = true
            return result
        } finally {
            requests.remove(id)
            // Win cancellation vs complete atomically. A losing JS complete
            // returns false and releases its own tokens.
            request.reply.cancel()
            if (!delivered && "filters" !in payload && !request.reply.isCancelled) {
                discardStaged(request.reply.getCompleted())
            }
        }
    }

    suspend fun before(type: String) {
        if (!listening) return
        val id = Uuid.random().toString()
        var committed = false
        try {
            val result = exchange(buildJsonObject { put("type", type) }, id)
                ?: throw CancellationException("Dynamic registration window unavailable")
            try {
                currentCoroutineContext().ensureActive()
                committed = edit(result)
                if (!committed) throw CancellationException("Dynamic registration window rejected")
            } finally {
                if (!committed) discardStaged(result)
            }
        } finally {
            // Bridge receipt only acknowledges delivery, not application of the batch.
            settled(id, committed)
        }
    }

    suspend fun allowed(entries: List<Store.Entry>): Set<Long> {
        val filters = entries.filter { it.prompt.hasFilter }
        if (filters.isEmpty()) return emptySet()
        val result = exchange(buildJsonObject {
            putJsonArray("filters") {
                filters.forEach {
                    addJsonObject {
                        put("frame", checkNotNull(it.frame).id)
                        put("id", it.key.id)
                        put("token", it.token)
                        put("version", it.version.toString())
                    }
                }
            }
        }) ?: return emptySet()
        return runCatching {
            val candidates = filters.associateBy { it.version.toString() }
            Json.parseToJsonElement(result).jsonArray.mapNotNullTo(mutableSetOf<Long>()) { item ->
                val obj = item.jsonObject
                val entry = candidates[obj["version"]?.jsonPrimitive?.content] ?: return@mapNotNullTo null
                entry.version.takeIf {
                    obj["frame"] == JsonPrimitive(entry.frame?.id) && obj["token"] == JsonPrimitive(entry.token) &&
                        obj["id"] == JsonPrimitive(entry.key.id)
                }
            }
        }.getOrDefault(emptySet())
    }
}
