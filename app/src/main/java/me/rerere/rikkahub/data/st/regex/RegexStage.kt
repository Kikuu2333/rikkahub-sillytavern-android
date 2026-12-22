package me.rerere.rikkahub.data.st.regex

/** Only PERSIST may change a message. The other stages start from that stored value. */
enum class RegexStage {
    PERSIST, DISPLAY, REQUEST;

    fun accepts(markdownOnly: Boolean, promptOnly: Boolean): Boolean = when (this) {
        PERSIST -> !markdownOnly && !promptOnly
        DISPLAY -> markdownOnly
        REQUEST -> promptOnly
    }
}
