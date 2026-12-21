package me.rerere.rikkahub.data.st.runtime

import kotlinx.coroutines.*
import kotlinx.serialization.json.*
import me.rerere.ai.ui.UIMessage
import me.rerere.ai.ui.UIMessagePart
import me.rerere.rikkahub.data.st.runtime.InjectedPromptStore as Store
import org.junit.Assert.*
import org.junit.Test
import kotlin.uuid.Uuid

class DynamicPromptsTest {
    private val chat = Uuid.random().toString()
    private val owner = RuntimeBinding().bind(chat, "actor")
    private var binding = owner
    private val hooks = GenerationHooks("doc", owner, { binding === owner }, { error("F05") })
    private val doc = hooks.injections
    private val frame = doc.open()

    private fun edit(token: String, once: Boolean = false, filter: Boolean = false, source: String = frame) =
        """[{"frame":"$source","id":"id","token":"$token","content":"$token","position":"in_chat","depth":0,"role":"user","shouldScan":true,"once":$once,"hasFilter":$filter}]"""

    private suspend fun start(type: String = "normal") = DynamicPrompts.start(chat, "actor", hooks, type)
    private fun command(id: String, role: String = "system", depth: Int = 0, once: Boolean = false) {
        Store.command(chat, id, Store.InjectedPrompt(id, "chat", depth, role, id, true, once))
    }

    @Test fun frameEpochAndSeparateNamespace() = runBlocking {
        command("id")
        check(doc.edit(edit("one")))
        val other = doc.open()
        check(doc.edit(edit("two", source = other)))
        doc.detach(frame)
        check(!doc.edit(edit("old")))
        start()!!.use { assertEquals("two\nid", it.scan) }
        Store.clearCommands(chat)
        val operation = start()!!
        assertEquals("two", operation.scan)
        binding = owner.bind("B", "actor").bind(chat, "actor")
        check(!doc.edit(edit("wrong", source = other)))
        check(runCatching { operation.validate() }.exceptionOrNull() is CancellationException)
        hooks.close()
        val next = GenerationHooks("new", binding, { true }, { false })
        assertNull(DynamicPrompts.start(chat, "actor", next, "normal"))
        assertNull(DynamicPrompts.start("B", "actor", null, "normal"))
    }

    @Test fun onceClaimAndReplacement() = runBlocking {
        check(doc.edit(edit("first", once = true)))
        for (type in listOf("dryRun","quiet","genraw","impersonate","background")) assertNull(start(type))
        val first = start("continue")!!
        assertNull(start("regenerate"))
        check(doc.edit(edit("second", once = true)))
        first.close()
        first.close()
        val batch = Store.claim(chat, doc)
        Store.finish(batch, consume = false)
        start("regenerate")!!.use { assertEquals("second", it.scan) }
        assertNull(start())
        command("once", once = true)
        val barrier = CompletableDeferred<Unit>()
        val contenders = List(12) { async(Dispatchers.Default) { barrier.await(); start() } }
        barrier.complete(Unit)
        contenders.awaitAll().filterNotNull().single().close()
        assertNull(start())
    }

    @Test fun delayedFilterAndForgery() = runBlocking {
        var count = 0
        check(doc.edit(edit("first", once = true, filter = true)))
        doc.wake = { id ->
            count++
            val requested = Json.parseToJsonElement(doc.read(id)!!).jsonObject.getValue("filters")
            check(doc.edit(edit("replacement")))
            doc.complete(id, requested.toString().replace("first","forged"))
            doc.complete(id, requested.toString())
            true
        }
        start()!!.use { assertEquals("", it.scan) }
        start()!!.use { assertEquals("replacement", it.scan) }
        assertEquals(1,count)
        hooks.close()
    }

    @Test fun abortWindowVsCancelAfterClaim() = runBlocking {
        val ids = mutableListOf<String>()
        doc.wake = { ids.add(it) }
        doc.listening = true
        command("pending", once = true)
        val job = launch(start = CoroutineStart.UNDISPATCHED) { start() }
        job.cancelAndJoin()
        doc.complete(ids.single(), edit("late"))
        assertEquals(0, hooks.size)
        doc.listening = false
        check(doc.edit(edit("deny", once = true, filter = true)))
        val filter = launch(start = CoroutineStart.UNDISPATCHED) { start() }
        assertEquals(2,ids.size)
        hooks.abortAll()
        filter.join()
        assertTrue(filter.isCancelled)
        doc.complete(ids.last(), "[]")
        assertNull(start())
    }

    @Test fun rejectedOrCancelledWindowReleasesStagedFilters() = runBlocking {
        val released = mutableListOf<String>()
        doc.release = { released.addAll(it) }
        doc.listening = true
        doc.wake = { id ->
            val rows = edit("temp", filter = true).dropLast(1) + "," +
                edit("lost", filter = true, source = "detached").drop(1)
            doc.complete(id, rows)
        }
        check(runCatching { start() }.exceptionOrNull() is CancellationException)
        assertEquals(listOf("temp", "lost"), released)
        var request = ""
        doc.wake = { request = it; true }
        val job = launch(start = CoroutineStart.UNDISPATCHED) { start() }
        check(doc.complete(request, edit("cancel", filter = true)))
        job.cancelAndJoin()
        assertEquals(listOf("temp", "lost", "cancel"), released)
        check(!doc.complete(request, edit("late")))
        assertTrue(Store.claim(chat,doc).isEmpty())
        assertEquals(0, doc.pendingCount)
        hooks.close()
    }

    @Test fun timeoutAndMissingCallback() = runBlocking {
        val short = InjectionDocument("short",owner,{ true },30)
        short.listening = true
        var id = ""
        short.wake = { id = it; true }
        check(runCatching { short.before("normal") }.exceptionOrNull() is CancellationException)
        short.complete(id, edit("late"))
        assertNull(short.read(id))
        check(doc.edit(edit("never", filter = true, once = true)))
        start()!!.use { assertEquals("", it.scan) }
        assertNull(start())
    }

    @Test fun croppedChatToolBoundaryAndApproval() = runBlocking {
        val prefix = UIMessage.system("prefix")
        val example = UIMessage.user("example")
        val user = UIMessage.user("actual").copy(mvuData = "private", mvuRevision = 7)
        val tool = UIMessage.assistant("").copy(parts = listOf(UIMessagePart.Tool("call","tool","{}")))
        val rows = listOf(prefix, example, user, tool)
        command("b")
        command("a")
        command("u","user")
        command("z","assistant")
        command("far",depth = 10000)
        command("near",depth = 1)
        val first = start()!!
        val pending = PendingInjections()
        pending.park(tool, first)
        val snapshot = pending.take(tool)!!
        snapshot.checkOwner(chat,"actor",hooks)
        val result = snapshot.insert(rows,listOf(user.id,tool.id),prefix.id)
        assertEquals(listOf("prefix","example","far","near","actual","","z","u","a\nb"), result.map { it.toText() })
        assertSame(user,result[4])
        assertSame(tool,result[5])
        assertEquals("private",user.mvuData)
        pending.park(tool,snapshot)
        assertNull(pending.take(tool.copy(id=Uuid.random())))
        check(runCatching { snapshot.validate() }.isFailure)
        Store.clearCommands(chat)
    }

    @Test fun noJavascriptWithoutFiltersOrListeners() = runBlocking {
        var calls = 0
        doc.wake = { calls++; false }
        repeat(100) { start() }
        val before = System.nanoTime()
        repeat(1000) { assertNull(start()) }
        val middle = System.nanoTime()
        command("plain")
        repeat(1000) { start()!!.close() }
        println("1000 starts ns empty=${middle-before} plain=${System.nanoTime()-middle} JS=$calls")
        assertEquals(0,calls)
        Store.clearCommands(chat)
    }
}
