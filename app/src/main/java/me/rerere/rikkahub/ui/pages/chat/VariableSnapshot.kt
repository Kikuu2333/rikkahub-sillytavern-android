package me.rerere.rikkahub.ui.pages.chat

import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.flow
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import me.rerere.ai.ui.UIMessage
import me.rerere.rikkahub.data.model.Conversation
import me.rerere.rikkahub.data.st.runtime.TavernVariableStore
import kotlin.uuid.Uuid

internal data class VariableTarget(
    val scope: String = "chat",
    val node: Uuid? = null,
    val swipe: Uuid? = null,
)

internal val UIMessage.hasMessageVariables get() = mvuData != null || mvuRevision != 0L

internal data class VariableSample(
    val target: VariableTarget,
    val revision: Long,
    val value: JsonElement?,
    val previous: JsonElement?,
    val unreadable: Boolean = false,
    val compared: Boolean = false,
)

/** One instance per open dialog. Null means absent, JsonNull is a real stored value. */
internal class VariableObserver(private val chat: Uuid, private val scopes: Set<String>) {
    private var sample: VariableSample? = null
    private var source: String? = null

    fun watch(conversation: StateFlow<Conversation>, target: VariableTarget, automatic: Boolean) = flow {
        do {
            val live = conversation.value
            if (live.id != chat) return@flow
            emit(live to read(live, target))
            if (automatic) delay(350)
        } while (automatic)
    }

    @Synchronized
    fun read(conversation: Conversation, target: VariableTarget): VariableSample? {
        if (conversation.id != chat || target.scope !in scopes) return null
        val page = if (target.scope == "message") {
            val node = conversation.messageNodes.find { it.id == target.node } ?: return null
            node.messages.find { it.id == target.swipe } ?: return null
        } else null
        val version = page?.mvuRevision ?: TavernVariableStore.mutationVersion
        val old = sample?.takeIf { it.target == target }
        if (old?.revision == version && page?.mvuData == source) return old
        val value = when (target.scope) {
            "chat" -> TavernVariableStore.getChat(chat.toString())
            "global" -> TavernVariableStore.getGlobal()
            "message" -> when {
                page == null || !page.hasMessageVariables -> null
                page.mvuData == null -> JsonObject(emptyMap())
                else -> runCatching { Json.parseToJsonElement(checkNotNull(page.mvuData)) }.getOrNull()
            }
            else -> TavernVariableStore.getScoped(target.scope)
        }
        source = page?.mvuData
        val unreadable = page?.hasMessageVariables == true && value == null
        val next = if (old != null && old.value == value && old.unreadable == unreadable) {
            old.copy(revision = version)
        } else {
            VariableSample(target, version, value, old?.value, unreadable, compared = old != null)
        }
        sample = next
        return next
    }
}

internal data class VariableRow(
    val path: String,
    val depth: Int,
    val text: String,
    val expandable: Boolean,
    val changed: Boolean,
    val removed: Boolean,
)

/** JSON Pointer paths also distinguish a key containing dots, slashes or brackets. */
internal fun VariableSample.rows(expanded: Set<String>, search: String): List<VariableRow> = buildList {
    fun visit(path: String, depth: Int, current: JsonElement?, old: JsonElement?, name: String = "") {
        val count = when (current) {
            is JsonObject -> current.size
            is JsonArray -> current.size
            else -> 0
        }
        val text = when (current) {
            is JsonObject -> if (count == 0) "{}" else "{ $count }"
            is JsonArray -> if (count == 0) "[]" else "[ $count ]"
            else -> current?.toString().orEmpty()
        }
        val removed = current == null
        val changed = compared && current != old
        val expandable = count > 0 || (current is JsonObject && old is JsonObject && old.isNotEmpty()) ||
            (current is JsonArray && old is JsonArray && old.isNotEmpty())
        if (search.isBlank() || name.contains(search, true) || path.contains(search, true) ||
            text.contains(search, true) ||
            (current as? JsonPrimitive)?.content?.contains(search, true) == true
        ) {
            add(VariableRow(path, depth, text, expandable, changed, removed))
        }
        if (!expandable || (search.isBlank() && path !in expanded)) return
        when (current) {
            is JsonObject -> {
                val prior = old as? JsonObject
                for (key in current.keys + prior?.keys.orEmpty()) {
                    val token = key.replace("~", "~0").replace("/", "~1")
                    visit("$path/$token", depth + 1, current[key], prior?.get(key), key)
                }
            }
            is JsonArray -> {
                val prior = old as? JsonArray
                repeat(maxOf(count, prior?.size ?: 0)) { i ->
                    visit("$path/$i", depth + 1, current.getOrNull(i), prior?.getOrNull(i))
                }
            }
            else -> Unit
        }
    }
    if (value != null) visit("", 0, value, previous)
}
