package me.rerere.rikkahub.data.st.runtime

import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonPrimitive
import me.rerere.ai.ui.UIMessage
import me.rerere.ai.ui.UIMessagePart
import me.rerere.rikkahub.data.model.Conversation
import me.rerere.rikkahub.data.model.toMessageNode
import me.rerere.rikkahub.service.ConversationSession
import me.rerere.rikkahub.service.GenerationMessageTargets
import me.rerere.rikkahub.service.selectBranch
import kotlin.uuid.Uuid

/** Line-oriented bridge for tools/st-runtime/mvu-browser.cjs. No Android or Room. */
object TavernBrowserFixture {
    @JvmStatic
    fun main(args: Array<String>) = runBlocking {
        val initial = UIMessage.assistant("Welcome").copy(
            mvuData = """{"stat_data":{"count":0},"schema":{"type":"object","properties":{"count":{"type":"number"}}},"initialized_lorebooks":{},"display_data":{},"delta_data":{}}""",
        )
        val chat = Conversation(assistantId = Uuid.random(), messageNodes = listOf(initial.toMessageNode()))
        val session = ConversationSession(chat.id, chat, this, {})
        val state = session.state
        var wake = false
        val inbox = TavernInbox(chat.id.toString()) { wake = true }
        TavernEvents.host = inbox
        var observeReceipts = false
        val port = TavernMessagePort(inbox.chat, { state.value.messageRows(null, it) }) { payload, valid ->
            check(valid())
            val change = state.value.patchMessages(payload, emptyList())
            if (observeReceipts) session.eventReceipts.stage(state.value, change)
            if (change.nodes.isNotEmpty()) session.publishMessageChange(change)
            true
        }

        fun turn(regenerate: Boolean) {
            val events = TavernEvents.operation(chat.id)
            if (!regenerate) {
                val user = UIMessage.user("next turn").toMessageNode()
                session.updateConversation(state.value.copy(messageNodes = state.value.messageNodes + user))
                events.insert(user)
            }
            val base = state.value
            val history = if (regenerate) base.currentMessages.dropLast(1) else base.currentMessages
            val targets = GenerationMessageTargets(base)
            events.start(if (regenerate) "regenerate" else "normal")
            val delta = if (regenerate) 5 else 1
            val reply = UIMessage.assistant(
                """reply <UpdateVariable><JSONPatch>[{"op":"delta","path":"/count","value":$delta}]</JSONPatch></UpdateVariable>""",
            )
            val partial = reply.copy(parts = listOf(UIMessagePart.Text("reply")))
            for (chunk in listOf(partial, reply)) {
                session.updateConversation(targets.merge(state.value, history + chunk))
            }
            events.terminal(reply)
            events.complete(state.value)
            events.complete(state.value)
        }

        for (line in generateSequence(::readlnOrNull)) {
            val request = Json.parseToJsonElement(line).jsonArray
            val payload = request[1].jsonPrimitive.content
            val result = when (request[0].jsonPrimitive.content) {
                "chat" -> inbox.chat
                "open" -> inbox.open()
                "take" -> inbox.take(payload)
                "read" -> port.rows(payload, "1")
                "commit" -> port.write(payload, "1") { true }.toString()
                "turn" -> {
                    wake = false
                    turn(payload == "regenerate")
                    if (wake) "wake" else "idle"
                }
                "observe" -> {
                    observeReceipts = true
                    "ok"
                }
                "saved" -> {
                    val batch = session.eventReceipts.snapshot()
                    repeat(2) { session.eventReceipts.committed(batch) }
                    batch.size.toString()
                }
                "switch" -> {
                    val node = state.value.messageNodes.last()
                    session.updateConversation(state.value.selectBranch(node.id, node.messages.first().id))
                    "ok"
                }
                else -> error("Unexpected request")
            }
            println(result)
        }
    }
}
