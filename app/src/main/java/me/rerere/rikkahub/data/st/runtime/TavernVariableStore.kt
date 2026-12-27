package me.rerere.rikkahub.data.st.runtime

import android.content.Context
import java.io.File
import java.io.FileOutputStream
import java.nio.file.Files
import java.nio.file.StandardCopyOption.ATOMIC_MOVE
import java.nio.file.StandardCopyOption.REPLACE_EXISTING
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.serialization.json.*
import me.rerere.rikkahub.data.st.macro.JsNumberNormalizer
import me.rerere.rikkahub.data.st.macro.MacroVarKeyOps
import me.rerere.rikkahub.data.st.macro.MacroVariableStore

internal object TavernVariableStore : VariableStorage()

/** The file is published as a unit. No mutable map escapes the monitor. */
internal open class VariableStorage(
    private val write: (File, String) -> Unit = ::atomicWrite,
    private val background: Boolean = true,
) {
    private val io = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val writer = Any()
    private val lock = Any()
    private var file: File? = null
    private var scheduled = false
    private var persisted = 0L
    @Volatile var mutationVersion = 0L
        private set

    private val json = Json
    private val global = linkedMapOf<String, JsonElement>()
    private val chats = linkedMapOf<String, MutableMap<String, JsonElement>>()
    private val scoped = linkedMapOf<String, JsonObject>()
    private var evidence = JsonObject(emptyMap())
    private var conflicts = JsonObject(emptyMap())
    private var restored = ""
    private val removed = mutableSetOf<String>()

    // Optimistic edits are per top-level key. Full replacements invalidate every
    // older view. Bound tombstone memory by invalidating old views on overflow.
    private class Changes {
        var barrier = 0L
        var latest = 0L
        val keys = mutableMapOf<String, Long>()
    }
    private val changes = mutableMapOf<String?, Changes>()

    // JsonElement parsing alone can accept bare non-JSON literals. Never
    // promote these (or replacement characters from broken UTF-8) into v2.
    private fun readObject(path: File): JsonObject {
        val number = Regex("""-?(0|[1-9][0-9]*)(\.[0-9]+)?([eE][+-]?[0-9]+)?""")
        fun validate(node: JsonElement) {
            when (node) {
                is JsonObject -> node.values.forEach(::validate)
                is JsonArray -> node.forEach(::validate)
                is JsonPrimitive -> require(node.isString || node === JsonNull ||
                    node.booleanOrNull != null || number.matches(node.content))
            }
        }
        return json.parseToJsonElement(path.readBytes().decodeToString(throwOnInvalidSequence = true))
            .jsonObject.also(::validate)
    }

    fun initialize(
        target: File,
        legacyGlobal: Map<String, String>,
        legacyChats: Map<String, Map<String, String>>,
        webGlobal: Map<String, JsonElement> = emptyMap(),
    ) {
        synchronized(lock) {
            if (file != null) return
            val root = if (target.exists()) readObject(target) else null
            val v2 = root?.get("version") == JsonPrimitive(2)
            if (root != null) {
                require(root.keys == setOf("global") || root["version"] == JsonPrimitive(1) || v2)
                val fields = setOf("version", "global", "chats", "scoped", "messageVars")
                require(root.keys == when {
                    v2 -> fields + setOf("legacyConflicts", "restoreId")
                    "version" in root -> fields
                    else -> setOf("global") // old ST settings importer
                })
            }
            val original = root?.get("global")?.jsonObject.orEmpty()
            val local = root?.get("chats")?.jsonObject.orEmpty().mapValues { it.value.jsonObject }
            val others = root?.get("scoped")?.jsonObject.orEmpty().mapValues { it.value.jsonObject }
            val messages = root?.get("messageVars")?.jsonObject ?: JsonObject(emptyMap())
            val oldConflicts = root?.get("legacyConflicts")?.jsonObject
            val restoreId = root?.get("restoreId")?.jsonPrimitive?.also { require(it.isString) }?.content.orEmpty()
            val pending = File(target.parentFile, "variable-restore.json")
            val restore = if (pending.exists()) readObject(pending) else null
            val id = restore?.getValue("id")?.jsonPrimitive?.also {
                require(it.isString && it.content.isNotBlank())
            }?.content ?: restoreId
            val incoming = restore?.takeIf { id != restoreId }?.getValue("data")?.jsonObject
            if (incoming != null) require(incoming.keys.all { it in setOf("snapshot", "global", "chats") })
            val snapshot = incoming?.get("snapshot")?.jsonObject
            val savedChats = incoming?.getValue("chats")?.jsonObject?.mapValues { it.value.jsonObject }
            val savedGlobal = incoming?.getValue("global")?.jsonObject

            val mergedGlobal = original.toMutableMap()
            val mergedChats = local.mapValuesTo(linkedMapOf()) { it.value.toMutableMap() }
            fun merge(values: MutableMap<String, JsonElement>, legacy: Map<String, String>) = buildJsonObject {
                legacy.forEach { (key, value) ->
                    val old = JsonPrimitive(value)
                    if (key !in values) values[key] = old
                    else if (values[key] != old) put(key, old)
                }
            }
            val recovery = oldConflicts ?: buildJsonObject {
                put("webGlobal", buildJsonObject {
                    webGlobal.forEach { (key, value) ->
                        if (key !in mergedGlobal) mergedGlobal[key] = value
                        else if (mergedGlobal[key] != value) put(key, value)
                    }
                })
                put("global", merge(mergedGlobal, legacyGlobal))
                put("chats", buildJsonObject {
                    legacyChats.forEach { (chat, values) ->
                        val lost = merge(mergedChats.getOrPut(chat) { linkedMapOf() }, values)
                        if (lost.isNotEmpty()) put(chat, lost)
                    }
                })
            }
            if (snapshot != null) {
                require(snapshot["version"] == JsonPrimitive(1))
                mergedGlobal.clear()
                mergedChats.clear()
            }
            savedGlobal?.let { mergedGlobal.putAll(it) }
            savedChats?.forEach { (chat, values) -> mergedChats.getOrPut(chat) { linkedMapOf() }.putAll(values) }

            global.putAll(mergedGlobal)
            chats.putAll(mergedChats)
            scoped.putAll(others)
            evidence = messages
            conflicts = recovery
            restored = id
            file = target
            if (!v2 || incoming != null) dirty()
        }
    }

    fun getGlobal() = synchronized(lock) { JsonObject(global.toMap()) }
    fun getChat(chatKey: String) = synchronized(lock) { JsonObject(chats[chatKey].orEmpty().toMap()) }
    fun getScoped(scopeKey: String) = synchronized(lock) { scoped[scopeKey.trim()] ?: JsonObject(emptyMap()) }
    fun getMessageVars(chatKey: String) = synchronized(lock) { evidence[chatKey] ?: JsonArray(emptyList()) }

    internal fun legacyMessageProof(context: Context, chat: kotlin.uuid.Uuid): JsonObject? {
        val proof = File(context.filesDir, "st_runtime/message-bindings/$chat.json")
        if (!proof.isFile) return null
        return json.parseToJsonElement(proof.readText()) as? JsonObject
    }

    private fun checkScope(chat: String?) {
        check(file != null) { "Variable storage unavailable" }
        require(chat == null || (chat.isNotBlank() && chat !in removed)) { "Invalid chat" }
    }

    private fun values(chat: String?) = if (chat == null) global else chats[chat]

    private fun publish(chat: String?, next: Map<String, JsonElement>, keys: Set<String>? = null) {
        checkScope(chat)
        // Oversized legacy scopes remain readable and can shrink without losing keys.
        require(next.size <= maxOf(5000, values(chat).orEmpty().size)) { "Variable capacity exceeded" }
        if (chat == null) {
            global.clear()
            global.putAll(next)
        } else chats[chat] = next.toMutableMap()
        dirty()
        val log = changes.getOrPut(chat) { Changes() }
        log.latest = mutationVersion
        if (keys == null || log.keys.size + keys.size > 10000) {
            log.keys.clear()
            log.barrier = mutationVersion
        } else keys.forEach { log.keys[it] = mutationVersion }
    }

    fun replaceGlobal(obj: JsonObject) = synchronized(lock) { publish(null, obj) }
    fun replaceChat(chatKey: String, obj: JsonObject) = synchronized(lock) { publish(chatKey, obj) }

    internal fun scopedRequest(scope: String, data: String, valid: () -> Boolean): String {
        check(valid())
        val update = data.takeIf { it.isNotEmpty() }?.let { json.parseToJsonElement(it).jsonObject }
        return synchronized(lock) {
            check(file != null && scope.isNotBlank() && valid())
            if (update == null) getScoped(scope).toString() else {
                replaceScoped(scope, update)
                "{}"
            }
        }
    }

    fun replaceScoped(scopeKey: String, obj: JsonObject) = synchronized(lock) {
        check(file != null)
        require(scopeKey.isNotBlank() && obj.size <= 5000)
        scoped[scopeKey.trim()] = JsonObject(obj.toMap())
        dirty()
    }

    fun removeChat(chatKey: String) = synchronized(lock) {
        if (file == null) return@synchronized
        removed.add(chatKey)
        changes.remove(chatKey)
        if (chats.remove(chatKey) != null) dirty()
        // messageVars is independent historical evidence, never a current chat variable.
    }

    /** JSR assigns whole top-level values. Never consult shared/default buckets or legacy evidence. */
    internal fun aggregate(chat: String, assistant: String?, script: String?, history: JsonObject) = synchronized(lock) {
        checkScope(chat)
        val result = LinkedHashMap(global)
        if (assistant != null) result.putAll(scoped["char:$assistant"].orEmpty())
        if (script != null) result.putAll(scoped["script:$script"].orEmpty())
        result.putAll(chats[chat].orEmpty())
        result.putAll(history)
        JsonObject(result)
    }

    internal fun promptScopes(chat: String) = synchronized(lock) {
        checkScope(chat)
        buildJsonObject {
            put("global", JsonObject(global.toMap()))
            put("local", JsonObject(chats[chat].orEmpty().toMap()))
        }
    }

    fun snapshot(chat: String?): JsonObject = synchronized(lock) {
        checkScope(chat)
        buildJsonObject {
            put("version", (changes[chat]?.latest ?: 0L).toString())
            put("values", JsonObject(values(chat).orEmpty().toMap()))
        }
    }

    fun request(chat: String?, type: String, request: String, valid: () -> Boolean): String {
        check(valid())
        val scope = when (type) {
            "chat" -> checkNotNull(chat).also { require(it.isNotBlank()) }
            "global" -> null
            else -> error("Unknown variable scope")
        }
        if (request.isEmpty()) return synchronized(lock) {
            check(valid())
            snapshot(scope)
        }.toString()
        val edit = json.parseToJsonElement(request).jsonObject
        val add = edit["add"]?.jsonPrimitive?.content
        if (add != null) return synchronized(lock) {
            checkScope(scope)
            check(valid())
            val value = edit.getValue("value")
            val result = computeAdd(values(scope)?.get(add), stringify(value), value)
            change(scope, add, result)
            snapshot(scope).toString()
        }
        return commit(scope, edit, valid).toString()
    }

    /** Check ownership at publication, after parsing. No stale snapshot retry. */
    fun commit(chat: String?, edit: JsonObject, valid: () -> Boolean): JsonObject = synchronized(lock) {
        checkScope(chat)
        val version = edit.getValue("version").jsonPrimitive.content.toLong()
        val log = changes[chat] ?: Changes()
        require(version in log.barrier..log.latest)
        val set = edit.getValue("values").jsonObject
        if (edit["replace"] == JsonPrimitive(true)) {
            check(version == log.latest && valid())
            publish(chat, set)
        } else {
            val delete = edit.getValue("delete").jsonArray.map { it.jsonPrimitive.content }
            val keys = set.keys + delete
            check(keys.none { (log.keys[it] ?: 0) > version })
            val next = values(chat).orEmpty().toMutableMap()
            delete.forEach(next::remove)
            next.putAll(set)
            check(valid())
            if (keys.isNotEmpty()) publish(chat, next, keys)
        }
        snapshot(chat)
    }

    fun macroGet(chatKey: String?, name: String): String? = synchronized(lock) {
        when (val value = values(chatKey)?.get(name)) {
            null -> null
            JsonNull -> ""
            is JsonPrimitive -> JsNumberNormalizer.getNormalized(value.content)
            else -> value.toString()
        }
    }

    fun macroHas(chatKey: String?, name: String) = synchronized(lock) { name in values(chatKey).orEmpty() }

    private fun change(chat: String?, name: String, value: JsonElement?) {
        val next = values(chat).orEmpty().toMutableMap()
        if (value == null) next.remove(name) else next[name] = value
        publish(chat, next, setOf(name))
    }

    fun macroSet(chatKey: String?, name: String, value: String) = synchronized(lock) {
        change(chatKey, name, JsonPrimitive(value))
    }

    fun macroDelete(chatKey: String?, name: String) = synchronized(lock) { change(chatKey, name, null) }
    fun slash(chat: String, cmd: String, name: String, value: String, valid: () -> Boolean): String? =
        synchronized(lock) {
            check(valid())
            // 全局族命令 chatKey 传 null，与宏引擎 Variables.global 同源
            val scope = if (cmd.contains("global")) null else chat
            when (cmd) {
                "setvar", "setglobalvar" -> {
                    macroSet(scope, name, value)
                    "$name = $value"
                }
                "getvar", "getglobalvar" -> macroGet(scope, name)
                "addvar", "addglobalvar" -> macroAdd(scope, name, value)
                "incvar", "incglobalvar" -> macroInc(scope, name)
                "decvar", "decglobalvar" -> macroDec(scope, name)
                "flushvar", "flushglobalvar" -> {
                    macroDelete(scope, name)
                    "已删除 $name"
                }
                "listvar", "listglobalvar" -> {
                    val vars = if (scope == null) getGlobal() else getChat(scope)
                    if (vars.isEmpty()) {
                        "（暂无变量）"
                    } else {
                        val prefix = if (scope == null) "全局: " else "本对话: "
                        prefix + vars.entries.joinToString("、") { (k, v) -> k + "=" + ((v as? JsonPrimitive)?.content ?: v.toString()) }
                    }
                }
                else -> null
            }
        }

    fun reroll(chat: String, seed: Long?): Long = synchronized(lock) {
        val key = "__pick_reroll_seed"
        val next = seed ?: ((macroGet(chat, key)?.toLongOrNull() ?: 0L) + 1)
        macroSet(chat, key, next.toString())
        next
    }

    fun macroInc(chatKey: String?, name: String) = macroAdd(chatKey, name, "1")
    fun macroDec(chatKey: String?, name: String) = macroAdd(chatKey, name, "-1")

    fun macroAdd(chatKey: String?, name: String, value: String): String = synchronized(lock) {
        val result = computeAdd(values(chatKey)?.get(name), value)
        change(chatKey, name, result)
        stringify(result)
    }

    fun local(chat: String?, valid: () -> Boolean = { true }): MacroVariableStore =
        adapter(chat) { !chat.isNullOrBlank() && valid() }

    fun globals(valid: () -> Boolean = { true }): MacroVariableStore = adapter(null, valid)

    private fun adapter(chat: String?, valid: () -> Boolean) = object : MacroVariableStore {
        override fun get(name: String) = if (valid()) macroGet(chat, name) else null
        override fun has(name: String) = valid() && macroHas(chat, name)
        override fun set(name: String, value: String) = synchronized(lock) { if (valid()) macroSet(chat, name, value) }
        override fun del(name: String) = synchronized(lock) { if (valid()) macroDelete(chat, name) }
        override fun inc(name: String) = synchronized(lock) { if (valid()) macroInc(chat, name) else "" }
        override fun dec(name: String) = synchronized(lock) { if (valid()) macroDec(chat, name) else "" }
        override fun add(name: String, value: String) {
            synchronized(lock) { if (valid()) macroAdd(chat, name, value) }
        }
        override fun getAtKey(name: String, key: String) = MacroVarKeyOps.getAtKey(get(name), key)
        override fun setAtKey(name: String, key: String, value: String) = synchronized(lock) {
            if (!valid()) return@synchronized
            val old = values(chat)?.get(name)
            if (old is JsonArray) require(key.trim().toIntOrNull()?.let { it in 0..old.size } == true)
            if (old is JsonPrimitive && old !is JsonNull && !old.isString) return@synchronized
            val raw = old?.let(::stringify)
            val next = MacroVarKeyOps.setAtKey(raw, key, value)
            change(chat, name, if (old is JsonPrimitive && old.isString) JsonPrimitive(next) else json.parseToJsonElement(next))
        }
    }

    private fun computeAdd(current: JsonElement?, value: String, item: JsonElement = JsonPrimitive(value)): JsonElement {
        if (current is JsonArray) return JsonArray(current + item)
        val rawCurrent = when (current) {
            null, is JsonNull -> null
            is JsonPrimitive -> current.contentOrNull
            else -> current.toString()
        }
        // const currentValue = getLocalVariable(name) || 0;
        val currentValue: String = run {
            val normalized = rawCurrent?.let { JsNumberNormalizer.getNormalized(it) }
            if (normalized.isNullOrEmpty()) "0" else normalized
        }
        // try { const parsedValue = JSON.parse(currentValue); if (Array.isArray(...)) push }
        val parsedArray = runCatching {
            json.parseToJsonElement(currentValue) as? JsonArray
        }.getOrNull()
        if (parsedArray != null) return JsonPrimitive(JsonArray(parsedArray + item).toString())
        val increment = JsNumberNormalizer.parse(value)
        if (increment == null || JsNumberNormalizer.parse(currentValue) == null) {
            // 字符串拼接分支：String(currentValue || '') + value
            return JsonPrimitive(falsyBase(currentValue) + value)
        }
        val newValue = JsNumberNormalizer.parse(currentValue)!! + increment
        require(newValue.isFinite()) { "Variable arithmetic overflow" }
        return json.parseToJsonElement(JsNumberNormalizer.format(newValue))
    }

    /** 模拟 JS `currentValue || ''` 的基值处理。 */
    private fun falsyBase(currentValue: String): String {
        if (currentValue.isEmpty()) return ""
        val n = JsNumberNormalizer.parse(currentValue)
        return when {
            n != null -> if (n == 0.0) "" else JsNumberNormalizer.format(n)
            else -> currentValue
        }
    }

    // ==================== 工具 ====================

    private fun stringify(element: JsonElement): String = when (element) {
        is JsonNull -> ""
        is JsonPrimitive -> element.contentOrNull ?: element.toString()
        else -> element.toString()
    }

    /** Used by the existing settings tool. Only one explicitly addressed scope
     * may be changed per call, never a whole Settings or multi-chat snapshot. */
    fun edit(chat: String?, transform: (JsonObject) -> JsonObject) = synchronized(lock) {
        checkScope(chat)
        val before = JsonObject(values(chat).orEmpty().toMap())
        val after = transform(before)
        val keys = (before.keys + after.keys).filterTo(mutableSetOf()) { before[it] != after[it] }
        if (keys.isNotEmpty()) publish(chat, after, keys)
    }

    fun backup(): JsonObject = synchronized(lock) {
        check(file != null)
        buildJsonObject {
            put("snapshot", buildJsonObject { put("version", 1) })
            put("global", getGlobal())
            put("chats", JsonObject(chats.mapValues { JsonObject(it.value.toMap()) }))
        }
    }

    private fun dirty() {
        mutationVersion++
        schedule()
    }

    private fun schedule() {
        if (scheduled || !background) return
        scheduled = true
        io.launch {
            delay(800)
            // One delayed retry for transient IO failure. A permanent failure
            // stays dirty without a tight retry loop.
            val before = mutationVersion
            val ok = flushNow() || run { delay(1600); flushNow() }
            synchronized(lock) {
                scheduled = false
                if (persisted != mutationVersion && (ok || mutationVersion != before)) schedule()
            }
        }
    }

    fun flushNow(): Boolean = synchronized(writer) {
        val target: File
        val version: Long
        val root: JsonObject
        synchronized(lock) {
            target = file ?: return false
            if (persisted == mutationVersion) return true
            version = mutationVersion
            root = buildJsonObject {
                put("version", 2)
                put("legacyConflicts", conflicts)
                put("restoreId", restored)
                put("global", getGlobal())
                put("chats", JsonObject(chats.mapValues { JsonObject(it.value.toMap()) }))
                put("scoped", JsonObject(scoped.toMap()))
                put("messageVars", evidence)
            }
        }
        try {
            write(target, root.toString())
            synchronized(lock) { persisted = version }
            if (restored.isNotEmpty()) File(target.parentFile, "variable-restore.json").delete()
            true
        } catch (_: Exception) {
            false // retain dirty generation for the next explicit save or mutation
        }
    }
}

private fun atomicWrite(target: File, content: String) {
    val dir = checkNotNull(target.parentFile)
    check(dir.isDirectory || dir.mkdirs())
    val tmp = File.createTempFile("vars-", ".tmp", dir)
    try {
        FileOutputStream(tmp).use {
            it.write(content.toByteArray())
            it.fd.sync()
        }
        Files.move(tmp.toPath(), target.toPath(), ATOMIC_MOVE, REPLACE_EXISTING)
    } finally {
        tmp.delete()
    }
}

// Only the host's top-level navigation may issue a settings capability.
// Keep the chat restriction after pagehide until the next navigation.
internal class SettingsVariableDocument {
    @Volatile var settings = false
        private set
    @Volatile var key = ""
        private set

    @Synchronized fun navigate(isSettings: Boolean) {
        key = ""
        settings = isSettings
        if (isSettings) key = java.util.UUID.randomUUID().toString()
    }

    @Synchronized fun close(token: String) {
        if (token == key) key = ""
    }

    fun accepts(token: String) = token.isNotEmpty() && token == key
}
