package me.rerere.rikkahub.data.st.runtime

import java.util.UUID

/** Main-thread only. The panel gets an opaque revision, never the player's private text. */
internal class PanelDraft(
    val chat: String,
    private val read: () -> String?,
    private val write: (String) -> Unit,
) {
    private var observed: String? = null
    private var revision = UUID.randomUUID().toString()

    fun version(): String? {
        val current = read()
        if (observed != current) {
            observed = current
            revision = UUID.randomUUID().toString()
        }
        return revision.takeIf { current != null }
    }

    fun consume(expected: String, sent: String) {
        if (version() == expected && observed == sent) replace(expected, "")
    }

    fun replace(expected: String, text: String): String? {
        if (version() != expected) return null
        if (observed != text) write(text)
        return version()?.takeIf { observed == text }
    }
}
