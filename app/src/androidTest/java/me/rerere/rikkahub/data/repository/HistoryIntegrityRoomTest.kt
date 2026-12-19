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
                repo.saveBranchData(id, listOf(dirty))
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
                    refused { repo.saveBranchData(id, listOf(first)) }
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
