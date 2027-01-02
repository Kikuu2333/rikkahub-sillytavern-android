package me.rerere.rikkahub.data.st.runtime

import kotlinx.coroutines.withTimeoutOrNull
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import me.rerere.ai.core.MessageRole
import me.rerere.ai.ui.UIMessage
import me.rerere.ai.ui.UIMessagePart
import me.rerere.rikkahub.data.ai.VariableUpdateFilter
import me.rerere.rikkahub.data.datastore.Settings
import me.rerere.rikkahub.data.datastore.getAssistantById
import me.rerere.rikkahub.data.model.Conversation
import me.rerere.rikkahub.data.model.MessageNode
import me.rerere.rikkahub.data.model.toMessageNode
import me.rerere.rikkahub.service.ConversationSession
import java.util.UUID
import kotlin.uuid.Uuid

internal fun String?.messageVariables(): JsonObject =
    this?.let { runCatching { Json.parseToJsonElement(it) as? JsonObject }.getOrNull() } ?: JsonObject(emptyMap())

// Projection and materialization must use exactly the same IDs, including repeated greeting text.
internal fun MessageNode.projectGreetings(index: Int, greetings: List<String>): MessageNode {
    if (index != 0 || messages.size != 1 || role != MessageRole.ASSISTANT || greetings.isEmpty()) return this
    val first = messages.single()
    if (first.pendingGreetingNode != id) return this
    val materialized = first.copy(pendingGreetingNode = null)
    val occurrences = mutableMapOf<String, Int>()
    val alternatives = greetings.filter(String::isNotBlank).map { text ->
        val occurrence = occurrences.getOrDefault(text, 0)
        occurrences[text] = occurrence + 1
        val key = "$id/${first.id}/$occurrence/$text"
        materialized.copy(
            id = Uuid.parse(UUID.nameUUIDFromBytes(key.toByteArray()).toString()),
            parts = listOf(UIMessagePart.Text(text)),
            mvuData = null,
            mvuRevision = 0,
        )
    }
    return copy(messages = listOf(materialized) + alternatives)
}

private val rangePattern = Regex("""(-?\d+)\s*-\s*(-?\d+)""")

private fun List<MessageNode>.ownerIndex(key: String): Int {
    val nodeOrMessage = Uuid.parse(key.substringBefore('#'))
    val selected = if ('#' in key) Uuid.parse(key.substringAfter('#')) else null
    return indexOfFirst {
        if (selected != null) it.id == nodeOrMessage && it.currentMessage.id == selected
        else it.id == nodeOrMessage || it.currentMessage.id == nodeOrMessage
    }
}

/** Resolve presentation indices on a single immutable snapshot, including the whole-page hidden prefix. */
internal fun Conversation.messageRows(settings: Settings?, request: String, offset: Int = 0): String {
    val query = Json.parseToJsonElement(request).jsonObject
    val size = messageNodes.size - offset
    // Read only the selected branch of each visible node, up to the bound
    // panel. A pending greeting's only materialized branch is its primary.
    query["variablesThrough"]?.let { through ->
        val history = linkedMapOf<String, JsonElement>()
        if (through != JsonNull) {
            val end = messageNodes.ownerIndex(through.jsonPrimitive.content)
            require(end in offset until messageNodes.size)
            for (i in offset..end) {
                history.putAll(messageNodes[i].currentMessage.mvuData.messageVariables())
            }
        }
        return """{"chat":"$id","assistant":"$assistantId","history":${JsonObject(history)}}"""
    }
    query["renderedPanel"]?.let { key ->
        val index = messageNodes.ownerIndex(key.jsonPrimitive.content)
        require(index in offset until messageNodes.size)
        val node = messageNodes[index]
        val selected = node.messages[node.selectIndex]
        require(selected.role == MessageRole.USER || selected.role == MessageRole.ASSISTANT)
        // The main document also checks this live floor against its own projection.
        return kotlinx.serialization.json.buildJsonObject {
            put("chat", JsonPrimitive(id.toString()))
            put("floor", JsonPrimitive(index))
            put("node", JsonPrimitive(node.id.toString()))
            put("branch", JsonPrimitive(selected.id.toString()))
            put("text", JsonPrimitive(selected.toText()))
            put("swipe", JsonPrimitive(node.selectIndex))
            put("name", JsonPrimitive(if (selected.role == MessageRole.USER) "user_message_rendered" else "character_message_rendered"))
        }.toString()
    }
    if ("count" in query) {
        val last = messageNodes.lastOrNull()?.takeIf { size > 0 }
        return """{"chat":"$id","offset":$offset,"count":$size,"last":"${last?.id ?: ""}","rows":[]}"""
    }
    fun index(value: Int) = if (value < 0) size + value else value
    fun resolve(range: JsonElement): List<Int> {
        if (range is JsonArray) return range.flatMap(::resolve).distinct().sorted()
        val text = range.jsonPrimitive.content.trim().replace("{{lastMessageId}}", (size - 1).toString(), true)
        if (size <= 0) return emptyList()
        if (text == "all" || text.isEmpty()) return (0 until size).toList()
        text.toIntOrNull()?.let {
            val resolved = index(it)
            if ("identities" in query) require(resolved in 0 until size)
            return listOf(resolved)
        }
        val match = rangePattern.matchEntire(text) ?: return emptyList()
        val from = index(match.groupValues[1].toInt())
        val to = index(match.groupValues[2].toInt())
        if ("identities" in query) require(from in 0 until size && to in 0 until size)
        val start = from.coerceIn(0, size - 1)
        val end = to.coerceIn(0, size - 1)
        return (minOf(start, end)..maxOf(start, end)).toList()
    }
    val self = query["self"]?.jsonPrimitive?.content
    val indices = when {
        self != null -> listOf(messageNodes.ownerIndex(self) - offset)
        "latest" in query -> listOf(messageNodes.indexOfLast { !it.currentMessage.isHidden } - offset)
        else -> resolve(query.getValue("range"))
    }.filter { it in 0 until size }.map { it + offset }
    val rows = if ("identities" in query) {
        val greetings = settings?.getAssistantById(assistantId)?.tavernData?.alternateGreetings.orEmpty()
        JsonArray(indices.map { index ->
            val node = messageNodes[index].projectGreetings(index, greetings)
            JsonObject(mapOf(
                "id" to JsonPrimitive(node.id.toString()),
                "message_id" to JsonPrimitive(index),
                "swipe_id" to JsonPrimitive(node.selectIndex),
                "swipe_ids" to JsonArray(node.messages.map { JsonPrimitive(it.id.toString()) }),
            ))
        }).toString()
    } else buildTavernChatJson(this, settings, indices)
    return """{"chat":"$id","offset":$offset,"rows":$rows}"""
}

internal data class MessageChange(
    val conversation: Conversation,
    val nodes: Set<Uuid>,
    val content: Boolean,
    val deleted: Set<Uuid> = emptySet(),
)

/** Identity from the generation input, never a live "latest" selector. */
internal class EjsSnapshot(private val chat: String, private val index: Int, node: MessageNode) {
    private val nodeId = node.id
    private val swipe = node.selectIndex
    private val message = node.currentMessage.id
    private val revision = node.currentMessage.mvuRevision
    private val missing = node.currentMessage.mvuData == null

    private fun target(live: Conversation): UIMessage {
        val row = live.messageNodes.getOrNull(index)
        check(live.id.toString() == chat && row != null && row.id == nodeId &&
            row.selectIndex == swipe && row.messages.getOrNull(swipe)?.id == message
        ) { "EJS 目标楼层或 Swipe 已变化，请重新生成" }
        return row.currentMessage
    }

    // Called by commitMessageData under the session monitor. Re-read both the
    // winner and the inheritance source here, never install a speculative copy.
    private fun initialize(live: Conversation): MessageChange {
        val current = target(live)
        if (current.mvuData != null) return MessageChange(live, emptySet(), false)
        check(missing && current.mvuRevision == revision && revision < Long.MAX_VALUE) {
            "EJS 消息变量版本冲突，请重新生成"
        }
        val data = (index - 1 downTo 0).firstNotNullOfOrNull { floor ->
            live.messageNodes[floor].currentMessage.mvuData?.let { raw ->
                runCatching { Json.parseToJsonElement(raw) as? JsonObject }.getOrNull()
            }
        } ?: JsonObject(emptyMap())
        val nodes = live.messageNodes.toMutableList()
        val row = nodes[index]
        val branches = row.messages.toMutableList()
        branches[swipe] = current.withMessageVariables(data)
        nodes[index] = row.copy(messages = branches)
        return MessageChange(live.copy(messageNodes = nodes), setOf(nodeId), false)
    }

    suspend fun resolve(
        session: ConversationSession,
        epoch: Long,
        valid: () -> Boolean,
        commit: (transform: (Conversation) -> MessageChange) -> Boolean,
    ): String {
        fun live(): Conversation {
            val value = session.state.value
            check(valid() && session.contentTrusted && !session.rescuing && value.historyOwner == session.id &&
                value.rescueEpoch == epoch && value.id == session.id
            ) { "EJS 消息快照所属会话已失效" }
            return value
        }
        if (missing) {
            check(commit { before ->
                check(live() === before) { "EJS 会话已变化" }
                initialize(before)
            }) { "EJS 消息快照提交被拒绝" }
        }
        check(withTimeoutOrNull(10_000) { session.messageFlush.awaitSaved(nodeId) } != null) {
            "EJS 消息快照保存超时"
        }
        return synchronized(session) {
            val current = target(live())
            check(!session.messageFlush.busy(nodeId)) { "EJS 消息快照正在更新，请重新生成" }
            checkNotNull(current.mvuData) { "EJS 消息快照未保存" }
        }
    }
}

private fun UIMessage.withMessageVariables(data: JsonObject) =
    copy(mvuData = data.toString(), mvuRevision = mvuRevision + 1)

/** Validate the entire batch before publishing any changes. Never trust a floor or swipe ordinal alone. */
internal fun Conversation.patchMessages(
    payload: JsonObject,
    greetings: List<String>,
    deleteSelectedOnly: Boolean = false,
): MessageChange {
    require(payload["chat"]?.jsonPrimitive?.content == id.toString())
    payload["owner"]?.jsonPrimitive?.content?.let { key ->
        require(messageNodes.ownerIndex(key) >= 0)
    }
    val nodes = messageNodes.toMutableList()
    // Synchronous publication before a following /trigger. Anchor insertion to a stable node.
    payload["inserts"]?.let { items ->
        val before = payload["before"]?.jsonPrimitive?.content
        val index = if (before == null) nodes.size else nodes.indexOfFirst { it.id.toString() == before }
        require(index >= 0)
        val additions = parseRuntimeChatInserts(items.toString()).map { item ->
            UIMessage(
                role = item.role,
                parts = listOf(UIMessagePart.Text(item.message)),
                name = item.name,
                mvuData = item.data?.toString(),
            ).toMessageNode()
        }
        require(additions.isNotEmpty())
        nodes.addAll(index, additions)
        return MessageChange(copy(messageNodes = nodes), additions.map { it.id }.toSet(), true)
    }
    val patches = payload.getValue("patches").jsonArray
    val changed = mutableSetOf<Uuid>()
    val content = mutableListOf<JsonElement>()
    val additions = mutableMapOf<Int, JsonObject>()
    for (item in patches) {
        val patch = item.jsonObject
        val index = patch.getValue("message_id").jsonPrimitive.intOrNull ?: error("Invalid floor")
        patch["relative"]?.jsonPrimitive?.intOrNull?.let { require(it < 0 && index == nodes.size + it) }
        val original = nodes[index]
        require(original.id.toString() == patch.getValue("node").jsonPrimitive.content)
        val node = original.projectGreetings(index, greetings)
        require(node.selectIndex == patch.getValue("selected").jsonPrimitive.intOrNull)
        require(node.messages.map { it.id.toString() } == patch.getValue("ids").jsonArray.map { it.jsonPrimitive.content })
        // Raw ST saves may arrive before the next refresh. Compare only the
        // fields being overwritten, independently of the variable revision.
        patch["expected"]?.jsonObject?.let { base ->
            val selected = node.currentMessage
            base["revision"]?.let { require(it == JsonPrimitive(selected.mvuRevision.toString())) }
            base["mes"]?.let { require(it == JsonPrimitive(selected.toText())) }
            // The same visible text may have different underlying part layouts.
            base["editSuffix"]?.let { require(it == JsonPrimitive(selected.tavernEditSuffix())) }
            base["swipes"]?.let { require(it == JsonArray(node.messages.map { m -> JsonPrimitive(m.toText()) })) }
            base["name"]?.let { require(it == JsonPrimitive(selected.name)) }
            base["is_system"]?.let { require(it == JsonPrimitive(selected.isHidden)) }
        }
        val edits = patch["edits"]?.jsonObject
        val target = edits?.get("swipe_id")?.jsonPrimitive?.intOrNull ?: node.selectIndex
        val length = (edits?.get("swipes") as? JsonArray)?.size ?: node.messages.size
        require(target in 0 until length)
        patch["newVariables"]?.jsonObject?.let { extra ->
            require(length > node.messages.size)
            require(extra.keys.all { it.toInt() in node.messages.size until length })
            additions[index] = extra
        }
        val changes = patch.getValue("changes").jsonArray
        if (changes.isNotEmpty()) {
            val messages = node.messages.toMutableList()
            for (element in changes) {
                val change = element.jsonObject
                val position = messages.indexOfFirst { it.id.toString() == change.getValue("id").jsonPrimitive.content }
                require(position in 0 until length)
                val message = messages[position]
                require(message.mvuRevision.toString() == change.getValue("revision").jsonPrimitive.content)
                messages[position] = message.withMessageVariables(change.getValue("value").jsonObject)
            }
            nodes[index] = node.copy(messages = messages)
            if (nodes[index] != original) changed += original.id
        }
        if (!edits.isNullOrEmpty()) {
            content += JsonObject(edits + ("message_id" to JsonPrimitive(index)))
            changed += original.id
        }
    }
    // Rotate the nodes themselves. Copying text/data into a neighbour loses branch identity.
    payload["rotate"]?.let { element ->
        val distance = element.jsonPrimitive.intOrNull ?: error("Invalid rotation")
        require(distance in 1 until patches.size)
        val from = patches.first().jsonObject.getValue("message_id").jsonPrimitive.intOrNull!!
        patches.forEachIndexed { i, patch ->
            require(patch.jsonObject.getValue("message_id").jsonPrimitive.intOrNull == from + i)
            changed += nodes[from + i].id
        }
        java.util.Collections.rotate(nodes.subList(from, from + patches.size), -distance)
        return MessageChange(copy(messageNodes = nodes), changed, true)
    }
    if (payload["delete"] == JsonPrimitive(true)) {
        require(content.isEmpty() && changed.isEmpty() && patches.isNotEmpty())
        val targets = patches.mapTo(mutableSetOf()) { it.jsonObject.getValue("message_id").jsonPrimitive.content.toInt() }
        val removed = mutableSetOf<Uuid>()
        val remaining = nodes.mapIndexedNotNull { index, node ->
            if (index !in targets) return@mapIndexedNotNull node
            changed += node.id
            if (deleteSelectedOnly && node.messages.size > 1) {
                // Whole-page cards historically delete just the visible UIMessage.
                val keep = node.messages.filterIndexed { i, _ -> i != node.selectIndex }
                node.copy(messages = keep, selectIndex = node.selectIndex.coerceAtMost(keep.lastIndex))
            } else {
                removed += node.id
                null
            }
        }
        return MessageChange(copy(messageNodes = remaining, speakerMap = speakerMap - removed), changed, true, removed)
    }
    val updated = copy(messageNodes = nodes)
    val result = if (content.isEmpty()) updated else {
        applyTavernChatUpdates(updated, JsonArray(content).toString(), greetings) ?: updated
    }
    if (additions.isEmpty()) return MessageChange(result, changed, content.isNotEmpty())
    // Only branches created by this very patch can be initialized without an old UUID.
    val initialized = result.messageNodes.toMutableList()
    for ((index, extra) in additions) {
        val node = initialized[index]
        initialized[index] = node.copy(messages = node.messages.mapIndexed { i, message ->
            val value = extra[i.toString()] ?: return@mapIndexed message
            message.copy(mvuData = value.jsonObject.toString(), mvuRevision = 1)
        })
    }
    return MessageChange(result.copy(messageNodes = initialized), changed, true)
}

// Generation and native edits may publish a pre-commit snapshot. Preserve only newer
// variables on surviving UUID pairs; never restore a deleted message or change selection.
internal fun Conversation.preserveMessageData(latest: Conversation, touched: MutableMap<Uuid, Int>): Conversation {
    if (touched.isEmpty() || messageNodes === latest.messageNodes) return this
    var result: MutableList<MessageNode>? = null
    val entries = touched.entries.iterator()
    while (entries.hasNext()) {
        val entry = entries.next()
        val id = entry.key
        val hint = entry.value
        val index = if (messageNodes.getOrNull(hint)?.id == id) hint else messageNodes.indexOfFirst { it.id == id }
        if (index < 0) {
            entries.remove()
            continue
        }
        entry.setValue(index)
        val node = messageNodes[index]
        val prior = latest.messageNodes.getOrNull(hint)?.takeIf { it.id == id }
            ?: latest.messageNodes.firstOrNull { it.id == id } ?: continue
        if (prior === node || prior.messages === node.messages) continue
        val messages = node.messages.map { message ->
            val old = prior.messages.firstOrNull { it.id == message.id }
            if (old == null || old.mvuRevision <= message.mvuRevision) message
            else message.copy(mvuData = old.mvuData, mvuRevision = old.mvuRevision)
        }
        if (messages != node.messages) {
            val list = result ?: messageNodes.toMutableList().also { result = it }
            list[index] = node.copy(messages = messages)
        }
    }
    return result?.let { copy(messageNodes = it) } ?: this
}

/** Each call is scoped to a page/renderer. The final guard runs inside the session lock. */
class TavernMessagePort internal constructor(
    internal val chat: String,
    private val read: (String) -> String,
    internal val variableFilter: VariableUpdateFilter?,
    private val commit: (JsonObject, () -> Boolean) -> Boolean,
) {
    internal constructor(
        chat: String, read: (String) -> String, commit: (JsonObject, () -> Boolean) -> Boolean,
    ) : this(chat, read, null, commit)

    // One immutable conversation projection, one store snapshot, no write
    // stamps. The document and port must still belong to the original binding.
    internal fun allVariables(
        binding: RuntimeBinding,
        store: VariableStorage,
        panelKey: String?,
        script: String,
        valid: () -> Boolean,
    ): String = runCatching {
        check(binding.chatId == chat && valid())
        val owner = panelKey?.split('#')?.take(2)?.joinToString("#")
        val query = JsonObject(mapOf("variablesThrough" to JsonPrimitive(owner)))
        val snapshot = Json.parseToJsonElement(read(query.toString())).jsonObject
        check(snapshot["chat"] == JsonPrimitive(chat))
        val assistant = binding.assistantId?.takeIf { it.isNotBlank() && it != "default" && it != "0" }
        if (assistant != null) check(snapshot["assistant"] == JsonPrimitive(assistant))
        val scriptId = script.takeIf { owner == null && it.isNotBlank() && it.trim() != "default" }
        val result = store.aggregate(chat, assistant, scriptId, snapshot.getValue("history").jsonObject).toString()
        check(valid())
        result
    }.getOrDefault("")

    internal fun renderedRow(key: String): JsonObject? = runCatching {
        val parts = key.split('#')
        require(parts.size >= 2 && parts[0].isNotBlank() && parts[1].isNotBlank())
        val query = JsonObject(mapOf("renderedPanel" to JsonPrimitive(parts.take(2).joinToString("#"))))
        val row = Json.parseToJsonElement(read(query.toString())).jsonObject
        require(row["chat"] == JsonPrimitive(chat) && row["node"] == JsonPrimitive(parts[0]) &&
            row["branch"] == JsonPrimitive(parts[1]))
        row
    }.getOrNull()

    internal fun rows(request: String, token: String): String = runCatching {
        """{"token":"$token","snapshot":${read(request)}}"""
    }.getOrDefault("null")

    internal fun write(request: String, token: String, valid: () -> Boolean): Boolean = runCatching {
        val payload = Json.parseToJsonElement(request).jsonObject
        payload["token"]?.jsonPrimitive?.content == token &&
            payload["chat"]?.jsonPrimitive?.content == chat && commit(payload, valid)
    }.getOrDefault(false)
}
