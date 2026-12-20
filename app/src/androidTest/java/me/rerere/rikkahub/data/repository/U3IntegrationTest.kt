package me.rerere.rikkahub.data.repository

import android.os.Build
import kotlinx.coroutines.launch
import kotlinx.coroutines.Job
import me.rerere.ai.ui.UIMessagePart
import me.rerere.rikkahub.data.sync.DatabaseBackup
import android.util.Log
import androidx.room.withTransaction
import kotlinx.coroutines.delay
import kotlinx.coroutines.withTimeout
import me.rerere.rikkahub.data.st.runtime.MessageChange
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import java.io.File
import java.nio.file.Files
import kotlin.uuid.Uuid
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.cancel
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withContext
import me.rerere.ai.ui.UIMessage
import me.rerere.rikkahub.AppScope
import me.rerere.rikkahub.data.datastore.SettingsStore
import me.rerere.rikkahub.data.datastore.getCurrentAssistant
import me.rerere.rikkahub.data.db.AppDatabase
import me.rerere.rikkahub.data.db.AppDatabaseFactory
import me.rerere.rikkahub.data.db.dao.MessageNodeDAO
import me.rerere.rikkahub.data.db.entity.MessageNodeEntity
import me.rerere.rikkahub.data.db.fts.MessageFtsManager
import me.rerere.rikkahub.data.files.FilesManager
import me.rerere.rikkahub.data.model.Conversation
import me.rerere.rikkahub.data.model.MessageNode
import me.rerere.rikkahub.data.model.replacePrefixWithSummaries
import me.rerere.rikkahub.data.st.runtime.TavernEvents
import me.rerere.rikkahub.data.st.runtime.TavernInbox
import me.rerere.rikkahub.service.ChatService
import me.rerere.rikkahub.ui.pages.rescue.RescueVM
import org.junit.Test
import org.junit.runner.RunWith
import org.koin.core.context.GlobalContext

// Tests using the process-wide graph are restricted to a newly created CI emulator.
internal fun u3Emulator() {
    check(InstrumentationRegistry.getArguments().getString("u3a") == "fresh-avd")
    check(Build.HARDWARE in listOf("ranchu", "goldfish"))
    check(Build.SUPPORTED_ABIS.first() == "x86_64")
    check(InstrumentationRegistry.getInstrumentation().targetContext.packageName.endsWith(".debug"))
}

internal fun u3History(n: Int, assistant: Uuid = Uuid.random()) =
    Conversation(assistantId = assistant, messageNodes = List(n) { i ->
        MessageNode(messages = List(2) { b ->
            UIMessage.assistant("indexed $i branch $b").copy(mvuData = """{"i":$i,"b":$b,"test":"😀"}""")
        }, selectIndex = i % 2)
    })

internal fun AppDatabase.u3Repository(scope: AppScope, nodes: MessageNodeDAO = messageNodeDao()) =
    ConversationRepository(conversationDao(), nodes, favoriteDao(), this,
        FilesManager(InstrumentationRegistry.getInstrumentation().targetContext,
            FilesRepository(managedFileDao()), GenMediaRepository(genMediaDao()), scope),
        MessageFtsManager(this))

private fun AppDatabase.indexed(chat: String) = openHelper.writableDatabase.query(
    "SELECT message_id, text FROM message_fts WHERE conversation_id=? ORDER BY message_id", arrayOf(chat)
).use { c -> buildList { while (c.moveToNext()) add(c.getString(0) to c.getString(1)) } }

private suspend fun AppDatabase.failIndex(block: suspend () -> Unit) {
    val sql = openHelper.writableDatabase
    sql.execSQL("CREATE TRIGGER u3_fail BEFORE INSERT ON message_fts_content BEGIN SELECT RAISE(ABORT,'U3A FTS'); END")
    try {
        val error = runCatching { block() }.exceptionOrNull()
        check(error != null && error.stackTrace.any { it.className.endsWith("MessageFtsManager") }) {
            "Expected failure in production FTS writer, got ${error?.javaClass}"
        }
        Log.i("HD-U3A", "FTS injection reached writer: ${error.javaClass.simpleName}")
    } finally {
        sql.execSQL("DROP TRIGGER u3_fail")
    }
}

@RunWith(AndroidJUnit4::class)
class U3IntegrationTest {
    @Test fun nativeFtsRollbackAndPaging() = runBlocking(Dispatchers.IO) {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val dir = Files.createTempDirectory(context.cacheDir.toPath(), "u3a").toFile()
        val path = File(dir, "db").absolutePath
        val scope = AppScope()
        val input = u3History(67)
        val id = input.id
        val key = id.toString()
        try {
            val db = AppDatabaseFactory.create(context, path)
            val expected = try {
                val dao = db.messageNodeDao()
                val repo = db.u3Repository(scope)
                repo.insertConversation(input)
                val base = checkNotNull(repo.getConversationById(id))
                val rows = dao.getNodesOfConversation(key)
                val index = db.indexed(key)
                check(rows.size == 67 && index.size == 134)
                val sql = db.openHelper.writableDatabase
                check(sql.javaClass.name.startsWith("io.requery."))
                sql.query("SELECT sqlite_version(), count(*) FROM message_fts WHERE message_fts MATCH 'indexed'").use {
                    check(it.moveToFirst() && it.getInt(1) == 134)
                    Log.i("HD-U3A", "driver=${sql.javaClass.name} sqlite=${it.getString(0)} simpleMatches=134")
                }
                val maps = File("/proc/self/maps").readText()
                for (name in listOf("libsqlite3x.so", "libsimple.so")) {
                    check(name in maps)
                    Log.i("HD-U3A", "loaded=$name")
                }
                val short = object : MessageNodeDAO by dao {
                    override suspend fun getNodesOfConversationPaged(
                        conversationId: String, limit: Int, offset: Int
                    ): List<MessageNodeEntity> {
                        val page = dao.getNodesOfConversationPaged(conversationId, limit, offset)
                        return if (offset == 64) page.dropLast(1) else page
                    }
                }
                val partial = db.u3Repository(scope, short)
                check(runCatching { partial.updateConversation(base) }.exceptionOrNull() is IncompleteHistory)
                check(dao.getNodesOfConversation(key) == rows)
                val changed = base.copy(title = "must roll back", messageNodes = base.messageNodes.dropLast(1))
                db.failIndex { repo.updateConversation(changed, allowShrink = true) }
                check(dao.getNodesOfConversation(key) == rows && db.indexed(key) == index)
                check(repo.getConversationById(id)?.title == base.title)
                db.failIndex { repo.updateIfUnchanged(base, base.messageNodes + u3History(1).messageNodes) }
                check(dao.getNodesOfConversation(key) == rows && db.indexed(key) == index)
                val plan = repo.inspectRescue(id)
                val first = base.messageNodes.first()
                db.failIndex { repo.applyRescue(plan, RescueAction.Delete(first.id, first.currentMessage.id)) }
                check(dao.getNodesOfConversation(key) == rows && db.indexed(key) == index)
                rows to index
            } finally {
                db.close()
            }
            val reopened = AppDatabaseFactory.create(context, path)
            try {
                check(reopened.messageNodeDao().getNodesOfConversation(key) == expected.first)
                check(reopened.indexed(key) == expected.second)
            } finally {
                reopened.close()
            }
        } finally {
            scope.cancel()
            dir.deleteRecursively()
        }
    }

    @Test fun serviceFlushWaitsForDatabaseBeforeAcknowledging() = runBlocking<Unit>(Dispatchers.IO) {
        u3Emulator()
        val graph = GlobalContext.get()
        val service = graph.get<ChatService>()
        val repo = graph.get<ConversationRepository>()
        val db = graph.get<AppDatabase>()
        val input = u3History(100, graph.get<SettingsStore>().awaitLoaded().getCurrentAssistant().id)
        val id = input.id
        val key = id.toString()
        val inbox = TavernInbox(key) {}
        val token = inbox.open()
        val host = TavernEvents.host
        repo.insertConversation(input)
        service.addConversationReference(id)
        try {
            service.initializeConversation(id)
            val live = service.getConversationFlow(id)
            val rows = db.messageNodeDao().getNodesOfConversation(key)
            TavernEvents.host = inbox
            val started = System.nanoTime()
            db.withTransaction {
                for (rev in 1L..4L) {
                    check(service.commitMessageData(id, valid = { true }, refreshVariables = true) { before ->
                        val last = before.messageNodes.last()
                        val changed = last.copy(messages = last.messages.mapIndexed { i, m ->
                            if (i != last.selectIndex) m else m.copy(mvuRevision = rev, mvuData = """{"rev":$rev}""")
                        })
                        MessageChange(before.copy(messageNodes = before.messageNodes.dropLast(1) + changed), setOf(last.id), false)
                    })
                }
                check(live.value.messageNodes.last().currentMessage.mvuRevision == 4L)
                check(db.messageNodeDao().getNodesOfConversation(key) == rows && inbox.take(token) == "null")
            }
            val released = System.nanoTime()
            withTimeout(30_000) {
                repeat(4) {
                    var event = inbox.take(token)
                    while (event == "null") {
                        delay(1)
                        event = inbox.take(token)
                    }
                    check("message_updated" in event)
                }
            }
            val delivered = System.nanoTime()
            val after = db.messageNodeDao().getNodesOfConversation(key)
            check(after == rows.dropLast(1) + rows.last().copy(messages = encodeBranches(live.value.messageNodes.last().messages)))
            check(inbox.take(token) == "null")
            Log.i("HD-U3A", "ChatService queued=4 ack=4 gateUs=${(released-started)/1000} totalUs=${(delivered-started)/1000}")
        } finally {
            TavernEvents.host = host
            service.removeConversationReference(id)
        }
    }

    @Test fun foregroundFailureMustNotLeakIntoNextSwipe() = runBlocking(Dispatchers.IO) {
        u3Emulator()
        val graph = GlobalContext.get()
        withContext(Dispatchers.Main) { graph.get<RescueVM>() }
        val service = graph.get<ChatService>()
        val repo = graph.get<ConversationRepository>()
        val db = graph.get<AppDatabase>()
        val input = u3History(2, graph.get<SettingsStore>().awaitLoaded().getCurrentAssistant().id)
        val id = input.id
        val key = id.toString()
        val inbox = TavernInbox(key) {}
        val token = inbox.open()
        val host = TavernEvents.host
        repo.insertConversation(input)
        service.addConversationReference(id)
        try {
            service.initializeConversation(id)
            val live = service.getConversationFlow(id)
            val rows = db.messageNodeDao().getNodesOfConversation(key)
            val index = db.indexed(key)
            val victim = input.messageNodes[0].messages[1].id
            TavernEvents.host = inbox
            db.failIndex { service.deleteMessage(id, victim) }
            val retained = live.value.messageNodes.first().messages.any { it.id == victim }
            check(rows == db.messageNodeDao().getNodesOfConversation(key) && index == db.indexed(key))
            check(inbox.take(token) == "null")
            Log.i("HD-U3A", "failed deletion: memoryRetained=$retained diskRetained=true indexRetained=true events=0")
            val other = input.messageNodes[1]
            service.selectMessageBranch(id, other.id, other.messages[0].id)
            val events = generateSequence { inbox.take(token).takeUnless { it == "null" } }.toList()
            val saved = db.messageNodeDao().getNodesOfConversation(key)
            val present = saved.first() == rows.first()
            Log.i("HD-U3A", "after unrelated swipe: firstRowIntact=$present indexIntact=${db.indexed(key) == index} events=${events.size}")
            check(present && retained && saved[1] == rows[1].copy(selectIndex = 0) && db.indexed(key) == index) {
                "A failed deletion may not be persisted by a subsequent independent swipe"
            }
            check(events.size == 2 && "message_swiped" in events.first() && "message_updated" in events.last())
        } finally {
            TavernEvents.host = host
            service.removeConversationReference(id)
        }
    }

    @Test fun foregroundFailureMatrixAndRetry() = runBlocking<Unit>(Dispatchers.IO) {
        u3Emulator()
        val graph = GlobalContext.get()
        val service = graph.get<ChatService>()
        val repo = graph.get<ConversationRepository>()
        val db = graph.get<AppDatabase>()
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val assistant = graph.get<SettingsStore>().awaitLoaded().getCurrentAssistant().id
        val host = TavernEvents.host
        for (kind in listOf("unselected", "selected", "node", "swipe", "edit")) {
            val input = u3History(2, assistant)
            val id = input.id
            val key = id.toString()
            val inbox = TavernInbox(key) { if (kind == "edit") error("injected wake failure") }
            val token = inbox.open()
            fun events() = generateSequence { inbox.take(token).takeUnless { it == "null" } }
                .map { it.substringAfter("\"name\":\"").substringBefore('"') }.toList()
            repo.insertConversation(input)
            service.addConversationReference(id)
            try {
                service.initializeConversation(id)
                val live = service.getConversationFlow(id)
                val initial = live.value
                val first = initial.messageNodes.first()
                val other = initial.messageNodes.last()
                val rows = db.messageNodeDao().getNodesOfConversation(key)
                val index = db.indexed(key)
                TavernEvents.host = inbox
                suspend fun attempt() {
                    when (kind) {
                        "unselected" -> service.deleteMessage(id, first.messages[1].id)
                        "selected" -> service.deleteMessage(id, first.currentMessage.id)
                        "node" -> service.deleteMessages(id, first.messages.map { it.id })
                        "swipe" -> service.selectMessageBranch(id, first.id, first.messages[1].id)
                        "edit" -> service.editMessage(id, first.currentMessage.id, listOf(UIMessagePart.Text("new text")))
                    }
                }
                db.failIndex { attempt() }
                check(initial == live.value && rows == db.messageNodeDao().getNodesOfConversation(key))
                check(index == db.indexed(key) && events().isEmpty())
                service.selectMessageBranch(id, other.id, other.messages.first().id)
                check(live.value.messageNodes == listOf(first, other.copy(selectIndex = 0)))
                check(db.messageNodeDao().getNodesOfConversation(key) == listOf(rows[0], rows[1].copy(selectIndex = 0)))
                check(index == db.indexed(key) && events() == listOf("message_swiped", "message_updated"))
                attempt()
                val names = events()
                check(names == when (kind) {
                    "unselected" -> listOf("message_swipe_deleted", "message_updated")
                    "selected" -> listOf("message_swipe_deleted", "message_swiped", "message_updated")
                    "node" -> listOf("message_deleted")
                    "swipe" -> listOf("message_swiped", "message_updated")
                    else -> listOf("message_edited", "message_updated")
                }) { "$kind receipts: $names" }
                val nodes = live.value.messageNodes
                val expectedFirst = when (kind) {
                    "node" -> null
                    "swipe" -> first.copy(selectIndex = 1)
                    "edit" -> {
                        val edit = nodes.first().currentMessage
                        check(edit.id !in first.messages.map { it.id } && edit.parts == listOf(UIMessagePart.Text("new text")))
                        first.copy(messages = first.messages + edit, selectIndex = 2)
                    }
                    else -> first.copy(messages = listOf(first.messages[if (kind == "selected") 1 else 0]), selectIndex = 0)
                }
                check(nodes == listOfNotNull(expectedFirst, other.copy(selectIndex = 0)))
                val expectedRows = nodes.mapIndexed { i, n ->
                    MessageNodeEntity(n.id.toString(), key, i, encodeBranches(n.messages), n.selectIndex)
                }
                val expectedIndex = nodes.flatMap { n -> n.messages.map {
                    it.id.toString() to it.parts.filterIsInstance<UIMessagePart.Text>().joinToString("\n") { part -> part.text }
                } }.sortedBy { it.first }
                check(db.messageNodeDao().getNodesOfConversation(key) == expectedRows && db.indexed(key) == expectedIndex)
                val dir = Files.createTempDirectory(context.cacheDir.toPath(), "committed").toFile()
                try {
                    val file = File(dir, "snapshot")
                    DatabaseBackup.createSnapshot(db.openHelper.writableDatabase, file)
                    val reopened = AppDatabaseFactory.create(context, file.absolutePath)
                    try {
                        check(reopened.messageNodeDao().getNodesOfConversation(key) == expectedRows)
                        check(reopened.indexed(key) == expectedIndex)
                    } finally {
                        reopened.close()
                    }
                } finally {
                    dir.deleteRecursively()
                }
                Log.i("HD-U3A", "$kind rollback + independent swipe + retry + reopen OK: $names")
            } finally {
                TavernEvents.host = host
                service.removeConversationReference(id)
            }
        }
    }

    @Test fun cancelOrChangeVariablesWhileSaveIsBlocked() = runBlocking<Unit>(Dispatchers.IO) {
        u3Emulator()
        val graph = GlobalContext.get()
        val service = graph.get<ChatService>()
        val repo = graph.get<ConversationRepository>()
        val db = graph.get<AppDatabase>()
        val input = u3History(2, graph.get<SettingsStore>().awaitLoaded().getCurrentAssistant().id)
        val id = input.id
        val key = id.toString()
        val inbox = TavernInbox(key) {}
        val token = inbox.open()
        val host = TavernEvents.host
        val scope = this
        repo.insertConversation(input)
        service.addConversationReference(id)
        try {
            service.initializeConversation(id)
            val session = service.acquireSessionForBackground(id)
            val before = session.state.value
            val first = before.messageNodes.first()
            val rows = db.messageNodeDao().getNodesOfConversation(key)
            val index = db.indexed(key)
            TavernEvents.host = inbox
            for (cancel in listOf(true, false)) {
                lateinit var writer: Job
                db.withTransaction {
                    // Do not inherit Room's transaction context. The real save must wait for this writer.
                    writer = scope.launch(Dispatchers.IO) {
                        service.selectMessageBranch(id, first.id, first.messages.last().id)
                    }
                    withTimeout(10_000) { while (!session.saveMutex.isLocked) delay(1) }
                    if (cancel) writer.cancel() else {
                        check(service.commitMessageData(id, valid = { true }, refreshVariables = true) { live ->
                            val updated = first.currentMessage.copy(mvuRevision = 1L, mvuData = """{"v":1}""")
                            val node = first.copy(messages = listOf(updated, first.messages.last()))
                            MessageChange(live.copy(messageNodes = listOf(node, live.messageNodes.last())), setOf(node.id), false)
                        })
                    }
                    check(inbox.take(token) == "null")
                }
                writer.join()
                if (cancel) {
                    check(writer.isCancelled && session.state.value == before && inbox.take(token) == "null")
                    check(db.messageNodeDao().getNodesOfConversation(key) == rows && db.indexed(key) == index)
                }
            }
            val node = session.state.value.messageNodes.first()
            check(node.selectIndex == 1 && node.messages.first().mvuData == """{"v":1}""")
            check(db.messageNodeDao().getNodesOfConversation(key) == listOf(
                rows.first().copy(messages = encodeBranches(node.messages), selectIndex = 1), rows.last()))
            check(db.indexed(key) == index)
            for (name in listOf("message_updated", "message_swiped", "message_updated")) {
                check(name in inbox.take(token))
            }
            withTimeout(10_000) { while (session.messageFlush.hasWork()) delay(1) }
            check(inbox.take(token) == "null")
            Log.i("HD-U3A", "cancel rollback, concurrent F03, receipt order and deduplication OK")
        } finally {
            TavernEvents.host = host
            service.removeConversationReference(id)
        }
    }

    @Test fun shrinkFailuresDoNotPublishTruncationOrCompression() = runBlocking<Unit>(Dispatchers.IO) {
        u3Emulator()
        val graph = GlobalContext.get()
        val service = graph.get<ChatService>()
        val repo = graph.get<ConversationRepository>()
        val db = graph.get<AppDatabase>()
        val input = u3History(3, graph.get<SettingsStore>().awaitLoaded().getCurrentAssistant().id)
        val id = input.id
        val key = id.toString()
        repo.insertConversation(input)
        service.addConversationReference(id)
        try {
            service.initializeConversation(id)
            val live = service.getConversationFlow(id)
            val original = live.value
            val rows = db.messageNodeDao().getNodesOfConversation(key)
            val index = db.indexed(key)
            val shortened = original.copy(messageNodes = original.messageNodes.take(2))
            val summary = checkNotNull(original.replacePrefixWithSummaries(original.messageNodes[1].id, listOf("checkpoint")))
            for (change in listOf(shortened, summary)) {
                db.failIndex { service.saveConversation(id, change, allowShrink = true, shrinkFrom = original) }
                check(live.value == original && db.messageNodeDao().getNodesOfConversation(key) == rows)
                check(db.indexed(key) == index)
            }
            service.saveConversation(id, summary, allowShrink = true, shrinkFrom = original)
            check(live.value.messageNodes == summary.messageNodes)
            val committed = db.messageNodeDao().getNodesOfConversation(key)
            check(committed.map { it.messages } == summary.messageNodes.map { encodeBranches(it.messages) })
            val failed = runCatching {
                service.saveConversation(id, shortened, allowShrink = true, shrinkFrom = original)
            }
            check(failed.isFailure && live.value.messageNodes == summary.messageNodes)
            check(committed == db.messageNodeDao().getNodesOfConversation(key))
        } finally {
            service.removeConversationReference(id)
        }
    }

    @Test fun committedBeforeNotificationCannotBeOverwritten() = runBlocking<Unit>(Dispatchers.IO) {
        u3Emulator()
        val graph = GlobalContext.get()
        val service = graph.get<ChatService>()
        val repo = graph.get<ConversationRepository>()
        val db = graph.get<AppDatabase>()
        val assistant = graph.get<SettingsStore>().awaitLoaded().getCurrentAssistant().id
        val host = TavernEvents.host
        val unsafe = mutableListOf<String>()
        for (kind in listOf("appendSwipe", "appendEdit", "appendDelete", "variable", "branch", "selection")) {
            val input = u3History(2, assistant)
            val id = input.id
            val key = id.toString()
            val inbox = TavernInbox(key) {}
            val token = inbox.open()
            repo.insertConversation(input)
            service.addConversationReference(id)
            try {
                service.initializeConversation(id)
                val live = service.getConversationFlow(id)
                val initial = live.value
                val first = initial.messageNodes.first()
                val base = checkNotNull(repo.getConversationById(id))
                val other = base.messageNodes.last()
                val extra = UIMessage.assistant("external indexed").copy(mvuData = """{"revision":99}""")
                val appended = when (kind) {
                    "variable" -> {
                        repo.saveBranchData(id, listOf(other.copy(messages = other.messages.map {
                            it.copy(mvuData = extra.mvuData)
                        })), base.rescueEpoch)
                        null
                    }
                    "branch", "selection" -> {
                        val changed = if (kind == "branch") other.copy(messages = other.messages + extra)
                            else other.copy(selectIndex = 0)
                        repo.updateConversation(base.copy(messageNodes = base.messageNodes.dropLast(1) + changed))
                        null
                    }
                    else -> checkNotNull(repo.updateIfUnchanged(base, base.messageNodes +
                        MessageNode(messages = listOf(extra), selectIndex = 0)))
                }
                // Hold the notification. Only the committed database is current at this point.
                val rows = db.messageNodeDao().getNodesOfConversation(key)
                val index = db.indexed(key)
                check(initial == live.value && rows.last().messages != encodeBranches(other.messages) ||
                    initial == live.value && kind == "selection" && rows.last().selectIndex == 0)
                if (appended != null) check(rows.size == 3 && index.any { it.first == extra.id.toString() })
                TavernEvents.host = inbox
                suspend fun act() {
                    when (kind) {
                        "appendEdit" -> service.editMessage(id, first.currentMessage.id, listOf(UIMessagePart.Text("edited")))
                        "appendDelete" -> service.deleteMessages(id, first.messages.map { it.id })
                        else -> service.selectMessageBranch(id, first.id, first.messages[1].id)
                    }
                }
                val failure = runCatching { act() }.exceptionOrNull()
                val saved = db.messageNodeDao().getNodesOfConversation(key)
                val indexed = db.indexed(key) == index
                val silent = inbox.take(token) == "null"
                Log.i("HD-U3A", "window=$kind rejected=${failure != null} rows=${rows.size}->${saved.size} " +
                    "raw=${saved == rows} fts=$indexed silent=$silent live=${initial == live.value}")
                if (failure !is StaleHistory || saved != rows || !indexed || !silent || initial != live.value) {
                    unsafe.add(kind)
                    continue
                }
                if (appended != null) {
                    service.publishConversationUpdate(appended)
                    check(live.value.messageNodes == appended.messageNodes)
                    act()
                    val retried = db.messageNodeDao().getNodesOfConversation(key)
                    val offset = if (kind == "appendDelete") 1 else 0
                    check(retried.size == rows.size - offset)
                    check(retried.takeLast(2) == rows.takeLast(2).map { it.copy(nodeIndex = it.nodeIndex - offset) })
                    check(db.indexed(key).any { it.first == extra.id.toString() })
                    check(inbox.take(token) != "null")
                }
            } finally {
                TavernEvents.host = host
                service.removeConversationReference(id)
            }
        }
        check(unsafe.isEmpty()) { "Stale writes: $unsafe" }
    }

    @Test fun localGenerationCanLeadDiskWithoutGrantingStaleWrites() = runBlocking<Unit>(Dispatchers.IO) {
        u3Emulator()
        val graph = GlobalContext.get()
        val service = graph.get<ChatService>()
        val repo = graph.get<ConversationRepository>()
        val db = graph.get<AppDatabase>()
        val input = u3History(2, graph.get<SettingsStore>().awaitLoaded().getCurrentAssistant().id)
        val id = input.id
        val key = id.toString()
        repo.insertConversation(input)
        service.addConversationReference(id)
        try {
            service.initializeConversation(id)
            val live = service.getConversationFlow(id)
            val rows = db.messageNodeDao().getNodesOfConversation(key)
            val first = live.value.messageNodes.first()
            val extra = UIMessage.assistant("new streamed response").copy(mvuData = """{"local":1}""")
            val pending = MessageNode(messages = listOf(extra), selectIndex = 0)
            service.updateConversationState(id) { it.copy(messageNodes = it.messageNodes + pending) }
            check(db.messageNodeDao().getNodesOfConversation(key) == rows)
            service.selectMessageBranch(id, first.id, first.messages[1].id)
            val saved = db.messageNodeDao().getNodesOfConversation(key)
            check(saved.size == 3 && saved.take(2) == listOf(rows.first().copy(selectIndex = 1), rows.last()))
            check(saved.last().id == pending.id.toString() && saved.last().messages == encodeBranches(pending.messages))
            check(db.indexed(key).any { it.first == extra.id.toString() })
            service.saveConversation(id, live.value)
            check(saved == db.messageNodeDao().getNodesOfConversation(key))
            service.deleteMessage(id, extra.id)
            check(db.messageNodeDao().getNodesOfConversation(key) == saved.take(2))
            check(db.indexed(key).none { it.first == extra.id.toString() })
            check(live.value.messageNodes == checkNotNull(repo.getConversationById(id)).messageNodes)
        } finally {
            service.removeConversationReference(id)
        }
    }
}
