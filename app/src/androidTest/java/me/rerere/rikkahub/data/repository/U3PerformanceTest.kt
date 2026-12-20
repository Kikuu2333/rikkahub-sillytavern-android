package me.rerere.rikkahub.data.repository

import android.os.Debug
import android.database.sqlite.SQLiteBlobTooBigException
import kotlinx.coroutines.CancellationException
import me.rerere.rikkahub.data.sync.ForeignBackupCompat
import me.rerere.rikkahub.data.db.entity.ConversationEntity
import me.rerere.ai.ui.UIMessagePart
import me.rerere.rikkahub.data.model.bindConfig
import me.rerere.rikkahub.data.model.fillModelSnapshots
import me.rerere.rikkahub.data.datastore.SettingsStore
import me.rerere.rikkahub.service.selectBranch
import me.rerere.rikkahub.service.editBranch
import org.koin.core.context.GlobalContext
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
import kotlinx.coroutines.launch
import kotlinx.coroutines.delay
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
private class Reference(val database: AppDatabase, val messageNodeDAO: MessageNodeDAO, val repo: ConversationRepository) {
    val favoriteDAO = database.favoriteDao()
    val conversationDAO = database.conversationDao()
    val messageFtsManager = MessageFtsManager(database)
    fun conversationToConversationEntity(input: Conversation) = repo.conversationToConversationEntity(input)
    fun conversationEntityToConversation(entity: ConversationEntity, nodes: List<MessageNode>) =
        repo.conversationEntityToConversation(entity, nodes)
    internal suspend fun saveBranchData(chat: Uuid, nodes: List<MessageNode>) {
        database.withTransaction {
            for (node in nodes) {
                check(messageNodeDAO.updateBranchData(
                    chat.toString(), node.id.toString(), JsonInstant.encodeToString(node.messages),
                ) == 1) { "Missing message node ${node.id}" }
            }
        }
    }
    suspend fun getConversationById(uuid: Uuid): Conversation? {
        val entity = conversationDAO.getConversationById(uuid.toString())
        return if (entity != null) {
            val nodes = loadMessageNodes(entity.id)
            conversationEntityToConversation(entity, nodes)
        } else null
    }
    private suspend fun loadMessageNodes(conversationId: String): List<MessageNode> {
        val favoriteNodeIds = favoriteDAO
            .getFavoriteNodeIdsOfConversation(conversationId)
            .mapNotNull { runCatching { Uuid.parse(it) }.getOrNull() }
            .toSet()

        return database.withTransaction {
            val nodes = mutableListOf<MessageNode>()
            var offset = 0
            val pageSize = 64
            while (true) {
                val page = try {
                    messageNodeDAO.getNodesOfConversationPaged(conversationId, pageSize, offset)
                } catch (e: SQLiteBlobTooBigException) {
                    e.printStackTrace()
                    offset += pageSize
                    continue
                } catch (e: CancellationException) {
                    // CancellationException 是 IllegalStateException 的子类，必须先重新抛出，否则取消后会在事务内无限循环
                    throw e
                } catch (e: IllegalStateException) {
                    e.printStackTrace()
                    offset += pageSize
                    continue
                }
                if (page.isEmpty()) break
                page.forEach { entity ->
                    val messages = ForeignBackupCompat.decodeMessages(entity.messages, JsonInstant)
                    val nodeId = Uuid.parse(entity.id)
                    nodes.add(
                        MessageNode(
                            id = nodeId,
                            messages = messages,
                            selectIndex = entity.selectIndex,
                            isFavorite = favoriteNodeIds.contains(nodeId)
                        )
                    )
                }
                offset += page.size
            }
            nodes
        }
    }
    suspend fun updateConversation(conversation: Conversation) {
        database.withTransaction { replaceRows(conversation) }
        messageFtsManager.indexConversation(conversation)
    }
    private suspend fun replaceRows(conversation: Conversation) {
        conversationDAO.update(conversationToConversationEntity(conversation))
        messageNodeDAO.deleteByConversation(conversation.id.toString())
        saveMessageNodes(conversation.id.toString(), conversation.messageNodes)
    }
    private suspend fun saveMessageNodes(conversationId: String, nodes: List<MessageNode>) {
        val entities = nodes.mapIndexed { index, node ->
            MessageNodeEntity(
                id = node.id.toString(),
                conversationId = conversationId,
                nodeIndex = index,
                messages = JsonInstant.encodeToString(node.messages),
                selectIndex = node.selectIndex
            )
        }
        messageNodeDAO.insertAll(entities)
    }
}

private class U22(val database: AppDatabase, val messageNodeDAO: MessageNodeDAO, val repo: ConversationRepository) {
    val favoriteDAO = database.favoriteDao()
    fun checkEpoch(id: Uuid, epoch: Long) = repo.checkEpoch(id, epoch)
    internal suspend fun saveBranchData(chat: Uuid, nodes: List<MessageNode>, expectedEpoch: Long) {
        database.withTransaction {
            checkEpoch(chat, expectedEpoch)
            val original = loadMessageNodes(chat.toString())
            val stored = original.associateBy { it.id }
            val existingIds = original.flatMap { it.messages }.mapTo(hashSetOf()) { it.id }
            val sequence = NodeSequence(chat.toString())
            for (node in nodes) {
                sequence.accept(node)
                val prior = stored[node.id] ?: throw IncompleteHistory(chat.toString(), -1, node.id.toString())
                val ids = node.messages.map { it.id }
                val pending = original.first().id == prior.id &&
                    prior.messages.singleOrNull()?.pendingGreetingNode == prior.id &&
                    ids.drop(1).none { it in existingIds }
                if (prior.messages.map { it.id } != ids &&
                    !(pending && ids.first() == prior.messages.first().id && node.messages.first().pendingGreetingNode == null)
                ) throw IncompleteHistory(chat.toString(), -1, node.id.toString())
                check(messageNodeDAO.updateBranchData(
                    chat.toString(), node.id.toString(), encodeBranches(node.messages),
                ) == 1) { "Missing message node ${node.id}" }
            }
        }
    }
    private suspend fun loadMessageNodes(
        conversationId: String,
        inspection: RescueInspection? = null,
    ): List<MessageNode> {
        val favoriteNodeIds = favoriteDAO
            .getFavoriteNodeIdsOfConversation(conversationId)
            .mapNotNull { runCatching { Uuid.parse(it) }.getOrNull() }
            .toSet()

        return database.withTransaction {
            val sequence = NodeSequence(conversationId)
            val nodes = mutableListOf<MessageNode>()
            val count = checkedHistory(conversationId, 0, null) {
                messageNodeDAO.countNodesOfConversation(conversationId)
            }
            while (sequence.position < count) {
                val offset = sequence.position
                val limit = minOf(64, count - offset)
                val page = checkedHistory(conversationId, offset, null) {
                    messageNodeDAO.getNodesOfConversationPaged(conversationId, limit, offset)
                        .also { require(it.size == limit) }
                }
                for (row in page) {
                    if (row.conversationId != conversationId) throw IncompleteHistory(conversationId, offset, row.id)
                    val node = if (inspection == null) {
                        sequence.read(row.id, row.nodeIndex, row.messages, row.selectIndex)
                    } else checkedHistory(conversationId, sequence.position, row.id) {
                        inspection.inspect(sequence, row.id, row.nodeIndex, row.messages, row.selectIndex)
                    }
                    nodes.add(node.copy(isFavorite = node.id in favoriteNodeIds))
                }
            }
            sequence.finish(count)
            nodes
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
            val html = if (!large) "ordinary" else "<section>" +
                "<article><em>status</em><span>text</span></article>".repeat(320) + "</section>"
            val value = "x".repeat(if (large) 32768 else 64)
            val json = """{"value":"$value"}"""
            val input = Conversation(assistantId = Uuid.random(), messageNodes = List(count) { i ->
                MessageNode(messages = List(3) { UIMessage.assistant(html).copy(mvuData = json) }, selectIndex = i % 3)
            })
            for (impl in listOf("P2H", "U22", "U23")) bench(count, large, impl, input, value)
        }
    }

    @Test fun mixedAndConstrained() = runBlocking<Unit>(Dispatchers.IO) {
        u3Emulator()
        for (restricted in listOf(false, true)) {
            // Bound available managed heap without changing device configuration or production code.
            val held = mutableListOf<ByteArray>()
            if (restricted) {
                val limit = Runtime.getRuntime().maxMemory() / 1024
                while (limit - heap() > 144 * 1024) held.add(ByteArray(1024 * 1024))
            }
            Log.i("HD-U3A", "restricted=$restricted heldMiB=${held.size} availableKiB=${Runtime.getRuntime().maxMemory()/1024 - heap()}")
            for (count in if (restricted) listOf(1000) else listOf(100, 500, 1000)) {
                val input = Conversation(assistantId = Uuid.random(), messageNodes = List(count) { i ->
                    val repeats = when {
                        i == 0 -> 8000
                        i % 10 == 0 -> 640
                        else -> 0
                    }
                    val text = if (repeats == 0) "合成的普通正文。".repeat(32)
                        else "<section>" + "<article><em>status</em><span>text</span></article>".repeat(repeats) + "</section>"
                    val size = when {
                        i % 20 == 0 -> 32768
                        i % 5 == 0 -> 4096
                        else -> 512
                    }
                    val branches = if (i % 20 == 19) 3 else 1
                    MessageNode(messages = List(branches) { UIMessage.assistant(text).copy(
                        mvuData = """{"value":"${"x".repeat(size)}"}""")
                    }, selectIndex = branches - 1)
                })
                for (impl in listOf("P2H", "U23")) bench(count, false, impl, input, "x".repeat(512),
                    if (restricted) "limited" else "mixed")
            }
            check(held.all { it.size == 1024 * 1024 })
            java.lang.ref.Reference.reachabilityFence(held)
        }
    }

    private suspend fun bench(count: Int, large: Boolean, impl: String, input: Conversation, value: String, profile: String = "original") = coroutineScope {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val scope = AppScope()
        val dir = Files.createTempDirectory(context.cacheDir.toPath(), "u3-perf").toFile()
        val db = AppDatabaseFactory.create(context, File(dir, "bench").absolutePath)
        val oldHost = TavernEvents.host
        val tag = "profile=$profile n=$count large=$large impl=$impl"
        try {
            val id = input.id
            val repo = db.u3Repository(scope)
            val old = Reference(db, db.messageNodeDao(), repo)
            val baseline = U22(db, db.messageNodeDao(), repo)
            var source: String? = null
            suspend fun save(changed: List<MessageNode>) {
                when (impl) {
                    "P2H" -> old.saveBranchData(id, changed)
                    "U22" -> baseline.saveBranchData(id, changed, 0)
                    else -> source = repo.saveBranchData(id, changed, 0, source)
                }
            }
            fun bytes() = db.openHelper.writableDatabase.query(
                "SELECT SUM(length(CAST(messages AS BLOB))) FROM message_node"
            ).use { check(it.moveToFirst()); it.getLong(0) }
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

            log("$tag branches=${input.messageNodes.sumOf { it.messages.size }} sizeBytes=${bytes()}")
            val session = ConversationSession(id, input.copy(historyOwner = id), scope, {})
            fun mutate(node: MessageNode, rev: Int) = node.copy(messages = node.messages.mapIndexed { i, msg ->
                if (i == node.selectIndex) msg.copy(mvuData = """{"value":"$value","rev":$rev}""",
                    mvuRevision = rev.toLong()) else msg
            })
            for (batch in listOf(1, 10)) {
                val times = mutableListOf<Long>()
                val peaks = mutableListOf<Long>()
                val gcs = mutableListOf<Long>()
                val rounds = if (impl == "U22") 3 else 20
                val cold = batch == 1
                for (round in 0..rounds) {
                    val changed = input.messageNodes.takeLast(batch).map { mutate(it, 10 * batch + round) }
                    val readBytes = if (impl == "P2H") 0L else bytes()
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
                            save(changed)
                            micros(start)
                        }
                    } finally {
                        sampler.interrupt()
                        sampler.join()
                    }
                    val stats = repo.lastScan
                    val decoded = stats?.decoded ?: if (impl == "P2H") 0 else count
                    check(stats == null || stats.bytes == readBytes)
                    if (impl == "U23") check(decoded == if (cold && round == 0) count else if (round == 0) 1 else batch)
                    val high = maxOf(peak, heap())
                    val collections = gc() - initialGc
                    if (round > 0) {
                        times.add(elapsed)
                        peaks.add(high)
                        gcs.add(collections)
                    }
                    if (round == 0 || round == rounds) {
                        log("$tag batch=$batch round=$round us=$elapsed startKiB=$startHeap peakKiB=$high gc=$collections " +
                            "bytes=$readBytes rows=${if (impl == "P2H") 0 else count} decode=$decoded hits=${stats?.hits ?: 0} changed=${stats?.changed ?: 0}")
                    }
                    val last = db.messageNodeDao().getNodesOfConversationPaged(id.toString(), batch, count - batch)
                    check(last.map { it.messages } == changed.map { encodeBranches(it.messages) })
                }
                log("$tag batch=$batch timesUs=${times.joinToString(",")} peakKiB=${peaks.max()} gcSum=${gcs.sum()} gc3=${gcs.take(3).sum()}")
            }
            run {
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
                    save(listOf(mutate(node, 200)))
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
                        save(listOf(target))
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
            if (profile != "original") {
                val inbox = TavernInbox(id.toString()) {}
                val token = inbox.open()
                TavernEvents.host = inbox
                val node = input.messageNodes.last()
                val ids = setOf(node.id)
                val starts = LongArray(60)
                val delays = mutableListOf<Long>()
                var peakQueue = 0
                var transactions = 0
                val queued = mutableListOf<Int>()
                var lastArrival = 0L
                val started = System.nanoTime()
                val initialGc = gc()
                val high = java.util.concurrent.atomic.AtomicLong(heap())
                val sample = thread {
                    try {
                        while (true) {
                            high.set(maxOf(high.get(), heap()))
                            Thread.sleep(2)
                        }
                    } catch (_: InterruptedException) { }
                }
                try {
                    coroutineScope {
                        for (i in starts.indices) {
                            val launchWriter = synchronized(session) {
                                starts[i] = System.nanoTime()
                                val before = session.state.value
                                val after = before.copy(messageNodes = before.messageNodes.dropLast(1) + mutate(node, 300 + i))
                                val change = MessageChange(after, ids, false)
                                session.publishMessageChange(change)
                                session.eventReceipts.stage(before, change, refreshVariables = true)
                                peakQueue = maxOf(peakQueue, i + 1 - delays.size)
                                if (i % 10 == 9) queued.add(i + 1 - delays.size)
                                session.messageFlush.enqueue(ids, false)
                            }
                            if (launchWriter) launch {
                                session.messageFlush.drain({ throw it }) { targets, content ->
                                    session.saveMutex.withLock {
                                        check(targets == ids && !content)
                                        val (target, receipts) = synchronized(session) {
                                            session.state.value.messageNodes.last() to session.eventReceipts.snapshot(ids)
                                        }
                                        save(listOf(target))
                                        synchronized(session) {
                                            check(inbox.take(token) == "null")
                                            session.eventReceipts.committed(receipts)
                                            repeat(receipts.size) {
                                                check("message_updated" in inbox.take(token))
                                                delays.add(micros(starts[delays.size]))
                                            }
                                            check(inbox.take(token) == "null")
                                        }
                                        transactions++
                                    }
                                }
                            }
                            if (i < starts.lastIndex) delay(50)
                        }
                        lastArrival = System.nanoTime()
                    }
                } finally {
                    sample.interrupt()
                    sample.join()
                }
                val drain = micros(lastArrival)
                val elapsed = micros(started)
                val sorted = delays.sorted()
                check(delays.size == 60 && !session.messageFlush.hasWork())
                check(db.messageNodeDao().getNodesOfConversationPaged(id.toString(), 1, count - 1)
                    .single().messages == encodeBranches(mutate(node, 359).messages))
                log("$tag sustained=60 commits=$transactions outstanding=$peakQueue samples=${queued.joinToString(",")} " +
                    "medianUs=${(sorted[29]+sorted[30])/2} p95Us=${sorted[56]} maxUs=${sorted.last()} tailUs=$drain " +
                    "elapsedUs=$elapsed peakKiB=${high.get()} gc=${gc()-initialGc}")
            }
            // Restore the ten modified rows without warming the proof with an extra scan.
            db.withTransaction {
                for (n in input.messageNodes.takeLast(10)) {
                    check(db.messageNodeDao().updateBranchData(id.toString(), n.id.toString(), encodeBranches(n.messages)) == 1)
                }
            }
            // Separate from the cold write. A new repository on this database has no prior proof.
            val fresh = db.u3Repository(scope)
            val openStart = System.nanoTime()
            val loaded = when (impl) {
                "P2H" -> old.getConversationById(id)
                // Nested reads keep U2.2's original strict full reader without proof publication.
                "U22" -> db.withTransaction { fresh.getConversationById(id) }
                else -> fresh.getConversationById(id)
            }!!
            val readLast = loaded.messageNodes.last()
            val openUs = micros(openStart)
            check(readLast == input.messageNodes.last())
            val changed = listOf(mutate(readLast, 501))
            val afterRead = System.nanoTime()
            if (impl == "U23") fresh.saveBranchData(id, changed, 0, checkNotNull(loaded.loadedHistoryStamp)) else save(changed)
            val postReadUs = micros(afterRead)
            if (impl == "U23") check(fresh.lastScan!!.hits == count && fresh.lastScan!!.decoded == 0)
            log("$tag openUs=$openUs postReadUs=$postReadUs postReadHits=${fresh.lastScan?.hits ?: 0}")
            check(db.messageNodeDao().getNodesOfConversationPaged(id.toString(), 1, count - 1)
                .single().messages == encodeBranches(changed.single().messages))
            check(db.messageNodeDao().updateBranchData(id.toString(), readLast.id.toString(), encodeBranches(readLast.messages)) == 1)
            source = loaded.loadedHistoryStamp
            val settings = GlobalContext.get().get<SettingsStore>().awaitLoaded()
            val owner = ConversationSession(id, input.copy(historyOwner = id), scope, {})
            val fts = MessageFtsManager(db)
            val ftsStart = System.nanoTime()
            db.withTransaction { fts.indexOnCurrentThread(input) }
            log("$tag ftsReplayUs=${micros(ftsStart)}")
            for (kind in listOf("swipe", "edit")) {
                val before = owner.state.value
                val node = before.messageNodes.last()
                val selected = node.messages[(node.selectIndex + 1) % 3]
                val inbox = TavernInbox(id.toString()) {}
                val token = inbox.open()
                TavernEvents.host = inbox
                val operation = TavernEvents.operation(id)
                val initialGc = gc()
                val startKiB = heap()
                var high = startKiB
                val probe = thread {
                    try {
                        while (true) {
                            high = maxOf(high, heap())
                            Thread.sleep(2)
                        }
                    } catch (_: InterruptedException) { }
                }
                val readBytes = bytes()
                val started = System.nanoTime()
                var maxWait = 0L
                val waiting = java.util.concurrent.atomic.AtomicBoolean(true)
                val monitor = thread {
                    while (waiting.get()) {
                        val enter = System.nanoTime()
                        synchronized(owner) { maxWait = maxOf(maxWait, micros(enter)) }
                        Thread.sleep(1)
                    }
                }
                val locked = try {
                    owner.saveMutex.withLock {
                        val waiter = async(start = CoroutineStart.UNDISPATCHED) {
                            owner.saveMutex.withLock { micros(started) }
                        }
                        val witness = if (impl == "U23") repo.editBaseline(id, 0) else null
                        witness?.proof?.requireSource(checkNotNull(source))
                        if (impl == "P2H") check(old.getConversationById(id)!!.messageNodes == before.messageNodes)
                        if (impl == "U22") db.withTransaction { check(repo.getConversationById(id)!!.messageNodes == before.messageNodes) }
                        val read = micros(started)
                        var prepUs = 0L
                        fun change(live: Conversation): Conversation {
                            val changed = if (kind == "swipe") live.selectBranch(node.id, selected.id)
                                else live.editBranch(node.id, node.currentMessage, listOf(UIMessagePart.Text("edited")))
                            val bound = changed.bindConfig(settings).fillModelSnapshots(settings)
                            return when (impl) {
                                "P2H" -> bound
                                "U22" -> bound.normalizeBranches()
                                else -> checkNotNull(witness).prepare(bound)
                            }
                        }
                        var write = 0L
                        var patches = -1
                        if (impl == "P2H") {
                            val value = change(before)
                            check(owner.publishSavedConversation(value, true))
                            prepUs = micros(started) - read
                            val start = System.nanoTime()
                            old.updateConversation(value)
                            write = micros(start)
                        } else {
                            val targets = setOf(node.id)
                            val edit = if (impl == "U22") synchronized(owner) {
                                owner.prepareEdit(before, targets, change = ::change)
                            } else owner.prepareEdit(before, targets, change = ::change)
                            prepUs = micros(started) - read
                            val start = System.nanoTime()
                            try {
                                db.withTransaction {
                                    if (witness == null) {
                                        // Compare against the identical synthetic input without retaining a third graph.
                                        check(repo.getConversationById(id)!!.messageNodes == before.messageNodes)
                                        repo.updateConversation(edit.saved)
                                    } else {
                                        patches = witness.changesFor(edit.saved.messageNodes)?.size ?: -1
                                        source = repo.updateNativeEdit(edit.saved, witness, false)
                                    }
                                    check(owner.reserveCommit(edit))
                                }
                                write = micros(start)
                                check(owner.publishEdit(edit))
                            } finally {
                                owner.releaseCommit(edit)
                            }
                        }
                        check(inbox.take(token) == "null")
                        operation.changes(before, owner.state.value, setOf(node.id), kind == "edit")
                        val delivered = micros(started)
                        check((if (kind == "edit") "message_edited" else "message_swiped") in inbox.take(token))
                        check("message_updated" in inbox.take(token) && inbox.take(token) == "null")
                        log("$tag kind=$kind readUs=$read prepUs=$prepUs writeUs=$write eventUs=$delivered " +
                            "payload=$readBytes patches=$patches decode=${witness?.proof?.stats?.decoded ?: if (impl == "P2H") count else count * 3}")
                        waiter
                    }
                } finally {
                    waiting.set(false)
                    monitor.join()
                    probe.interrupt()
                    probe.join()
                }
                log("$tag kind=$kind lockUs=${locked.await()} monitorUs=$maxWait peakKiB=${maxOf(high, heap())} gc=${gc()-initialGc}")
                val last = db.messageNodeDao().getNodesOfConversationPaged(id.toString(), 1, count - 1).single()
                val result = owner.state.value.messageNodes.last()
                check(last.id == node.id.toString() && last.selectIndex == result.selectIndex && last.messages == encodeBranches(result.messages))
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
