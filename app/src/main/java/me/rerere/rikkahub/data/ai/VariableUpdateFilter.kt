package me.rerere.rikkahub.data.ai

import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import me.rerere.ai.core.MessageRole
import me.rerere.ai.ui.UIMessage
import me.rerere.ai.ui.UIMessagePart
import me.rerere.rikkahub.data.datastore.DisplaySetting
import me.rerere.rikkahub.data.model.Conversation
import me.rerere.rikkahub.data.st.runtime.projectGreetings

@Serializable
internal data class UpdateAddress(
    val chat: String, val token: String, val floor: Int, val node: String,
    val selected: Int, val selectedId: String, val swipe: Int, val branch: String,
)

/** Same first complete pair per Text part as the display and request paths. */
private fun DisplaySetting.firstThought(slots: List<String?>): List<IntRange> {
    var offset = 0
    for (part in slots) {
        if (part != null) {
            val range = variableThought(part)
            if (range != null) return listOf(offset + range.first..offset + range.last)
            offset += part.length
        }
        offset++
    }
    return emptyList()
}

/** One port and one immutable snapshot. No filtered content is cached. */
internal class VariableUpdateFilter(
    private val conversation: () -> Conversation,
    private val settings: () -> DisplaySetting,
    private val greetings: (Conversation) -> List<String> = { emptyList() },
    private val readOrigins: (UIMessage) -> List<IntRange> = { it.thoughtOrigins() },
) {
    private var cached: Index? = null

    @Synchronized
    private fun index(display: DisplaySetting): Index {
        val current = conversation()
        val alternatives = if (current.messageNodes.firstOrNull()?.messages?.firstOrNull()?.pendingGreetingNode != null)
            greetings(current) else emptyList()
        return cached?.takeIf {
            it.snapshot.id == current.id && it.snapshot.messageNodes === current.messageNodes &&
                it.rules == display.customThought && it.alternatives == alternatives
        } ?: Index(current, display, alternatives, readOrigins).also { cached = it }
    }

    private class Index(
        val snapshot: Conversation, display: DisplaySetting,
        val alternatives: List<String>, read: (UIMessage) -> List<IntRange>,
    ) {
        val rules = display.customThought
        val floors = snapshot.messageNodes.mapIndexed { i, node -> node.projectGreetings(i, alternatives) }
        val byFloor = mutableMapOf<Pair<Int, String>, MutableList<IntRange>>()
        // Store the union once, in the UTF-16 coordinates of each complete key.
        // A plain full projection must never override a protected compact match.
        private val projections = mutableMapOf<String, MutableList<IntRange>>()
        val fragments = mutableSetOf<String>()

        init {
            for ((floor, node) in floors.withIndex()) for (message in node.messages) {
                if (message.role != MessageRole.ASSISTANT) continue
                val slots = message.parts.map { (it as? UIMessagePart.Text)?.text }
                val stored = read(message)
                val ranges = if (message.parts.any { it is UIMessagePart.Text && it.hasThoughtOrigin() })
                    stored else display.firstThought(slots)
                val text = message.toText()
                byFloor.getOrPut(floor to text) { mutableListOf() }.addAll(ranges)
                projections.getOrPut(text) { mutableListOf() }.addAll(ranges)
                if (slots.size == 1) continue
                val target = if (null in slots) {
                    projections.getOrPut(slots.filterNotNull().joinToString("\n")) { mutableListOf() }
                } else null
                var offset = 0
                var omitted = 0
                var cursor = 0
                for (part in slots) {
                    if (part == null) omitted++ else {
                        offset += part.length
                        while (cursor < ranges.size && ranges[cursor].first <= offset) {
                            val range = ranges[cursor++]
                            target?.add(range.first - omitted..range.last - omitted)
                            fragments.add(part)
                        }
                    }
                    offset++
                }
            }
            // Repeated rows should not turn each lookup into another history walk.
            // Empty Kotlin ranges compare equal regardless of position, so use both offsets.
            for (ranges in projections.values + byFloor.values) {
                if (ranges.size < 2) continue
                val unique = ranges.distinctBy { it.first to it.last }
                ranges.clear()
                ranges.addAll(unique)
            }
        }

        fun anonymous(text: String): List<IntRange>? = projections[text]

        fun addressed(text: String, address: UpdateAddress, token: String): List<IntRange>? {
            if (address.token != token || address.chat != snapshot.id.toString()) return null
            val floor = floors.getOrNull(address.floor) ?: return null
            if (floor.id.toString() != address.node || floor.selectIndex != address.selected ||
                floor.currentMessage.id.toString() != address.selectedId) return null
            val message = floor.messages.getOrNull(address.swipe) ?: return null
            if (message.id.toString() != address.branch || message.toText() != text) return null
            return if (message.role == MessageRole.ASSISTANT) byFloor[address.floor to text] else emptyList()
        }
    }

    private fun Index.resolve(text: String, display: DisplaySetting): List<IntRange>? =
        anonymous(text) ?: if (text in fragments) null else listOfNotNull(display.variableThought(text))

    // Only for the extra-model prompt copy. Never use this string for execution.
    fun text(text: String): String? {
        val display = settings()
        if (display.allowThoughtVariableUpdates) return text
        return text.withoutOrigins(index(display).resolve(text, display) ?: return null, 0)
    }

    fun segments(text: String, address: String, token: String): String? {
        val display = settings()
        if (display.allowThoughtVariableUpdates) return Json.encodeToString(listOf(text))
        val index = index(display)
        val ranges = if (address.isEmpty()) index.resolve(text, display) else {
            val identity = runCatching { Json.decodeFromString<UpdateAddress>(address) }.getOrNull() ?: return null
            index.addressed(text, identity, token)
        }
        return Json.encodeToString(text.executionSegments(ranges ?: return null))
    }

    fun parts(json: String): String? {
        val display = settings()
        if (display.allowThoughtVariableUpdates) return json
        val slots = runCatching { Json.decodeFromString<List<String?>>(json) }.getOrNull() ?: return null
        val index = index(display)
        val full = slots.joinToString("\n") { it.orEmpty() }
        val compact = slots.filterNotNull().joinToString("\n")
        val reduced = if (compact == full) null else index.anonymous(compact)
        val exact = index.anonymous(full)
        if (exact == null && reduced == null && slots.any { it != null && it in index.fragments }) return null
        val ranges = (exact ?: if (reduced == null) display.firstThought(slots) else emptyList()).toMutableList()
        // Bring compact matches back into the original layout before masking either
        // set. Applying masks successively would shift the second set of coordinates.
        if (!reduced.isNullOrEmpty()) {
            var offset = 0
            var omitted = 0
            for (part in slots) {
                if (part == null) { omitted++; continue }
                for (range in reduced) {
                    val start = maxOf(offset, range.first)
                    val end = minOf(offset + part.length, range.last + 1)
                    if (start < end) ranges.add(start + omitted until end + omitted)
                }
                offset += part.length + 1
            }
        }
        if (ranges.isEmpty()) return json
        var offset = 0
        return Json.encodeToString(slots.map { part ->
            val start = offset
            offset += part.orEmpty().length + 1
            part?.withoutOrigins(ranges, start)
        })
    }
}
