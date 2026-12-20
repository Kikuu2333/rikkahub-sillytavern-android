package me.rerere.rikkahub.service

import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withContext
import me.rerere.ai.ui.UIMessagePart
import me.rerere.ai.ui.UIMessage
import me.rerere.rikkahub.data.model.MessageNode
import me.rerere.rikkahub.data.model.Conversation
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.uuid.Uuid

class ConversationSessionTest {
    @Test
    fun `stop does not resume queued approval when predecessor cancels immediately`() = runBlocking {
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.Unconfined)
        val id = Uuid.random()
        val session = ConversationSession(id, Conversation.ofId(id), scope, {})
        try {
            var saved = false
            val first = scope.launch(start = CoroutineStart.LAZY) { awaitCancellation() }
            session.setJob(first)
            val second = scope.launch(start = CoroutineStart.LAZY) {
                afterPreviousGeneration(first) { saved = true }
            }
            session.setJob(second, cancelPrevious = false)
            session.cancelJobs().forEach { it.join() }
            assertFalse(saved)
            assertTrue(first.isCancelled)
            assertTrue(second.isCancelled)
        } finally {
            session.cleanup()
            scope.cancel()
        }
    }

    @Test
    fun `queued approvals preserve a decision while its save is suspended`() = runBlocking {
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.Unconfined)
        val id = Uuid.random()
        val completions = mutableListOf<Throwable?>()
        val session = ConversationSession(id, Conversation.ofId(id), scope, {},
            { _, cause -> completions.add(cause) })
        try {
            val save = CompletableDeferred<Unit>()
            val decisions = mutableListOf<String>()
            val first = scope.launch(start = CoroutineStart.LAZY) {
                afterPreviousGeneration(null) {
                    save.await()
                    decisions.add("A")
                }
            }
            session.setJob(first, cancelPrevious = false)
            val second = scope.launch(start = CoroutineStart.LAZY) {
                afterPreviousGeneration(first) { decisions.add("B") }
            }
            session.setJob(second, cancelPrevious = false)
            assertTrue(first.isActive)
            assertTrue(decisions.isEmpty())
            save.complete(Unit)
            second.join()
            assertEquals(listOf("A", "B"), decisions)
            assertEquals(listOf<Throwable?>(null), completions)
            assertNull(session.getJob())
        } finally {
            session.cleanup()
            scope.cancel()
        }
    }

    @Test
    fun `stopping queued approvals waits for all predecessors to stop`() = runBlocking {
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.Unconfined)
        val id = Uuid.random()
        val session = ConversationSession(id, Conversation.ofId(id), scope, {})
        try {
            val cleanup = CompletableDeferred<Unit>()
            val first = scope.launch(start = CoroutineStart.LAZY) {
                afterPreviousGeneration(null) {
                    try {
                        awaitCancellation()
                    } finally {
                        withContext(NonCancellable) { cleanup.await() }
                    }
                }
            }
            session.setJob(first, cancelPrevious = false)
            val second = scope.launch(start = CoroutineStart.LAZY) {
                afterPreviousGeneration(first) { error("Must not execute") }
            }
            session.setJob(second, cancelPrevious = false)
            val third = scope.launch(start = CoroutineStart.LAZY) {
                afterPreviousGeneration(second) { error("Must not execute") }
            }
            session.setJob(third, cancelPrevious = false)
            val stopped = session.cancelJobs()
            assertTrue(first.isCancelled)
            assertTrue(second.isCancelled)
            assertFalse(third.isCompleted)
            cleanup.complete(Unit)
            stopped.forEach { it.join() }
            assertTrue(third.isCompleted)
            assertTrue(first.isCompleted)
            assertTrue(second.isCompleted)
            assertNull(session.getJob())
        } finally {
            session.cleanup()
            scope.cancel()
        }
    }

    @Test
    fun `replaced job finishing late cannot clear successor or advance queue`() = runBlocking {
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.Unconfined)
        val completions = mutableListOf<Throwable?>()
        val id = Uuid.random()
        val session = ConversationSession(
            id,
            Conversation.ofId(id),
            scope,
            {},
            { _, cause -> completions.add(cause) })
        try {
            val releaseOld = CompletableDeferred<Unit>()
            val releaseNew = CompletableDeferred<Unit>()
            val old = scope.launch(start = CoroutineStart.LAZY) {
                try {
                    awaitCancellation()
                } finally {
                    withContext(NonCancellable) { releaseOld.await() }
                }
            }
            session.setJob(old)
            val successor = scope.launch(start = CoroutineStart.LAZY) { releaseNew.await() }
            session.setJob(successor)

            releaseOld.complete(Unit)
            old.join()
            assertSame(successor, session.getJob())
            assertTrue(completions.isEmpty())

            releaseNew.complete(Unit)
            successor.join()
            assertNull(session.getJob())
            assertEquals(listOf<Throwable?>(null), completions)
        } finally {
            session.cleanup()
            scope.cancel()
        }
    }

    @Test
    fun `instant completion does not leave a stale generation job`() {
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.Unconfined)
        val id = Uuid.random()
        val session = ConversationSession(id, Conversation.ofId(id), scope, {})
        try {
            session.setJob(scope.launch(start = CoroutineStart.LAZY) {})
            assertNull(session.getJob())
            assertFalse(session.isGenerating)
        } finally {
            session.cleanup()
            scope.cancel()
        }
    }

    @Test
    fun `pending messages retain session even when queue is paused and page has no references`() {
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.Unconfined)
        val id = Uuid.random()
        val session = ConversationSession(id, Conversation.ofId(id), scope, {})
        try {
            assertFalse(session.isInUse)
            session.messageQueue.enqueue(listOf(UIMessagePart.Text("next")))
            session.messageQueue.pause()
            assertTrue(session.isInUse)
        } finally {
            session.cleanup()
            scope.cancel()
        }
    }
    @Test fun stagedEditKeepsConcurrentVariablesAndAppendAndUsesOneEditIdentity() = runBlocking {
        val msg = UIMessage.assistant("initial")
        val node = MessageNode(messages = listOf(msg), selectIndex = 0)
        val base = Conversation.ofId(Uuid.random()).copy(messageNodes = listOf(node))
        val session = ConversationSession(base.id, base, this, {})
        val edit = session.prepareEdit(base, setOf(node.id)) {
            it.editBranch(node.id, msg, listOf(UIMessagePart.Text("revision")))
        }
        assertSame(base, session.state.value)
        val modified = msg.copy(mvuRevision = 2L, mvuData = """{"v":2}""")
        val appended = MessageNode(messages = listOf(UIMessage.assistant("next")), selectIndex = 0)
        val live = base.copy(messageNodes = listOf(node.copy(messages = listOf(modified)), appended))
        session.updateConversation(live)
        assertTrue(edit.compatible(session.state.value))
        assertTrue(session.publishEdit(edit))
        val next = session.state.value
        assertEquals(listOf(modified, edit.saved.messageNodes.single().currentMessage), next.messageNodes.first().messages)
        assertEquals(1, next.messageNodes.first().selectIndex)
        assertEquals(appended, next.messageNodes.last())
        assertEquals(base.messageEpoch + 1, next.messageEpoch)
    }

    @Test fun failedStageNeverPublishesOrSurvivesInvalidation() = runBlocking {
        val msg = UIMessage.assistant("retain")
        val node = MessageNode(messages = listOf(msg), selectIndex = 0)
        val base = Conversation.ofId(Uuid.random()).copy(messageNodes = listOf(node))
        val session = ConversationSession(base.id, base, this, {})
        val edit = session.prepareEdit(base, setOf(node.id)) { it.deleteBranches(mapOf(node.id to setOf(msg.id))) }
        assertSame(base, session.state.value)
        assertFalse(edit.compatible(base.copy(rescueEpoch = base.rescueEpoch + 1)))
        assertFalse(edit.compatible(base.copy(messageNodes = listOf(node.copy(messages = listOf(msg.copy(mvuData = "{}")))))))
        session.rejectIncompleteHistory()
        assertFalse(session.publishEdit(edit))
        assertSame(base, session.state.value)
    }

    @Test fun removedUuidCannotReceiveAnAcknowledgedWriteAcrossCommit() = runBlocking {
        val original = UIMessage.assistant("old")
        val old = MessageNode(messages = listOf(original))
        val kept = MessageNode(messages = listOf(UIMessage.assistant("kept")))
        val checkpoint = MessageNode(messages = listOf(UIMessage.user("summary").copy(isContextCheckpoint = true)))
        val base = Conversation.ofId(Uuid.random()).copy(messageNodes = listOf(old, kept))
        val session = ConversationSession(base.id, base, this, {})
        val edit = session.prepareEdit(base, setOf(old.id), listOf(checkpoint)) {
            it.copy(messageNodes = listOf(checkpoint, kept))
        }
        val conflict = base.copy(messageNodes = listOf(old.copy(messages = listOf(original.copy(mvuRevision = 5L))), kept))
        assertTrue(session.reserveCommit(edit))
        assertFalse(session.acceptsDuringCommit(conflict))
        session.releaseCommit(edit)
        assertTrue(session.acceptsDuringCommit(conflict))
        assertSame(base, session.state.value)
        assertTrue(session.reserveCommit(edit))
        val appended = MessageNode(messages = listOf(UIMessage.assistant("new")))
        val next = base.copy(messageNodes = base.messageNodes + appended)
        assertTrue(session.acceptsDuringCommit(next))
        session.updateConversation(next)
        assertTrue(session.publishEdit(edit))
        session.releaseCommit(edit)
        assertEquals(listOf(checkpoint, kept, appended), session.state.value.messageNodes)
    }

    @Test fun streamArrivingAfterFinalCheckUsesCommittedOrRolledBackSlotMap() = runBlocking {
        for (commit in listOf(true, false)) {
            val node = MessageNode(messages = listOf(UIMessage.assistant("delete")))
            val keep = MessageNode(messages = listOf(UIMessage.assistant("keep")))
            val base = Conversation.ofId(Uuid.random()).copy(messageNodes = listOf(node, keep))
            val session = ConversationSession(base.id, base, this, {})
            val targets = GenerationMessageTargets(base)
            val chunk = listOf(UIMessage.assistant("new swipe"), keep.currentMessage, UIMessage.assistant("append"))
            session.saveMutex.lock()
            val edit = session.prepareEdit(base, setOf(node.id)) {
                assertFalse(Thread.holdsLock(session))
                it.deleteBranches(mapOf(node.id to setOf(node.currentMessage.id)))
            }
            assertTrue(session.reserveCommit(edit))
            val incoming = launch(start = CoroutineStart.UNDISPATCHED) { session.publishChunk(targets, chunk) }
            assertFalse(incoming.isCompleted)
            assertSame(base, session.state.value)
            if (commit) assertTrue(session.publishEdit(edit))
            session.releaseCommit(edit)
            session.saveMutex.unlock()
            incoming.join()
            val live = session.state.value
            assertEquals(1, live.messageNodes.count { it.currentMessage.id == chunk.last().id })
            assertEquals(keep, live.messageNodes[live.messageNodes.lastIndex - 1])
            if (commit) assertFalse(live.messageNodes.any { it.id == node.id })
            else assertEquals(node.messages + chunk.first(), live.messageNodes.first().messages)
        }
    }
}
