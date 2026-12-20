package me.rerere.rikkahub.data.sync

import androidx.sqlite.db.SupportSQLiteDatabase
import java.security.MessageDigest

/** Runs before even the first migration (some migrations themselves reconcile tables). */
internal object RestoreSchema {
    private val identifier = Regex("[A-Za-z_][A-Za-z_0-9]*")

    fun verify(db: SupportSQLiteDatabase, version: Int, target: Int) {
        require(version in 1..target) { "不支持备份数据库 v$version（当前 v$target），请保留原备份并使用兼容版本恢复。" }
        val reason = "备份 v$version 的表或列与已知格式不符，无法保证无损恢复。请保留原备份。"
        val tables = db.query("SELECT name, type, sql FROM sqlite_master WHERE type IN ('table','view','trigger')").use { c ->
            buildMap {
                while (c.moveToNext()) {
                    val name = c.getString(0)
                    require(c.getString(1) == "table" && identifier.matches(name)) { reason }
                    put(name, c.getString(2).orEmpty())
                }
            }
        }
        fun columns(name: String) = db.query("PRAGMA table_xinfo('$name')").use { c ->
            buildList {
                while (c.moveToNext()) {
                    val column = c.getString(1)
                    val type = c.getString(2).uppercase()
                    require(identifier.matches(column) && identifier.matches(type) && c.getInt(6) == 0) { reason }
                    add("$name:$column:$type:${c.getInt(3)}:${c.getInt(5)}")
                }
                require(isNotEmpty()) { reason }
            }
        }
        val ignored = mutableSetOf("sqlite_sequence", "sqlite_stat1", "sqlite_stat4", "android_metadata", "room_master_table")
        if ("room_master_table" in tables) {
            require(columns("room_master_table").map { it.split(':')[1] }.toSet() == setOf("id", "identity_hash")) { reason }
        }
        if ("android_metadata" in tables) {
            require(columns("android_metadata").map { it.split(':')[1] } == listOf("locale")) { reason }
        }
        // These are derived FTS5 structures, not a blanket exemption for a table prefix.
        fun index(name: String) {
            if (name !in tables) return
            require(Regex("(?i)USING\\s+fts5\\s*\\(").containsMatchIn(tables.getValue(name))) { reason }
            ignored += name
            for (suffix in listOf("data", "idx", "content", "docsize", "config")) ignored += "${name}_$suffix"
        }
        index("message_fts")
        if (version in 21..25) {
            // 25→26 removes the retired knowledge feature. Never silently discard user records.
            for (name in listOf("knowledge_sources", "knowledge_chunks", "knowledge_source_assistants", "knowledge_fts")) {
                if (name in tables) {
                    require(db.query("SELECT 1 FROM $name LIMIT 1").use { !it.moveToFirst() }) {
                        "旧版知识库仍有数据，当前版本无法无损导入，请保留原备份。"
                    }
                    if (name == "knowledge_fts") index(name) else ignored += name
                }
            }
        }
        val layout = (tables.keys - ignored).flatMap { name ->
            require(!tables.getValue(name).contains("VIRTUAL TABLE", ignoreCase = true)) { reason }
            columns(name)
        }.sorted().joinToString("\n")
        val digest = MessageDigest.getInstance("SHA-256").digest(layout.toByteArray()).toHexString()
        val format = RESTORE_SHAPES.lineSequence().map { it.split(' ') }
            .singleOrNull { it.first() == version.toString() && it.last() == digest } ?: error(reason)
        val identity = if ("room_master_table" in tables) {
            db.query("SELECT id, identity_hash FROM room_master_table").use { c ->
                require(c.moveToFirst() && c.getInt(0) == 42) { reason }
                c.getString(1).also { require(!c.moveToNext()) { reason } }
            }
        } else null
        // The upstream fork has a distinct identity. Admit only its exact versioned layout.
        require(if (format[1] == "upstream") identity == null || identity.matches(Regex("[0-9a-f]{32}"))
            else identity == format[1] || (identity == null && version < target && "room_master_table" !in tables)
        ) { "备份 v$version 的 Room 身份与数据库结构不符，已停止恢复，请保留原备份。" }
    }
}
