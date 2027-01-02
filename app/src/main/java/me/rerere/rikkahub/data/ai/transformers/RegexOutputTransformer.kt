package me.rerere.rikkahub.data.ai.transformers

import android.content.Context
import me.rerere.ai.core.MessageRole
import me.rerere.ai.ui.UIMessage
import me.rerere.ai.ui.UIMessagePart
import me.rerere.rikkahub.data.ai.hasThoughtOrigin
import me.rerere.rikkahub.data.ai.localOrigins
import me.rerere.rikkahub.data.ai.variableThought
import me.rerere.rikkahub.data.ai.withOrigins
import me.rerere.rikkahub.data.datastore.Settings
import me.rerere.rikkahub.data.st.regex.RegexOrigins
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

    fun render(text: String, offset: Int? = null, evaluate: (String, (String) -> String) -> String): String {
        if ("{{" !in text) return text
        // A skipped/aborted rule or a think-block shield may change offsets.
        // In an ambiguous part retain the text without authorizing body writes.
        val start = offset ?: 0
        if (!valid || start + text.length > source.length || (offset == null && source.length != text.length)) return text
        val source: CharSequence = if (offset == null) this.source else this.source.substring(start, start + text.length)
        if (source.indices.any { source[it] != '\u0000' && source[it] != text[it] }) return text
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
    private val display = settings.displaySetting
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

        private fun readOnly(template: String, captures: (String) -> String): String =
            PlaceholderTransformer.substituteStoredVariables(
                settings, assistant, checkNotNull(conversationId), template, captures, ::substitute, DynamicReads(vars),
            )

        // Like ChatMessageCot and CustomThoughtRequest, claim one pair per assistant row.
        var claimedThought = false
        var storedPart: UIMessagePart.Text? = null

        private fun origins(
            text: String, placement: Int, prefix: String = "",
            reader: (String, (String) -> String) -> String = ::readOnly,
        ): RegexOrigins? {
            if (stage != RegexStage.PERSIST || placement != RegexPlacement.AI_OUTPUT ||
                display.allowThoughtVariableUpdates
            ) return null
            // Reprocessing a stored part must start from its old coordinates, even
            // when the only remaining evidence is a zero-width boundary.
            if (prefix.isEmpty()) storedPart?.let { return RegexOrigins(it.localOrigins(), reader) }
            if (claimedThought) return null
            val range = display.variableThought(prefix + text) ?: return null
            claimedThought = true
            if (range.last < prefix.length) return null
            return RegexOrigins(listOf(maxOf(0, range.first - prefix.length)..(range.last - prefix.length)), reader)
        }

        fun applyRules(
            text: String, placement: Int, depth: Int?, edit: Boolean, prefix: String = "",
            save: ((List<IntRange>) -> Unit)? = null,
        ): String {
            val persist = consumeVariables && stage == RegexStage.PERSIST && conversationId != null
            val guard = if (persist) origins(text, placement, prefix) else null
            val result = RegexScriptEngine.getRegexedString(
                text, scripts, placement, stage, edit, depth, ::substitute,
                storedReplacement = when {
                    !persist -> null
                    !display.allowThoughtVariableUpdates && placement == RegexPlacement.REASONING -> ::readOnly
                    else -> ::storedReplacement
                },
                origins = guard,
            )
            if (guard != null) save?.invoke(guard.ranges().map { it.first + prefix.length..it.last + prefix.length })
            return result
        }

        fun submitted(
            text: String, placement: Int, depth: Int?, edit: Boolean,
            greeting: Context? = null, save: ((List<IntRange>) -> Unit)? = null,
        ): String {
            fun evaluateWith(access: MacroVars, template: String, capture: (String) -> String) = if (greeting != null) {
                PlaceholderTransformer.evaluateGreeting(
                    greeting, settings, assistant, template, conversationId, capture, access,
                )
            } else {
                PlaceholderTransformer.substituteStoredVariables(
                    settings, assistant, checkNotNull(conversationId), template, capture, vars = access,
                )
            }
            fun evaluate(template: String, capture: (String) -> String) = evaluateWith(vars, template, capture)
            fun read(template: String, capture: (String) -> String) = evaluateWith(DynamicReads(vars), template, capture)
            val guard = origins(text, placement, reader = if (greeting != null) ::read else ::readOnly)
            val body = if ("{{" in text && scripts.isNotEmpty()) SubmittedText(text) else null
            val filtered = RegexScriptEngine.getRegexedString(
                text, scripts, placement, RegexStage.PERSIST, edit, depth, ::substitute,
                if (greeting != null) ::evaluate else ::storedReplacement,
                onReplace = body?.let { it::replaced },
                origins = guard,
            )
            if (guard == null) {
                if ("{{" !in text) return filtered
                return body?.render(filtered, evaluate = ::evaluate) ?: evaluate(filtered) { it }
            }
            // Regexes already ran on the whole part. Only the separate edit/greeting
            // macro pass needs to distinguish remaining submitted text from captures.
            val ranges = mutableListOf<IntRange>()
            val result = buildString {
                fun render(start: Int, end: Int, protected: Boolean) {
                    val raw = filtered.substring(start, end)
                    val eval = if (protected) ::read else ::evaluate
                    val offset = length
                    append(when {
                        "{{" !in text -> raw
                        body != null -> body.render(raw, start, eval)
                        else -> eval(raw) { it }
                    })
                    if (protected) ranges.add(offset until length)
                }
                var cursor = 0
                for (range in guard.ranges()) {
                    render(cursor, range.first, false)
                    cursor = range.last + 1
                    render(range.first, cursor, true)
                }
                render(cursor, filtered.length, false)
            }
            save?.invoke(ranges)
            return result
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
            fun rewrite(value: String, old: String?, target: Int, save: ((List<IntRange>) -> Unit)? = null): String {
                if (old == value && (edit || (!consume && greetingContext == null))) {
                    if (target == RegexPlacement.AI_OUTPUT && !claimedThought && stage == RegexStage.PERSIST) {
                        claimedThought = display.variableThought(value) != null
                    }
                    return value
                }
                if (stage == RegexStage.PERSIST && greetingContext != null && target != RegexPlacement.REASONING) {
                    return submitted(value, target, null, false, greetingContext, save)
                }
                if (consume && conversationId != null && target != RegexPlacement.REASONING) {
                    // ST runs input/edit rules first. Removed text has no authority to write.
                    return submitted(value, target, depth, edit, save = save)
                }
                if (old == null || edit) return applyRules(value, target, depth, edit, save = save)
                if (value == old || !value.startsWith(old)) return value
                return old + applyRules(value.substring(old.length), target, depth, edit, old, save)
            }
            if (stage == RegexStage.PERSIST && placement == RegexPlacement.AI_OUTPUT && !display.allowThoughtVariableUpdates) {
                claimedThought = parts.any { it is UIMessagePart.Text && it.hasThoughtOrigin() }
            }
            parts.mapIndexed { index, part ->
                val old = previous.getOrNull(index)
                when (part) {
                    is UIMessagePart.Text -> {
                        storedPart = part.takeIf { it.hasThoughtOrigin() }
                        val prior = old as? UIMessagePart.Text
                        val retained = prior?.takeIf {
                            stage == RegexStage.PERSIST && !display.allowThoughtVariableUpdates &&
                                placement == RegexPlacement.AI_OUTPUT && it.hasThoughtOrigin() &&
                                (part.text == it.text || (!edit && part.text.startsWith(it.text)))
                        }
                        if (retained != null) claimedThought = true
                        var ranges: List<IntRange>? = null
                        val result = rewrite(part.text, (old as? UIMessagePart.Text)?.text, placement) { ranges = it }
                        val updated = part.copy(text = result)
                        when {
                            retained != null -> updated.withOrigins(retained.localOrigins())
                            ranges != null -> updated.withOrigins(checkNotNull(ranges))
                            else -> updated
                        }
                    }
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
