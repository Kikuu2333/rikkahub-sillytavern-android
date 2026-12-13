package me.rerere.rikkahub.data.st.runtime

/** One immutable snapshot per actual chat/assistant transition, including A → B → A. */
internal class RuntimeBinding(
    val chatId: String? = null,
    val assistantId: String? = null,
    val generation: Long = 0,
) {
    fun bind(chat: String?, assistant: String?): RuntimeBinding =
        if (chat == chatId && assistant == assistantId) this
        else RuntimeBinding(chat, assistant, generation + 1)

    fun matches(conversationId: String?): Boolean = conversationId == null || conversationId == chatId

    fun accepts(
        current: RuntimeBinding,
        target: Any,
        currentView: Any?,
        conversationScoped: Boolean = true,
    ): Boolean = target === currentView && (!conversationScoped || this === current)
}
