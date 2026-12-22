package me.rerere.rikkahub.data.ai.transformers

import me.rerere.ai.core.MessageRole
import me.rerere.ai.ui.UIMessage
import me.rerere.ai.ui.UIMessagePart
import me.rerere.rikkahub.data.model.Assistant
import me.rerere.rikkahub.data.model.AssistantAffectScope
import me.rerere.rikkahub.data.model.AssistantRegex
import me.rerere.rikkahub.data.datastore.Settings
import org.junit.Assert.assertEquals
import org.junit.Test
import kotlin.uuid.Uuid

class RegexStreamingTailTest {
    private fun List<UIMessage>.finish(assistant: Assistant): List<UIMessage> {
        val rules = MessageRegexes(Settings(), assistant, emptySet(), null)
        return rules.finishTail(this, previous = null)
    }

    private fun toolRegex() = AssistantRegex(
        id = Uuid.random(),
        name = "tool-tag",
        findRegex = "<tool>[\\s\\S]*?</tool>",
        replaceString = "🔧 工具调用中...",
        affectingScope = setOf(AssistantAffectScope.ASSISTANT),
    )

    @Test
    fun `finished tail applies regex to the generating message`() {
        val assistant = Assistant(name = "a", regexes = listOf(toolRegex()))
        val streaming = listOf(
            UIMessage.user("hi"),
            UIMessage.assistant("done"),
            UIMessage(
                role = MessageRole.ASSISTANT,
                parts = listOf(UIMessagePart.Text("let me check <tool>search_web</tool>")),
            ),
        )
        val applied = streaming.finish(assistant)
        assertEquals("let me check 🔧 工具调用中...", applied.last().toText())
        assertEquals("hi", applied[0].toText())
        assertEquals("done", applied[1].toText())
    }

    @Test
    fun `finished tail keeps already replaced history intact`() {
        val assistant = Assistant(name = "a", regexes = listOf(toolRegex()))
        val streaming = listOf(
            UIMessage.user("hi"),
            UIMessage.assistant("already 🔧 工具调用中... done"),
            UIMessage.assistant("<tool>run</tool>"),
        )
        val applied = streaming.finish(assistant)
        assertEquals("already 🔧 工具调用中... done", applied[1].toText())
        assertEquals("🔧 工具调用中...", applied.last().toText())
    }

    @Test
    fun `finished tail skips when the last message is not assistant`() {
        val assistant = Assistant(name = "a", regexes = listOf(toolRegex()))
        val messages = listOf(
            UIMessage.assistant("earlier <tool>x</tool>"),
            UIMessage.user("ask <tool>y</tool>"),
        )
        assertEquals(messages, messages.finish(assistant))
    }
}
