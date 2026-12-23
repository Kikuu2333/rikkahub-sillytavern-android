package me.rerere.rikkahub.data.st.runtime

import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.async
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.test.runTest
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import me.rerere.ai.ui.UIMessage
import me.rerere.ai.ui.UIMessagePart
import me.rerere.rikkahub.data.model.Conversation
import me.rerere.rikkahub.data.model.toMessageNode
import me.rerere.rikkahub.service.GenerationMessageTargets
import me.rerere.rikkahub.service.deleteBranches
import me.rerere.rikkahub.service.editBranch
import me.rerere.rikkahub.service.selectBranch
import org.junit.After
import org.junit.Assert.*
import org.junit.Test
import kotlin.uuid.Uuid

class TavernEventsTest {
    private val user = UIMessage.user("question").toMessageNode()
    private val chat = Conversation(assistantId = Uuid.random(), messageNodes = listOf(user))
    private val reply = UIMessage.assistant("final answer")
    private val saved = chat.copy(messageNodes = chat.messageNodes + reply.toMessageNode())
    private var now = 0L
    private var wakes = 0
    private val inbox = TavernInbox(chat.id.toString(), { now }) { wakes++ }
    private val key = inbox.open()

    init {
        TavernEvents.host = inbox
    }

    @After fun release() {
        TavernEvents.host = null
        TavernEvents.page = null
    }

    private fun operation() = TavernEvents.operation(chat.id)
    private fun drain(box: TavernInbox = inbox, token: String = key): List<JsonObject> =
        generateSequence { box.take(token).takeUnless { it == "null" }?.let { Json.parseToJsonElement(it).jsonObject } }
            .toList()

    private fun JsonObject.field(key: String) = getValue(key).jsonPrimitive.content
    private fun names() = drain().map { it.field("name") }

    @Test fun firstSendCapturesHooksEvenBeforeOpenAndWaitsForCommit() = runTest {
        val cold = TavernInbox(inbox.chat) {}
        TavernEvents.host = cold
        val first = operation()
        val request = async(start = CoroutineStart.UNDISPATCHED) { first.awaitMvu { true } }
        val token = cold.open()
        val hooks = GenerationHooks(token, RuntimeBinding().bind(inbox.chat, "actor"), { true }, { false })
        cold.attach(token, hooks)
        cold.initialization(key, "committed") // old document
        testScheduler.runCurrent()
        assertFalse(request.isCompleted)
        hooks.listening = false
        cold.initialization(token, "committed")
        request.await()
        assertSame(hooks, first.hooks)
        operation().awaitMvu { error("ready documents have no startup work") }
    }

    @OptIn(kotlinx.coroutines.ExperimentalCoroutinesApi::class)
    @Test fun firstSendIsBoundedAndNeverFollowsAReplacementDocument() = runTest {
        operation().awaitMvu { false }
        assertEquals(0L, testScheduler.currentTime)
        val timeout = runCatching { operation().awaitMvu { true } }.exceptionOrNull()
        assertTrue(timeout?.message.orEmpty().contains("timeout"))
        assertEquals(5000L, testScheduler.currentTime)
        val cancelled = async(start = CoroutineStart.UNDISPATCHED) { operation().awaitMvu { true } }
        cancelled.cancelAndJoin()
        val switched = async(start = CoroutineStart.UNDISPATCHED) {
            runCatching { operation().awaitMvu { true } }.exceptionOrNull()
        }
        inbox.close()
        TavernEvents.host = TavernInbox(inbox.chat) {}
        assertTrue(switched.await()?.message.orEmpty().contains("cancelled"))
        assertEquals(5000L, testScheduler.currentTime)
    }

    @Test fun failedInitializationDoesNotBuildRequest() = runTest {
        inbox.initialization(key, "read_failed")
        val error = runCatching { operation().awaitMvu { true } }.exceptionOrNull()
        assertTrue(error?.message.orEmpty().contains("read_failed"))
        operation().awaitMvu { false }
    }

    @Test fun b01InsertOnlyHasNoGenerationAndDuplicateReceiptIsIgnored() {
        val op = operation()
        assertTrue(drain().isEmpty())
        repeat(2) { op.insert(user) }
        val event = drain().single()
        assertEquals("message_sent", event.field("name"))
        assertEquals(user.id.toString(), event.field("node"))
        assertEquals(user.currentMessage.id.toString(), event.field("branch"))
        assertFalse("type" in event)
    }

    @Test fun b02StreamingMergeAndRepeatedCompletion() {
        val op = operation()
        op.start("normal")
        val targets = GenerationMessageTargets(chat)
        var current = chat
        for (part in listOf("a", "ab", "final answer")) {
            val chunk = reply.copy(parts = listOf(UIMessagePart.Text(part)))
            current = targets.merge(current, chat.currentMessages + chunk)
        }
        op.terminal(reply)
        assertEquals(listOf("generation_started"), names())
        repeat(3) { op.complete(current) }
        val result = drain()
        assertEquals(listOf("message_received", "generation_ended"), result.map { it.field("name") })
        assertEquals("final answer", result.first().field("text"))
        assertEquals(result.first()["operation"], result.last()["operation"])
        assertEquals("2", result.last().field("count"))
    }

    @Test fun b03AndB04NonStreamingNeedsTheExactCommittedBranch() {
        for (commit in listOf(chat, saved, saved.copy(id = Uuid.random()))) {
            val op = operation()
            op.start("normal")
            op.terminal(reply)
            op.complete(commit)
            assertEquals(commit == saved, "message_received" in names())
        }
    }

    @Test fun b05RegenerationUsesNewSwipeAndSuppressesDeselectedTarget() {
        val next = UIMessage.assistant("new reply")
        val merged = GenerationMessageTargets(saved).merge(saved, chat.currentMessages + next)
        val node = merged.messageNodes.last()
        assertEquals(saved.messageNodes.last().id, node.id)
        for (selected in listOf(merged, merged.selectBranch(node.id, reply.id))) {
            val op = operation()
            op.start("regenerate")
            op.terminal(next)
            op.complete(selected)
            val received = drain().filter { it.field("name") == "message_received" }
            if (selected == merged) {
                assertEquals(next.id.toString(), received.single().field("branch"))
                assertEquals("regenerate", received.single().field("type"))
            } else assertTrue(received.isEmpty())
        }
    }

    @Test fun b06InterruptedPartialIsNeverAReply() {
        val op = operation()
        op.start("normal")
        op.terminal(reply)
        op.cancel()
        op.cancel()
        op.complete(saved)
        assertEquals(listOf("generation_started", "generation_stopped"), names())
    }

    @Test fun b07AndB20ScriptBatchWaitsForDurableSaveAndDoesNotRepeatOnRetry() {
        val receipts = TavernReceipts()
        receipts.stage(chat, MessageChange(saved, setOf(saved.messageNodes.last().id), true))
        val inFlight = receipts.snapshot()
        receipts.stage(saved, MessageChange(chat, setOf(saved.messageNodes.last().id), true))
        assertTrue(drain().isEmpty())
        // Failed batch has no acknowledgement. A later successful save releases it once.
        repeat(2) { receipts.committed(inFlight) }
        val insert = drain().single()
        assertEquals("message_received", insert.field("name"))
        assertEquals("extension", insert.field("type"))
        receipts.committed(receipts.snapshot())
        val deleted = drain().single()
        assertEquals("message_deleted", deleted.field("name"))
        assertEquals("1", deleted.field("count"))
        assertFalse("node" in deleted)
    }

    @Test fun b08ToolWaitAndResumeAreSeparateOperations() {
        val waiting = operation()
        waiting.start("normal")
        waiting.complete(saved)
        val resumed = operation()
        resumed.start("normal")
        resumed.terminal(reply)
        resumed.complete(saved)
        val all = drain()
        assertEquals(2, all.map { it["operation"] }.distinct().size)
        assertEquals(1, all.count { it.field("name") == "message_received" })
        assertEquals(all.last()["operation"], all[3]["operation"])
    }

    @Test fun b09AndB10ColdConsumerKeepsCommitOrder() {
        val cold = TavernInbox(inbox.chat) { fail("should not wake before open") }
        TavernEvents.host = cold
        repeat(3) { operation().insert(UIMessage.user("queued $it").toMessageNode()) }
        val events = drain(cold, cold.open())
        assertEquals(listOf("queued 0", "queued 1", "queued 2"), events.map { it.field("text") })
        assertEquals(3, events.map { it["operation"] }.distinct().size)
    }

    @Test fun b11AndB12BackgroundAndAbaCannotRebind() {
        val old = operation()
        old.start("normal")
        inbox.close()
        TavernEvents.host = TavernInbox(Uuid.random().toString()) { fail() }
        val background = operation()
        val back = TavernInbox(inbox.chat) { fail() }
        TavernEvents.host = back
        val next = back.open()
        old.terminal(reply)
        old.complete(saved)
        background.insert(user)
        assertTrue(drain().isEmpty())
        assertTrue(drain(back, next).isEmpty())
    }

    @Test fun b13ReloadDestroyExpiryAndCapacity() {
        val old = operation()
        old.insert(user)
        val fresh = inbox.open()
        old.start("normal")
        operation().insert(user)
        assertTrue(drain().isEmpty())
        now += 90_001
        assertTrue(drain(inbox, fresh).isEmpty())
        repeat(70) { operation().insert(user) }
        assertEquals(64, drain(inbox, fresh).size)
        inbox.close()
        operation().insert(user)
        assertTrue(drain(inbox, fresh).isEmpty())
    }

    @Test fun b14AndB20EditSwitchAndDeleteOneBranch() {
        val edited = chat.editBranch(user.id, user.currentMessage, listOf(UIMessagePart.Text("edited")))
        val ids = setOf(user.id)
        operation().changes(chat, edited, ids, edit = true)
        assertEquals(listOf("message_edited", "message_updated"), names())
        val selected = edited.selectBranch(user.id, user.currentMessage.id)
        operation().changes(edited, selected, ids)
        assertEquals(listOf("message_swiped", "message_updated"), names())
        val removed = selected.deleteBranches(mapOf(user.id to setOf(user.currentMessage.id)))
        operation().changes(selected, removed, ids)
        assertEquals(listOf("message_swipe_deleted", "message_swiped", "message_updated"), names())
    }

    @Test fun b16OneDeliveryPerIndependentConsumerAndNoReplayWhenAbsent() {
        val page = TavernInbox(inbox.chat) {}
        TavernEvents.page = page
        val token = page.open()
        operation().insert(user)
        assertEquals(drain(), drain(page, token))
        assertEquals(1, wakes)
        TavernEvents.host = null
        TavernEvents.page = null
        val absent = operation()
        TavernEvents.host = inbox
        absent.insert(user)
        assertTrue(drain().isEmpty())
    }

    @Test fun g3cModeChangeDuringGenerationDoesNotTransferCompletion() {
        val old = operation()
        old.start("normal")
        assertEquals(listOf("generation_started"), names())
        inbox.close()
        TavernEvents.host = null
        val page = TavernInbox(inbox.chat) {}
        TavernEvents.page = page
        val token = page.open()
        old.terminal(reply)
        old.complete(saved)
        assertTrue(drain().isEmpty())
        assertTrue(drain(page, token).isEmpty())
        val next = operation()
        next.start("normal")
        next.terminal(reply)
        repeat(2) { next.complete(saved) }
        assertEquals(
            listOf("generation_started", "message_received", "generation_ended"),
            drain(page, token).map { it.field("name") },
        )
    }

    @Test fun g3cOverlappingConsumersAreIndependentEvenForTheSameReply() {
        val page = TavernInbox(inbox.chat) {}
        TavernEvents.page = page
        val token = page.open()
        val op = operation()
        op.start("normal")
        op.terminal(reply)
        repeat(2) { op.complete(saved) }
        val hostEvents = drain()
        assertEquals(1, hostEvents.count { it.field("name") == "message_received" })
        assertEquals(hostEvents, drain(page, token))
        TavernEvents.page = TavernInbox(Uuid.random().toString()) { fail("wrong conversation") }
        operation().insert(user)
        assertEquals(listOf("message_sent"), names())
        assertTrue(drain(TavernEvents.page!!, TavernEvents.page!!.open()).isEmpty())
    }

    @Test fun b20CommandAndExtensionRolesMatchTheirOwnContracts() {
        val op = operation()
        op.insert(UIMessage.system("narrator").toMessageNode(), "command")
        op.insert(reply.toMessageNode(), "command")
        op.insert(user, "extension")
        val result = drain()
        assertEquals(listOf("message_sent", "message_received", "message_sent"), result.map { it.field("name") })
        assertNull(result[0]["type"])
        assertEquals("command", result[1].field("type"))
        assertEquals("extension", result[2].field("type"))
    }

    @Test fun b20BranchOnlyCommitCannotReleaseOtherPendingReceipts() {
        val receipts = TavernReceipts()
        val updated = user.copy(messages = listOf(user.currentMessage.copy(mvuRevision = 1)))
        val next = chat.copy(messageNodes = listOf(updated))
        val change = MessageChange(next, setOf(user.id), false)
        receipts.stage(chat, change)
        assertTrue(receipts.snapshot().isEmpty())
        receipts.stage(chat, change, refreshVariables = true)
        receipts.stage(chat, MessageChange(saved, setOf(saved.messageNodes.last().id), true))
        assertTrue(receipts.snapshot(setOf(Uuid.random())).isEmpty())
        receipts.committed(receipts.snapshot(setOf(user.id)))
        assertEquals(listOf("message_updated"), names())
        receipts.committed(receipts.snapshot())
        assertEquals(listOf("message_received"), names())
    }
}
