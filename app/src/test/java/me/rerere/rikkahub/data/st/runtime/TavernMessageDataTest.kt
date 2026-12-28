package me.rerere.rikkahub.data.st.runtime

import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.sync.withLock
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
import me.rerere.ai.ui.UIMessagePart
import me.rerere.rikkahub.data.model.Conversation
import me.rerere.rikkahub.data.model.MessageNode
import me.rerere.rikkahub.data.model.toMessageNode
import me.rerere.rikkahub.service.ConversationSession
import me.rerere.rikkahub.service.GenerationMessageTargets
import me.rerere.rikkahub.service.deleteBranches
import me.rerere.rikkahub.service.editBranch
import me.rerere.rikkahub.service.selectBranch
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

    @Test fun g3EditProjectionRequiresTheOriginalPartLayout() {
        val reasoning = UIMessagePart.Reasoning("hidden")
        val parts = listOf(reasoning, UIMessagePart.Text("b"), reasoning)
        val mixed = b.copy(parts = parts)
        val flattened = b.copy(parts = listOf(UIMessagePart.Text(mixed.toText())))
        fun withBranch(branch: UIMessage) = chat.copy(
            messageNodes = listOf(first.copy(messages = listOf(a, branch)), second),
        )
        val source = withBranch(mixed)
        val original = source.patch().getValue("patches").jsonArray.single().jsonObject
        val patch = buildJsonObject {
            put("chat", source.id.toString())
            put("patches", buildJsonArray {
                add(buildJsonObject {
                    original.forEach { (key, value) -> put(key, value) }
                    put("expected", buildJsonObject {
                        put("mes", mixed.toText())
                        put("revision", "0")
                        put("editSuffix", mixed.tavernEditSuffix())
                    })
                    put("edits", buildJsonObject { put("mes", "new\n") })
                })
            })
        }
        assertEquals("\n\n", mixed.tavernEditSuffix())
        assertEquals("", flattened.tavernEditSuffix())
        assertEquals(mixed.toText(), flattened.toText())
        withBranch(flattened).reject(patch)
        val result = source.apply(patch).currentMessages.first()
        assertEquals("new\n" + mixed.tavernEditSuffix(), result.toText())
        assertEquals(listOf(reasoning, reasoning), result.parts.drop(1))
        assertEquals(1L, result.mvuRevision)
    }

    @Test fun selectionValidatesStructureButKeepsConcurrentSwipeVariables() {
        val base = chat.patch().getValue("patches").jsonArray.single().jsonObject
        val select = buildJsonObject {
            put("chat", chat.id.toString())
            put("patches", buildJsonArray {
                add(buildJsonObject {
                    base.forEach { (key, value) -> put(key, value) }
                    put("changes", JsonArray(emptyList()))
                    put("edits", buildJsonObject { put("swipe_id", 0) })
                })
            })
        }
        val updated = chat.apply(chat.patch(swipe = 0)).apply(chat.patch(json = """{"new":1}"""))
        val switched = updated.apply(select)
        assertEquals(0, switched.messageNodes.first().selectIndex)
        assertEquals(updated.messageNodes.first().messages, switched.messageNodes.first().messages)
        switched.reject(select)
        updated.copy(messageNodes = listOf(first.copy(id = Uuid.random()))).reject(select)
        updated.copy(messageNodes = listOf(first.copy(messages = listOf(b, a)))).reject(select)
        updated.copy(messageNodes = listOf(second, first)).reject(select)
        updated.copy(messageNodes = emptyList()).reject(select)
        updated.copy(id = Uuid.random()).reject(select)
    }

    @Test fun aggregateUsesBoundHistoryAndScopedStorageWithoutMutation() {
        val store = VariableStorage(background = false)
        val binding = RuntimeBinding(chat.id.toString(), chat.assistantId.toString(), 1)
        val pending = a.copy(
            pendingGreetingNode = first.id,
            mvuData = """{"stat_data":{"old":1},"past":true,"order":"past"}""",
        )
        val current = b.copy(mvuData = """{"stat_data":{"count":0},"order":"current"}""")
        val prior = first.copy(messages = listOf(pending), selectIndex = 0)
        val node = MessageNode(messages = listOf(a.copy(id = Uuid.random()), current), selectIndex = 1)
        val future = UIMessage.assistant("future").copy(mvuData = """{"future":1}""").toMessageNode()
        var snapshot = chat.copy(messageNodes = listOf(prior, node, future))
        var offset = 0
        var reads = 0
        val port = TavernMessagePort(chat.id.toString(), {
            reads++
            snapshot.messageRows(null, it, offset)
        }) { _, _ -> error("Read-only") }
        val owner = "${node.id}#${current.id}"
        fun read(key: String? = owner, script: String = "mine", source: RuntimeBinding = binding) =
            port.allVariables(source, store, key, script) { true }
        fun obj(data: String) = Json.parseToJsonElement(data).jsonObject
        assertEquals("", read())
        val dir = java.nio.file.Files.createTempDirectory("aggregate").toFile()
        store.initialize(dir.resolve("vars.json"), emptyMap(), emptyMap())
        store.replaceGlobal(obj("""{"order":"global","common":1,"actor":"global"}"""))
        store.replaceScoped("char:${chat.assistantId}", obj("""{"order":"actor","actor":"bound","rank":1}"""))
        store.replaceScoped("script:mine", obj("""{"order":"script","mine":true,"rank":2}"""))
        for (scope in listOf("char:0", "char:default", "script:default", "script:other", "preset:mine")) {
            store.replaceScoped(scope, obj("""{"leak":1}"""))
        }
        store.replaceChat(port.chat, obj("""{"order":"chat","local":true}"""))
        val version = store.mutationVersion
        reads = 0
        val expected = obj("""{"common":1,"local":true,"actor":"bound","rank":1,"past":true,"stat_data":{"count":0},"order":"current"}""")
        assertEquals(expected, obj(read()))
        assertEquals(1, reads)
        assertEquals(expected, obj(read("$owner#2#fullscreen")))
        val inherited = obj("""{"common":1,"local":true,"actor":"bound","rank":1,"past":true,"stat_data":{"old":1},"order":"past"}""")
        assertEquals(inherited, obj(read("${prior.id}#${pending.id}")))
        offset = 1
        assertEquals("", read("${prior.id}#${pending.id}"))
        assertEquals(expected - "past", obj(read()))
        offset = 0
        snapshot = snapshot.copy(messageNodes = listOf(prior, node.copy(selectIndex = 0), future))
        assertEquals("", read())
        assertEquals(inherited, obj(read("${node.id}#${node.messages.first().id}")))
        snapshot = snapshot.copy(messageNodes = emptyList())
        assertEquals("", read())
        assertEquals(obj("""{"common":1,"actor":"bound","rank":2,"mine":true,"order":"chat","local":true}"""), obj(read(null)))
        assertEquals(obj("""{"common":1,"actor":"global","order":"chat","local":true}"""),
            obj(read(null, "default", binding.bind(port.chat, null))))
        assertEquals("", read(null, "mine", binding.bind(port.chat, Uuid.random().toString())))
        assertEquals(version, store.mutationVersion)
        assertTrue(dir.delete())
    }

    @Test fun staleDocumentsCannotReadOrPublishAcrossRebindAndReopen() {
        val other = chat.copy(id = Uuid.random(), assistantId = Uuid.random())
        val old = RuntimeBinding().bind(chat.id.toString(), chat.assistantId.toString())
        val next = old.bind(other.id.toString(), other.assistantId.toString())
        var active = old
        val dir = java.nio.file.Files.createTempDirectory("switch").toFile()
        val file = dir.resolve("vars.json")
        fun reopen() = VariableStorage(background = false).apply { initialize(file, emptyMap(), emptyMap()) }
        val store = reopen()
        val key = "${first.id}#${first.currentMessage.id}"
        val aData = JsonObject(mapOf("chat" to JsonPrimitive("A")))
        val bData = JsonObject(mapOf("chat" to JsonPrimitive("B")))
        store.replaceChat(chat.id.toString(), aData)
        store.replaceChat(other.id.toString(), bData)
        val scope = "char:${other.assistantId}"
        store.replaceScoped(scope, bData)
        val version = store.mutationVersion
        var afterRead = {}
        var published = false
        fun port(c: Conversation) = TavernMessagePort(c.id.toString(), {
            c.messageRows(null, it).also { afterRead() }
        }) { _, valid ->
            active = next
            valid().also { published = it }
        }
        val oldPort = port(chat)
        fun oldRead() = oldPort.allVariables(old, store, key, "") { active === old }
        val rendered = oldRead()
        assertEquals(aData.toString(), rendered)
        afterRead = { active = next }
        assertEquals("", oldRead()) // switch between projection and response
        assertEquals("", oldRead()) // already retired
        val current = port(other).allVariables(next, store, key, "") { active === next }
        assertEquals(bData.toString(), current)
        // A previous display can still coexist with the new document.
        assertEquals(aData.toString(), rendered)
        assertEquals("", port(other).allVariables(old, store, key, "") { true })
        active = next.bind(old.chatId, old.assistantId)
        assertEquals("", oldRead()) // A -> B -> A, same IDs, new generation
        active = old
        assertFalse(oldPort.write(chat.patch().toString(), "1") { active === old })
        assertFalse(published)
        active = old
        var checks = 0
        fun valid(): Boolean {
            if (++checks == 2) active = next
            return active === old
        }
        assertTrue(runCatching { store.scopedRequest(scope, aData.toString(), ::valid) }.isFailure)
        active = old
        checks = 0
        assertTrue(runCatching {
            store.request(oldPort.chat, "chat", """{"add":"late","value":1}""", ::valid)
        }.isFailure)
        assertEquals(version, store.mutationVersion)
        assertTrue(store.flushNow())
        val disk = reopen()
        assertEquals(aData, disk.getChat(oldPort.chat))
        assertEquals(bData, disk.getChat(other.id.toString()))
        assertEquals(bData, disk.getScoped(scope))
        assertTrue(file.delete())
        assertTrue(dir.delete())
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

    private fun greetingChat(): Conversation {
        val node = a.toMessageNode()
        val primary = a.copy(pendingGreetingNode = node.id)
        return chat.copy(messageNodes = listOf(node.copy(messages = listOf(primary))))
    }

    @Test fun greetingMaterializationAndSchema() {
        val single = greetingChat()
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
        val single = greetingChat()
        val session = ConversationSession(single.id, single, this, {})
        val greetings = listOf("alternative")
        val change = single.patchMessages(single.patch(greetings = greetings), greetings)
        session.publishMessageChange(change)
        session.updateConversation(single.copy(messageNodes = single.messageNodes + second))
        assertEquals(change.conversation.messageNodes.first(), session.state.value.messageNodes.first())
        val shortened = single.messageNodes.single().copy()
        session.updateConversation(session.state.value.copy(messageNodes = listOf(shortened)))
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

    @Test fun ejsNullEmptyAndDeletedSwipeSnapshotsSurviveRoundTrips() {
        val empty = chat.apply(chat.patch(json = "{}"))
        val populated = empty.apply(empty.patch(json = """{"score":8,"removed":1}"""))
        val partial = populated.apply(populated.patch(json = """{"score":9}"""))
        val cleared = partial.apply(partial.patch(json = "{}"))
        for ((revision, state) in listOf(chat, empty, populated, partial, cleared).withIndex()) {
            val original = state.messageNodes.first().messages
            val restored = Json.decodeFromString<List<UIMessage>>(Json.encodeToString(original))
            assertEquals(revision.toLong(), restored[1].mvuRevision)
            assertNull(restored[0].mvuData)
            val imported = importConversationFromStJsonl(exportConversationToStJsonl(state))
            val snapshots = restored.map { it.mvuData }
            assertEquals(snapshots, imported.messageNodes.first().messages.map { it.mvuData })
            assertEquals(listOf(null, "{}", """{"score":8,"removed":1}""", """{"score":9}""", "{}")[revision], snapshots[1])
        }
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

    @Test fun ordinaryAssistantNeverAcquiresGreetingsOnMoveOrRestart() {
        val moved = chat.copy(messageNodes = listOf(a.toMessageNode()))
        val restored = Json.decodeFromString<Conversation>(Json.encodeToString(moved))
        assertEquals(1, restored.messageNodes.first().projectGreetings(0, listOf("wrong")).messages.size)
    }

    @Test fun deletedGreetingCannotReappearOrAcceptItsOldPatch() {
        val single = greetingChat()
        val greetings = listOf("alt")
        val old = single.patch(greetings = greetings)
        val expanded = applyTavernChatUpdates(single, """[{"message_id":0,"swipe_id":1}]""", greetings)!!
        val remaining = expanded.messageNodes.first().let { it.copy(messages = it.messages.take(1), selectIndex = 0) }
        val reloaded = Json.decodeFromString<Conversation>(Json.encodeToString(single.copy(messageNodes = listOf(remaining))))
        assertEquals(1, reloaded.messageNodes.single().projectGreetings(0, greetings).messages.size)
        assertTrue(runCatching { reloaded.patchMessages(old, greetings) }.isFailure)
    }

    @Test fun oldMetadataSnapshotCannotEraseAcceptedInsertBeforeFlush() = runBlocking {
        val session = ConversationSession(chat.id, chat, this, {})
        val detached = Json.decodeFromString<Conversation>(Json.encodeToString(chat))
        val insert = Json.parseToJsonElement("""
            {"chat":"${chat.id}", "inserts":[{"message":"new","data":{"v":1}}]}
        """).jsonObject
        val accepted = chat.patchMessages(insert, emptyList())
        session.publishMessageChange(accepted)
        assertTrue(session.messageFlush.enqueue(accepted.nodes, true))
        session.updateConversation(detached.copy(title = "stale"))
        session.messageFlush.drain({ fail(it.message) }) { pending, _ ->
            val saved = session.state.value.messageNodes.single { it.id in pending }
            assertEquals("""{"v":1}""", saved.currentMessage.mvuData)
        }
    }


    @Test fun metadataSaveAndPendingSwipeSerializeWithoutLosingEdits() = runBlocking {
        val session = ConversationSession(chat.id, chat, this, {})
        val saving = CompletableDeferred<Unit>()
        val release = CompletableDeferred<Unit>()
        val oldSave = launch {
            val detached = Json.decodeFromString<Conversation>(Json.encodeToString(chat))
            session.saveMutex.withLock {
                saving.complete(Unit)
                release.await()
                session.publishSavedConversation(detached.copy(title = "old"), false)
            }
        }
        saving.await()
        val patch = chat.patch()
        val entry = patch.getValue("patches").jsonArray.single().jsonObject
        val edits = Json.parseToJsonElement("""{"swipes":["a","b","c"],"swipe_id":2}""")
        val extra = Json.parseToJsonElement("""{"2":{"new":3}}""")
        val withNew = JsonObject(entry + mapOf("edits" to edits, "newVariables" to extra))
        val change = chat.patchMessages(JsonObject(patch + ("patches" to JsonArray(listOf(withNew)))), emptyList())
        session.publishMessageChange(change)
        session.messageFlush.enqueue(change.nodes, true)
        release.complete(Unit)
        oldSave.join()
        session.updateMetadata({ it.copy(chatSuggestions = listOf("ok"), title = "latest") }) {
            assertEquals("latest", it.title)
        }
        session.messageFlush.drain({ fail(it.message) }) { _, content ->
            assertTrue(content)
            session.saveMutex.withLock {
                assertEquals(change.conversation.messageNodes, session.state.value.messageNodes)
                assertEquals("""{"new":3}""", session.state.value.currentMessages.first().mvuData)
            }
        }
        val before = session.state.value
        session.publishSavedConversation(before.copy(messageNodes = listOf(second)), true)
        session.publishSavedConversation(before, false)
        assertEquals(listOf(second), session.state.value.messageNodes)
    }

    @Test fun streamFollowsShiftedNodeAndNeverRestoresDeletedBranch() {
        val targets = GenerationMessageTargets(chat)
        val extra = UIMessage.user("inserted").toMessageNode()
        val moved = chat.apply(chat.patch()).let { it.copy(messageNodes = listOf(extra) + it.messageNodes) }
        val streamed = UIMessage.assistant("stream").copy(id = b.id)
        val next = targets.merge(moved, listOf(streamed, second.currentMessage))
        assertEquals(extra, next.messageNodes.first())
        assertEquals("stream", next.messageNodes[1].currentMessage.toText())
        assertEquals("""{"score":7}""", next.messageNodes[1].currentMessage.mvuData)
        val gone = next.copy(messageNodes = listOf(extra, first.copy(messages = listOf(a), selectIndex = 0), second))
        assertEquals(gone, targets.merge(gone, listOf(streamed)))
        val regenerated = UIMessage.assistant("new")
        val added = targets.merge(gone, listOf(regenerated))
        assertEquals(regenerated.id, added.messageNodes[1].currentMessage.id)
        assertEquals(gone, targets.merge(gone, listOf(regenerated)))
        val deleted = gone.copy(messageNodes = listOf(extra, second))
        assertEquals(deleted, targets.merge(deleted, listOf(regenerated)))
    }

    private fun Conversation.deletion(floor: Int): JsonObject {
        val stamp = patch(floor, messageNodes[floor].selectIndex)
        val row = stamp.getValue("patches").jsonArray.single().jsonObject
        val clean = JsonObject(row + ("changes" to JsonArray(emptyList())))
        return JsonObject(stamp + mapOf("delete" to JsonPrimitive(true), "patches" to JsonArray(listOf(clean))))
    }

    @Test fun deleteUsesOriginalOwnerAndRemainsDirtyUntilSuccessfulFlush() = runBlocking {
        val request = chat.deletion(0)
        val moved = chat.copy(messageNodes = listOf(second, first))
        moved.reject(request)
        chat.copy(id = Uuid.random()).reject(request)
        chat.copy(messageNodes = listOf(first.copy(selectIndex = 0))).reject(request)
        val session = ConversationSession(chat.id, chat, this, {})
        val change = chat.patchMessages(request, emptyList())
        session.publishMessageChange(change)
        assertEquals(setOf(first.id), session.pendingDeletes)
        session.messageFlush.enqueue(change.nodes, change.content)
        session.updateConversation(chat)
        session.messageFlush.drain({ fail(it.message) }) { ids, content ->
            assertTrue(content)
            assertEquals(setOf(first.id), ids.intersect(session.pendingDeletes))
            assertEquals(listOf(second), session.state.value.messageNodes)
        }
        val next = session.state.value
        assertTrue(next.apply(next.deletion(0)).messageNodes.isEmpty())
    }

    @Test fun wholePageDeletionRetainsUnselectedDataAndRejectsRepeatedRequest() {
        val saved = chat.apply(chat.patch(swipe = 0))
        val request = saved.deletion(0)
        val result = saved.patchMessages(request, emptyList(), deleteSelectedOnly = true)
        assertTrue(result.deleted.isEmpty())
        assertEquals(listOf(a.id), result.conversation.messageNodes.first().messages.map { it.id })
        assertEquals("""{"score":7}""", result.conversation.currentMessages.first().mvuData)
        result.conversation.reject(request)
    }

    @Test fun negativeStampIsRejectedAfterAppendEvenIfOldNodeStillExists() {
        val stamp = chat.patch(1, 0)
        val row = stamp.getValue("patches").jsonArray.single().jsonObject
        val relative = JsonObject(row + ("relative" to JsonPrimitive(-1)))
        val request = JsonObject(stamp + ("patches" to JsonArray(listOf(relative))))
        assertEquals(1L, chat.apply(request).currentMessages.last().mvuRevision)
        chat.copy(messageNodes = chat.messageNodes + a.toMessageNode()).reject(request)
    }

    @Test fun deletingGreetingFloorDoesNotTurnNextAssistantIntoGreeting() {
        val primary = greetingChat()
        val ordinary = UIMessage.assistant("later").toMessageNode()
        val conversation = primary.copy(messageNodes = primary.messageNodes + ordinary)
        val next = conversation.apply(conversation.deletion(0))
        assertEquals(ordinary, next.messageNodes.single().projectGreetings(0, listOf("alt")))
    }

    @Test fun panelReadsOnlyCountOrTargetIdentifiers() {
        val count = Json.parseToJsonElement(chat.messageRows(null, """{"count":true}""", 1)).jsonObject
        assertEquals(JsonPrimitive(1), count["count"])
        assertEquals(JsonPrimitive(second.id.toString()), count["last"])
        val result = chat.messageRows(null, """{"identities":true,"range":[0]}""", 1)
        val row = Json.parseToJsonElement(result).jsonObject.getValue("rows").jsonArray.single().jsonObject
        assertEquals(setOf("message_id","id","swipe_id","swipe_ids"), row.keys)
        assertEquals(JsonPrimitive(1), row["message_id"])
        assertEquals(JsonPrimitive(second.id.toString()), row["id"])
    }

    @Test fun serializedAbsenceAndExplicitClearRemainDistinct() {
        val cleared = chat.apply(chat.patch(json = "{}"))
        val restored = Json.decodeFromString<Conversation>(Json.encodeToString(cleared))
        val row = Json.parseToJsonElement(restored.messageRows(null, """{"range":0}"""))
            .jsonObject.getValue("rows").jsonArray.single().jsonObject
        assertEquals("[false,true]", row["variables_present"].toString())
        assertEquals("[{},{}]", row["variables"].toString())
    }

    @Test fun staleNativePublicationReportsConflictAfterBridgeInsert() = runBlocking {
        val session = ConversationSession(chat.id, chat, this, {})
        val preparing = CompletableDeferred<Unit>()
        val inserted = CompletableDeferred<Unit>()
        val edit = launch {
            val stale = session.state.value.upsertMessage(first.id, UIMessage.assistant("edit"))
            preparing.complete(Unit)
            inserted.await()
            assertFalse(session.publishSavedConversation(stale, true))
        }
        preparing.await()
        val change = chat.patchMessages(Json.parseToJsonElement("""
            {"chat":"${chat.id}", "inserts":[{"message":"new","data":{"v":1}}]}
        """).jsonObject, emptyList())
        session.publishMessageChange(change)
        inserted.complete(Unit)
        edit.join()
        assertEquals(change.conversation.messageNodes, session.state.value.messageNodes)
    }

    private fun Conversation.content(edits: String, expected: String = "{}"): JsonObject {
        val stamp = deletion(0)
        val row = stamp.getValue("patches").jsonArray.single().jsonObject
        val update = JsonObject(row + mapOf(
            "edits" to Json.parseToJsonElement(edits),
            "expected" to Json.parseToJsonElement(expected),
        ))
        return JsonObject((stamp - "delete") + ("patches" to JsonArray(listOf(update))))
    }

    @Test fun rawContentChecksOriginalFieldsEvenWithoutRefresh() {
        val text = chat.content("""{"mes":"mine"}""", """{"mes":"b"}""")
        val swipes = chat.content("""{"swipes":["one","two"]}""", """{"swipes":["a","b"]}""")
        val rename = chat.content("""{"name":"new"}""", """{"name":null}""")
        val hide = chat.content("""{"is_system":true}""", """{"is_system":false}""")
        val remote = chat.apply(chat.content("""{"mes":"remote"}"""))
        remote.reject(text)
        remote.reject(swipes)
        remote.apply(rename).reject(rename)
        remote.apply(hide).reject(hide)
        assertEquals("mine", chat.apply(hide).apply(text).currentMessages.first().toText())
        chat.apply(chat.content("""{"swipe_id":0}""")).reject(text)
        chat.apply(chat.content("""{"swipes":["a","b","c"]}""")).reject(text)
    }

    @Test fun editAfterSuspensionKeepsBridgeInsertionAndVariables() = runBlocking {
        val session = ConversationSession(chat.id, chat, this, {})
        val preparing = CompletableDeferred<Unit>()
        val resume = CompletableDeferred<Unit>()
        val edit = launch {
            val base = session.state.value
            val target = base.messageNodes.first()
            preparing.complete(Unit)
            resume.await()
            session.saveMutex.withLock {
                assertTrue(session.publishSavedConversation(base, true) {
                    it.editBranch(target.id, target.currentMessage, UIMessage.assistant("edited").parts)
                })
            }
        }
        preparing.await()
        val insertion = Json.parseToJsonElement("""
            {"chat":"${chat.id}","before":"${first.id}","inserts":[{"message":"new","data":{"v":1}}]}
        """).jsonObject
        session.publishMessageChange(chat.patchMessages(insertion, emptyList()))
        val now = session.state.value
        session.publishMessageChange(now.patchMessages(now.patch(1), emptyList()))
        resume.complete(Unit)
        edit.join()
        val saved = session.state.value
        assertEquals("""{"v":1}""", saved.currentMessages[0].mvuData)
        assertEquals("edited", saved.currentMessages[1].toText())
        assertEquals("""{"score":7}""", saved.messageNodes[1].messages[1].mvuData)
        assertEquals(second, saved.messageNodes.last())
    }

    @Test fun selectionAndDeletionResolveBranchIdsAfterBridgeChanges() = runBlocking {
        val session = ConversationSession(chat.id, chat, this, {})
        val add = chat.content("""{"swipes":["a","b","c"],"swipe_id":2}""")
        session.publishMessageChange(chat.patchMessages(add, emptyList()))
        val third = session.state.value.currentMessages.first()
        assertTrue(session.publishSavedConversation(chat, true) {
            it.deleteBranches(mapOf(first.id to setOf(a.id)))
        })
        assertEquals(third.id, session.state.value.currentMessages.first().id)
        assertTrue(session.publishSavedConversation(chat, true) { it.selectBranch(first.id, b.id) })
        assertEquals(b.id, session.state.value.currentMessages.first().id)
        assertEquals(0, session.state.value.messageNodes.first().selectIndex)
        val current = session.state.value
        session.publishMessageChange(current.patchMessages(current.deletion(0), emptyList(), deleteSelectedOnly = true))
        assertThrows(IllegalStateException::class.java) {
            session.publishSavedConversation(chat, true) { it.selectBranch(first.id, b.id) }
        }
        assertEquals(third.id, session.state.value.currentMessages.first().id)
    }

    @Test fun staleSnapshotsAndInvalidLocalIntentsNeverReviveDeletedMessages() = runBlocking {
        val session = ConversationSession(chat.id, chat, this, {})
        session.publishMessageChange(chat.patchMessages(chat.deletion(0), emptyList()))
        assertFalse(session.publishSavedConversation(chat, false))
        assertThrows(IllegalStateException::class.java) {
            session.publishSavedConversation(chat, true) { it.editBranch(first.id, b, a.parts) }
        }
        assertThrows(IllegalStateException::class.java) {
            session.publishSavedConversation(chat, true) {
                it.deleteBranches(mapOf(first.id to setOf(b.id), second.id to setOf(second.currentMessage.id)))
            }
        }
        assertTrue(session.publishSavedConversation(chat, false) { it })
        assertEquals(listOf(second), session.state.value.messageNodes)
    }

    @Test fun concurrentTextChangeRefusesStaleNativeEdit() = runBlocking {
        val session = ConversationSession(chat.id, chat, this, {})
        session.publishMessageChange(chat.patchMessages(chat.content("""{"mes":"remote"}"""), emptyList()))
        assertThrows(IllegalStateException::class.java) {
            session.publishSavedConversation(chat, true) { it.editBranch(first.id, b, a.parts) }
        }
        assertEquals("remote", session.state.value.currentMessages.first().toText())
    }
}
