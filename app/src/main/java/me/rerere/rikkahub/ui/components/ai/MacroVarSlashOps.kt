package me.rerere.rikkahub.ui.components.ai

import android.content.Context
import me.rerere.rikkahub.R
import me.rerere.rikkahub.data.st.runtime.TavernVariableStore
import me.rerere.rikkahub.data.st.runtime.VariableStorage

/**
 * 变量斜杠命令操作（对齐酒馆官方 variables.js 的变量家族语义）。
 * 仅本对话级：以 conversationId 为作用域，跨对话隔离。
 */
enum class SlashVarOp {
    SET,
    GET,
    ADD,
    INC,
    DEC,
    FLUSH,
    LIST,
}

internal fun applyMacroVarSlash(
    context: Context?,
    op: SlashVarOp,
    name: String,
    value: String,
    chatKey: String,
    store: VariableStorage = TavernVariableStore,
): String {
    fun str(id: Int, vararg args: Any): String = context?.getString(id, *args) ?: when (id) {
        R.string.slash_var_unset -> "（未设置）"
        R.string.slash_var_deleted -> "已删除 ${args.getOrNull(0) ?: ""}"
        R.string.slash_var_empty -> "（暂无变量）"
        R.string.slash_var_list_prefix -> "本对话: "
        R.string.slash_field_sep -> "、"
        else -> ""
    }

    return when (op) {
        SlashVarOp.SET -> {
            store.macroSet(chatKey, name, value)
            "$name = $value"
        }
        SlashVarOp.GET -> store.macroGet(chatKey, name) ?: str(R.string.slash_var_unset)
        SlashVarOp.ADD -> store.macroAdd(chatKey, name, value)
        SlashVarOp.INC -> store.macroInc(chatKey, name)
        SlashVarOp.DEC -> store.macroDec(chatKey, name)
        SlashVarOp.FLUSH -> {
            store.macroDelete(chatKey, name)
            str(R.string.slash_var_deleted, name)
        }
        SlashVarOp.LIST -> {
            val chat = store.getChat(chatKey)
            if (chat.isEmpty()) str(R.string.slash_var_empty)
            else str(R.string.slash_var_list_prefix) + chat.entries.joinToString(str(R.string.slash_field_sep)) { (k, v) ->
                k + "=" + ((v as? kotlinx.serialization.json.JsonPrimitive)?.content ?: v.toString())
            }
        }
    }
}
