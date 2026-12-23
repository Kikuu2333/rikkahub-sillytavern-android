package me.rerere.rikkahub.data.st.runtime

import org.json.JSONArray
import org.json.JSONObject

/** A visible button belongs to one conversation binding, including A → B → A. */
data class TavernScriptButton(
    val scriptId: String,
    val scriptName: String,
    val name: String,
    val event: String,
    val chatId: String,
    val generation: Long,
) {
    internal fun command(): String =
        "window.__rikkaFireScriptButton?.(\"$generation\",${JSONObject.quote(scriptId)},${JSONObject.quote(name)})"
}

internal fun parseScriptButtons(json: String, generation: String, owner: RuntimeBinding): List<TavernScriptButton> {
    val chat = owner.chatId ?: return emptyList()
    if (generation != owner.generation.toString()) return emptyList()
    val rows = JSONArray(json)
    return buildList {
        for (i in 0 until rows.length()) {
            val row = rows.optJSONObject(i) ?: continue
            val id = row.optString("scriptId", "")
            val name = row.optString("name", "")
            if (id.isBlank() || name.isBlank() || !row.optBoolean("visible", true)) continue
            add(TavernScriptButton(id, row.optString("scriptName", id), name,
                row.optString("event", ""), chat, owner.generation))
        }
    }
}
