package me.rerere.rikkahub.data.st.runtime

import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import me.rerere.ai.core.MessageRole
import me.rerere.ai.ui.UIMessage
import me.rerere.ai.ui.UIMessagePart
import kotlin.uuid.Uuid

/** Only this allowlist crosses the bridge. In particular, never serialize Model or TextGenerationParams. */
@Serializable
private data class Row(
    val role: String,
    val content: String,
    val name: String? = null,
    val _rikkaId: String? = null,
)

@Serializable
private data class Sampling(
    val temperature: Float?,
    val top_p: Float?,
    val top_k: Int?,
    val max_tokens: Int?,
)

@Serializable
private data class Input(
    val messages: List<Row>,
    val sampling: Sampling,
    val model: String,
    val stream: Boolean,
    val type: String,
)

@Serializable
private data class Output(val messages: List<Row>, val sampling: Sampling, val extensionEjs: Boolean = false)

internal class GenerationHookProjection(
    private val source: HookRequest,
    redactions: List<String>,
    protectedIds: Set<Uuid> = emptySet(),
) {
    private class Entry(val message: UIMessage, redactions: List<String>, protectedSource: Boolean) {
        val id = Uuid.random().toString()
        private val texts = message.parts.filterIsInstance<UIMessagePart.Text>()
        private val text = texts.joinToString("\n") { it.text }
        private val masked = protectedSource || redactions.any { text.contains(it) }
        val row = Row(message.role.name.lowercase(), if (masked) "[插件注入内容 · 已遮蔽]" else text, message.name.takeUnless { masked }, id)
        val tool = message.role == MessageRole.TOOL || message.parts.any {
            it is UIMessagePart.Tool || it is UIMessagePart.ToolCall || it is UIMessagePart.ToolResult ||
                it is UIMessagePart.ServerTool
        }
        val anchored = masked || tool || message.parts.size != 1 || texts.singleOrNull() == null ||
            texts.single().metadata != null || message.annotations.isNotEmpty() || message.name != null

        fun update(next: Row): UIMessage {
            require(next.role == row.role && next.name == row.name)
            if (next.content == row.content) return message
            require(!masked && !tool && texts.size == 1)
            return message.copy(parts = message.parts.map {
                if (it is UIMessagePart.Text) it.copy(text = next.content) else it
            })
        }
    }

    private val entries = source.messages.map { Entry(it, redactions, it.id in protectedIds) }
    private val sampling = with(source.params) { Sampling(temperature, topP, topK, maxTokens) }

    fun encode(stream: Boolean, type: String): String =
        Json.encodeToString(Input(entries.map { it.row }, sampling, source.params.model.modelId, stream, type))

    var extensionEjs = false
        private set

    fun apply(result: String): HookRequest {
        val (rows, values, owner) = Json.decodeFromString<Output>(result)
        extensionEjs = owner
        require(rows.isNotEmpty())
        // Even an insertion between a legacy call and its result can invalidate the protocol.
        if (entries.any { it.tool }) require(rows.map { it._rikkaId } == entries.map { it.id })
        val remaining = entries.associateBy { it.id }.toMutableMap()
        val anchors = mutableListOf<Entry>()
        val messages = rows.map { row ->
            if (row._rikkaId == null) {
                val role = MessageRole.fromValueOrNull(row.role)
                require(role != null && role != MessageRole.TOOL && row.name == null)
                UIMessage(role = role, parts = listOf(UIMessagePart.Text(row.content)))
            } else {
                val entry = requireNotNull(remaining.remove(row._rikkaId))
                if (entry.anchored) anchors.add(entry)
                entry.update(row)
            }
        }
        require(anchors == entries.filter { it.anchored })
        with(values) {
            require(temperature == sampling.temperature || (temperature != null && temperature in 0f..2f))
            require(top_p == sampling.top_p || (top_p != null && top_p in 0f..1f))
            require(top_k == sampling.top_k || (top_k != null && top_k >= 0))
            require(max_tokens == sampling.max_tokens || (max_tokens != null && max_tokens > 0))
            return HookRequest(messages, source.params.copy(
                temperature = temperature, topP = top_p, topK = top_k, maxTokens = max_tokens,
            ))
        }
    }
}
