package me.rerere.rikkahub.data.ai

import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.intOrNull
import me.rerere.ai.core.MessageRole
import me.rerere.ai.ui.UIMessage
import me.rerere.ai.ui.UIMessagePart
import me.rerere.rikkahub.data.datastore.DisplaySetting
import java.util.BitSet

// The permission is independent of presentation and main-request preferences.
// Keep the parser's literal, first-complete-nonblank match and per-rule enable flags.
internal fun DisplaySetting.variableThought(text: String): IntRange? {
    if (allowThoughtVariableUpdates) return null
    val match = findCustomThought(text, customThought.copy(enabled = true)) ?: return null
    return match.start until match.endExclusive
}

// Only needed when a persistent regex changes the delimiters or moves protected data.
// Store offsets, never a second copy of the reasoning.
private const val ORIGINS = "rikkaThoughtOrigins"

internal fun UIMessagePart.Text.withOrigins(ranges: List<IntRange>): UIMessagePart.Text {
    val fields = metadata.orEmpty().toMutableMap()
    if (ranges.isEmpty()) fields.remove(ORIGINS)
    else fields[ORIGINS] = JsonArray(ranges.flatMap { listOf(JsonPrimitive(it.first), JsonPrimitive(it.last + 1)) })
    return copy(metadata = fields.takeIf { it.isNotEmpty() }?.let(::JsonObject))
}

internal fun UIMessage.thoughtOrigins(): List<IntRange> = buildList {
    if (role != MessageRole.ASSISTANT) return@buildList
    var offset = 0
    for (part in parts) {
        if (part is UIMessagePart.Text) {
            val values = part.metadata?.get(ORIGINS) as? JsonArray
            if (values != null) for (i in 1 until values.size step 2) {
                val start = (values[i - 1] as? JsonPrimitive)?.intOrNull ?: continue
                val end = (values[i] as? JsonPrimitive)?.intOrNull ?: continue
                if (start in 0 until end && end <= part.text.length) add(offset + start until offset + end)
            }
            offset += part.text.length
        }
        offset++ // UIMessage.toText joins all parts, including empty projections, with LF.
    }
}

internal fun DisplaySetting.filterVariableUpdateText(text: String, origins: List<IntRange> = emptyList()): String {
    if (allowThoughtVariableUpdates) return text
    val thought = variableThought(text)
    if (thought == null && origins.isEmpty()) return text
    return text.withoutOrigins(origins + listOfNotNull(thought), 0)
}

internal fun String.withoutOrigins(ranges: Collection<IntRange>, offset: Int): String {
    val text = this
    val mask = BitSet()
    for (range in ranges) {
        val start = maxOf(0, range.first - offset)
        val end = minOf(length, range.last + 1 - offset)
        if (start < end) mask.set(start, end)
    }
    if (mask.isEmpty) return text
    return buildString {
        var cursor = 0
        while (true) {
            val start = mask.nextSetBit(cursor)
            if (start < 0) break
            append(text, cursor, start)
            cursor = mask.nextClearBit(start)
            // Don't join two previously separate fragments into a new macro or command.
            if (start > 0 && cursor < text.length) append('\n')
        }
        append(text, cursor, text.length)
    }
}
