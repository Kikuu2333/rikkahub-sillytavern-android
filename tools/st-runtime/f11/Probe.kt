package me.rerere.rikkahub.ui.pages.chat

import java.io.File
import kotlin.uuid.Uuid
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.single
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.runTest
import kotlinx.serialization.json.*
import me.rerere.ai.ui.UIMessage
import me.rerere.rikkahub.data.model.Conversation
import me.rerere.rikkahub.data.model.MessageNode
import me.rerere.rikkahub.data.st.runtime.TavernVariableStore as store

@OptIn(kotlinx.coroutines.ExperimentalCoroutinesApi::class)
fun main(args: Array<String>) = runTest {
    val dir = File(args[0])
    val history = dir.resolve("pages.json")
    store.initialize(dir.resolve("variables.json"), emptyMap(), emptyMap())
    val data = """{"stat_data":{"HP":90,"flag":null,"list":[{},true]},"a/b":"{{incvar::unsafe}}"}"""
    val save = args[1] == "save"
    if (save) {
        val node = MessageNode(messages = listOf(
            UIMessage.assistant("first").copy(mvuData = "{}", mvuRevision = 1),
            UIMessage.assistant("second").copy(mvuData = data, mvuRevision = 7),
        ), selectIndex = 1)
        val chat = Conversation(assistantId = Uuid.random(), messageNodes = listOf(node,
            MessageNode.of(UIMessage.user("next"))))
        history.writeText(Json.encodeToString(chat))
        store.replaceChat(chat.id.toString(), Json.parseToJsonElement(data).jsonObject)
        store.replaceGlobal(buildJsonObject { put("g", 1) })
        store.replaceScoped("script:current", buildJsonObject { put("s", true) })
        check(store.flushNow())
    }
    val chat = Json.decodeFromString<Conversation>(history.readText())
    val flow = MutableStateFlow(chat)
    val observer = VariableObserver(chat.id, setOf("global", "chat", "message", "script:current"))
    val version = store.mutationVersion
    val initial = observer.read(chat, VariableTarget())!!
    check(initial.value.toString() == data)
    check(initial.rows(setOf(""), "").size == 3)
    check(initial.rows(emptySet(), "flag").single().text == "null")
    check(initial.rows(emptySet(), "90").single().path == "/stat_data/HP")
    check(initial.rows(emptySet(), "/list/0").single().text == "{}")
    check(initial.rows(emptySet(), "a/b").single().path == "/a~1b")
    check(initial.rows(emptySet(), "unsafe").single().path == "/a~1b")
    check(observer.read(chat, VariableTarget("global"))!!.value.toString() == """{"g":1}""")
    check(observer.read(chat, VariableTarget("script:current"))!!.value.toString() == """{"s":true}""")
    check(observer.read(chat, VariableTarget("script:other")) == null)
    check(observer.read(chat.copy(id = Uuid.random()), VariableTarget()) == null)
    val (node, user) = chat.messageNodes
    val target = VariableTarget("message", node.id, node.currentMessage.id)
    val empty = target.copy(swipe = node.messages[0].id)
    val unbound = target.copy(node = user.id, swipe = user.currentMessage.id)
    check(observer.read(chat, unbound)!!.value == null)
    check(observer.read(chat, empty)!!.value == JsonObject(emptyMap()))
    check(observer.read(chat, target.copy(swipe = Uuid.random())) == null)
    val first = observer.read(chat, target)!!
    check(first.value.toString() == data && first.revision == 7L)
    check(observer.read(chat, target) === first)
    val changed = node.currentMessage.copy(mvuData = """{"stat_data":{"HP":75}}""", mvuRevision = 8)
    val updated = chat.copy(messageNodes = listOf(node.copy(messages = listOf(node.messages[0],changed)),user))
    val reports = mutableListOf<VariableSample?>()
    val job = launch { observer.watch(flow, target, true).collect { reports.add(it.second) } }
    testScheduler.runCurrent()
    flow.value = updated
    testScheduler.advanceTimeBy(351)
    val diff = reports.last()!!.rows(setOf("", "/stat_data"), "")
    check(diff.single { it.path.endsWith("/HP") }.changed)
    check(diff.single { it.path.endsWith("/flag") }.removed)
    flow.value = chat.copy(id = Uuid.random())
    testScheduler.advanceTimeBy(351)
    check(job.isCompleted && reports.size == 2)
    flow.value = chat
    check(observer.watch(flow, target, false).single().second!!.value == first.value)
    val close = launch { observer.watch(flow, target, true).collect { reports.add(it.second) } }
    testScheduler.runCurrent()
    close.cancelAndJoin()
    testScheduler.advanceTimeBy(1000)
    check(reports.size == 3 && store.mutationVersion == version && !store.macroHas(chat.id.toString(), "unsafe"))
    check(Json.encodeToString(chat) == history.readText())
    println("D14-D16 ${args[1]} chat=${chat.id} node=${node.id} swipe=${target.swipe} v=$version rev=7 OK")
}
