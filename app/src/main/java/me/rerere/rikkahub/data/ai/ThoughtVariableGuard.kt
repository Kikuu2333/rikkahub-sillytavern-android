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

// The presence of this field records ownership even after a deletion.
// Store offsets, never a second copy of the reasoning.
private const val ORIGINS = "rikkaThoughtOrigins"

internal fun UIMessagePart.Text.withOrigins(ranges: List<IntRange>): UIMessagePart.Text {
    val fields = metadata.orEmpty().toMutableMap()
    if (ranges.isEmpty()) fields.remove(ORIGINS)
    else fields[ORIGINS] = JsonArray(ranges.flatMap { listOf(JsonPrimitive(it.first), JsonPrimitive(it.last + 1)) })
    return copy(metadata = fields.takeIf { it.isNotEmpty() }?.let(::JsonObject))
}

internal fun UIMessagePart.Text.hasThoughtOrigin() = metadata?.containsKey(ORIGINS) == true

// [start, start) is a durable execution boundary. A malformed claim must never
// silently select a later tag pair or authorize the damaged part.
internal fun UIMessagePart.Text.localOrigins(): List<IntRange> {
    if (!hasThoughtOrigin()) return emptyList()
    val invalid = listOf(0 until text.length)
    val values = metadata?.get(ORIGINS) as? JsonArray ?: return invalid
    if (values.isEmpty() || values.size % 2 != 0) return invalid
    return buildList {
        for (i in values.indices step 2) {
            val start = (values[i] as? JsonPrimitive)?.intOrNull ?: return invalid
            val end = (values[i + 1] as? JsonPrimitive)?.intOrNull ?: return invalid
            if (start !in 0..end || end > text.length || (isNotEmpty() && start <= last().last)) return invalid
            add(start until end)
        }
    }
}

internal fun UIMessage.thoughtOrigins(): List<IntRange> = buildList {
    if (role != MessageRole.ASSISTANT) return@buildList
    var offset = 0
    for (part in parts) {
        if (part is UIMessagePart.Text) {
            for (range in part.localOrigins()) add(offset + range.first..offset + range.last)
            offset += part.text.length
        }
        offset++ // UIMessage.toText joins all parts, including empty projections, with LF.
    }
}

internal fun DisplaySetting.filterVariableUpdateText(text: String, origins: List<IntRange> = emptyList()): String {
    if (allowThoughtVariableUpdates) return text
    val thought = if (origins.isEmpty()) variableThought(text) else null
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
            // Presentation only. The execution path consumes separate segments.
            if (start > 0 && cursor < text.length) append('\n')
        }
        append(text, cursor, text.length)
    }
}

// Never pass a concatenation of these slices to a macro or command parser.
internal fun String.executionSegments(origins: List<IntRange>): List<String> {
    if (origins.isEmpty()) return listOf(this)
    val text = this
    return buildList {
        var cursor = 0
        for (range in origins.sortedBy { it.first }) {
            if (range.first > cursor) add(text.substring(cursor, range.first))
            cursor = maxOf(cursor, range.last + 1)
        }
        if (cursor < text.length) add(text.substring(cursor))
    }
}
