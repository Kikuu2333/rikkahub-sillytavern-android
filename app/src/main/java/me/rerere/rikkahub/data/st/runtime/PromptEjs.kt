package me.rerere.rikkahub.data.st.runtime

import android.content.Context
import android.util.Log
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.serialization.json.*
import me.rerere.ai.ui.UIMessage
import me.rerere.ai.ui.UIMessagePart
import me.rerere.rikkahub.data.model.MessageNode
import me.rerere.rikkahub.data.st.preset.withSpresetQuickJs
import kotlin.uuid.Uuid

/** Owned by one DynamicPrompts operation, including approval pauses. No message bodies,
 * unselected swipes, live documents or mutable storage handles enter QuickJS. */
internal class PromptEjs(
    private val chat: String,
    private val type: String,
    nodes: List<MessageNode>,
    private val resolve: (suspend (EjsSnapshot) -> String)? = null,
) {
    private val inPlace = type == "continue" || type == "swipe"
    private val index = nodes.lastIndex - if (inPlace) 1 else 0
    private val target = nodes.getOrNull(index)?.let { EjsSnapshot(chat, index, it) }

    // Retain immutable strings, never the conversation. Plain requests need no JSON parsing.
    private class Floor(node: MessageNode) {
        private val role = node.currentMessage.role
        private val swipe = node.selectIndex
        private val count = node.messages.size
        private val data = node.currentMessage.mvuData

        fun json(snapshot: String? = data) = buildJsonObject {
            put("role", role.name.lowercase())
            put("swipe", swipe)
            put("count", count)
            snapshot?.let { put("vars", it.messageVariables()) }
        }
    }

    private val floors = nodes.map(::Floor)
    private val sources = mutableMapOf<Uuid, String>()
    private var frozen: Pair<List<String>, List<String>>? = null

    // Called just around ordinary macro expansion, before documents and external hooks.
    // A macro printing a user's text must not turn that text into a new program.
    fun capture(before: List<UIMessage>, after: List<UIMessage>, history: Set<Uuid>) {
        sources.clear()
        before.forEachIndexed { i, row ->
            if (row.id in history) return@forEachIndexed
            val raw = (row.parts.singleOrNull() as? UIMessagePart.Text)?.text ?: return@forEachIndexed
            if ("<%" !in raw) return@forEachIndexed
            val text = (after[i].parts.singleOrNull() as? UIMessagePart.Text)?.text ?: return@forEachIndexed
            if (raw == text || tags.findAll(raw).map { it.value }.toList() == tags.findAll(text).map { it.value }.toList()) {
                sources[row.id] = text
            } else {
                Log.w("PromptEjs", "Skipping EJS changed by macro expansion")
            }
        }
    }

    suspend fun render(
        context: Context,
        rows: List<UIMessage>,
        protectedIds: Set<Uuid>,
        user: String,
        character: String,
        hookStatus: HookStatus,
    ): List<UIMessage> {
        if (sources.isEmpty()) return rows
        val selected = rows.mapIndexedNotNull { i, row ->
            val source = sources[row.id] ?: return@mapIndexedNotNull null
            val part = row.parts.singleOrNull() as? UIMessagePart.Text ?: return@mapIndexedNotNull null
            if (row.id !in protectedIds && part.text == source) i to part else null
        }
        if (selected.isEmpty()) return rows
        // A failed dispatch may already have run a third-party template. Neither retry its
        // side effects nor send the original source as if evaluation had succeeded.
        check(hookStatus in setOf(HookStatus.UNAVAILABLE, HookStatus.NO_LISTENERS, HookStatus.UNCHANGED, HookStatus.MODIFIED)) {
            "EJS generation hook failed: $hookStatus"
        }
        val texts = selected.map { it.second.text }
        val output = frozen?.let { (input, result) ->
            check(input == texts) { "EJS prompt changed during generation" }
            result
        } ?: evaluate(context, texts, user, character).also { frozen = texts to it }
        return rows.toMutableList().apply {
            selected.forEachIndexed { n, (index, part) ->
                this[index] = this[index].copy(parts = listOf(part.copy(text = output[n])))
            }
        }
    }

    private suspend fun evaluate(context: Context, texts: List<String>, user: String, character: String): List<String> {
        // Only the first real host render reaches here. Preserve explicit CAS
        // conflicts instead of wrapping them as template syntax errors.
        currentCoroutineContext().ensureActive()
        val saved = target?.let { resolve?.invoke(it) }
        try {
            currentCoroutineContext().ensureActive()
            val input = buildJsonObject {
                TavernVariableStore.promptScopes(chat).forEach { (key, value) -> put(key, value) }
                put("floors", JsonArray(floors.mapIndexed { i, floor ->
                    if (i == index && saved != null) floor.json(saved) else floor.json()
                }))
                put("inPlace", inPlace)
                put("generateType", type)
                put("userName", user)
                put("charName", character)
                put("texts", JsonArray(texts.map(::JsonPrimitive)))
            }.toString()
            val output = withSpresetQuickJs(timeoutMillis = 2_000) {
                for (asset in listOf("vendor/lib/lodash.min.js", "vendor/lib/ejs.umd.js", "prompt-ejs.js")) {
                    val code = context.assets.open("st-runtime/$asset").bufferedReader().use { it.readText() }
                    evaluate<Unit>(code + "\n;void 0;")
                }
                // A bare async call can yield a stringified Promise on the JNI backend.
                // Resolve in JS before crossing the typed result boundary.
                evaluate<Unit>(
                    "globalThis.rendered = await renderPrompts(JSON.parse(${JsonPrimitive(input)}))",
                    asModule = true,
                )
                evaluate<String>("globalThis.rendered")
            } ?: error("timeout")
            currentCoroutineContext().ensureActive()
            return Json.decodeFromString<List<String>>(output).also { require(it.size == texts.size) }
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (failure: Exception) {
            // Engine exceptions can contain private source lines and variable values.
            Log.w("PromptEjs", "Generation stopped: ${failure.javaClass.simpleName}")
            error("EJS 提示词渲染失败，请检查模板语法、支持的函数及执行时限")
        }
    }

    private companion object {
        val tags = Regex("<%[\\s\\S]*?(?:%>|$)")
    }
}
