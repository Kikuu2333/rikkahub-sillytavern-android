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

    fun containsMessage(id: Uuid) = id in messages

    // Reused evidence must still participate in this transaction's global uniqueness checks.
    fun acceptProof(row: RowProof) {
        require(nodes.add(row.id) && row.selected in row.branches.indices)
        row.branches.forEach { require(messages.add(it)) }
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

// CAST AS BLOB preserves the SQLite bytes before Cursor.getString can replace malformed UTF-8.
class HistoryRow(
    val id: String,
    val owner: String,
    val position: Long,
    val selected: Long,
    val payload: ByteArray,
    val validTypes: Int,
)

internal class RowProof(
    val rawId: String,
    val id: Uuid,
    val selected: Int,
    val digest: ByteArray,
    val branches: List<Uuid>,
    val greeting: Boolean,
)

internal data class ScanStats(val rows: Int, val bytes: Long, val hits: Int, val changed: Int) {
    val decoded get() = rows - hits
}

internal class StaleHistory : IllegalStateException("会话已被其他操作更新，已阻止覆盖。请重新打开会话后重试。")

// Optimistic comparison token, never an authorization to skip validation. The sequence is
// ordered and each tuple is unambiguous (ASCII UUID, separator, selection, separator, 32 bytes).
internal class HistoryStamp {
    private val hash = java.security.MessageDigest.getInstance("SHA-256")
    private val payload = java.security.MessageDigest.getInstance("SHA-256")

    fun add(id: String, selection: Int, digest: ByteArray) {
        hash.update("$id:$selection:".toByteArray(Charsets.UTF_8))
        hash.update(digest)
    }

    fun add(id: String, selection: Int, encoded: String) =
        add(id, selection, payload.digest(encoded.toByteArray(Charsets.UTF_8)))

    fun finish() = hash.digest().toHexString()
}

internal class HistoryProof(
    val chat: Uuid,
    val epoch: Long,
    val rows: List<RowProof>,
    val stats: ScanStats,
) {
    fun stamp(replacements: Map<Uuid, Pair<Int, String>> = emptyMap()): String {
        val stamp = HistoryStamp()
        for (row in rows) {
            val replacement = replacements[row.id]
            if (replacement == null) stamp.add(row.rawId, row.selected, row.digest)
            else stamp.add(row.rawId, replacement.first, replacement.second)
        }
        return stamp.finish()
    }

    fun requireSource(expected: String) {
        if (stamp() != expected) throw StaleHistory()
    }

    fun bounded() = takeIf { rows.size <= 4096 && rows.sumOf { it.branches.size.toLong() } <= 16384L }
}

// No database flags or inferred dirty sets. Check every row, every time, in the caller's transaction.
// References to old proofs are retained only on exact structural and byte-digest matches.
internal class HistoryScan(
    val chat: Uuid,
    val epoch: Long,
    previous: HistoryProof?,
    private val collect: ((MessageNode) -> Unit)? = null,
) {
    init {
        // A full reader always decodes every row. A proof cannot supply message content.
        require(collect == null || previous == null)
    }

    private val prior = previous?.takeIf { it.chat == chat && it.epoch == epoch }
    private val sequence = NodeSequence(chat.toString())
    private val digest = java.security.MessageDigest.getInstance("SHA-256")
    private val rows = mutableListOf<RowProof>()
    private var bytes = 0L
    private var hits = 0
    private var changed = 0
    val position get() = sequence.position
    fun containsMessage(id: Uuid) = sequence.containsMessage(id)

    fun read(row: HistoryRow) = checkedHistory(chat.toString(), position, row.id) {
        require(row.validTypes == 1 && row.owner == chat.toString() && row.position == position.toLong())
        require(row.selected in 0L..Int.MAX_VALUE.toLong())
        val hash = digest.digest(row.payload)
        bytes += row.payload.size
        val old = prior?.rows?.getOrNull(position)
        if (old != null && old.rawId == row.id && old.selected.toLong() == row.selected &&
            old.digest.contentEquals(hash)) {
            sequence.acceptProof(old)
            rows.add(old)
            hits++
        } else {
            if (old != null) changed++
            val node = sequence.read(row.id, position, row.payload.decodeToString(throwOnInvalidSequence = true),
                row.selected.toInt())
            collect?.invoke(node)
            rows.add(RowProof(row.id, node.id, node.selectIndex, hash, node.messages.map { it.id },
                node.messages.singleOrNull()?.pendingGreetingNode == node.id))
        }
    }

    fun finish(count: Int): HistoryProof {
        sequence.finish(count)
        return HistoryProof(chat, epoch, rows, ScanStats(position, bytes, hits, changed))
    }
}

internal class EditBaseline(
    val metadata: Conversation,
    val favorites: Set<String>,
    val proof: HistoryProof,
) {
    // Single edit, not part of the reusable proof. Produce the write set while normalization
    // already has the serialized value. Reordering, materialized greetings and large rewrites
    // fall back to the existing full replacement.
    private var prepared: List<MessageNode>? = null
    private val patches = mutableMapOf<Int, String>()

    fun prepare(value: Conversation): Conversation {
        check(prepared == null)
        if (value.messageNodes.size != proof.rows.size) return value.normalizeBranches()
        val digest = java.security.MessageDigest.getInstance("SHA-256")
        var eligible = true
        var characters = 0L
        val normalized = value.normalizeBranches { index, encoded ->
            val prior = proof.rows[index]
            val node = value.messageNodes[index]
            if (prior.rawId != node.id.toString()) eligible = false
            // normalizeBranches has already replaced unpaired surrogates. Use the platform's
            // UTF-8 encoder for this canonical output only. Input digests always use raw BLOBs.
            if (eligible && (prior.selected != node.selectIndex ||
                    !prior.digest.contentEquals(digest.digest(encoded.toByteArray(Charsets.UTF_8))))) {
                characters += encoded.length
                if (characters > 2_000_000L) eligible = false else patches[index] = encoded
            }
        }
        if (eligible) prepared = normalized.messageNodes else patches.clear()
        return normalized
    }

    fun changesFor(nodes: List<MessageNode>): Map<Int, String>? = patches.takeIf { nodes === prepared }
}

// Normalize only at a save boundary, never on every streaming chunk.
internal fun Conversation.normalizeBranches(
    changed: Set<Uuid>? = null,
    encoded: ((Int, String) -> Unit)? = null,
): Conversation {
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
            encoded?.invoke(index, encodeBranches(normalized))
        } else encoded?.invoke(index, safe)
    }
    return result?.let { copy(messageNodes = it) } ?: this
}

internal sealed interface RescueAction {
    data object Reindex : RescueAction
    data object Clear : RescueAction
    data class Delete(val node: Uuid, val branch: Uuid) : RescueAction
}

internal data class RescuePreview(
    val chat: Uuid,
    val epoch: Long,
    val rows: List<Row>,
) {
    data class Row(val id: String, val index: Int, val selected: Int, val fingerprint: String, val branches: List<Branch>)
    data class Branch(val id: String, val role: String, val text: String)
    val sparse get() = rows.indices.any { rows[it].index != it }
}

// Only the rescue reader permits gaps. Never convert this preview to a Conversation.
internal class RescueInspection {
    val rows = mutableListOf<RescuePreview.Row>()
    private val digest = java.security.MessageDigest.getInstance("SHA-256")

    fun inspect(sequence: NodeSequence, id: String, index: Int, data: String, selected: Int): MessageNode {
        require(index >= 0 && (rows.isEmpty() || index > rows.last().index))
        val node = sequence.read(id, sequence.position, data, selected)
        val stamp = digest.digest(data.toByteArray()).toHexString()
        rows += RescuePreview.Row(id, index, selected, stamp, node.messages.map {
            RescuePreview.Branch(it.id.toString(), it.role.name, it.toText().replace('\n', ' ').take(160))
        })
        return node
    }
}
