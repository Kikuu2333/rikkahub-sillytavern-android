package me.rerere.rikkahub.data.st.runtime

import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonPrimitive
import me.rerere.ai.ui.UIMessage
import me.rerere.ai.ui.UIMessagePart
import me.rerere.rikkahub.data.ai.VariableUpdateFilter
import me.rerere.rikkahub.data.ai.withOrigins
import me.rerere.rikkahub.data.ai.transformers.MessageRegexes
import me.rerere.rikkahub.data.ai.transformers.finishTail
import me.rerere.rikkahub.data.datastore.Settings
import me.rerere.rikkahub.data.model.Assistant
import me.rerere.rikkahub.data.model.AssistantRegex
import me.rerere.rikkahub.data.model.AssistantAffectScope
import me.rerere.rikkahub.data.model.CustomThoughtSettings
import me.rerere.rikkahub.data.model.CustomThoughtRule
import me.rerere.rikkahub.data.st.macro.MacroDefinitions
import me.rerere.rikkahub.data.st.macro.MacroEngine
import me.rerere.rikkahub.data.st.macro.MacroEnv
import me.rerere.rikkahub.data.datastore.DisplaySetting
import me.rerere.rikkahub.data.model.Conversation
import me.rerere.rikkahub.data.model.toMessageNode
import me.rerere.rikkahub.service.ConversationSession
import me.rerere.rikkahub.service.GenerationMessageTargets
import me.rerere.rikkahub.service.deleteBranches
import me.rerere.rikkahub.service.selectBranch
import kotlin.uuid.Uuid

/** Line-oriented bridge for tools/st-runtime/mvu-browser.cjs. No Android or Room. */
object TavernBrowserFixture {
    @JvmStatic
    fun main(args: Array<String>) = runBlocking {
        val settings = SettingsVariableDocument()
        val variables = VariableStorage(background = false)
        val dir = java.nio.file.Files.createTempDirectory("mvu").toFile().apply { deleteOnExit() }
        variables.initialize(dir.resolve("vars.json"), emptyMap(), emptyMap())
        val lab = "lab" in args
        val initial = UIMessage.assistant(if (lab) "变量兼容性实验开始。" else "Welcome").copy(
            mvuData = if (lab) {
                """{"stat_data":{"计数器":0,"好感度":50,"事件发生":false},"schema":{"type":"object","properties":{"计数器":{"type":"number"},"好感度":{"type":"number"},"事件发生":{"type":"boolean"}}},"initialized_lorebooks":{},"display_data":{},"delta_data":{}}"""
            } else """{"stat_data":{"count":0},"schema":{"type":"object","properties":{"count":{"type":"number"}}},"initialized_lorebooks":{},"display_data":{},"delta_data":{}}""",
        )
        val chat = System.getenv("F10_RESTORE")?.let {
            Json.decodeFromString<Conversation>(java.io.File(it).readText())
        } ?: Conversation(assistantId = Uuid.random(), messageNodes = listOf(initial.toMessageNode()))
        var display = DisplaySetting(
            allowThoughtVariableUpdates = "thought" !in args,
            customThought = CustomThoughtSettings(rules = listOf(CustomThoughtRule(startTag = "<cot>", endTag = "</cot>"))),
        )
        val env = MacroEnv()
        MacroDefinitions.registerAll()
        val seeded = if ("thought" in args) {
            fun rule(from: String, to: String) = AssistantRegex(
                id = Uuid.random(), findRegex = from, replaceString = to,
                affectingScope = setOf(AssistantAffectScope.ASSISTANT),
            )
            val regex = MessageRegexes(Settings(displaySetting = display), Assistant(regexes = listOf(
                rule("<cot>x</cot>", ""), rule("prefix", "longer-prefix"),
            )), emptySet(), chat.id, storage = variables)
            fun persist(source: String) = regex.finishTail(listOf(UIMessage.assistant(source)), null).single().toMessageNode()
            val image = UIMessagePart.Image("uri")
            fun hidden(value: String) = UIMessagePart.Text(value).withOrigins(listOf(0..5))
            fun row(vararg parts: UIMessagePart) = UIMessage.assistant("").copy(parts = parts.toList()).toMessageNode()
            chat.copy(messageNodes = chat.messageNodes + listOf(
                row(hidden("secret"), image),
                row(hidden("secretA"), hidden("secretB")),
                row(hidden("secretX"), image, hidden("secretY")),
                row(UIMessagePart.Text("secretX"), image, UIMessagePart.Text("ordinary")),
                persist("""prefix_.set<cot>x</cot>("hp",0);"""),
                row(UIMessagePart.Text("""longer-prefix_.set("hp",0);""")),
                persist("""<cot>x</cot><cot>_.set("hp",3);</cot>"""),
                row(hidden("secret"), UIMessagePart.Text("body")),
                row(UIMessagePart.Text("secret")),
                row(UIMessagePart.Text("<cot>A"), UIMessagePart.Text("B</cot>"), UIMessagePart.Text("<cot>C</cot>")),
            ))
        } else chat
        val session = ConversationSession(chat.id, seeded, this, {})
        val state = session.state
        var wake = false
        val inbox = TavernInbox(chat.id.toString()) { wake = true }
        var attached = true
        if ("page" in args) TavernEvents.page = inbox else TavernEvents.host = inbox
        var observeReceipts = false
        val port = TavernMessagePort(
            inbox.chat, { state.value.messageRows(null, it) },
            VariableUpdateFilter({ state.value }, { display }),
        ) { payload, valid ->
            check(valid())
            val change = state.value.patchMessages(payload, emptyList())
            if (observeReceipts) session.eventReceipts.stage(state.value, change)
            if (change.nodes.isNotEmpty()) session.publishMessageChange(change)
            true
        }

        fun turn(regenerate: Boolean) {
            val events = TavernEvents.operation(chat.id)
            if (!regenerate) {
                val user = UIMessage.user(if (lab) "请用 XML 和 JSONPatch 把计数器加一。" else "next turn").toMessageNode()
                session.updateConversation(state.value.copy(messageNodes = state.value.messageNodes + user))
                events.insert(user)
            }
            val base = state.value
            val history = if (regenerate) base.currentMessages.dropLast(1) else base.currentMessages
            val targets = GenerationMessageTargets(base)
            events.start(if (regenerate) "regenerate" else "normal")
            val delta = if (regenerate) 5 else 1
            val body = if (lab) {
                """
                    测试第一轮。
                    <UpdateVariable>
                    <JSONPatch>
                    [{"op":"delta","path":"/计数器","value":$delta}]
                    </JSONPatch>
                    </UpdateVariable>

                    <StatusPlaceHolderImpl/>
                """.trimIndent()
            } else {
                """reply <UpdateVariable><JSONPatch>[{"op":"delta","path":"/count","value":$delta}]</JSONPatch></UpdateVariable>"""
            }
            val reply = if (lab && "reason" in args) {
                val text = body.substringBefore("\n\n<StatusPlaceHolderImpl/>")
                UIMessage.assistant(text).copy(parts = listOf(UIMessagePart.Reasoning("test"), UIMessagePart.Text(text)))
            } else UIMessage.assistant(if (lab) "\n$body\n" else body)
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
                "segments" -> {
                    val (text, address) = Json.decodeFromString<List<String>>(payload)
                    port.variableFilter!!.segments(text, address, "1") ?: "null"
                }
                "allow" -> { display = display.copy(allowThoughtVariableUpdates = payload == "true"); "ok" }
                "expand" -> Json.encodeToString(MacroEngine.evaluate(payload, env))
                "local" -> Json.encodeToString(env.variables.local.get(payload))
                "parts" -> port.variableFilter!!.parts(payload) ?: "null"
                "text" -> Json.encodeToString(port.variableFilter!!.text(payload))
                "version" -> variables.mutationVersion.toString()
                "aggregate" -> {
                    val parts = Json.parseToJsonElement(payload).jsonArray.map { it.jsonPrimitive.content }
                    val binding = RuntimeBinding(inbox.chat, chat.assistantId.toString(), 1)
                    port.allVariables(binding, variables, parts[1], parts[2]) { inbox.ownsDocument(parts[0]) }
                }
                "buttons" -> {
                    val parts = Json.parseToJsonElement(payload).jsonArray.map { it.jsonPrimitive.content }
                    val owner = RuntimeBinding(inbox.chat, null, 1)
                    val buttons = parseScriptButtons(parts[0], parts[1], owner)
                    org.json.JSONArray(buttons.map { it.command() }).toString()
                }
                "open" -> inbox.open()
                "settingsOpen" -> { settings.navigate(true); settings.key }
                "settingsClose" -> { settings.close(payload); "true" }
                "settingsVariables" -> runCatching {
                    val parts = Json.parseToJsonElement(payload).jsonArray.map { it.jsonPrimitive.content }
                    variables.request(null, parts[1], parts[2]) { settings.accepts(parts[0]) }
                }.getOrDefault("")
                "variables" -> runCatching {
                    val parts = Json.parseToJsonElement(payload).jsonArray.map { it.jsonPrimitive.content }
                    variables.request(inbox.chat, parts[1], parts[2]) { inbox.ownsDocument(parts[0]) }
                }.getOrDefault("")
                "take" -> inbox.take(payload)
                "read" -> port.rows(payload, "1")
                "commit" -> port.write(payload, "1") { attached }.toString()
                "releasePage" -> {
                    inbox.close()
                    TavernEvents.page = null
                    attached = false
                    "ok"
                }
                "hostRead" -> port.rows(payload, "2")
                "snapshot" -> Json.encodeToString(state.value)
                "send" -> {
                    val user = UIMessage.user("next").toMessageNode()
                    session.updateConversation(state.value.copy(messageNodes = state.value.messageNodes + user))
                    TavernEvents.operation(chat.id).insert(user)
                    "ok"
                }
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
                "delete", "truncate" -> {
                    val node = state.value.messageNodes.last()
                    val ids = if (request[0].jsonPrimitive.content == "truncate") {
                        node.messages.map { it.id }.toSet()
                    } else setOf(node.currentMessage.id)
                    val deleted = state.value.deleteBranches(mapOf(node.id to ids))
                    check(session.publishSavedConversation(deleted, allowShrink = true))
                    "ok"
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
