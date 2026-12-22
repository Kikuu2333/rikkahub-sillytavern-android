package me.rerere.rikkahub

import me.rerere.rikkahub.data.st.runtime.VariableStorage
import org.junit.Rule
import org.junit.rules.TemporaryFolder
import me.rerere.rikkahub.ui.components.ai.SlashVarOp
import me.rerere.rikkahub.ui.components.ai.applyMacroVarSlash
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * 变量斜杠命令语义测试（对齐酒馆官方 variables.js）。
 * context 传 null（纯 JVM 测试环境），文案走内置中文回退。
 */
class MacroVarSlashOpsTest {

    @get:Rule val files = TemporaryFolder()
    private val store by lazy {
        VariableStorage(background = false).apply {
            initialize(files.root.resolve("vars.json"), emptyMap(), emptyMap())
        }
    }

    private val chatKey = "chat-1"

    @Test
    fun `set then get chat variable`() {
        val r1 = applyMacroVarSlash(context = null, store = store, op = SlashVarOp.SET, name = "color", value = "red", chatKey = chatKey)
        assertEquals("color = red", r1)
        assertEquals("red", store.macroGet(chatKey, "color"))

        val version = store.mutationVersion
        val r2 = applyMacroVarSlash(context = null, store = store, op = SlashVarOp.GET, name = "color", value = "", chatKey = chatKey)
        assertEquals("red", r2)
        assertEquals(version, store.mutationVersion)
    }

    @Test
    fun `get missing variable returns placeholder`() {
        val version = store.mutationVersion
        val r = applyMacroVarSlash(context = null, store = store, op = SlashVarOp.GET, name = "missing", value = "", chatKey = chatKey)
        assertEquals("（未设置）", r)
        assertEquals(version, store.mutationVersion)
    }

    @Test
    fun `add performs numeric addition and string concatenation`() {
        applyMacroVarSlash(context = null, store = store, op = SlashVarOp.SET, name = "score", value = "10", chatKey = chatKey)

        val r2 = applyMacroVarSlash(context = null, store = store, op = SlashVarOp.ADD, name = "score", value = "5", chatKey = chatKey)
        assertEquals("15", r2)
        assertEquals("15", store.macroGet(chatKey, "score"))

        val r3 = applyMacroVarSlash(context = null, store = store, op = SlashVarOp.ADD, name = "name", value = "小村", chatKey = chatKey)
        assertEquals("小村", r3)

        val r4 = applyMacroVarSlash(context = null, store = store, op = SlashVarOp.ADD, name = "name", value = "学者", chatKey = chatKey)
        assertEquals("小村学者", r4)
        assertEquals("小村学者", store.macroGet(chatKey, "name"))
    }

    @Test
    fun `inc and dec default to zero`() {
        val r1 = applyMacroVarSlash(context = null, store = store, op = SlashVarOp.INC, name = "count", value = "", chatKey = chatKey)
        assertEquals("1", r1)

        val r2 = applyMacroVarSlash(context = null, store = store, op = SlashVarOp.DEC, name = "count", value = "", chatKey = chatKey)
        assertEquals("0", r2)
    }

    @Test
    fun `flush deletes variable`() {
        applyMacroVarSlash(context = null, store = store, op = SlashVarOp.SET, name = "temp", value = "x", chatKey = chatKey)
        val r2 = applyMacroVarSlash(context = null, store = store, op = SlashVarOp.FLUSH, name = "temp", value = "", chatKey = chatKey)
        assertEquals("已删除 temp", r2)
        assertEquals(null, store.macroGet(chatKey, "temp"))
    }

    @Test
    fun `list shows chat variables`() {
        applyMacroVarSlash(context = null, store = store, op = SlashVarOp.SET, name = "a", value = "1", chatKey = chatKey)
        applyMacroVarSlash(context = null, store = store, op = SlashVarOp.SET, name = "g", value = "9", chatKey = chatKey)

        val version = store.mutationVersion
        val r = applyMacroVarSlash(context = null, store = store, op = SlashVarOp.LIST, name = "", value = "", chatKey = chatKey)
        assertEquals("本对话: a=1、g=9", r)
        assertEquals(version, store.mutationVersion)

        assertTrue(store.getChat("empty").isEmpty())
        val rEmpty = applyMacroVarSlash(context = null, store = store, op = SlashVarOp.LIST, name = "", value = "", chatKey = "empty")
        assertEquals("（暂无变量）", rEmpty)
    }

    @Test
    fun `chat variables are scoped per conversation`() {
        applyMacroVarSlash(context = null, store = store, op = SlashVarOp.SET, name = "secret", value = "v", chatKey = "chat-1")
        val version = store.mutationVersion
        val r = applyMacroVarSlash(context = null, store = store, op = SlashVarOp.GET, name = "secret", value = "", chatKey = "chat-2")
        assertEquals("（未设置）", r)
        assertEquals(version, store.mutationVersion)
    }
}
