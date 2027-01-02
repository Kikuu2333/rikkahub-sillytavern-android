package me.rerere.rikkahub.data.ai

import kotlinx.serialization.json.Json
import me.rerere.ai.core.MessageRole
import me.rerere.ai.ui.UIMessage
import me.rerere.ai.ui.UIMessagePart
import me.rerere.rikkahub.data.datastore.DisplaySetting
import me.rerere.rikkahub.data.model.Conversation

/**
 * One port, one immutable history snapshot. Never cache settings, filtered output or a
 * reference to this index outside the port. New nodes (including unselected swipes)
 * replace the entire index. Reads after publication do not mutate it.
 */
internal class VariableUpdateFilter(
    private val conversation: () -> Conversation,
    private val settings: () -> DisplaySetting,
    private val readOrigins: (UIMessage) -> List<IntRange> = { it.thoughtOrigins() },
) {
    private var cached: Index? = null

    @Synchronized
    private fun index(): Index {
        val current = conversation()
        return cached?.takeIf { it.snapshot.id == current.id && it.snapshot.messageNodes === current.messageNodes }
            ?: Index(current, readOrigins).also { cached = it }
    }

    private class Index(val snapshot: Conversation, read: (UIMessage) -> List<IntRange>) {
        // SETTINGS_READY lacks a stable message ID. Match only a complete projection,
        // never a substring. Include plain rows so they beat incidental part matches.
        val full = mutableMapOf<String, MutableSet<IntRange>>()
        val compact = mutableMapOf<String, MutableSet<IntRange>>()
        val fragments = mutableSetOf<String>()

        init {
            for (node in snapshot.messageNodes) for (message in node.messages) {
                if (message.role != MessageRole.ASSISTANT) continue
                val ranges = read(message)
                full.getOrPut(message.toText()) { mutableSetOf() }.addAll(ranges)
                if (ranges.isEmpty() || message.parts.size == 1) continue

                // Some providers omit non-text slots. Rebase the same metadata once
                // onto the ordered text-only projection, including all LF separators.
                val texts = message.parts.filterIsInstance<UIMessagePart.Text>()
                val target = compact.getOrPut(texts.joinToString("\n") { it.text }) { mutableSetOf() }
                var offset = 0
                var omitted = 0
                var cursor = 0
                for (part in message.parts) {
                    if (part is UIMessagePart.Text) {
                        offset += part.text.length
                        while (cursor < ranges.size && ranges[cursor].first < offset) {
                            val range = ranges[cursor++]
                            target.add(range.first - omitted..range.last - omitted)
                            fragments.add(part.text)
                        }
                    } else omitted++
                    offset++
                }
            }
        }
    }

    fun text(text: String): String? {
        val display = settings()
        if (display.allowThoughtVariableUpdates) return text
        val index = index()
        val origins = index.full[text] ?: index.compact[text]
        if (origins == null && text in index.fragments) return null
        return display.filterVariableUpdateText(text, origins.orEmpty().toList())
    }

    // The wire representation carries only text and null slots. Keep images, tools
    // and arbitrary provider fields in JS. Never split filtered text on newlines.
    fun parts(json: String): String? {
        val display = settings()
        if (display.allowThoughtVariableUpdates) return json
        val slots = runCatching { Json.decodeFromString<List<String?>>(json) }.getOrNull() ?: return null
        val index = index()
        val full = slots.joinToString("\n") { it.orEmpty() }
        val exact = index.full[full]
        val compact = if (exact == null) slots.filterNotNull().joinToString("\n") else null
        val fallback = compact?.let { index.compact[it] ?: index.full[it] }
        // A detached protected part with no matching row cannot safely be attributed.
        // Abort this request instead of granting writes or masking unrelated rows.
        if (exact == null && fallback == null && slots.any { it != null && it in index.fragments }) return null
        val text = if (fallback != null) checkNotNull(compact) else full
        val ranges = (exact ?: fallback).orEmpty() + listOfNotNull(display.variableThought(text))
        if (ranges.isEmpty()) return json
        var offset = 0
        val result = slots.map { part ->
            val start = offset
            if (part != null || fallback == null) offset += part.orEmpty().length + 1
            part?.let { it.withoutOrigins(ranges, start) }
        }
        return Json.encodeToString(result)
    }
}
