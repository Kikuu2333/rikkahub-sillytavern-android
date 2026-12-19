package me.rerere.rikkahub.data.repository

import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import java.io.File
import java.nio.file.Files
import kotlin.uuid.Uuid
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.cancel
import kotlinx.coroutines.runBlocking
import me.rerere.ai.ui.UIMessage
import me.rerere.rikkahub.AppScope
import me.rerere.rikkahub.data.db.AppDatabase
import me.rerere.rikkahub.data.db.AppDatabaseFactory
import me.rerere.rikkahub.data.db.fts.MessageFtsManager
import me.rerere.rikkahub.data.db.entity.FavoriteEntity
import me.rerere.rikkahub.data.files.FilesManager
import me.rerere.rikkahub.data.model.Conversation
import me.rerere.rikkahub.data.model.MessageNode
import me.rerere.rikkahub.data.sync.DatabaseBackup
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import org.junit.runner.RunWith

/** Never open the user's database. Exercise Room, the requery driver, FTS and staged snapshots together. */
@RunWith(AndroidJUnit4::class)
class HistoryIntegrityRoomTest {
    private val context = InstrumentationRegistry.getInstrumentation().targetContext

    private suspend fun <T> withDatabase(file: File, block: suspend (AppDatabase) -> T): T {
        val db = AppDatabaseFactory.create(context, file.absolutePath)
        return try {
            block(db)
        } finally {
            db.close()
        }
    }

    private suspend fun refused(block: suspend () -> Unit) {
        try {
            block()
            error("Incomplete history was accepted")
        } catch (_: IncompleteHistory) {
            // Expected. Raw rows are compared by the caller.
        }
    }

    @Test fun sparseUpgradeRequiresExplicitRecoveryAndInvalidatesOldSnapshots() = runBlocking(Dispatchers.IO) {
        val directory = Files.createTempDirectory(context.cacheDir.toPath(), "u21-room-").toFile()
        val file = File(directory, "sparse")
        val scope = AppScope()
        fun repository(db: AppDatabase) = ConversationRepository(
            db.conversationDao(), db.messageNodeDao(), db.favoriteDao(), db,
            FilesManager(context, FilesRepository(db.managedFileDao()), GenMediaRepository(db.genMediaDao()), scope),
            MessageFtsManager(db),
        )
        val input = Conversation(assistantId = Uuid.random(), messageNodes = List(4) { floor ->
            MessageNode(messages = List(if (floor == 1) 1 else 2) { swipe ->
                UIMessage.assistant("message-$floor-$swipe").copy(mvuData = """{"i":$floor,"b":$swipe}""")
            }, selectIndex = if (floor == 1) 0 else 1)
        })
        val id = input.id
        try {
            val expected = withDatabase(file) { db ->
                val repo = repository(db)
                val dao = db.messageNodeDao()
                repo.insertConversation(input)
                val before = checkNotNull(repo.getConversationById(id))
                val raw = dao.getNodesOfConversation(id.toString())
                for (row in raw) {
                    db.favoriteDao().upsert(FavoriteEntity(
                        id = Uuid.random().toString(), type = "node", refKey = "node:$id:${row.id}",
                        refJson = "{}", snapshotJson = "{}", createdAt = 1, updatedAt = 1,
                    ))
                }
                dao.deleteById(raw[1].id) // Exactly the P2H last-swipe DAO operation.
                val sparse = raw.filterIndexed { i, _ -> i != 1 }
                refused { repo.getConversationById(id) }
                val plan = repo.inspectRescue(id)
                check(plan.sparse)
                refused { repo.applyRescue(plan, RescueAction.Clear) }
                assertEquals(sparse, dao.getNodesOfConversation(id.toString()))
                dao.update(raw[2].copy(nodeIndex = 0))
                refused { repo.inspectRescue(id) }
                dao.update(raw[2].copy(messages = "["))
                refused { repo.applyRescue(plan, RescueAction.Reindex) }
                dao.update(raw[2])
                val saved = checkNotNull(repo.applyRescue(plan, RescueAction.Reindex))
                assertNull(repo.applyRescue(plan, RescueAction.Reindex))
                refused { repo.updateConversation(before, true) }
                refused { repo.saveBranchData(id, listOf(before.messageNodes.first()), before.rescueEpoch) }
                assertNull(repo.updateIfUnchanged(before, before.messageNodes))
                val missing = RescueAction.Delete(saved.messageNodes.first().id, Uuid.random())
                assertNull(repo.applyRescue(repo.inspectRescue(id), missing))
                assertEquals(sparse.map { it.id }.toSet(), db.favoriteDao().getFavoriteNodeIdsOfConversation(id.toString()).toSet())
                db.openHelper.writableDatabase.query("SELECT message_id FROM message_fts").use { cursor ->
                    val found = mutableSetOf<String>()
                    while (cursor.moveToNext()) found += cursor.getString(0)
                    assertEquals(saved.messageNodes.flatMap { n -> n.messages.map { it.id.toString() } }.toSet(), found)
                }
                sparse.mapIndexed { index, row -> row.copy(nodeIndex = index) }
            }
            withDatabase(file) { db ->
                assertEquals(expected, db.messageNodeDao().getNodesOfConversation(id.toString()))
                val restored = checkNotNull(repository(db).getConversationById(id))
                assertEquals(expected.map { it.messages }, restored.messageNodes.map { encodeBranches(it.messages) })
            }
        } finally {
            scope.cancel()
            directory.deleteRecursively()
        }
    }

    @Test fun damagedPageCannotReplaceHistoryOrEnterRestore() = runBlocking(Dispatchers.IO) {
        val directory = Files.createTempDirectory(context.cacheDir.toPath(), "u2-room-").toFile()
        val scope = AppScope()
        fun repository(db: AppDatabase) = ConversationRepository(
            db.conversationDao(), db.messageNodeDao(), db.favoriteDao(), db,
            FilesManager(context, FilesRepository(db.managedFileDao()), GenMediaRepository(db.genMediaDao()), scope),
            MessageFtsManager(db),
        )
        val file = File(directory, "source")
        val good = File(directory, "clean")
        val bad = File(directory, "broken")
        val input = Conversation(assistantId = Uuid.random(), messageNodes = List(67) { floor ->
            MessageNode(messages = List(2) { swipe ->
                UIMessage.assistant("内容😀").copy(mvuData = """{"floor":$floor,"branch":$swipe}""")
            }, selectIndex = floor % 2)
        })
        val id = input.id
        try {
            val expected = withDatabase(file) { db ->
                val repo = repository(db)
                val dao = db.messageNodeDao()
                repo.insertConversation(input)
                val base = checkNotNull(repo.getConversationById(id))
                repo.updateConversation(base)
                val first = base.messageNodes.first()
                val dirty = first.copy(messages = first.messages.map { it.copy(mvuData = "😀\uD800") })
                repo.saveBranchData(id, listOf(dirty), base.rescueEpoch)
                assertNull(repo.updateIfUnchanged(base, base.messageNodes))
                val clean = checkNotNull(repo.getConversationById(id))
                assertEquals("😀�", clean.messageNodes.first().currentMessage.mvuData)
                val raw = dao.getNodesOfConversation(id.toString())
                assertEquals(67, raw.size)
                DatabaseBackup.createSnapshot(db.openHelper.writableDatabase, good)
                for (index in listOf(0, 1, 63, 64, 66)) {
                    val damaged = raw[index].copy(messages = "[")
                    dao.update(damaged)
                    refused { repo.getConversationById(id) }
                    refused { repo.saveBranchData(id, listOf(first), base.rescueEpoch) }
                    refused { repo.updateConversation(clean, allowShrink = true) }
                    refused { repo.updateIfUnchanged(clean, clean.messageNodes) }
                    assertEquals(raw.toMutableList().apply { set(index, damaged) }, dao.getNodesOfConversation(id.toString()))
                    if (index == 64) DatabaseBackup.createSnapshot(db.openHelper.writableDatabase, bad)
                    dao.update(raw[index])
                }
                raw
            }
            refused { DatabaseBackup.upgradeToCurrent(context, bad) }
            DatabaseBackup.upgradeToCurrent(context, good)
            for (snapshot in listOf(file, good)) {
                withDatabase(snapshot) { db ->
                    assertEquals(expected, db.messageNodeDao().getNodesOfConversation(id.toString()))
                    val restored = checkNotNull(repository(db).getConversationById(id))
                    assertEquals(expected.map { it.messages }, restored.messageNodes.map { encodeBranches(it.messages) })
                }
            }
        } finally {
            scope.cancel()
            directory.deleteRecursively()
        }
    }
}
