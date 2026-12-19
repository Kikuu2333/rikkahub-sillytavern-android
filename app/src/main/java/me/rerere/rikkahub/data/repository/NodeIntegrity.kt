package me.rerere.rikkahub.data.repository

import kotlinx.coroutines.CancellationException
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.jsonObject
import me.rerere.ai.ui.UIMessage
import me.rerere.rikkahub.data.model.Conversation
import me.rerere.rikkahub.data.model.MessageNode
import me.rerere.rikkahub.utils.JsonInstant
import me.rerere.rikkahub.utils.replaceLoneSurrogates
import me.rerere.rikkahub.utils.splitSqliteMergedSurrogates
import kotlin.uuid.Uuid

// No partial Conversation escapes the reader. Keep diagnostics free of message bodies.
internal class IncompleteHistory(val chat: String, val position: Int, val node: String?) :
    IllegalStateException(
        "无法确认会话完整性" + (if (position >= 0) "（第 ${position + 1} 个节点）" else "") +
            "。已阻止覆盖。请先保留原始备份，再尝试重新打开会话或恢复完整备份。"
    )

internal inline fun <T> checkedHistory(chat: String, index: Int, node: String?, block: () -> T): T =
    try {
        block()
    } catch (e: CancellationException) {
        throw e
    } catch (e: IncompleteHistory) {
        throw e
    } catch (_: Exception) {
        throw IncompleteHistory(chat, index, node)
    }

internal fun encodeBranches(messages: List<UIMessage>): String =
    JsonInstant.encodeToString(messages).replaceLoneSurrogates()

// Decode the whole array. The tolerant foreign preview decoder can drop individual swipes.
// Check the wire identity before deserialization (UIMessage.id defaults to a random UUID).
private fun decodeBranches(encoded: String): List<UIMessage> {
    val array = try {
        JsonInstant.parseToJsonElement(encoded)
    } catch (invalid: kotlinx.serialization.SerializationException) {
        val repaired = encoded.splitSqliteMergedSurrogates()
        // Several possible splits could also include a legitimate supplementary character.
        if (repaired == encoded || encoded.indices.count { encoded[it] != repaired[it] } != 2) throw invalid
        JsonInstant.parseToJsonElement(repaired)
    } as JsonArray
    return array.map { item ->
        require("id" in item.jsonObject)
        JsonInstant.decodeFromJsonElement(UIMessage.serializer(), item)
    }
}

internal class NodeSequence(private val chat: String) {
    private val nodes = hashSetOf<Uuid>()
    private val messages = hashSetOf<Uuid>()
    var position = 0
        private set

    fun accept(node: MessageNode) = checkedHistory(chat, position, node.id.toString()) {
        require(nodes.add(node.id) && node.selectIndex in node.messages.indices)
        node.messages.forEach { require(messages.add(it.id)) }
        position++
    }

    fun read(id: String, index: Int, data: String, selected: Int): MessageNode =
        checkedHistory(chat, position, id) {
            require(index == position)
            val node = MessageNode(Uuid.parse(id), decodeBranches(data), selected)
            accept(node)
            node
        }

    fun finish(count: Int) {
        if (position != count) throw IncompleteHistory(chat, position, null)
    }
}

// Normalize only at a save boundary, never on every streaming chunk.
internal fun Conversation.normalizeBranches(changed: Set<Uuid>? = null): Conversation {
    var result: MutableList<MessageNode>? = null
    messageNodes.forEachIndexed { index, node ->
        if (changed != null && node.id !in changed) return@forEachIndexed
        val raw = JsonInstant.encodeToString(node.messages)
        val safe = raw.replaceLoneSurrogates()
        if (safe !== raw) {
            val normalized = decodeBranches(safe).mapIndexed { i, message ->
                message.copy(isSynthetic = node.messages[i].isSynthetic)
            }
            val list = result ?: messageNodes.toMutableList().also { result = it }
            list[index] = node.copy(messages = normalized)
        }
    }
    return result?.let { copy(messageNodes = it) } ?: this
}
