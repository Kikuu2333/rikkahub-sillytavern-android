package me.rerere.rikkahub.data.st.runtime

import kotlinx.coroutines.*
import kotlinx.serialization.json.*
import me.rerere.ai.core.MessageRole
import me.rerere.ai.provider.Model
import me.rerere.ai.provider.TextGenerationParams
import me.rerere.ai.ui.UIMessage
import me.rerere.ai.ui.UIMessagePart
import org.junit.Assert.*
import org.junit.Test
import kotlin.uuid.Uuid

class GenerationHooksTest {
    private val chat = Uuid.random()
    private val owner = RuntimeBinding().bind(chat.toString(), "assistant")
    private var binding = owner
    private val host = Any()
    private var view: Any? = host
    private val ids = mutableListOf<String>()
    private val request = HookRequest(listOf(UIMessage.user("prompt")), TextGenerationParams(Model(), sessionId = owner.chatId))
    private fun endpoint(timeout: Long = 2000, deliver: (String) -> Boolean = { ids.add(it) }) =
        GenerationHooks("key", owner, { owner.accepts(binding, host, view) }, deliver, timeout).apply { listening = true }

    private suspend fun GenerationHooks.run(input: HookRequest = request) =
        runGenerationHooks(input, "assistant", false, "normal", emptyList())

    private fun GenerationHooks.reply(id: String, newText: String? = null) {
        val json = Json.parseToJsonElement(checkNotNull(read(id))).jsonObject
        complete(id, JsonObject(json.filterKeys { it == "messages" || it == "sampling" }).toString()
            .replace("prompt", newText ?: "prompt"))
    }

    @Test fun fastPathsDoNotVisitMessagesOrDispatch() = runBlocking {
        val hooks = endpoint()
        val inaccessible = request.copy(messages = object : AbstractList<UIMessage>() {
            override val size: Int get() = error("unexpected scan")
            override fun get(index: Int): UIMessage = error("unexpected access")
        })
        hooks.listening = null
        assertEquals(HookStatus.UNAVAILABLE, hooks.run(inaccessible).status)
        hooks.listening = false
        assertSame(inaccessible, hooks.run(inaccessible).request)
        assertEquals(HookStatus.NO_LISTENERS, hooks.run(inaccessible).status)
        hooks.listening = true
        assertEquals(HookStatus.STALE, hooks.run(request.copy(params = request.params.copy(sessionId = null))).status)
        assertEquals(HookStatus.STALE, hooks.runGenerationHooks(inaccessible, "different", false, "normal", emptyList()).status)
        assertTrue(ids.isEmpty())
    }

    @Test fun readyMainDocumentCanHandleFloorMacrosWithoutListeners() = runBlocking {
        val hooks = GenerationHooks("key", owner, { owner.accepts(binding, host, view) },
            { ids.add(it) }, messageMacros = true)
        val row = UIMessage.user("{{get_message_variable::stat_data}}")
        val input = request.copy(messages = listOf(row))
        assertEquals(HookStatus.UNAVAILABLE, hooks.run(input).status)
        hooks.listening = false
        assertEquals(HookStatus.NO_LISTENERS, hooks.run().status)
        assertEquals(HookStatus.NO_LISTENERS, hooks.runGenerationHooks(
            input, "assistant", false, "normal", emptyList(), setOf(row.id),
        ).status)
        assertTrue(ids.isEmpty())
        val step = async(start = CoroutineStart.UNDISPATCHED) { hooks.run(input) }
        hooks.reply(ids.single())
        assertEquals(HookStatus.UNCHANGED, step.await().status)
        view = null
        assertEquals(HookStatus.STALE, hooks.run(input).status)
        assertEquals(1, ids.size)
    }

    @Test fun timeoutCancelAndLateResultAreIsolated() = runBlocking {
        val hooks = endpoint(50)
        assertEquals(HookStatus.TIMEOUT, hooks.run().status)
        assertEquals(0, hooks.size)
        val late = ids.single()
        val cancelled = async(start = CoroutineStart.UNDISPATCHED) { hooks.run() }
        cancelled.cancelAndJoin()
        assertTrue(cancelled.isCancelled)
        assertEquals(0, hooks.size)
        val next = async(start = CoroutineStart.UNDISPATCHED) { hooks.run() }
        hooks.complete(late, "ABORTED")
        hooks.complete(ids[1], "ABORTED")
        hooks.reply(ids.last())
        assertEquals(HookStatus.UNCHANGED, next.await().status)
        assertNull(hooks.read(late))
        assertEquals(0, hooks.size)
    }

    @Test fun sameChatDifferentEpochAndRendererNeverConsumeOldResults() = runBlocking {
        for (change in listOf<() -> Unit>(
            { binding = owner.bind("B", "assistant") },
            { binding = owner.bind("B", "assistant").bind(owner.chatId, "assistant") },
            { view = null },
            { view = Any() },
        )) {
            binding = owner
            view = host
            val hooks = endpoint()
            val pending = async(start = CoroutineStart.UNDISPATCHED) { hooks.run() }
            hooks.reply(ids.last(), "wrong")
            change()
            assertFalse(hooks.active(ids.last()))
            assertEquals(HookStatus.STALE, pending.await().status)
            assertEquals(HookStatus.STALE, hooks.run().status)
            assertEquals(0, hooks.size)
        }
    }

    @Test fun reloadAndReceiverOverlap() = runBlocking {
        val previous = TavernEvents.host
        val page = TavernEvents.page
        val inbox = TavernInbox(chat.toString()) {}
        try {
            TavernEvents.host = inbox
            TavernEvents.page = TavernInbox(chat.toString()) {}
            val key = inbox.open()
            val hooks = endpoint()
            inbox.attach(key, hooks)
            val operation = TavernEvents.operation(chat)
            assertSame(hooks, operation.hooks)
            assertNull(TavernEvents.operation(Uuid.random()).hooks)
            val pending = async(start = CoroutineStart.UNDISPATCHED) { hooks.run() }
            val replacement = inbox.open()
            inbox.attach(key, hooks)
            assertNull(inbox.hooks)
            val fresh = endpoint()
            inbox.attach(replacement, fresh)
            assertSame(fresh, TavernEvents.operation(chat).hooks)
            assertEquals(HookStatus.STALE, pending.await().status)
            hooks.complete(ids.last(), "ABORTED")
            assertFalse(operation.hooks!!.valid())
            inbox.close()
            assertFalse(fresh.valid())
            assertEquals(0, hooks.size)
        } finally {
            TavernEvents.host = previous
            TavernEvents.page = page
        }
    }

    @Test fun reverseCompletionAndAbortAreRequestLocal() = runBlocking {
        val hooks = endpoint()
        val runs = List(3) { async(start = CoroutineStart.UNDISPATCHED) { hooks.run() } }
        assertEquals(3, ids.distinct().size)
        hooks.reply(ids[2], "third")
        hooks.complete(ids[1], "ABORTED")
        hooks.reply(ids[0], "first")
        assertEquals("first", runs[0].await().request.messages.single().toText())
        assertEquals(HookStatus.ABORTED, runs[1].await().status)
        assertEquals("third", runs[2].await().request.messages.single().toText())
        assertEquals(0, hooks.size)
    }

    @Test fun explicitFailuresAreAtomic() = runBlocking {
        assertEquals(HookStatus.BRIDGE_ERROR, endpoint { false }.run().status)
        for (value in listOf("ABORTED", "LISTENER_ERROR", "BRIDGE_ERROR", "INVALID", "bad json")) {
            lateinit var hooks: GenerationHooks
            hooks = endpoint { hooks.complete(it, value); true }
            val result = hooks.run()
            assertEquals(if (value == "bad json") HookStatus.INVALID else HookStatus.valueOf(value), result.status)
            assertSame(request, result.request)
            assertEquals(0, hooks.size)
        }
    }

    private fun adapt(input: List<UIMessage>, edit: (List<JsonObject>) -> List<JsonObject>): List<UIMessage> {
        val projection = GenerationHookProjection(request.copy(messages = input), emptyList())
        val json = Json.parseToJsonElement(projection.encode(true, "normal")).jsonObject
        val output = buildJsonObject {
            put("messages", JsonArray(edit(json.getValue("messages").jsonArray.map { it.jsonObject })))
            put("sampling", json.getValue("sampling"))
        }
        return projection.apply(output.toString()).messages
    }

    private fun JsonObject.field(key: String, value: String) = JsonObject(this + (key to JsonPrimitive(value)))

    @Test fun replacementInsertionDeletionReorderAndMetadata() {
        val a = UIMessage.user("same")
        val b = UIMessage.user("same")
        val c = UIMessage.assistant("deleted")
        val result = adapt(listOf(a, b, c)) {
            listOf(it[1], buildJsonObject { put("role", "system"); put("content", "insert") }, it[0].field("content", "changed"))
        }
        assertSame(b, result[0])
        assertEquals(MessageRole.SYSTEM, result[1].role)
        assertEquals("insert", result[1].toText())
        assertEquals(a.id, result[2].id)
        assertEquals("changed", result[2].toText())
        assertEquals("same", a.toText())
    }

    @Test fun complexMessagesAreNotReconstructedFromText() {
        val metadata = buildJsonObject { put("signature", "secret") }
        val image = UIMessagePart.Image("private-url")
        val file = UIMessagePart.Document("url", "file")
        val text = UIMessagePart.Text("same", metadata)
        val a = UIMessage.user("").copy(parts = listOf(text, image, file))
        val b = a.copy(id = Uuid.random(), parts = listOf(text, text))
        val result = adapt(listOf(a, b)) { listOf(it[0].field("content", "edited"), it[1]) }
        assertSame(metadata, result[0].parts[0].metadata)
        assertSame(image, result[0].parts[1])
        assertSame(file, result[0].parts[2])
        assertSame(b, result[1])
        for (edit in listOf<(List<JsonObject>) -> List<JsonObject>>(
            { it.drop(1) }, { it.reversed() }, { it + it[0] },
            { listOf(it[0], it[1].field("content", "flattened")) },
            { listOf(it[0].field("_rikkaId", "unknown"), it[1]) },
            { listOf(it[0].field("role", "assistant"), it[1]) },
            { listOf(it[0].field("tool_calls", "fake"), it[1]) },
        )) assertThrows(IllegalArgumentException::class.java) { adapt(listOf(a, b), edit) }
    }

    @Test fun toolRowsAndAssociationsAreLocked() {
        val tool = UIMessagePart.Tool("id", "name", "{}", listOf(UIMessagePart.Text("output")))
        val a = UIMessage.assistant("").copy(parts = listOf(tool))
        val b = UIMessage.user("ok")
        assertSame(a, adapt(listOf(a, b)) { it }[0])
        assertThrows(IllegalArgumentException::class.java) { adapt(listOf(a, b)) { it.reversed() } }
        assertThrows(IllegalArgumentException::class.java) { adapt(listOf(a, b)) { it.drop(1) } }
    }

    @Test fun samplingChangesAreValidatedTogetherWithText() = runBlocking {
        for (field in listOf("temperature" to 3, "top_p" to -1, "top_k" to -5, "max_tokens" to 0)) {
            lateinit var hooks: GenerationHooks
            hooks = endpoint { id ->
                val body = Json.parseToJsonElement(checkNotNull(hooks.read(id))).jsonObject
                val output = buildJsonObject {
                    put("messages", body.getValue("messages"))
                    put("sampling", JsonObject(body.getValue("sampling").jsonObject + (field.first to JsonPrimitive(field.second))))
                }
                hooks.complete(id, output.toString().replace("prompt", "rewrite"))
                true
            }
            val result = hooks.run()
            assertEquals(HookStatus.INVALID, result.status)
            assertSame(request, result.request)
        }
    }
}
