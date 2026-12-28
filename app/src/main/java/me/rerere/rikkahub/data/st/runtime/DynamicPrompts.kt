package me.rerere.rikkahub.data.st.runtime

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import me.rerere.ai.core.MessageRole
import me.rerere.ai.ui.UIMessage
import me.rerere.rikkahub.data.model.MessageNode
import me.rerere.rikkahub.data.st.runtime.InjectedPromptStore as Store
import java.util.concurrent.atomic.AtomicBoolean
import kotlin.uuid.Uuid

/** One foreground operation, including retries and tool continuations. No history references. */
class DynamicPrompts private constructor(
    private val chat: String,
    private val assistant: String,
    private val document: InjectionDocument?,
    private val batch: List<Store.Entry>,
    private val active: List<Store.Entry>,
    internal val ejs: PromptEjs?,
) : AutoCloseable {
    private val closed = AtomicBoolean()
    private var prompts = active.map { it.prompt }
    private fun scanText() = prompts.filter { it.shouldScan }.joinToString("\n") { it.content }
    internal var scan = scanText()
        private set
    internal var needsRender = prompts.any { '{' in it.content }
        private set

    // One operation owns the sequential generation steps, including approval
    // resume. Keep only expanded strings, never the chat or its macro context.
    internal fun renderOnce(expand: (String) -> String) {
        validate()
        if (!needsRender) return
        prompts = prompts.map {
            if ('{' in it.content) it.copy(content = expand(it.content)) else it
        }
        scan = scanText()
        needsRender = false
    }

    internal interface ScanResult
    internal var frozen: ScanResult? = null

    internal fun validate() {
        if (closed.get() || document?.valid() == false || active.any { it.frame?.alive == false }) {
            throw CancellationException("Expired dynamic prompt owner")
        }
    }

    internal fun checkOwner(id: String, actor: String, hooks: GenerationHooks?) {
        if (chat != id || assistant != actor || document != null && hooks?.injections !== document) {
            throw CancellationException("Dynamic prompt operation changed")
        }
        validate()
    }

    override fun close() {
        if (closed.compareAndSet(false, true)) {
            document?.forget(this)
            finish(batch)
        }
    }

    companion object {
        private fun finish(batch: List<Store.Entry>) {
            Store.finish(batch, consume = true)
            val tokens = batch.filter { it.prompt.once && it.prompt.hasFilter }.map { it.token }
            if (tokens.isNotEmpty()) batch.firstNotNullOfOrNull { it.frame }?.document?.release?.invoke(tokens)
        }

        internal suspend fun start(
            chat: String, assistant: String, hooks: GenerationHooks?, type: String,
            templateNodes: List<MessageNode>? = null,
            resolveEjs: (suspend (EjsSnapshot) -> String)? = null,
        ): DynamicPrompts? {
            if (chat.isBlank() || type !in setOf("normal", "swipe", "regenerate", "continue")) return null
            // A missing/stale host must not turn an ordinary unmodified F05 request into an abort.
            val doc = hooks?.injections?.takeIf { it.matches(chat, assistant) }
            doc?.before(type)
            currentCoroutineContext().ensureActive()
            val batch = Store.claim(chat, doc)
            if (batch.isEmpty() && templateNodes == null) return null
            try {
                // Claim is the start boundary. Even a denied once entry has spent its opportunity.
                val allowed = doc?.allowed(batch).orEmpty()
                currentCoroutineContext().ensureActive()
                val active = batch.filter {
                    (!it.prompt.hasFilter || it.version in allowed) &&
                        (it.prompt.shouldScan || it.prompt.position != "none")
                }
                // Commands and denied filters carry no JS input into a request.
                // The claim still owns once cleanup, even without a live document.
                val source = doc?.takeIf { active.any { entry -> entry.frame != null } }
                val operation = DynamicPrompts(
                    chat, assistant, source, batch, active, templateNodes?.let { PromptEjs(chat, type, it, resolveEjs) },
                )
                operation.validate()
                source?.track(operation)
                return operation
            } catch (failure: Throwable) {
                finish(batch)
                throw failure
            }
        }
    }

    /** Compute boundaries against the cropped chat, never against examples or newly inserted rows. */
    internal fun insert(rows: List<UIMessage>, chatIds: List<Uuid>, main: Uuid?): List<UIMessage> {
        validate()
        val send = prompts.filter { it.position != "none" && it.content.isNotBlank() }
        if (send.isEmpty()) return rows
        val indices = rows.indices.associateBy { rows[it].id }
        val chat = chatIds.mapNotNull(indices::get)
        val first = chat.firstOrNull() ?: rows.size
        val anchor = main?.let(indices::get)
        val slots = mutableMapOf<Int, MutableList<UIMessage>>()
        fun add(at: Int, items: List<Store.InjectedPrompt>, role: String = "system") {
            if (items.isEmpty()) return
            val text = items.joinToString("\n") { it.content }
            val row = when (role) {
                "assistant" -> UIMessage.assistant(text)
                "user" -> UIMessage.user(text)
                else -> UIMessage.system(text)
            }
            slots.getOrPut(at) { mutableListOf() }.add(row.copy(isSynthetic = true))
        }
        send.filter { it.position == "before" }.forEach { add(anchor ?: 0, listOf(it), it.role) }
        send.filter { it.position == "after" }.forEach { add(anchor?.plus(1) ?: 0, listOf(it), it.role) }
        val groups = send.filter { it.position == "in_chat" || it.position == "chat" }.groupBy { it.depth }
        for ((depth, items) in groups.toSortedMap(reverseOrder())) {
            // Tool calls and their results live in the same UIMessage. Keep a tool chain together.
            var offset = (chat.size - depth).coerceAtLeast(0)
            while (offset in 1 until chat.size) {
                val next = rows[chat[offset]]
                val previous = rows[chat[offset - 1]]
                if (next.role == MessageRole.TOOL ||
                    next.getTools().isNotEmpty() && (previous.role == MessageRole.USER || previous.getTools().isNotEmpty())
                ) offset-- else break
            }
            val at = chat.getOrNull(offset) ?: chat.lastOrNull()?.plus(1) ?: first
            for (role in listOf("assistant", "user", "system")) add(at, items.filter { it.role == role }, role)
        }
        return buildList {
            rows.forEachIndexed { index, row ->
                slots[index]?.let { addAll(it) }
                add(row)
            }
            slots[rows.size]?.let { addAll(it) }
        }
    }
}

/** A pause belongs to the exact assistant row and tool set, not just the conversation. */
internal class PendingInjections {
    private data class Call(val id: String, val name: String, val input: String)
    private var key: Pair<Uuid, List<Call>>? = null
    private var paused: DynamicPrompts? = null

    private fun identity(row: UIMessage) = row.id to row.getTools().map { Call(it.toolCallId, it.toolName, it.input) }

    @Synchronized
    fun park(row: UIMessage, value: DynamicPrompts) {
        clear()
        key = identity(row)
        paused = value
    }

    @Synchronized
    fun take(row: UIMessage?): DynamicPrompts? {
        val result = paused
        if (row == null || key != identity(row)) {
            clear()
            return null
        }
        key = null
        paused = null
        return result
    }

    @Synchronized
    fun clear() {
        paused?.close()
        paused = null
        key = null
    }
}
