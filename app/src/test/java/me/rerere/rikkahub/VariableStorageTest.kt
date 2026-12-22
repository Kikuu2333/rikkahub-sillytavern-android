package me.rerere.rikkahub

import java.io.File
import java.io.IOException
import java.util.concurrent.CountDownLatch
import java.util.concurrent.FutureTask
import java.util.concurrent.TimeUnit
import kotlin.concurrent.thread
import kotlinx.serialization.json.*
import me.rerere.rikkahub.data.st.runtime.VariableStorage
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class VariableStorageTest {
    @get:Rule val dir = TemporaryFolder()
    private val file get() = File(dir.root, "vars.json")
    private val legacy = mapOf("x" to "old", "only" to "01")
    private val chats = listOf("A", "B", "C").associateWith { legacy }
    private val v1 = """{"version":1,"global":{"x":null},"chats":{"A":{"x":[1,true],"n":4},"empty":{}},
        "scoped":{"char:a":{"x":1}},"messageVars":{"A":[[{"x":"proof"}]]}}"""
    private fun open() = VariableStorage(background = false).apply { initialize(file, legacy, chats) }
    private fun parse(s: String) = Json.parseToJsonElement(s).jsonObject
    private fun disk() = parse(file.readText())

    @Test fun migrateExactlyOnce() {
        file.writeText(v1)
        val store = open()
        assertTrue(store.flushNow())
        assertEquals(JsonPrimitive(2), disk()["version"])
        assertTrue(store.macroHas(null, "x"))
        assertEquals(JsonNull, store.getGlobal()["x"])
        assertEquals(JsonPrimitive("01"), store.getGlobal()["only"])
        assertEquals(JsonPrimitive("old"), disk()["legacyConflicts"]!!.jsonObject["global"]!!.jsonObject["x"])
        assertEquals(JsonPrimitive("old"), disk()["legacyConflicts"]!!.jsonObject["chats"]!!.jsonObject["A"]!!.jsonObject["x"])
        assertEquals(parse(v1)["chats"]!!.jsonObject["A"]!!.jsonObject["x"], store.getChat("A")["x"])
        assertEquals(JsonPrimitive(4), store.getChat("A")["n"])
        assertEquals("old", store.macroGet("B", "x"))
        assertEquals(JsonObject(emptyMap()), disk()["chats"]!!.jsonObject["empty"])
        store.removeChat("A")
        store.macroDelete("B", "x")
        store.replaceChat("C", JsonObject(emptyMap()))
        store.replaceGlobal(JsonObject(emptyMap()))
        store.initialize(file, legacy, chats)
        assertTrue(store.flushNow())
        val reopened = open()
        assertFalse(reopened.macroHas("B", "x"))
        assertFalse(reopened.macroHas(null, "only"))
        assertTrue(reopened.getChat("C").isEmpty())
        assertFalse("A" in disk()["chats"]!!.jsonObject)
        assertTrue(reopened.getChat("A").isEmpty())
        for (key in listOf("scoped", "messageVars")) assertEquals(parse(v1)[key], disk()[key])
    }

    @Test fun settingsOnlyAndExplicitRestore() {
        val store = open()
        assertEquals(JsonPrimitive("01"), store.getChat("A")["only"])
        store.replaceChat("A", parse("""{"n":[false,null]}"""))
        val snapshot = store.backup()
        store.macroDelete("A", "n")
        assertTrue(store.flushNow())
        val pending = File(dir.root, "variable-restore.json")
        val data = """{"id":"proof","data":$snapshot}"""
        pending.writeText(data)
        val restored = open()
        assertEquals(snapshot, restored.backup())
        restored.macroDelete("A", "n")
        assertTrue(restored.flushNow())
        pending.writeText(data)
        assertFalse(open().macroHas("A", "n"))
        pending.writeText("""{"id":"legacy","data":{"chats":{"A":{"restored":"1"}},"global":{}}}""")
        assertEquals("1", open().macroGet("A", "restored"))
    }

    @Test fun fileOnlyAndImporter() {
        for (text in listOf(v1, """{"global":{"x":null}}""")) {
            file.writeText(text)
            val store = VariableStorage(background = false)
            store.initialize(file, emptyMap(), emptyMap(), mapOf("web" to JsonPrimitive(false)))
            assertTrue(store.flushNow())
            assertEquals(JsonNull, disk()["global"]!!.jsonObject["x"])
            assertEquals(JsonPrimitive(false), disk()["global"]!!.jsonObject["web"])
        }
    }

    @Test fun unknownOrCorruptRemainsUntouched() {
        for (bad in listOf("{", "[]", "{}", """{"version":3}""", v1.replace("[1,true]", "{"),
            v1.replace("[1,true]", "[unquoted]"), v1.replace("[1,true]", "01"),
            v1.replace("\"empty\":{}", "\"empty\":1"), v1.replace("\"version\":1", "\"version\":99"))) {
            file.writeText(bad)
            val store = VariableStorage(background = false)
            assertThrows(Exception::class.java) { store.macroSet(null, "x", "bad") }
            assertThrows(Exception::class.java) { store.initialize(file, legacy, chats) }
            assertFalse(store.flushNow())
            assertEquals(bad, file.readText())
        }
    }

    @Test fun staleDeleteAndReplacementBarriers() {
        val store = open()
        val patch = """{"version":"0","delete":[],"values":{"x":"late"}}"""
        store.macroSet("A", "x", "changed")
        store.macroSet("A", "x", "old")
        assertThrows(IllegalStateException::class.java) { store.request("A", "chat", patch) { true } }
        store.replaceChat("B", parse("{}"))
        assertThrows(IllegalArgumentException::class.java) { store.request("B", "chat", patch) { true } }
        store.removeChat("C")
        assertThrows(IllegalArgumentException::class.java) { store.request("C", "chat", patch) { true } }
        var checks = 0
        assertThrows(IllegalStateException::class.java) {
            store.request("A", "global", patch) { ++checks == 1 }
        }
        assertEquals("old", store.macroGet(null, "x"))
        assertTrue(store.getChat("B").isEmpty() && store.getChat("C").isEmpty())
    }

    @Test fun corruptFileBlocksEvenValidPendingRestore() {
        val snapshot = open().backup()
        val pending = File(dir.root, "variable-restore.json")
        val packet = """{"id":"retry","data":$snapshot}"""
        pending.writeText(packet)
        val broken = v1.dropLast(1)
        file.writeText(broken)
        assertThrows(Exception::class.java) { open() }
        assertEquals(broken, file.readText())
        assertEquals(packet, pending.readText())
        // Simulate a verified, intact copy of this same installation.
        file.writeText(v1)
        val recovered = open()
        assertEquals(snapshot, recovered.backup())
        assertTrue(recovered.flushNow())
        for (key in listOf("scoped", "messageVars")) assertEquals(parse(v1)[key], disk()[key])
        assertFalse(pending.exists())
    }

    @Test fun failedMigrationAndRetry() {
        file.writeText(v1)
        var fail = true
        val store = VariableStorage(write = { target, data ->
            if (fail) throw IOException()
            target.writeText(data)
        }, background = false)
        store.initialize(file, legacy, chats)
        assertFalse(store.flushNow())
        assertEquals(v1, file.readText())
        assertEquals(store.backup(), open().backup())
        store.macroDelete(null, "only")
        fail = false
        assertTrue(store.flushNow())
        assertFalse(open().macroHas(null, "only"))
    }

    @Test fun overlappingFlushAndConcurrentMutation() {
        val entered = CountDownLatch(1)
        val release = CountDownLatch(1)
        val calls = mutableListOf<String>()
        val store = VariableStorage(write = { target, data ->
            if (calls.isEmpty()) {
                entered.countDown()
                check(release.await(10, TimeUnit.SECONDS))
            }
            calls.add(data)
            target.writeText(data)
        }, background = false)
        store.initialize(file, legacy, chats)
        val first = FutureTask { store.flushNow() }
        thread { first.run() }
        assertTrue(entered.await(10, TimeUnit.SECONDS))
        store.macroSet(null, "x", "new")
        val second = FutureTask { store.flushNow() }
        val started = CountDownLatch(1)
        thread { started.countDown(); second.run() }
        started.await()
        assertFalse(first.isDone || second.isDone || file.exists())
        release.countDown()
        assertTrue(first.get() && second.get() && store.flushNow())
        assertEquals(2, calls.size)
        assertEquals("new", open().macroGet(null, "x"))
        assertEquals(calls.last(), file.readText())
    }

    @Test fun jsonCapacityAndIsolation() {
        val store = open()
        val raw = parse("""{"x":{"n":[false,3,null],"str":"03"},"a":[1,false],"s":"","nil":null,"n":2}""")
        store.replaceChat("A", raw)
        val a = store.local("A")
        assertEquals("", a.get("s"))
        assertTrue(a.has("s") && a.has("nil"))
        assertFalse(a.has("missing"))
        assertEquals("[false,3,null]", a.getAtKey("x", "n"))
        a.setAtKey("x", "str", "new")
        a.setAtKey("a", "1", "ok")
        assertEquals(raw["x"]!!.jsonObject["n"], store.getChat("A")["x"]!!.jsonObject["n"])
        assertEquals(JsonPrimitive(1), store.getChat("A")["a"]!!.jsonArray[0])
        assertEquals("3", a.inc("n"))
        assertEquals("2", a.dec("n"))
        a.add("a", "added")
        assertEquals("""[1,"ok","added"]""", a.get("a"))
        store.local(null).set("x", "never")
        assertNull(store.local(null).get("x"))
        assertEquals("old", store.globals().get("x"))
        val full = JsonObject((1..5000).associate { it.toString() to JsonPrimitive(it) })
        store.replaceGlobal(full)
        assertThrows(IllegalArgumentException::class.java) { store.macroSet(null, "overflow", "") }
        assertThrows(IllegalArgumentException::class.java) { store.replaceGlobal(JsonObject(full + ("x" to JsonNull))) }
        assertEquals(full, store.getGlobal())
        assertEquals(1L, store.reroll("A", null))
        assertEquals(74L, store.reroll("A", 74))
        assertFalse(a.has("__pick_reroll_seed__"))
    }
}
