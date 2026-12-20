package me.rerere.rikkahub.data.sync

import android.content.Context
import android.util.Log
import androidx.room.testing.MigrationTestHelper
import me.rerere.rikkahub.data.db.SQLiteConfiguration
import me.rerere.rikkahub.data.repository.encodeBranches
import org.junit.Rule
import kotlin.uuid.Uuid
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.cancel
import me.rerere.rikkahub.AppScope
import me.rerere.rikkahub.data.datastore.getCurrentAssistant
import me.rerere.rikkahub.data.db.entity.FavoriteEntity
import me.rerere.rikkahub.data.files.FileFolders
import me.rerere.rikkahub.data.repository.IncompleteHistory
import me.rerere.rikkahub.data.repository.RescueAction
import me.rerere.rikkahub.data.repository.u3Emulator
import me.rerere.rikkahub.data.repository.u3History
import me.rerere.rikkahub.data.repository.u3Repository
import android.content.ContextWrapper
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.int
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import me.rerere.rikkahub.data.datastore.SettingsStore
import me.rerere.rikkahub.data.db.AppDatabase
import me.rerere.rikkahub.data.db.AppDatabaseFactory
import me.rerere.rikkahub.utils.JsonInstant
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.koin.core.context.GlobalContext
import java.io.File
import java.nio.file.Files
import java.util.zip.ZipEntry
import java.util.zip.ZipFile
import java.util.zip.ZipOutputStream

@RunWith(AndroidJUnit4::class)
class BackupManagerTest {
    private lateinit var directory: File
    private lateinit var context: Context
    private lateinit var liveDatabase: AppDatabase
    private lateinit var manager: BackupManager

    @Before fun setUp() {
        val app = InstrumentationRegistry.getInstrumentation().targetContext
        directory = Files.createTempDirectory(app.cacheDir.toPath(), "backup-manager-test-").toFile()
        context = object : ContextWrapper(app) {
            override fun getApplicationContext(): Context = this
            override fun getFilesDir() = File(directory, "files").apply { mkdirs() }
            override fun getCacheDir() = File(directory, "cache").apply { mkdirs() }
            override fun getNoBackupFilesDir() = File(directory, "no-backup").apply { mkdirs() }
            override fun getDatabasePath(name: String): File = if (File(name).isAbsolute) File(name)
                else File(directory, "databases/$name").also { it.parentFile!!.mkdirs() }
        }
        liveDatabase = AppDatabaseFactory.create(context)
        liveDatabase.openHelper.writableDatabase.execSQL(probeSql, arrayOf("live"))
        manager = BackupManager(context, liveDatabase, GlobalContext.get().get<SettingsStore>(), JsonInstant)
    }

    @After fun tearDown() {
        liveDatabase.close()
        directory.deleteRecursively()
    }

    @Test fun oldArchiveIgnoresShmAndLeavesLiveDatabaseUntouchedUntilStartup() = runBlocking {
        val source = File(directory, "source")
        val archive = File(directory, "legacy.zip")
        withRoom(source) { room ->
            val db = room.openHelper.writableDatabase
            DatabaseBackup.checkpoint(db)
            db.query("PRAGMA wal_autocheckpoint=0").use { assertTrue(it.moveToFirst()) }
            db.execSQL(probeSql, arrayOf("archived"))
            ZipOutputStream(archive.outputStream()).use { zip ->
                addFile(zip, DatabaseBackup.ARCHIVE_DATABASE, source)
                addFile(zip, DatabaseBackup.WAL, File(source.path + "-wal"))
                zip.putNextEntry(ZipEntry(DatabaseBackup.SHM))
                zip.write("deliberately invalid SHM".toByteArray())
                zip.closeEntry()
            }
        }
        manager.stageRestore(archive, includeDatabase = true, includeFiles = false)
        assertEquals("live", probe(liveDatabase))
        val staged = File(context.noBackupFilesDir, "backup-restore/pending/payload/database/rikka_hub")
        assertTrue(staged.isFile)
        assertFalse(File(staged.path + "-wal").exists())
        assertFalse(File(staged.path + "-shm").exists())
        liveDatabase.close()
        BackupManager.applyPendingRestore(context, JsonInstant)
        liveDatabase = AppDatabaseFactory.create(context)
        assertEquals("archived", probe(liveDatabase))
        ZipFile(archive).use { assertTrue(it.getEntry(DatabaseBackup.SHM) != null) }
    }

    @Test fun newArchiveContainsStandaloneDatabaseAndNoWalOrShm() = runBlocking {
        val archive = manager.createBackup(includeDatabase = true, includeFiles = false)
        ZipFile(archive).use { zip ->
            assertTrue(zip.getEntry("settings.json") != null)
            assertTrue(zip.getEntry(DatabaseBackup.ARCHIVE_DATABASE) != null)
            assertEquals(null, zip.getEntry(DatabaseBackup.WAL))
            assertEquals(null, zip.getEntry(DatabaseBackup.SHM))
        }
        manager.stageRestore(archive, includeDatabase = true, includeFiles = false)
        assertEquals("live", probe(liveDatabase))
    }

    @Test fun launchCountStaysInSettingsJsonThroughBackupAndStaging() = runBlocking {
        val archive = manager.createBackup(includeDatabase = false, includeFiles = false)
        val archived = ZipFile(archive).use { zip ->
            launchCountOf(zip.getInputStream(zip.getEntry("settings.json")).readBytes().decodeToString())
        }
        assertTrue(archived != null)
        manager.stageRestore(archive, includeDatabase = false, includeFiles = false)
        val staged = File(context.noBackupFilesDir, "backup-restore/pending/settings.json").readText()
        assertEquals(archived, launchCountOf(staged))
    }

    @Test fun archiveWithoutLaunchCountRestoresItAsZero() = runBlocking {
        val current = manager.createBackup(includeDatabase = false, includeFiles = false)
        val settingsJson = ZipFile(current).use { zip ->
            zip.getInputStream(zip.getEntry("settings.json")).readBytes().decodeToString()
        }
        val archive = File(directory, "no-launch-count.zip")
        ZipOutputStream(archive.outputStream()).use { zip ->
            zip.putNextEntry(ZipEntry("settings.json"))
            zip.write(JsonObject(JsonInstant.parseToJsonElement(settingsJson).jsonObject - "launchCount").toString().toByteArray())
            zip.closeEntry()
        }
        manager.stageRestore(archive, includeDatabase = false, includeFiles = false)
        val staged = File(context.noBackupFilesDir, "backup-restore/pending/settings.json").readText()
        assertEquals(0, launchCountOf(staged))
    }

    private fun launchCountOf(settingsJson: String): Int? =
        JsonInstant.parseToJsonElement(settingsJson).jsonObject["launchCount"]?.jsonPrimitive?.int

    @Test fun mediaCreationFilesKeepTheirDirectoriesAndSkipUnfinishedDownloads() = runBlocking {
        val session = File(context.filesDir, "media_creation/session")
        File(session, "record").mkdirs()
        File(session, "draft").mkdirs()
        File(session, "record/out_0.png").writeText("image")
        File(session, "record/out_1.mp4.part").writeText("half a video")
        File(session, "draft/asset.jpg").writeText("asset")
        val archive = manager.createBackup(includeDatabase = false, includeFiles = true)
        ZipFile(archive).use { zip ->
            assertTrue(zip.getEntry("media_creation/session/record/out_0.png") != null)
            assertTrue(zip.getEntry("media_creation/session/draft/asset.jpg") != null)
            assertEquals(null, zip.getEntry("media_creation/session/record/out_1.mp4.part"))
        }
        session.deleteRecursively()
        manager.stageRestore(archive, includeDatabase = false, includeFiles = true)
        assertFalse(session.exists())
        // Applying the staged settings would write to the real settings store of the app under test.
        assertTrue(File(context.noBackupFilesDir, "backup-restore/pending/settings.json").delete())
        assertTrue(BackupManager.applyPendingRestore(context, JsonInstant))
        assertEquals("image", File(session, "record/out_0.png").readText())
        assertEquals("asset", File(session, "draft/asset.jpg").readText())
        assertFalse(File(session, "record/out_1.mp4.part").exists())
    }

    @Test fun unsupportedSchemaIsRejectedBeforePublishing() = runBlocking {
        val future = File(directory, "future")
        withRoom(future) {
            it.openHelper.writableDatabase.version = 9999
        }
        val archive = File(directory, "future.zip")
        ZipOutputStream(archive.outputStream()).use { addFile(it, DatabaseBackup.ARCHIVE_DATABASE, future) }
        var failed = false
        try {
            manager.stageRestore(archive, includeDatabase = true, includeFiles = false)
        } catch (_: Exception) {
            failed = true
        }
        assertTrue(failed)
        assertFalse(File(context.noBackupFilesDir, "backup-restore/pending").exists())
        assertEquals("live", probe(liveDatabase))
    }

    @Test fun futurePayloadMustBePreservedOrRejected() = runBlocking(Dispatchers.IO) {
        u3Emulator()
        val scope = AppScope()
        val input = u3History(1)
        val source = File(directory, "future-field")
        val original = AppDatabaseFactory.create(context, source.absolutePath)
        try {
            original.u3Repository(scope).insertConversation(input)
            val sql = original.openHelper.writableDatabase
            sql.execSQL("ALTER TABLE message_node ADD COLUMN future_payload TEXT")
            sql.execSQL("UPDATE message_node SET future_payload='must survive'")
            sql.version = 9999
            DatabaseBackup.checkpoint(sql)
        } finally {
            original.close()
            scope.cancel()
        }
        val archive = File(directory, "future-field.zip")
        ZipOutputStream(archive.outputStream()).use { addFile(it, DatabaseBackup.ARCHIVE_DATABASE, source) }
        val originalBytes = archive.readBytes()
        val result = runCatching { manager.stageRestore(archive, true, false) }
        val pending = File(context.noBackupFilesDir, "backup-restore/pending")
        check(probe(liveDatabase) == "live" && originalBytes.contentEquals(archive.readBytes()))
        if (result.isFailure) {
            check(!pending.exists())
        } else {
            val staged = File(pending, "payload/database/rikka_hub")
            val copy = staged.copyTo(File(directory, "isolated-inspection"))
            withRoom(copy) { room ->
                val sql = room.openHelper.writableDatabase
                val field = sql.query("PRAGMA table_info(message_node)").use { c ->
                    buildList { while (c.moveToNext()) add(c.getString(1)) }.contains("future_payload")
                }
                val count = sql.query("SELECT count(*) FROM message_node").use { c ->
                    check(c.moveToFirst())
                    c.getInt(0)
                }
                Log.i("HD-U3A", "v9999 pending=true version=${sql.version} nodes=$count extraField=$field liveAndArchiveIntact=true")
                check(field && count == 1) { "Staging silently dropped data from a newer schema" }
                sql.query("SELECT future_payload FROM message_node").use {
                    check(it.moveToFirst() && it.getString(0) == "must survive")
                }
            }
        }
    }

    @Test fun currentSchemaDriftAndPendingIsolation() = runBlocking<Unit>(Dispatchers.IO) {
        u3Emulator()
        val root = File(context.noBackupFilesDir, "backup-restore")
        val pending = File(root, "pending")
        val attachment = File(context.filesDir, "media_creation/a.txt").apply {
            parentFile!!.mkdirs()
            writeText("unchanged")
        }
        val store = GlobalContext.get().get<SettingsStore>()
        val settings = store.awaitLoaded()
        val mutations = listOf(
            listOf("ALTER TABLE ConversationEntity ADD COLUMN future_payload TEXT",
                "UPDATE ConversationEntity SET future_payload='keep me'"),
            listOf("CREATE TABLE foreign_data(payload TEXT)", "INSERT INTO foreign_data VALUES('keep me')"),
            listOf("UPDATE room_master_table SET identity_hash='unrecognized'"),
        )
        val archives = mutations.mapIndexed { i, statements ->
            val source = File(directory, "drift$i")
            withRoom(source) {
                val db = it.openHelper.writableDatabase
                db.execSQL(probeSql, arrayOf("foreign"))
                statements.forEach { sql -> db.execSQL(sql) }
                DatabaseBackup.checkpoint(db)
            }
            val zip = File(directory, "drift$i.zip")
            ZipOutputStream(zip.outputStream()).use {
                addFile(it, DatabaseBackup.ARCHIVE_DATABASE, source)
                it.putNextEntry(ZipEntry("media_creation/a.txt"))
                it.write("overwrite".toByteArray())
                it.closeEntry()
            }
            val bytes = zip.readBytes()
            val error = runCatching { manager.stageRestore(zip, true, true) }.exceptionOrNull()
            check(error?.message?.contains("备份 v34") == true) { "wrong staging result: $error" }
            check(!pending.exists() && root.listFiles().orEmpty().none { it.name.startsWith("preparing-") })
            check(bytes.contentEquals(zip.readBytes()) && probe(liveDatabase) == "live")
            check(attachment.readText() == "unchanged" && store.awaitLoaded() == settings)
            zip
        }
        val good = manager.createBackup(true, true)
        manager.stageRestore(good, true, true)
        fun snapshot() = pending.walkTopDown().filter { it.isFile }
            .associate { it.relativeTo(pending).path to it.readBytes() }
        val before = snapshot()
        check(before.isNotEmpty())
        val failure = runCatching { manager.stageRestore(archives.first(), true, true) }.exceptionOrNull()
        check(failure?.message?.contains("already pending") == true)
        val after = snapshot()
        check(before.keys == after.keys && before.all { (k, v) -> v.contentEquals(after.getValue(k)) })
        check(probe(liveDatabase) == "live" && attachment.readText() == "unchanged" && settings == store.awaitLoaded())
        Log.i("HD-U3A", "v34 column, table and identity rejected. ZIP, live, settings, file and prior pending intact")
    }

    @Test fun compatibleExport25ReturnsThroughMigration() = runBlocking<Unit>(Dispatchers.IO) {
        u3Emulator()
        val scope = AppScope()
        try {
            val input = u3History(2)
            liveDatabase.u3Repository(scope).insertConversation(input)
            val rows = liveDatabase.messageNodeDao().getNodesOfConversation(input.id.toString())
            val zip = manager.createBackup(true, false, upstreamCompatible = true)
            manager.stageRestore(zip, true, false)
            val staged = File(context.noBackupFilesDir, "backup-restore/pending/payload/database/rikka_hub")
            val copy = staged.copyTo(File(directory, "upstream-check"))
            val room = AppDatabaseFactory.create(context, copy.absolutePath)
            try {
                check(room.openHelper.writableDatabase.version == 34)
                check(room.messageNodeDao().getNodesOfConversation(input.id.toString()) == rows)
                check(probe(room) == "live")
            } finally {
                room.close()
            }
        } finally {
            scope.cancel()
        }
    }

    @get:Rule
    val helper = MigrationTestHelper(
        InstrumentationRegistry.getInstrumentation(), AppDatabase::class.java, emptyList(),
        SQLiteConfiguration.openHelperFactory(InstrumentationRegistry.getInstrumentation().targetContext),
    )

    @Test fun stagedRoom33MigratesAndKeepsBranches() = runBlocking(Dispatchers.IO) {
        u3Emulator()
        val input = u3History(2)
        val key = input.id.toString()
        val source = File(directory, "schema33")
        helper.createDatabase("u3a-migrate-33", 33).use { old ->
            old.execSQL(
                "INSERT INTO ConversationEntity(id,assistant_id,title,nodes,create_at,update_at) VALUES(?,?,'fixture','[]',1,1)",
                arrayOf(key, input.assistantId.toString()),
            )
            input.messageNodes.forEachIndexed { i, node ->
                old.execSQL(
                    "INSERT INTO message_node(id,conversation_id,node_index,messages,select_index) VALUES (?,?,?,?,?)",
                    arrayOf<Any>(node.id.toString(), key, i, encodeBranches(node.messages), node.selectIndex),
                )
            }
            DatabaseBackup.createSnapshot(old, source)
        }
        val archive = File(directory, "schema33.zip")
        ZipOutputStream(archive.outputStream()).use { addFile(it, DatabaseBackup.ARCHIVE_DATABASE, source) }
        manager.stageRestore(archive, true, false)
        check(probe(liveDatabase) == "live")
        liveDatabase.close()
        check(BackupManager.applyPendingRestore(context, JsonInstant))
        liveDatabase = AppDatabaseFactory.create(context)
        val sql = liveDatabase.openHelper.writableDatabase
        check(sql.version == 34)
        sql.query("PRAGMA index_info('index_message_node_conversation_id_node_index')").use { cursor ->
            check(buildList { while (cursor.moveToNext()) add(cursor.getString(2)) } == listOf("conversation_id", "node_index"))
        }
        val rows = liveDatabase.messageNodeDao().getNodesOfConversation(key)
        check(rows.size == input.messageNodes.size)
        rows.forEachIndexed { i, row ->
            val node = input.messageNodes[i]
            check(row.id == node.id.toString() && row.nodeIndex == i && row.selectIndex == node.selectIndex)
            check(row.messages == encodeBranches(node.messages))
        }
    }

    @Test fun twiceThroughZipAndPendingRestore() = runBlocking(Dispatchers.IO) {
        u3Emulator()
        val scope = AppScope()
        try {
            var store = SettingsStore(context, scope)
            val original = store.awaitLoaded()
            val sample = u3History(4, original.getCurrentAssistant().id)
            val key = sample.id.toString()
            val file = File(context.filesDir, "${FileFolders.UPLOAD}/fixture.txt")
            file.parentFile!!.mkdirs()
            file.writeText("synthetic attachment 😀")
            val marker = "HD-U3A-${sample.id}"
            store.update { it.copy(titlePrompt = marker) }
            manager = BackupManager(context, liveDatabase, store, JsonInstant)
            liveDatabase.u3Repository(scope).insertConversation(sample)
            val favorite = FavoriteEntity(
                id = Uuid.random().toString(), type = "node", refKey = "node:$key:${sample.messageNodes.last().id}",
                refJson = "{}", snapshotJson = "{}", createdAt = 1, updatedAt = 1,
            )
            liveDatabase.favoriteDao().upsert(favorite)
            suspend fun roundTrip(pass: Int) {
                val raw = liveDatabase.messageNodeDao().getNodesOfConversation(key)
                val archive = manager.createBackup(includeDatabase = true, includeFiles = true)
                ZipFile(archive).use { zip ->
                    check(zip.getEntry(DatabaseBackup.ARCHIVE_DATABASE) != null)
                    check(zip.getEntry("settings.json") != null)
                    check(zip.getEntry("${FileFolders.UPLOAD}/fixture.txt") != null)
                    check(zip.getEntry(DatabaseBackup.WAL) == null)
                }
                // Prove publication actually replaces all four destinations.
                store.update { it.copy(titlePrompt = "mutated") }
                file.writeText("mutated")
                liveDatabase.favoriteDao().deleteById(favorite.id)
                liveDatabase.messageNodeDao().deleteByConversation(key)
                manager.stageRestore(archive, includeDatabase = true, includeFiles = true)
                check(liveDatabase.messageNodeDao().countNodesOfConversation(key) == 0)
                liveDatabase.close()
                check(BackupManager.applyPendingRestore(context, JsonInstant))
                liveDatabase = AppDatabaseFactory.create(context)
                store = SettingsStore(context, scope)
                manager = BackupManager(context, liveDatabase, store, JsonInstant)
                check(store.awaitLoaded().titlePrompt == marker)
                check(file.readText() == "synthetic attachment 😀")
                check(liveDatabase.favoriteDao().getByRefKey(favorite.refKey) == favorite)
                check(liveDatabase.messageNodeDao().getNodesOfConversation(key) == raw)
                val loaded = checkNotNull(liveDatabase.u3Repository(scope).getConversationById(sample.id))
                check(loaded.messageNodes.map { it.id.toString() } == raw.map { it.id })
                check(loaded.messageNodes.map { it.selectIndex } == raw.map { it.selectIndex })
                check(loaded.messageNodes.map { it.messages } == sample.messageNodes
                    .filter { n -> raw.any { it.id == n.id.toString() } }.map { it.messages })
                Log.i("HD-U3A", "ZIP pass=$pass nodes=${raw.size} settings, attachment, favorite and branches OK")
            }
            roundTrip(1)
            roundTrip(2)
            suspend fun rejected() {
                val raw = liveDatabase.messageNodeDao().getNodesOfConversation(key)
                val bad = manager.createBackup(includeDatabase = true, includeFiles = true)
                val failure = runCatching { manager.stageRestore(bad, true, true) }.exceptionOrNull()
                check(failure is IncompleteHistory) { "Unexpected staging failure: ${failure?.javaClass}" }
                check(!File(context.noBackupFilesDir, "backup-restore/pending").exists())
                check(liveDatabase.messageNodeDao().getNodesOfConversation(key) == raw)
                check(bad.isFile && file.readText() == "synthetic attachment 😀")
            }
            val dao = liveDatabase.messageNodeDao()
            val row = dao.getNodesOfConversation(key)[1]
            dao.update(row.copy(messages = "["))
            rejected()
            dao.update(row)
            dao.deleteById(row.id)
            rejected()
            val repo = liveDatabase.u3Repository(scope)
            val plan = repo.inspectRescue(sample.id)
            check(plan.sparse)
            checkNotNull(repo.applyRescue(plan, RescueAction.Reindex))
            roundTrip(3)
        } finally {
            scope.cancel()
        }
    }

    // Keep the WAL marker in a real Room row. An arbitrary probe table is itself an unknown format.
    private val probeSql = "INSERT INTO ConversationEntity(id,assistant_id,title,nodes,create_at,update_at) " +
        "VALUES('00000000-0000-0000-0000-000000000001','00000000-0000-0000-0000-000000000002',?,'[]',1,1)"

    private fun probe(database: AppDatabase): String = database.openHelper.readableDatabase
        .query("SELECT title FROM ConversationEntity WHERE id='00000000-0000-0000-0000-000000000001'").use { check(it.moveToFirst()); it.getString(0) }

    private fun addFile(zip: ZipOutputStream, name: String, file: File) {
        zip.putNextEntry(ZipEntry(name))
        file.inputStream().use { it.copyTo(zip) }
        zip.closeEntry()
    }

    private fun <T> withRoom(file: File, block: (AppDatabase) -> T): T {
        val room = AppDatabaseFactory.create(context, file.path)
        return try {
            block(room)
        } finally {
            room.close()
        }
    }
}
