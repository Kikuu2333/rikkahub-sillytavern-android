package me.rerere.rikkahub.data.ai.transformers

import me.rerere.ai.ui.UIMessage
import me.rerere.rikkahub.data.export.SillyTavernRegexImporter
import me.rerere.rikkahub.data.model.Assistant
import me.rerere.rikkahub.data.model.AssistantAffectScope
import me.rerere.rikkahub.data.st.regex.RegexStage
import me.rerere.rikkahub.data.datastore.Settings
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

class RegexDisplayLayerTest {
    private fun List<UIMessage>.processed(assistant: Assistant, stage: RegexStage): List<UIMessage> {
        val rules = MessageRegexes(Settings(), assistant, emptySet(), null)
        return map { it.copy(parts = rules.parts(it.parts, it.role, stage)) }
    }

    @Test
    fun `markdownOnly card regex only fires on the display layer`() {
        val regexes = SillyTavernRegexImporter.parse(
            """[{"scriptName":"hide","findRegex":"<status>","replaceString":"","placement":[2],"promptOnly":true},
                {"scriptName":"show","findRegex":"<status>","replaceString":"<html><style>div{color:red}</style><div>HP</div></html>","placement":[2],"markdownOnly":true}]"""
        )
        val assistant = Assistant(name = "card", regexes = regexes)
        val greeting = "body<status>"
        val messages = listOf(UIMessage.assistant(greeting))

        val stored = messages.processed(assistant, RegexStage.PERSIST)
        assertEquals(
            "持久化不得展开卡片 HTML（产物会被写回会话）",
            greeting,
            stored[0].toText(),
        )

        assertEquals("body", stored.processed(assistant, RegexStage.REQUEST).single().toText())
        val forDisplay = stored.processed(assistant, RegexStage.DISPLAY)
        assertTrue(
            "显示层必须展开成完整 HTML 文档",
            forDisplay[0].toText().contains("<html") && forDisplay[0].toText().contains("<style"),
        )
    }

    @Test
    fun `a persisted non-idempotent result is inherited without another pass`() {
        val regex = me.rerere.rikkahub.data.model.AssistantRegex(
            id = kotlin.uuid.Uuid.random(),
            name = "dup",
            findRegex = "x",
            replaceString = "xx",
            affectingScope = setOf(AssistantAffectScope.ASSISTANT),
        )
        val assistant = Assistant(name = "a", regexes = listOf(regex))
        val messages = listOf(UIMessage.assistant("x"))
        assertEquals("xx", messages.processed(assistant, RegexStage.PERSIST)[0].toText())
        val stored = messages.processed(assistant, RegexStage.PERSIST)
        assertEquals("xx", stored.processed(assistant, RegexStage.DISPLAY)[0].toText())
        assertEquals("xx", stored.processed(assistant, RegexStage.REQUEST)[0].toText())
    }

    @Test
    fun `the webview display chain carries only the display-layer transformer`() {
        val path = "src/main/java/me/rerere/rikkahub/ui/pages/chat/ChatPage.kt"
        val page = listOf(File(path), File("app/$path")).first { it.isFile }
        val chain = page.readText().substringAfter("stableRows.visualTransforms(").substringBefore("context = context")
        assertTrue("展示链必须用显示层 transformer", chain.contains("RegexVisualTransformer"))
        assertTrue(
            "展示链不得同时带上提示词层 transformer（非幂等规则会被跑两次）",
            !chain.contains("RegexOutputTransformer"),
        )
    }

    @Test
    fun `display layer keeps user messages untouched`() {
        val regex = me.rerere.rikkahub.data.model.AssistantRegex(
            id = kotlin.uuid.Uuid.random(),
            name = "only-assistant",
            findRegex = "hi",
            replaceString = "bye",
            affectingScope = setOf(AssistantAffectScope.ASSISTANT),
            visualOnly = true,
        )
        val assistant = Assistant(name = "a", regexes = listOf(regex))
        val messages = listOf(UIMessage.user("hi"))
        assertEquals("hi", messages.processed(assistant, RegexStage.DISPLAY)[0].toText())
    }
}
