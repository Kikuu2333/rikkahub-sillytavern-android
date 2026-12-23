package me.rerere.rikkahub.data.st.runtime

fun main() {
    var text: String? = "player"
    val draft = PanelDraft("A", { text }, { text = it })
    val a = draft.version()!!
    val b = draft.version()!!
    check(text == "player")
    val next = draft.replace(a, "one")!!
    check(draft.replace(b, "two") == null && text == "one")
    text = "manual"
    draft.consume(next, "one")
    check(draft.replace(next, "stale") == null && text == "manual")
    val other = PanelDraft("B", { text }, { text = it })
    check(other.replace(draft.version()!!, "wrong") == null)
    val send = draft.replace(draft.version()!!, "send")!!
    draft.consume(send, "send")
    check(text == "")
    text = null
    check(draft.version() == null && draft.replace(send, "edit") == null)
    println("draft CAS OK")
}
