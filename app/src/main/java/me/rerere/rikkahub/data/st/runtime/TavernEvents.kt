package me.rerere.rikkahub.data.st.runtime

import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.withTimeoutOrNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import me.rerere.ai.core.MessageRole
import me.rerere.ai.ui.UIMessage
import me.rerere.rikkahub.data.model.Conversation
import me.rerere.rikkahub.data.model.MessageNode
import kotlin.uuid.Uuid

/** Per native panel request. Only the owning bridge retains the queued delivery strongly. */
internal class PanelRender(
    val request: String,
    private val inbox: TavernInbox,
    private val resolve: () -> JsonObject?,
) {
    val ticket = Uuid.random().toString()
    private var finished = false

    @Synchronized
    fun complete(value: String): Boolean {
        if (finished || ticket != value) return false
        finished = true
        if (resolve() == null) return false
        return inbox.enqueueRender(this)
    }

    fun event(): String? = resolve()?.toString()
}

/** One consumer per document. Only a wakeup crosses evaluateJavascript; a new run cannot pull old work. */
internal class TavernInbox(
    val chat: String,
    private val clock: () -> Long = { System.nanoTime() / 1_000_000 },
    private val wake: () -> Unit,
) {
    @Volatile var hooks: GenerationHooks? = null
        private set

    @Synchronized
    fun attach(key: String, endpoint: GenerationHooks) {
        if (!closed && key == token) hooks = endpoint
    }

    // Created with the binding, before the WebView opens its first document.
    // Only an operation captured on this exact epoch can join startup.
    private var startup = CompletableDeferred<String>()
    private var initialized = false

    @Synchronized
    fun initialization(key: String, result: String) {
        if (!ownsDocument(key) || startup.isCompleted) return
        initialized = result == "committed" || result == "idle"
        startup.complete(result)
    }

    @Synchronized
    fun startupWaiter(): (suspend (Long) -> GenerationHooks)? {
        if (initialized) return null
        val captured = startup
        return { timeout ->
            val outcome = withTimeoutOrNull(timeout) { captured.await() } ?: "timeout"
            check(outcome == "committed" || outcome == "idle") {
                "MVU initialization failed ($outcome). Check the data source and reload the conversation."
            }
            synchronized(this) {
                checkNotNull(hooks?.takeIf { captured === startup && it.valid() && it.listening != null }) {
                    "MVU document changed before generation"
                }
            }
        }
    }

    private var epoch = Any()
    private var token: String? = null
    private var closed = false
    // Keep panel refreshes separate so bursts cannot evict message mutation receipts.
    private val renders = ArrayDeque<java.lang.ref.WeakReference<PanelRender>>()
    private val pending = ArrayDeque<Pair<Long, JsonObject>>()

    @Synchronized
    fun open(): String {
        if (closed) return ""
        if (token != null) reset()
        return Uuid.random().toString().also { token = it }
    }

    @Synchronized
    fun ownsDocument(key: String) = !closed && key == token

    // A panel can survive navigation of the main runtime. Pin the same epoch as capture(),
    // including startup before open() assigns the first document token.
    @Synchronized
    fun captureEpoch(): () -> Boolean {
        val owner = epoch
        return { synchronized(this) { !closed && epoch === owner } }
    }

    @Synchronized
    fun reset() {
        initialized = false
        startup.complete("cancelled")
        startup = CompletableDeferred()
        hooks?.close()
        hooks = null
        epoch = Any()
        pending.clear()
        renders.clear()
        token = null
    }

    @Synchronized
    fun close() {
        closed = true
        reset()
    }

    @Synchronized
    fun capture(): (JsonObject) -> Unit {
        val owner = epoch
        return { event ->
            val signal = synchronized(this) {
                if (closed || epoch !== owner) false else {
                    expire()
                    if (pending.size == 64) pending.removeFirst()
                    pending.addLast(clock() to event)
                    pending.size == 1 && token != null
                }
            }
            // The envelope is already queued. A renderer wakeup failure must not turn a
            // committed mutation into a failed write, or skip the remaining receipts.
            if (signal) try {
                wake()
            } catch (error: Exception) {
                android.util.Log.w("TavernInbox", "Event queued but renderer wakeup failed", error)
            }
        }
    }

    private fun expire() {
        val cutoff = clock() - 90_000
        while (pending.firstOrNull()?.first?.let { it < cutoff } == true) pending.removeFirst()
    }

    fun enqueueRender(render: PanelRender): Boolean {
        val signal = synchronized(this) {
            if (closed) return false
            if (renders.size == 64) renders.removeFirst()
            renders.addLast(java.lang.ref.WeakReference(render))
            token != null
        }
        if (signal) wake()
        return true
    }

    fun take(key: String): String {
        while (true) {
            val candidate = synchronized(this) {
                if (closed || key != token) return "null"
                expire()
                pending.removeFirstOrNull()?.let { return it.second.toString() }
                renders.removeFirstOrNull() ?: return "null"
            }
            // Resolve outside the inbox lock. Parking, navigation or a swipe can
            // revoke an already accepted notification before the main document pulls.
            val event = candidate.get()?.event() ?: continue
            return if (ownsDocument(key)) event else "null"
        }
    }
}

/** Capture recipients when the operation starts, including its original renderer and binding. */
internal object TavernEvents {
    @Volatile var host: TavernInbox? = null
    @Volatile var page: TavernInbox? = null

    fun operation(chat: Uuid, defer: ((() -> Unit) -> Unit)? = null): TavernOperation {
        val id = chat.toString()
        // Use the same document epoch for receipts and hooks. Only the main host may rewrite.
        val main = host?.takeIf { it.chat == id }
        val receiver = main?.let { synchronized(it) { Triple(it.capture(), it.hooks, it.startupWaiter()) } }
        val targets = listOfNotNull(receiver?.first, page?.takeIf { it.chat == id }?.capture())
        return TavernOperation(id, targets, defer, receiver?.second, receiver?.third)
    }
}

internal class TavernOperation(
    private val chat: String,
    private val targets: List<(JsonObject) -> Unit>,
    private val defer: ((() -> Unit) -> Unit)?,
    hooks: GenerationHooks?,
    private var startup: (suspend (Long) -> GenerationHooks)?,
) {
    var hooks: GenerationHooks? = hooks
        private set

    // One bounded wait per operation. Never delay unrelated conversations.
    suspend fun awaitMvu(timeoutMs: Long = 5_000, required: () -> Boolean) {
        val wait = startup ?: return
        if (required()) hooks = wait(timeoutMs)
        startup = null
    }

    private val operation = Uuid.random().toString()
    private var started: String? = null
    private var finished = false
    private var reply: UIMessage? = null
    private val inserted = mutableSetOf<Uuid>()

    private fun send(
        name: String,
        node: MessageNode? = null,
        type: String? = null,
        swipe: Int? = null,
        count: Int? = null,
    ) {
        if (targets.isEmpty()) return
        val event = buildJsonObject {
            put("chat", chat)
            put("operation", operation)
            put("name", name)
            if (type != null) put("type", type)
            if (count != null) put("count", count)
            if (node != null) {
                put("node", node.id.toString())
                put("branch", node.currentMessage.id.toString())
                put("text", node.currentMessage.toText())
                if (name == "message_received" || name == "message_sent") {
                    put("revision", node.currentMessage.mvuRevision.toString())
                    put("editSuffix", node.currentMessage.tavernEditSuffix())
                }
            }
            if (swipe != null) put("removed", swipe)
        }
        val deliver = { targets.forEach { it(event) } }
        if (defer == null) deliver() else defer.invoke(deliver)
    }

    @Synchronized
    fun start(type: String) {
        if (started != null || finished) return
        started = type
        send("generation_started", type = type)
    }

    // Only the tool-free terminal provider step calls this, never the streaming collector.
    @Synchronized
    fun terminal(message: UIMessage) {
        if (!finished && message.role == MessageRole.ASSISTANT) reply = message
    }

    @Synchronized
    fun cancel() {
        if (started != null && !finished) send("generation_stopped")
        finished = true
    }

    @Synchronized
    fun complete(saved: Conversation) {
        if (finished || saved.id.toString() != chat) return
        finished = true
        val type = started ?: return
        val message = reply
        if (message != null && message.parts.isNotEmpty()) {
            val node = saved.messageNodes.find { it.currentMessage.id == message.id }
            if (node != null && node.currentMessage.toText() == message.toText()) {
                send("message_received", node, type)
            }
        }
        send("generation_ended", count = saved.messageNodes.size)
    }

    @Synchronized
    fun insert(node: MessageNode, source: String? = null) {
        if (finished || !inserted.add(node.id)) return
        when (node.currentMessage.role) {
            MessageRole.USER -> send("message_sent", node, source?.takeIf { it == "extension" })
            MessageRole.ASSISTANT -> send("message_received", node, source)
            MessageRole.SYSTEM -> when (source) {
                "command" -> send("message_sent", node)
                "extension" -> send("message_received", node, source)
            }
            else -> Unit
        }
    }

    /** Capture only affected branches, never a detached conversation or a floor for later replay. */
    fun changes(before: Conversation, after: Conversation, ids: Set<Uuid>, edit: Boolean = false) {
        if (targets.isEmpty() || before.id != after.id || after.id.toString() != chat) return
        val old = before.messageNodes.filter { it.id in ids }.associateBy { it.id }.toMutableMap()
        for (node in after.messageNodes) {
            if (node.id !in ids) continue
            val prior = old.remove(node.id)
            if (prior == null) {
                insert(node, "extension")
                continue
            }
            if (prior.messages.size > node.messages.size) {
                prior.messages.forEachIndexed { index, branch ->
                    if (node.messages.none { it.id == branch.id }) send("message_swipe_deleted", node, swipe = index)
                }
            }
            val switched = prior.currentMessage.id != node.currentMessage.id
            if (edit) send("message_edited", node)
            else if (switched) send("message_swiped", node)
            if (edit || switched || prior != node) send("message_updated", node)
        }
        if (old.isNotEmpty()) truncated(after)
    }

    fun truncated(saved: Conversation) = send("message_deleted", count = saved.messageNodes.size)
}

/** F03 publishes synchronously. Hold only the event envelopes until the matching full save succeeds.
 * Access under the session monitor. A write arriving during I/O belongs to a later batch. */
internal class TavernReceipts {
    private val waiting = linkedMapOf<() -> Unit, Set<Uuid>?>()

    fun stage(before: Conversation, change: MessageChange, refreshVariables: Boolean = false) {
        if (!change.content && !refreshVariables) return
        val stagedAt = System.nanoTime()
        val operation = TavernEvents.operation(before.id) { receipt ->
            if (waiting.size == 64) waiting.remove(waiting.keys.first())
            val deliver = { if (System.nanoTime() - stagedAt < 90_000_000_000L) receipt() }
            waiting[deliver] = if (change.content) null else change.nodes
        }
        operation.changes(before, change.conversation, change.nodes)
    }

    fun snapshot(branches: Set<Uuid>? = null) = waiting.filterValues { nodes ->
        branches == null || (nodes != null && branches.containsAll(nodes))
    }.keys.toList()

    fun discardUncommitted() = waiting.clear()

    fun committed(batch: List<() -> Unit>) {
        for (receipt in batch) if (waiting.keys.remove(receipt)) receipt()
    }
}
