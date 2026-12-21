package me.rerere.rikkahub.data.st.runtime

/** Command keys and JS keys intentionally do not alias, even with a literal script_inject_ prefix. */
internal object InjectedPromptStore {
    data class InjectedPrompt(
        val id: String,
        val position: String,
        val depth: Int,
        val role: String,
        val content: String,
        val shouldScan: Boolean,
        val once: Boolean,
        val hasFilter: Boolean = false,
    ) {
        init {
            require(id.isNotBlank() && depth in 0..10000)
            require(position in setOf("before", "after", "chat", "in_chat", "none"))
            require(role in setOf("system", "user", "assistant"))
        }
    }

    data class Key(val chat: String, val js: Boolean, val id: String) {
        val order = if (js) id else "script_inject_$id"
    }

    class Frame(val document: InjectionDocument, val id: String) {
        @Volatile var alive = true
    }

    class Entry(val key: Key, val prompt: InjectedPrompt, val version: Long, val frame: Frame?, val token: String)
    data class Edit(val frame: Frame, val id: String, val token: String, val prompt: InjectedPrompt?)

    private val rows = mutableMapOf<Key, Entry>()
    private val reserved = mutableSetOf<Long>()
    private var version = 0L

    @Synchronized
    fun command(chat: String, id: String, prompt: InjectedPrompt?) {
        require(chat.isNotBlank())
        val key = Key(chat, false, id)
        if (prompt == null) rows.remove(key)
        else rows[key] = Entry(key, prompt, ++version, null, "")
    }

    @Synchronized
    fun commands(chat: String) = rows.values.filter { it.key.chat == chat && !it.key.js }
        .sortedBy { it.key.order }.map { it.prompt }

    @Synchronized
    fun clearCommands(chat: String) {
        rows.keys.removeAll { it.chat == chat && !it.js }
    }

    @Synchronized
    fun applyEdits(doc: InjectionDocument, edits: List<Edit>, retired: MutableList<String>): Boolean {
        if (!doc.valid() || edits.any { it.frame.document !== doc || !it.frame.alive }) return false
        for ((frame, id, token, prompt) in edits) {
            val key = Key(doc.chat, true, id)
            val old = rows[key]
            val removes = token.isEmpty() || (old != null && old.frame === frame && old.token == token)
            if (old != null && old.prompt.hasFilter && (prompt != null || removes)) retired.add(old.token)
            if (prompt != null) {
                rows[key] = Entry(key, prompt, ++version, frame, token)
            } else if (removes) {
                rows.remove(key)
            }
        }
        return true
    }

    @Synchronized
    fun detach(frame: Frame) {
        frame.alive = false
        rows.values.removeAll { it.frame === frame }
    }

    @Synchronized
    fun claim(chat: String, doc: InjectionDocument?): List<Entry> {
        if (rows.isEmpty()) return emptyList()
        val batch = rows.values.filter {
            it.key.chat == chat && (it.frame == null || it.frame.document === doc && it.frame.alive) &&
                it.version !in reserved
        }.sortedWith(compareBy({ it.key.order }, { it.key.js }))
        batch.filter { it.prompt.once }.forEach { reserved.add(it.version) }
        return batch
    }

    @Synchronized
    fun finish(batch: List<Entry>, consume: Boolean) {
        for (entry in batch) {
            if (!entry.prompt.once || !reserved.remove(entry.version)) continue
            if (consume && rows[entry.key] === entry) rows.remove(entry.key)
        }
    }
}
