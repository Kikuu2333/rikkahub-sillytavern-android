package me.rerere.rikkahub.capability

import java.io.File
import kotlin.uuid.Uuid
import kotlinx.coroutines.runBlocking
import me.rerere.ai.ui.UIMessage
import me.rerere.rikkahub.data.model.Conversation
import me.rerere.rikkahub.data.model.toMessageNode
import me.rerere.rikkahub.data.repository.IncompleteHistory
import me.rerere.rikkahub.data.st.runtime.MessageChange
import me.rerere.rikkahub.data.st.runtime.TavernEvents
import me.rerere.rikkahub.data.st.runtime.TavernInbox
import me.rerere.rikkahub.service.ConversationSession
import me.rerere.rikkahub.service.ConversationSessionManager
import org.junit.Assert.*
import org.junit.Test

/** Exercise real session behavior. Verify Android-only call sites separately from the SQLite suite. */
class DataLossPreventionTest {
    private fun source(path: String): String {
        val cwd = File(System.getProperty("user.dir"))
        val file = generateSequence(cwd) { it.parentFile }.take(3)
            .flatMap { sequenceOf(it, File(it, "app")) }
            .map { File(it, "src/main/java/me/rerere/rikkahub/$path.kt") }
            .first { it.isFile }
        return file.readText().replace(Regex("(?s)/\\*.*?\\*/|(?m)//[^\\n]*"), "")
    }

    private val service by lazy { source("service/ChatService") }
    private val repo by lazy { source("data/repository/ConversationRepository") }
    private val trigger by lazy { source("data/service/ProactiveMessageTriggerService") }

    // Match unique class members, never fall back to the whole file on a missing marker.
    private val declaration = Regex("(?m)^    (?:(?:private|internal|public|suspend|override|inline) )*fun (\\w+)\\(")
    private fun member(code: String, name: String): String {
        val matches = declaration.findAll(code).toList()
        val start = matches.single { it.groupValues[1] == name }.range.first
        val end = matches.firstOrNull { it.range.first > start }?.range?.first ?: code.length
        return code.substring(start, end)
    }

    private fun ordered(body: String, vararg tokens: String) {
        var offset = 0
        for (token in tokens) {
            val found = body.indexOf(token, offset)
            assertTrue("Missing or misordered $token", found >= offset)
            offset = found + token.length
        }
    }

    @Test fun placeholderIsNotProofAndFailedInitializationCanRetry() = runBlocking {
        val id = Uuid.random()
        val manager = ConversationSessionManager(this, { Conversation.ofId(it) }, { _, _ -> })
        val session = manager.getOrCreate(id)
        assertNull(session.state.value.historyOwner)
        val fault = IncompleteHistory(id.toString(), 1, null)
        assertSame(fault, runCatching { session.initialize { throw fault } }.exceptionOrNull())
        assertNull(session.state.value.historyOwner)
        val loaded = Conversation.ofId(id, messages = listOf(UIMessage.user("kept").toMessageNode())).copy(historyOwner = id)
        session.initialize { loaded }
        session.initialize { error("already initialized") }
        assertEquals(loaded, session.state.value)
        manager.cleanup()
        ordered(service, "ConversationSessionManager(", "createInitialConversation =", "Conversation.ofId(id,")
        ordered(member(service, "initializeConversation"), "ensureInitialized(session)", "historyOwner != conversationId", "throw IncompleteHistory")
        ordered(member(service, "ensureInitialized"), "session.initialize", "loadConversation(session.id) ?: run",
            "newConversation = true", "historyOwner = session.id")
        ordered(member(service, "loadConversation"), "conversationRepo.getConversationById(conversationId) ?: return null")
        ordered(member(repo, "getConversationById"), "database.withTransaction", "loadMessageNodes(entity.id)", "historyOwner = uuid")
        ordered(member(service, "commitMessageData"), "before.historyOwner != id", "return false", "transform(before)")
    }

    @Test fun partialHistoryAndOldRescueStateCannotBecomeWritable() = runBlocking {
        val id = Uuid.random()
        val chat = Conversation.ofId(id, messages = listOf(UIMessage.user("kept").toMessageNode())).copy(historyOwner = id)
        val session = ConversationSession(id, chat, this, {})
        session.rejectIncompleteHistory()
        session.rehydrate(Conversation.ofId(id))
        assertFalse(session.contentTrusted)
        session.rehydrate(chat)
        assertTrue(session.contentTrusted)
        assertTrue(session.beginRescue())
        assertFalse(session.beginRescue())
        assertFalse(session.publishSavedConversation(session.state.value, true))
        val old = session.state.value
        session.finishRescue(chat.copy(rescueEpoch = 1))
        assertFalse(session.publishSavedConversation(old.copy(messageEpoch = session.state.value.messageEpoch), true))
        assertEquals(1L, session.state.value.rescueEpoch)
        val save = member(service, "saveConversationLocked")
        ordered(save, "!session.contentTrusted", "return false", "checkEpoch(", "exists && conversation.historyOwner != conversationId",
            "throw IncompleteHistory", "conversationRepo.getConversationById", "existing.assistantId != conversation.assistantId",
            "return false", "conversation.messageNodes.size < existingNodes.size", "return false",
            "conversationRepo.updateConversation(toSave, allowShrink, expectedStamp = checkNotNull(source))", "committed?.invoke")
        ordered(member(repo, "updateConversation"), "database.withTransaction", "checkEpoch(", "historyOwner != conversation.id",
            "throw IncompleteHistory", "loadMessageNodes(", "verifyRows(", "actual.requireSource(expectedStamp)",
            "check(allowShrink ||", "replaceRows(")
        ordered(save, "session?.committedStamp", "baseline.proof.requireSource", "prepareEdit(",
            "database.withTransaction", "updateNativeEdit(", "reserveCommit(", "publishEdit(", "recordCommit(", "eventReceipts.committed")
    }

    @Test fun proactiveWritesAreConditionalAndFailureDiscardsUncommittedEvents() = runBlocking {
        val id = Uuid.random()
        val node = UIMessage.user("a").toMessageNode()
        val chat = Conversation.ofId(id, messages = listOf(node)).copy(historyOwner = id)
        val session = ConversationSession(id, chat, this, {})
        val inbox = TavernInbox(id.toString()) {}
        val key = inbox.open()
        val previous = TavernEvents.host
        TavernEvents.host = inbox
        try {
            val ids = setOf(node.id)
            session.eventReceipts.stage(chat, MessageChange(chat.copy(messageNodes = emptyList()), ids, true))
            val pending = session.eventReceipts.snapshot()
            assertTrue(pending.isNotEmpty())
            assertTrue(session.messageFlush.enqueue(ids, true))
            assertFalse(session.beginRescue())
            session.messageFlush.drain({ session.rejectIncompleteHistory() }) { _, _ ->
                throw IncompleteHistory(id.toString(), 0, node.id.toString())
            }
            assertFalse(session.contentTrusted)
            session.eventReceipts.committed(pending)
            assertEquals("null", inbox.take(key))
        } finally {
            TavernEvents.host = previous
        }
        ordered(member(trigger, "run"), "resolveTargetConversation(", "loadedConversation = conversation",
            "localNodes = conversation.messageNodes", "saveProactiveMessage(", "events?.cancel()")
        val save = member(trigger, "saveProactiveMessage")
        ordered(save, "loadedConversation ?: run", "return false", "nodes.size < base.messageNodes.size", "return false",
            "conversationRepository.updateIfUnchanged(base, nodes)", "if (updated == null)", "return false",
            "chatService.publishConversationUpdate(updated)", "events.complete(updated)")
        assertFalse(Regex("(chatService\\.saveConversation|conversationRepository\\.(updateConversation|insertConversation)|chatService\\.getConversationFlow)\\s*\\(").containsMatchIn(trigger))
        ordered(member(repo, "updateIfUnchanged"), "database.withTransaction", "getConversationById(base.id)",
            "base.rescueEpoch != latest.rescueEpoch", "latest.updateAt != base.updateAt", "latest.messageNodes != base.messageNodes",
            "return@withTransaction null", "replaceRows(")
    }

    @Test fun allWholeHistoryWritersHaveNamedCallSitesAndGuards() {
        val members = declaration.findAll(service).toList()
        val owners = Regex("(?<!fun )\\bsaveConversation\\s*\\(").findAll(service).map { call ->
            members.last { it.range.first < call.range.first }.groupValues[1]
        }.toList()
        assertEquals(listOf("onSubAgentRunFinished", "handleToolApproval", "finishInterruptedPendingTools",
            "compressConversation", "forkConversationAtMessage"), owners)
        ordered(member(service, "saveConversation"), "allowShrink: Boolean = false", "persistConversation(")
        for (name in listOf("persistConversation", "saveCurrent")) {
            ordered(member(service, name), "session.saveMutex.withLock", "saveConversationLocked(")
        }
        ordered(member(service, "rescueHistory"), "session.saveMutex.withLock", "beginRescue()", "applyRescue(", "finishRescue(")
        ordered(member(repo, "deleteConversation"), "database.withTransaction", "conversationDAO.delete(")
        assertFalse(source("ui/pages/rescue/RescueVM").contains("removedInSession.isSuccess"))
    }
}
