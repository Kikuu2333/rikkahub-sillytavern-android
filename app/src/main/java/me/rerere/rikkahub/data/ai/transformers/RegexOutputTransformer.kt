package me.rerere.rikkahub.data.ai.transformers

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

internal class MessageRegexes(
    private val settings: Settings,
    private val assistant: Assistant,
    modeIds: Set<Uuid>,
    private val conversationId: Uuid?,
    private val consumeVariables: Boolean = true,
) {
    private val scripts = mergeActiveRegexScripts(settings, assistant, modeIds)
    val requestFingerprint = scripts.filter { it.promptOnly }.hashCode()
    private val user = settings.personas.firstOrNull { it.id == settings.activePersonaId }?.name
        ?: settings.displaySetting.userNickname.ifBlank { "User" }
    private val character = assistant.tavernData?.nickname?.ifBlank { null } ?: assistant.name
    private val chatKey = conversationId?.toString()

    // Find patterns, trimStrings and non-persistent stages never authorize writes.
    private fun substitute(value: String): String {
        if ("{{" !in value) return value
        return reads.replace(value) { match ->
            val key = match.groupValues[2].trim()
            when (match.groupValues[1].lowercase()) {
                "user" -> user
                "char" -> character
                "getvar" -> chatKey?.let { TavernVariableStore.macroGet(it, key) }.orEmpty()
                else -> TavernVariableStore.macroGet(null, key).orEmpty()
            }
        }
    }

    private fun storedReplacement(template: String, captures: (String) -> String): String =
        PlaceholderTransformer.substituteStoredVariables(
            settings, assistant, checkNotNull(conversationId), template, captures, ::substitute,
        )

    fun apply(text: String, placement: Int, stage: RegexStage, depth: Int? = null, edit: Boolean = false) =
        RegexScriptEngine.getRegexedString(
            text, scripts, placement, stage, edit, depth, ::substitute,
            storedReplacement = if (consumeVariables && stage == RegexStage.PERSIST && conversationId != null) {
                ::storedReplacement
            } else null,
        )

    fun parts(
        parts: List<UIMessagePart>,
        role: MessageRole,
        stage: RegexStage,
        depth: Int? = null,
        edit: Boolean = false,
        slash: Boolean = false,
        previous: List<UIMessagePart> = emptyList(),
    ): List<UIMessagePart> {
        // The queue reaches this point only on dispatch. Slash commands and greetings
        // have their own evaluators. Provider text is never itself an executable template.
        val consume = consumeVariables && stage == RegexStage.PERSIST && !slash && (edit || role == MessageRole.USER)
        if (scripts.isEmpty() && !consume) return parts
        val placement = when (role) {
            MessageRole.USER -> RegexPlacement.USER_INPUT
            MessageRole.ASSISTANT -> if (slash) RegexPlacement.SLASH_COMMAND else RegexPlacement.AI_OUTPUT
            else -> return parts
        }
        // Streaming appends parts. Non-streaming providers can coalesce the first
        // delta into the last Text, including a continuation's existing prefill.
        fun rewrite(value: String, old: String?, target: Int): String {
            if (edit && old == value) return value
            if (consume && conversationId != null && target != RegexPlacement.REASONING) {
                // ST runs input/edit rules first. Removed text has no authority to write.
                val filtered = apply(value, target, stage, depth, edit)
                return PlaceholderTransformer.substituteStoredVariables(settings, assistant, conversationId, filtered)
            }
            if (old == null || edit) return apply(value, target, stage, depth, edit)
            if (value == old || !value.startsWith(old)) return value
            return old + apply(value.substring(old.length), target, stage, depth, edit)
        }
        return parts.mapIndexed { index, part ->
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
