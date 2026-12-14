package me.rerere.rikkahub.data.st.runtime

import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.put
import me.rerere.ai.ui.UIMessage
import me.rerere.rikkahub.data.model.Conversation
import me.rerere.rikkahub.data.model.MessageNode
import me.rerere.rikkahub.data.model.toMessageNode
import me.rerere.rikkahub.service.ConversationSession
import org.junit.Assert.*
import org.junit.Test
import java.io.IOException
import kotlin.uuid.Uuid

class TavernMessageDataTest {
    private val a = UIMessage.assistant("a")
    private val b = UIMessage.assistant("b")
    private val first = MessageNode(messages = listOf(a, b), selectIndex = 1)
    private val second = UIMessage.user("user").toMessageNode()
    private val chat = Conversation(assistantId = Uuid.random(), messageNodes = listOf(first, second))

    private fun Conversation.patch(
        floor: Int = 0,
        swipe: Int = 1,
        json: String = """{"score":7}""",
        greetings: List<String> = emptyList(),
    ): JsonObject {
        val node = messageNodes[floor].projectGreetings(floor, greetings)
        val branch = node.messages[swipe]
        return buildJsonObject {
            put("token", "1")
            put("chat", id.toString())
            put("patches", buildJsonArray {
                add(buildJsonObject {
                    put("message_id", floor)
                    put("node", node.id.toString())
                    put("selected", node.selectIndex)
                    put("ids", JsonArray(node.messages.map { JsonPrimitive(it.id.toString()) }))
                    put("changes", buildJsonArray {
                        add(buildJsonObject {
                            put("id", branch.id.toString())
                            put("revision", branch.mvuRevision.toString())
                            put("value", Json.parseToJsonElement(json))
                        })
                    })
                })
            })
        }
    }

    private fun Conversation.apply(patch: JsonObject) = patchMessages(patch, emptyList()).conversation

    private fun Conversation.reject(patch: JsonObject) {
        assertTrue(runCatching { apply(patch) }.isFailure)
    }

    @Test fun targetedReadsAndSwitches() {
        val next = chat.apply(chat.patch(1, 0)).apply(chat.patch())
        val row = Json.parseToJsonElement(next.messageRows(null, """{"range":-1}"""))
            .jsonObject.getValue("rows").jsonArray.single().jsonObject
        assertEquals(JsonPrimitive(second.id.toString()), row["id"])
        assertEquals("""[{"score":7}]""", row["variables"].toString())
        val switched = applyTavernChatUpdates(next, """[{"message_id":0,"swipe_id":0}]""")!!
        assertNull(switched.currentMessages[0].mvuData)
        assertEquals("""{"score":7}""", switched.messageNodes[0].messages[1].mvuData)
        switched.reject(next.patch())
        assertEquals(1, Json.parseToJsonElement(switched.messageRows(null, """{"range":"all"}""", 1))
            .jsonObject.getValue("rows").jsonArray.size)
    }

    @Test fun greetingMaterializationAndSchema() {
        val single = chat.copy(messageNodes = listOf(a.toMessageNode()))
        val greetings = listOf("alt", "alt")
        val before = single.messageNodes.single().projectGreetings(0, greetings)
        val payload = """{"stat_data":{"v":0},"schema":{"v":"number"}}"""
        val stamped = single.patch(0, 2, payload, greetings)
        val expanded = single.patchMessages(stamped, greetings).conversation
        val selected = applyTavernChatUpdates(expanded, """[{"message_id":0,"swipe_id":2}]""", greetings)!!
        val after = selected.messageNodes.single()
        assertEquals(before.messages.map { it.id }, after.messages.map { it.id })
        assertEquals(3, after.messages.map { it.id }.distinct().size)
        assertEquals(listOf(null, null, payload), after.messages.map { it.mvuData })
        assertTrue(runCatching { single.patchMessages(stamped, greetings.reversed() + "other") }.isFailure)
        val nativeFirst = applyTavernChatUpdates(single, """[{"message_id":0,"swipe_id":2}]""", greetings)!!
        assertEquals(after.currentMessage.id, nativeFirst.currentMessages.single().id)
    }

    @Test fun staleGenerationCannotUnmaterializeGreeting() = runBlocking {
        val single = chat.copy(messageNodes = listOf(a.toMessageNode()))
        val session = ConversationSession(single.id, single, this, {})
        val greetings = listOf("alternative")
        val change = single.patchMessages(single.patch(greetings = greetings), greetings)
        session.publishMessageChange(change)
        session.updateConversation(single.copy(messageNodes = single.messageNodes + second))
        assertEquals(change.conversation.messageNodes.first(), session.state.value.messageNodes.first())
        val shortened = single.messageNodes.single().copy()
        session.updateConversation(single.copy(messageNodes = listOf(shortened)))
        assertEquals(listOf(shortened), session.state.value.messageNodes)
    }

    @Test fun editAndRegeneration() {
        val written = chat.apply(chat.patch())
        val edited = applyTavernChatUpdates(written, """[{"message_id":0,"mes":"edit"}]""")!!
        assertEquals(b.id, edited.currentMessages.first().id)
        assertEquals("""{"score":7}""", edited.currentMessages.first().mvuData)
        val regenerated = edited.upsertMessage(first.id, UIMessage.assistant("new"))
        regenerated.reject(edited.patch())
        assertNull(regenerated.currentMessages.first().mvuData)
        assertEquals(edited.currentMessages.first(), regenerated.messageNodes.first().messages[1])
        val added = applyTavernChatUpdates(edited, """[{"message_id":0,"swipes":["a","edit","new"]}]""")!!
        assertNull(added.messageNodes.first().messages.last().mvuData)
    }

    @Test fun rejectReusedFloors() {
        val replacement = UIMessage.user("replacement").toMessageNode()
        chat.copy(messageNodes = listOf(second)).reject(chat.patch())
        chat.copy(messageNodes = listOf(replacement, first, second)).reject(chat.patch(1, 0))
        chat.copy(messageNodes = listOf(first, replacement)).reject(chat.patch(1, 0))
        chat.copy(messageNodes = listOf(first.copy(messages = listOf(a, b.copy(id = Uuid.random()))))).reject(chat.patch())
        chat.copy(id = Uuid.random()).reject(chat.patch())
    }

    @Test fun generationAndRendererGuards() {
        val source = RuntimeBinding().bind(chat.id.toString(), "assistant")
        val returned = source.bind("B", "assistant").bind(chat.id.toString(), "assistant")
        val port = TavernMessagePort(chat.id.toString(), { "{}" }) { payload, valid ->
            chat.apply(payload)
            valid()
        }
        val request = chat.patch().toString()
        assertTrue(port.write(request, source.generation.toString()) { true })
        assertFalse(port.write(request, returned.generation.toString()) { true })
        assertFalse(port.write(request, "1") { false })
        assertFalse(port.write(request.replace(chat.id.toString(), "B"), "1") { true })
    }

    @Test fun interleavedBranchesAndConcurrentReplacement() {
        val one = chat.apply(chat.patch(swipe = 0))
        val both = one.apply(chat.patch())
        val all = both.apply(chat.patch(1, 0))
        assertTrue(all.messageNodes.flatMap { it.messages }.all { it.mvuRevision == 1L })
        all.reject(chat.patch())
        val cleared = all.apply(all.patch(json = "{}"))
        assertEquals("{}", cleared.currentMessages.first().mvuData)
        assertEquals(2L, cleared.currentMessages.first().mvuRevision)
        assertEquals("""{"score":7}""", cleared.messageNodes.first().messages.first().mvuData)
    }

    @Test fun staleNativeSnapshotCannotUndoAcceptedData() = runBlocking {
        val session = ConversationSession(chat.id, chat, this, {})
        session.variableNodes[first.id] = 0
        session.updateConversation(chat.apply(chat.patch()))
        session.updateConversation(chat.upsertMessage(first.id, UIMessage.assistant("generating")))
        assertEquals(1L, session.state.value.messageNodes.first().messages[1].mvuRevision)
        assertNull(session.state.value.currentMessages.first().mvuData)
        session.updateConversation(chat.copy(messageNodes = listOf(second)))
        assertEquals(listOf(second), session.state.value.messageNodes)
    }

    @Test fun flushRetriesAndRetainsInterleavedWork() = runBlocking {
        val queue = MessageFlush()
        assertTrue(queue.enqueue(setOf(first.id), false))
        var failures = 0
        val saved = mutableListOf<Set<Uuid>>()
        queue.drain({ failures++ }) { batch, hasContent ->
            if (failures == 0) {
                assertFalse(queue.enqueue(setOf(second.id), true))
                throw IOException("disk")
            }
            if (saved.isEmpty()) {
                assertTrue(hasContent)
                assertFalse(queue.enqueue(setOf(first.id), false))
            }
            saved += batch
        }
        assertEquals(1, failures)
        assertEquals(listOf(setOf(first.id, second.id), setOf(first.id)), saved)
        assertTrue(queue.enqueue(setOf(second.id), false))
    }

    @Test fun serializedRestartAndPlainMessages() {
        val written = chat.apply(chat.patch())
        val encoded = Json.encodeToString(written.messageNodes.first().messages)
        val restored = Json.decodeFromString<List<UIMessage>>(encoded)
        assertEquals(written.messageNodes.first().messages, restored)
        val reimported = importConversationFromStJsonl(exportConversationToStJsonl(written))
        assertEquals(written.currentMessages.map { it.mvuData }, reimported.currentMessages.map { it.mvuData })
        assertEquals(listOf("b", "user"), reimported.currentMessages.map { it.toText() })
        assertEquals(chat, chat.apply(buildJsonObject {
            put("chat", chat.id.toString())
            put("patches", JsonArray(emptyList()))
        }))
    }

    @Test fun migrationNeedsProofAndNeverOverwrites() {
        val legacy = Json.parseToJsonElement("""[[{"old":1},{"old":2}],{"flat":3}]""").jsonArray
        val proof = Json.parseToJsonElement("""
            {"chat":"${chat.id}","sha256":"${legacy.legacyDigest()}","bindings":[
             {"floor":0,"swipe":0,"node":"${first.id}","message":"${a.id}"},
             {"floor":0,"swipe":1,"node":"${first.id}","message":"${b.id}"},
             {"floor":1,"swipe":0,"node":"${second.id}","message":"${second.currentMessage.id}"}]}
        """).jsonObject
        val current = chat.apply(chat.patch(json = "{}"))
        val migrated = current.importLegacyMessages(legacy, proof).conversation
        assertEquals(listOf("""{"old":1}""", "{}", """{"flat":3}"""),
            migrated.messageNodes.flatMap { it.messages }.map { it.mvuData })
        assertTrue(migrated.importLegacyMessages(legacy, proof).nodes.isEmpty())
        assertTrue(runCatching { chat.importLegacyMessages(legacy, JsonObject(emptyMap())) }.isFailure)
        assertTrue(runCatching { chat.importLegacyMessages(JsonArray(legacy.reversed()), proof) }.isFailure)
        val other = chat.copy(messageNodes = listOf(UIMessage.assistant("different").toMessageNode()))
        assertTrue(other.importLegacyMessages(legacy, proof).nodes.isEmpty())
        assertEquals("""[[{"old":1},{"old":2}],{"flat":3}]""", legacy.toString())
    }

    @Test fun panelSelectionAndInsertionHaveStableOwners() {
        val owner = JsonPrimitive("${first.id}#${b.id}")
        val stamped = JsonObject(chat.patch() + ("owner" to owner))
        chat.apply(stamped)
        val switched = chat.copy(messageNodes = listOf(first.copy(selectIndex = 0), second))
        val stalePanel = JsonObject(switched.patch(swipe = 0) + ("owner" to owner))
        switched.reject(stalePanel)
        val insert = Json.parseToJsonElement("""
            {"chat":"${chat.id}","before":"${first.id}",
             "inserts":[{"role":"assistant","message":"inserted","data":{"v":3}}]}
        """).jsonObject
        val moved = chat.apply(insert)
        assertEquals("""{"v":3}""", moved.currentMessages.first().mvuData)
        assertEquals(first, moved.messageNodes[1])
        moved.reject(stamped)
        chat.copy(messageNodes = listOf(second)).reject(insert)
    }

    @Test fun newBranchAndRotationKeepTheirOwnVariables() {
        val saved = chat.apply(chat.patch())
        val command = saved.patch()
        val patch = command.getValue("patches").jsonArray.first().jsonObject
        val edited = JsonObject(patch + mapOf(
            "changes" to JsonArray(emptyList()),
            "edits" to Json.parseToJsonElement("""{"swipes":["a","b","c"],"swipe_id":2}"""),
            "newVariables" to Json.parseToJsonElement("""{"2":{"fresh":1}}"""),
        ))
        val next = saved.apply(JsonObject(command + ("patches" to JsonArray(listOf(edited)))))
        assertEquals("""{"fresh":1}""", next.currentMessages.first().mvuData)
        assertEquals(saved.currentMessages.first(), next.messageNodes.first().messages[1])
        val rotate = buildJsonObject {
            put("chat", chat.id.toString())
            put("rotate", 1)
            put("patches", JsonArray(listOf(next.patch(), next.patch(1, 0)).map {
                JsonObject(it.getValue("patches").jsonArray.single().jsonObject + ("changes" to JsonArray(emptyList())))
            }))
        }
        assertEquals(next.messageNodes.reversed(), next.apply(rotate).messageNodes)
    }
}
