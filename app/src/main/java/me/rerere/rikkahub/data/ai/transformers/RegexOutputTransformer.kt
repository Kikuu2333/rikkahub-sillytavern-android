package me.rerere.rikkahub.data.ai.transformers

import android.content.Context
import me.rerere.ai.core.MessageRole
import me.rerere.ai.ui.UIMessage
import me.rerere.ai.ui.UIMessagePart
import me.rerere.rikkahub.data.datastore.Settings
import me.rerere.rikkahub.data.model.Assistant
import me.rerere.rikkahub.data.model.GenerationType
import me.rerere.rikkahub.data.st.regex.RegexPlacement
import me.rerere.rikkahub.data.st.regex.RegexScriptEngine
import me.rerere.rikkahub.data.st.regex.RegexStage
import me.rerere.rikkahub.data.st.regex.mergeActiveRegexScripts
import me.rerere.rikkahub.data.st.runtime.TavernVariableStore
import me.rerere.rikkahub.data.st.runtime.VariableStorage
import me.rerere.rikkahub.data.st.runtime.isHidden
import kotlin.uuid.Uuid

internal fun UIMessage.isRegexChatRow() =
    !isSynthetic && !isContextCheckpoint && (role == MessageRole.USER || role == MessageRole.ASSISTANT)

/** A hidden row has a display depth but does not increment the next row's depth. */
internal fun List<UIMessage>.regexDepths(continuing: Boolean = false): Map<Uuid, Int> = buildMap {
    var depth = if (continuing) -1 else 0
    for (row in this@regexDepths.asReversed()) {
        if (!row.isRegexChatRow()) continue
        put(row.id, depth)
        if (!row.isHidden) depth++
    }
}

/**
 * Track the provenance of a single submitted part. Offsets are in the output
 * built so far, so subsequent rules still see the exact, unescaped text.
 * Only the final body parser gets opaque slots for replacement data.
 */
private class SubmittedText(original: String) {
    private val source = StringBuilder(original)
    private var valid = true

    fun replaced(offset: Int, removed: Int, value: String) {
        if (!valid || offset + removed > source.length) {
            valid = false
            return
        }
        source.replace(offset, offset + removed, "\u0000".repeat(value.length))
    }

    fun render(text: String, evaluate: (String, (String) -> String) -> String): String {
        if ("{{" !in text) return text
        // A skipped/aborted rule or a think-block shield may change offsets.
        // In an ambiguous part retain the text without authorizing body writes.
        if (!valid || source.length != text.length ||
            source.indices.any { source[it] != '\u0000' && source[it] != text[it] }
        ) return text
        if ('\u0000' !in source) return evaluate(text) { it }
        val prefix = "\u0001${Uuid.random()}:"
        val values = mutableListOf<String>()
        val template = dataRun.replace(source) {
            values.add(text.substring(it.range))
            "$prefix${values.lastIndex}\u0001"
        }
        val slot = Regex(Regex.escape(prefix) + "(\\d+)\u0001")
        fun resolve(value: String) = slot.replace(value) { values[it.groupValues[1].toInt()] }
        return resolve(evaluate(template, ::resolve))
    }

    companion object {
        private val dataRun = Regex("\u0000+")
    }
}

internal class MessageRegexes(
    private val settings: Settings,
    private val assistant: Assistant,
    modeIds: Set<Uuid>,
    private val conversationId: Uuid?,
    private val consumeVariables: Boolean = true,
    private val storage: VariableStorage = TavernVariableStore,
) {
    private val scripts = mergeActiveRegexScripts(settings, assistant, modeIds)
    val requestFingerprint = scripts.filter { it.promptOnly }.hashCode()
    private val user = settings.personas.firstOrNull { it.id == settings.activePersonaId }?.name
        ?: settings.displaySetting.userNickname.ifBlank { "User" }
    private val character = assistant.tavernData?.nickname?.ifBlank { null } ?: assistant.name
    private val chatKey = conversationId?.toString()

    // Never keep a transaction on the reusable MessageRegexes instance.
    private fun <T> evaluate(stage: RegexStage, block: Evaluation.() -> T): T =
        if (stage == RegexStage.PERSIST) {
            storage.withMacroTransaction(chatKey) { Evaluation(stage, PlaceholderTransformer.StoreVars(it)).block() }
        } else {
            Evaluation(stage, DynamicReads(PlaceholderTransformer.StoreVars(storage))).block()
        }

    private inner class Evaluation(private val stage: RegexStage, private val vars: MacroVars) {
        // Find patterns, trimStrings and non-persistent stages never authorize writes.
        private fun substitute(value: String): String {
            if ("{{" !in value) return value
            return reads.replace(value) { match ->
                val key = match.groupValues[2].trim()
                when (match.groupValues[1].lowercase()) {
                    "user" -> user
                    "char" -> character
                    "getvar" -> chatKey?.let { vars.get(it, key) }.orEmpty()
                    else -> vars.get(null, key).orEmpty()
                }
            }
        }

        private fun storedReplacement(template: String, captures: (String) -> String): String =
            PlaceholderTransformer.substituteStoredVariables(
                settings, assistant, checkNotNull(conversationId), template, captures, ::substitute, vars,
            )

        fun applyRules(text: String, placement: Int, depth: Int?, edit: Boolean) =
            RegexScriptEngine.getRegexedString(
                text, scripts, placement, stage, edit, depth, ::substitute,
                storedReplacement = if (consumeVariables && stage == RegexStage.PERSIST && conversationId != null) {
                    ::storedReplacement
                } else null,
            )

        fun submitted(
            text: String, placement: Int, depth: Int?, edit: Boolean,
            greeting: Context? = null,
        ): String {
            fun evaluate(template: String, capture: (String) -> String) = if (greeting != null) {
                PlaceholderTransformer.evaluateGreeting(
                    greeting, settings, assistant, template, conversationId, capture, vars,
                )
            } else {
                PlaceholderTransformer.substituteStoredVariables(
                    settings, assistant, checkNotNull(conversationId), template, capture, vars = vars,
                )
            }
            val body = if ("{{" in text && scripts.isNotEmpty()) SubmittedText(text) else null
            val filtered = RegexScriptEngine.getRegexedString(
                text, scripts, placement, RegexStage.PERSIST, edit, depth, ::substitute,
                if (greeting != null) ::evaluate else ::storedReplacement,
                onReplace = body?.let { it::replaced },
            )
            if ("{{" !in text) return filtered
            return body?.render(filtered, ::evaluate) ?: evaluate(filtered) { it }
        }
    }

    fun apply(text: String, placement: Int, stage: RegexStage, depth: Int? = null, edit: Boolean = false) =
        evaluate(stage) { applyRules(text, placement, depth, edit) }

    fun greeting(context: Context, text: String, placement: Int): String =
        evaluate(RegexStage.PERSIST) { submitted(text, placement, null, false, context) }

    fun parts(
        parts: List<UIMessagePart>,
        role: MessageRole,
        stage: RegexStage,
        depth: Int? = null,
        edit: Boolean = false,
        slash: Boolean = false,
        previous: List<UIMessagePart> = emptyList(),
        greetingContext: Context? = null,
    ): List<UIMessagePart> {
        // The queue reaches this point only on dispatch. Slash commands and greetings
        // have their own evaluators. Provider text is never itself an executable template.
        val consume = consumeVariables && stage == RegexStage.PERSIST && !slash && (edit || role == MessageRole.USER)
        if (scripts.isEmpty() && !consume && greetingContext == null) return parts
        val placement = when (role) {
            MessageRole.USER -> RegexPlacement.USER_INPUT
            MessageRole.ASSISTANT -> if (slash) RegexPlacement.SLASH_COMMAND else RegexPlacement.AI_OUTPUT
            else -> return parts
        }
        return evaluate(stage) {
            // Streaming appends parts. Non-streaming providers can coalesce the first
            // delta into the last Text, including a continuation's existing prefill.
            fun rewrite(value: String, old: String?, target: Int): String {
                if (edit && old == value) return value
                if (stage == RegexStage.PERSIST && greetingContext != null && target != RegexPlacement.REASONING) {
                    return submitted(value, target, null, false, greetingContext)
                }
                if (consume && conversationId != null && target != RegexPlacement.REASONING) {
                    // ST runs input/edit rules first. Removed text has no authority to write.
                    return submitted(value, target, depth, edit)
                }
                if (old == null || edit) return applyRules(value, target, depth, edit)
                if (value == old || !value.startsWith(old)) return value
                return old + applyRules(value.substring(old.length), target, depth, edit)
            }
            parts.mapIndexed { index, part ->
                val old = previous.getOrNull(index)
                when (part) {
                    is UIMessagePart.Text -> part.copy(text = rewrite(part.text, (old as? UIMessagePart.Text)?.text, placement))
                    is UIMessagePart.Reasoning -> part.copy(reasoning = rewrite(
                        part.reasoning, (old as? UIMessagePart.Reasoning)?.reasoning, RegexPlacement.REASONING,
                    ))
                    else -> part
                }
            }
        }
    }

    companion object {
        private val reads = Regex("""\{\{\s*(user|char|getvar|getglobalvar)(?:::(.*?))?\s*\}\}""", RegexOption.IGNORE_CASE)
    }
}

internal fun MessageRegexes.finishTail(messages: List<UIMessage>, previous: UIMessage?): List<UIMessage> {
    val tail = messages.lastOrNull()?.takeIf { it.role == MessageRole.ASSISTANT } ?: return messages
    val old = previous?.takeIf { it.id == tail.id }?.parts.orEmpty()
    val processed = parts(tail.parts, tail.role, RegexStage.PERSIST, previous = old)
    return messages.dropLast(1) + tail.copy(parts = processed)
}

/** generateForAssistant returns text to append. The provider accumulator also contains
 * the prefill, either in a separate part (stream) or merged with the first delta. */
internal fun UIMessage.continuationDelta(prefill: UIMessage): String {
    if (id != prefill.id) return toText()
    val first = parts.firstOrNull() as? UIMessagePart.Text ?: return ""
    val prefix = (prefill.parts.singleOrNull() as? UIMessagePart.Text)?.text ?: return ""
    if (!first.text.startsWith(prefix)) return ""
    val suffix = first.text.drop(prefix.length)
    return (listOfNotNull(suffix.takeIf { it.isNotEmpty() }) +
        parts.drop(1).filterIsInstance<UIMessagePart.Text>().map { it.text }).joinToString("\n")
}

object RegexOutputTransformer : OutputMessageTransformer {
    // Quiet generation and impersonation return text to a caller or the input box.
    // Preserve their regex output without granting a draft the ability to write.
    internal val draft = object : OutputMessageTransformer {
        override suspend fun onGenerationFinish(ctx: TransformerContext, messages: List<UIMessage>) =
            MessageRegexes(
                ctx.settings, ctx.assistant, ctx.conversationModeInjectionIds, ctx.conversationId,
                consumeVariables = false,
            ).finishTail(messages, ctx.previousOutput)
    }

    // Previews are published to ConversationSession too. Never feed a preview into the next step.
    override suspend fun onGenerationFinish(ctx: TransformerContext, messages: List<UIMessage>) =
        ctx.messageRegexes.finishTail(messages, ctx.previousOutput)
}

object RegexRequestTransformer : InputMessageTransformer {
    override suspend fun transform(ctx: TransformerContext, messages: List<UIMessage>): List<UIMessage> {
        // Only the UUIDs retained by limitContext belong to chat. An assembled
        // persona, example or extension can itself have a USER or ASSISTANT role.
        val history = ctx.macroSources
        val depths = messages.filter { history == null || it.id in history }
            .regexDepths(ctx.generationType == GenerationType.CONTINUE)
        val rules = ctx.messageRegexes
        return messages.map { row ->
            val depth = depths[row.id] ?: return@map row
            if (row.isHidden) return@map row
            val source = history?.get(row.id)
            val projection = source?.projection
            val text = row.parts.firstOrNull() as? UIMessagePart.Text
            if (projection != null && text != null && ctx.generationType == GenerationType.CONTINUE) {
                val prefix = projection.joinToString("\n") { it.orEmpty() }
                if (text.text == prefix || text.text.startsWith("$prefix\n")) {
                    val placement = if (row.role == MessageRole.USER) RegexPlacement.USER_INPUT else RegexPlacement.AI_OUTPUT
                    val updated = projection.map { it?.let { rules.apply(it, placement, RegexStage.REQUEST, depth) } }
                    ctx.updateProjection(row.id, MacroSource(source.id, updated))
                    val rebuilt = updated.joinToString("\n") { it.orEmpty() } + text.text.drop(prefix.length)
                    val newParts = rules.parts(row.parts.drop(1), row.role, RegexStage.REQUEST, depth)
                    return@map row.copy(parts = listOf(text.copy(text = rebuilt)) + newParts)
                }
            }
            row.copy(parts = rules.parts(row.parts, row.role, RegexStage.REQUEST, depth))
        }
    }
}

object RegexVisualTransformer : OutputMessageTransformer {
    override suspend fun visualTransform(ctx: TransformerContext, messages: List<UIMessage>): List<UIMessage> {
        val depths = messages.regexDepths()
        val rules = ctx.messageRegexes
        return messages.map { row ->
            val depth = depths[row.id] ?: return@map row
            row.copy(parts = rules.parts(row.parts, row.role, RegexStage.DISPLAY, depth))
        }
    }
}
