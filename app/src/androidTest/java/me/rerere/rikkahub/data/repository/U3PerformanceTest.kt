package me.rerere.rikkahub.data.repository

import android.os.Debug
import android.util.Log
import androidx.room.withTransaction
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import java.io.File
import java.nio.file.Files
import kotlin.concurrent.thread
import kotlin.uuid.Uuid
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.cancel
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.sync.withLock
import kotlinx.serialization.encodeToString
import me.rerere.ai.ui.UIMessage
import me.rerere.rikkahub.AppScope
import me.rerere.rikkahub.data.db.AppDatabase
import me.rerere.rikkahub.data.db.AppDatabaseFactory
import me.rerere.rikkahub.data.db.dao.MessageNodeDAO
import me.rerere.rikkahub.data.db.entity.MessageNodeEntity
import me.rerere.rikkahub.data.db.fts.MessageFtsManager
import me.rerere.rikkahub.data.model.Conversation
import me.rerere.rikkahub.data.model.MessageNode
import me.rerere.rikkahub.data.st.runtime.MessageChange
import me.rerere.rikkahub.data.st.runtime.TavernEvents
import me.rerere.rikkahub.data.st.runtime.TavernInbox
import me.rerere.rikkahub.service.ConversationSession
import me.rerere.rikkahub.utils.JsonInstant
import org.junit.Test
import org.junit.runner.RunWith

// Reference copied from 13b315e61, run only against a separate synthetic database.
private class Reference(val database: AppDatabase, val messageNodeDAO: MessageNodeDAO) {
    internal suspend fun saveBranchData(chat: Uuid, nodes: List<MessageNode>) {
        database.withTransaction {
            for (node in nodes) {
                check(messageNodeDAO.updateBranchData(
                    chat.toString(), node.id.toString(), JsonInstant.encodeToString(node.messages),
                ) == 1) { "Missing message node ${node.id}" }
            }
        }
    }
}

private fun heap() = Runtime.getRuntime().let { (it.totalMemory() - it.freeMemory()) / 1024 }
private fun gc() = checkNotNull(Debug.getRuntimeStat("art.gc.gc-count")).toLong()
private fun micros(since: Long) = (System.nanoTime() - since) / 1000
private fun log(value: String) = Log.i("HD-U3A", value)

@RunWith(AndroidJUnit4::class)
class U3PerformanceTest {
    @Test fun branchTransactions() = runBlocking(Dispatchers.IO) {
        u3Emulator()
        log("maxHeapKiB=${Runtime.getRuntime().maxMemory()/1024}")
        for (large in listOf(false, true)) for (count in listOf(100, 500, 1000)) {
            for (candidate in listOf(false, true)) bench(count, large, candidate)
        }
    }

    private suspend fun bench(count: Int, large: Boolean, candidate: Boolean) = coroutineScope {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val scope = AppScope()
        val dir = Files.createTempDirectory(context.cacheDir.toPath(), "u3-perf").toFile()
        val db = AppDatabaseFactory.create(context, File(dir, "bench").absolutePath)
        val oldHost = TavernEvents.host
        val tag = "n=$count large=$large impl=" + if (candidate) "U21" else "P2H"
        try {
            val html = if (!large) "ordinary" else "<section>" +
                "<article><em>status</em><span>text</span></article>".repeat(320) + "</section>"
            val value = "x".repeat(if (large) 32768 else 64)
            val json = """{"value":"$value"}"""
            val input = Conversation(assistantId = Uuid.random(), messageNodes = List(count) { i ->
                MessageNode(messages = List(3) { UIMessage.assistant(html).copy(mvuData = json) }, selectIndex = i % 3)
            })
            val id = input.id
            val repo = db.u3Repository(scope)
            val old = Reference(db, db.messageNodeDao())
            // Bound setup memory independently of the measured branch save.
            repo.insertConversation(input.copy(messageNodes = emptyList()))
            db.withTransaction {
                input.messageNodes.withIndex().chunked(16).forEach { chunk ->
                    db.messageNodeDao().insertAll(chunk.map { (i, node) ->
                        MessageNodeEntity(node.id.toString(), id.toString(), i, encodeBranches(node.messages), node.selectIndex)
                    })
                }
                MessageFtsManager(db).indexOnCurrentThread(input)
            }
            check(db.messageNodeDao().countNodesOfConversation(id.toString()) == count)
            log("$tag seeded")
            val session = ConversationSession(id, input.copy(historyOwner = id), scope, {})
            fun mutate(node: MessageNode, rev: Int) = node.copy(messages = node.messages.mapIndexed { i, msg ->
                if (i == node.selectIndex) msg.copy(mvuData = """{"value":"$value","rev":$rev}""",
                    mvuRevision = rev.toLong()) else msg
            })
            for (batch in listOf(1, 10)) {
                for (round in 0..3) {
                    val changed = input.messageNodes.takeLast(batch).map { mutate(it, 10 * batch + round) }
                    val startHeap = heap()
                    val initialGc = gc()
                    var peak = startHeap
                    val sampler = thread {
                        try {
                            while (true) {
                                peak = maxOf(peak, heap())
                                Thread.sleep(2)
                            }
                        } catch (_: InterruptedException) { /* measured interval ended */ }
                    }
                    val elapsed = try {
                        session.saveMutex.withLock {
                            val start = System.nanoTime()
                            if (candidate) repo.saveBranchData(id, changed, 0) else old.saveBranchData(id, changed)
                            micros(start)
                        }
                    } finally {
                        sampler.interrupt()
                        sampler.join()
                    }
                    if (round > 0) log("$tag batch=$batch round=$round us=$elapsed startKiB=$startHeap peakKiB=${maxOf(peak, heap())} gc=${gc()-initialGc}")
                    val last = db.messageNodeDao().getNodesOfConversationPaged(id.toString(), batch, count - batch)
                    check(last.map { it.messages } == changed.map { encodeBranches(it.messages) })
                }
            }
            if (candidate) {
                // Queue four revisions during a real save. A separate waiter measures mutex contention.
                val inbox = TavernInbox(id.toString()) {}
                val token = inbox.open()
                TavernEvents.host = inbox
                val node = input.messageNodes.last()
                val ids = setOf(node.id)
                val started = System.nanoTime()
                val wait = session.saveMutex.withLock {
                    val waiter = async(start = CoroutineStart.UNDISPATCHED) {
                        session.saveMutex.withLock { micros(started) }
                    }
                    for (rev in 201..204) {
                        val before = session.state.value
                        val after = before.copy(messageNodes = before.messageNodes.dropLast(1) + mutate(node, rev))
                        val change = MessageChange(after, ids, false)
                        session.publishMessageChange(change)
                        session.eventReceipts.stage(before, change, refreshVariables = true)
                        check(session.messageFlush.enqueue(ids, false) == (rev == 201))
                    }
                    repo.saveBranchData(id, listOf(mutate(node, 200)), 0)
                    waiter
                }
                val waited = wait.await()
                var commits = 0
                session.messageFlush.drain({ throw it }) { targets, content ->
                    session.saveMutex.withLock {
                        check(targets == ids && !content)
                        val receipts = session.eventReceipts.snapshot(ids)
                        check(receipts.size == 4 && inbox.take(token) == "null")
                        val target = session.state.value.messageNodes.last()
                        val queued = micros(started)
                        repo.saveBranchData(id, listOf(target), 0)
                        val committed = micros(started)
                        check(inbox.take(token) == "null")
                        session.eventReceipts.committed(receipts)
                        val delivered = micros(started)
                        repeat(4) { check("message_updated" in inbox.take(token)) }
                        check(inbox.take(token) == "null")
                        check(db.messageNodeDao().getNodesOfConversationPaged(id.toString(), 1, count - 1)
                            .single().messages == encodeBranches(mutate(node, 204).messages))
                        commits++
                        log("$tag lockUs=$waited queueUs=$queued commitUs=$committed eventUs=$delivered receipts=4")
                    }
                }
                check(commits == 1)
            }
        } finally {
            TavernEvents.host = oldHost
            db.close()
            scope.cancel()
            dir.deleteRecursively()
        }
        Unit
    }
}
