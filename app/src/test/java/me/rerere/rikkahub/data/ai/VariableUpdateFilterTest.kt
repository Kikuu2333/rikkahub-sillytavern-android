package me.rerere.rikkahub.data.ai

import kotlin.uuid.Uuid
import kotlinx.serialization.json.Json
import me.rerere.ai.ui.UIMessage
import me.rerere.ai.ui.UIMessagePart
import me.rerere.rikkahub.data.datastore.DisplaySetting
import me.rerere.rikkahub.data.model.Conversation
import me.rerere.rikkahub.data.model.CustomThoughtRule
import me.rerere.rikkahub.data.model.CustomThoughtSettings
import me.rerere.rikkahub.data.model.MessageNode
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class VariableUpdateFilterTest {
    private val image = UIMessagePart.Image("local")
    private fun text(value: String, vararg origins: IntRange) = UIMessagePart.Text(value).withOrigins(origins.toList())
    private fun row(vararg parts: UIMessagePart) = UIMessage.assistant("").copy(parts = parts.toList())
    private var chat = Conversation(assistantId = Uuid.random(), messageNodes = emptyList())
    private var display = DisplaySetting(
        allowThoughtVariableUpdates = false,
        customThought = CustomThoughtSettings(
            enabled = false, excludeFromRequests = false,
            rules = listOf(CustomThoughtRule(startTag = "<cot>", endTag = "</cot>")),
        ),
    )
    private var reads = 0
    private val filter = VariableUpdateFilter({ chat }, { display }) {
        reads++
        it.thoughtOrigins()
    }

    private fun replace(vararg rows: UIMessage) {
        chat = chat.copy(messageNodes = rows.map { MessageNode.of(it) })
    }

    private fun parts(vararg slots: String?): List<String?>? =
        filter.parts(Json.encodeToString(slots.toList()))?.let { Json.decodeFromString<List<String?>>(it) }

    @Test fun A01_imageSlotAndOmittedImage() {
        replace(row(text("secret", 0..5), image))
        assertEquals("\n", filter.text("secret\n"))
        assertEquals(listOf("", null), parts("secret", null))
        assertEquals(listOf(""), parts("secret"))
        assertEquals(1, reads)
    }

    @Test fun A02_repeatedTextIndependentRanges() {
        replace(row(text("same", 0..0), text("same", 3..3)))
        assertEquals(listOf("ame", "sam"), parts("same", "same"))
        assertEquals("ame\nsam", filter.text("same\nsame"))
    }

    @Test fun A03_utf16AndEmbeddedLf() {
        replace(row(text("😀X\na", 2..2), image, text("Yb", 0..0)))
        assertEquals(listOf("😀\n\na", null, "b"), parts("😀X\na", null, "Yb"))
        assertEquals(listOf("😀\n\na", "b"), parts("😀X\na", "Yb"))
        assertEquals("😀\n\na\n\n\nb", filter.text("😀X\na\n\nYb"))
        // T07: LF projection is a lookup key, not a license to join partial tags.
        assertEquals(listOf("p<cot>x", null, "y</cot>q"), parts("p<cot>x", null, "y</cot>q"))
    }

    @Test fun A06_unionAcrossSwipesAndRebuild() {
        val first = row(text("abcd", 0..0), image)
        val second = row(text("abcd", 3..3), image)
        val node = MessageNode(messages = listOf(first, second))
        chat = chat.copy(messageNodes = listOf(node))
        assertEquals(listOf("bc", null), parts("abcd", null))
        chat = chat.copy(messageNodes = listOf(node.copy(selectIndex = 1)))
        // The flat path keeps its anti-splicing LF in addition to the image separator.
        assertEquals("bc\n\n", filter.text("abcd\n"))
        replace(second)
        assertEquals("abc\n\n", filter.text("abcd\n"))
        assertEquals(5, reads)
    }

    @Test fun A07_exactPlainRowsAndIncompleteProjection() {
        replace(row(text("A", 0..0), image, text("B")), row(text("A"), image, text("C")))
        assertEquals(listOf("A", null, "C"), parts("A", null, "C"))
        assertEquals(listOf("body A", null, "B"), parts("body A", null, "B"))
        assertNull(parts("A"))
        assertNull(filter.text("A"))
        assertNull(filter.parts("[1]"))
        replace(row(text("A", 0..0), image, text("B")), row(text("A")))
        assertEquals(listOf("A"), parts("A"))
        assertEquals("A", filter.text("A"))
    }

    @Test fun A08_parserAndSettingsRemainLive() {
        assertEquals(listOf("<cot>x", null), parts("<cot>x", null))
        assertEquals(listOf("<COT>x</COT>", "", "<cot>y</cot>"), parts("<COT>x</COT>", "<cot>x</cot>", "<cot>y</cot>"))
        display = display.copy(allowThoughtVariableUpdates = true)
        assertEquals(listOf("<cot>x</cot>"), parts("<cot>x</cot>"))
        display = display.copy(allowThoughtVariableUpdates = false, customThought = display.customThought.copy(
            rules = listOf(CustomThoughtRule(startTag = "[", endTag = "]")),
        ))
        assertEquals(listOf("<cot>x</cot>", ""), parts("<cot>x</cot>", "[x]"))
    }

    @Test fun snapshotAndSessionIsolation() {
        val hidden = row(text("x", 0..0))
        val plain = hidden.copy(parts = listOf(text("x")))
        replace(hidden)
        display = display.copy(allowThoughtVariableUpdates = true)
        assertEquals("x", filter.text("x"))
        assertEquals(0, reads)
        display = display.copy(allowThoughtVariableUpdates = false)
        assertEquals("", filter.text("x"))
        replace(plain)
        assertEquals("x", filter.text("x"))
        replace(plain, hidden)
        assertEquals("", filter.text("x"))
        chat = chat.copy(id = Uuid.random())
        assertEquals("", filter.text("x"))
        replace()
        assertEquals("x", filter.text("x"))
        assertEquals(6, reads)
    }

    @Test fun oneMetadataReadPerAssistantPerSnapshot() {
        for (n in listOf(100, 500, 1000, 2000)) {
            reads = 0
            val nodes = List(n) { i -> MessageNode.of(row(text("A$i", 0..0), image, text("B$i"))) }
            chat = chat.copy(messageNodes = nodes)
            var oldReads = 0
            // Frozen 353a139 ChatVM loop, with two bridge calls per unmodified JS row.
            fun baseline(value: String): String {
                val ranges = nodes.asSequence().flatMap { it.messages.asSequence() }.mapNotNull { message ->
                    oldReads++
                    message.thoughtOrigins().takeIf { it.isNotEmpty() && message.toText() == value }
                }.flatten().toList()
                return display.filterVariableUpdateText(value, ranges)
            }
            repeat(n) { i ->
                assertEquals("A$i", baseline("A$i"))
                assertEquals("B$i", baseline("B$i"))
                assertEquals(listOf("$i", null, "B$i"), parts("A$i", null, "B$i"))
            }
            assertEquals(2 * n * n, oldReads)
            assertEquals(n, reads)
            repeat(n) { i -> assertEquals("$i\n\nB$i", filter.text("A$i\n\nB$i")) }
            assertEquals(n, reads)
            println("rows=$n baseline=$oldReads indexed=$reads")
        }
    }

    private fun address(floor: Int, swipe: Int = 0): UpdateAddress {
        val node = chat.messageNodes[floor]
        return UpdateAddress(chat.id.toString(), "9", floor, node.id.toString(), node.selectIndex,
            node.currentMessage.id.toString(), swipe, node.messages[swipe].id.toString())
    }

    private fun segments(value: String, id: UpdateAddress) =
        filter.segments(value, Json.encodeToString(id), "9")?.let { Json.decodeFromString<List<String>>(it) }

    @Test fun I01I02I04I08_identityAndSameFloorUnion() {
        val plain = row(text("repeat"))
        val hidden = row(text("repeat", 0..5))
        chat = chat.copy(messageNodes = listOf(MessageNode(messages = listOf(hidden, plain)), MessageNode.of(plain)))
        repeat(100) {
            assertEquals(emptyList<String>(), segments("repeat", address(0, 1)))
            assertEquals(listOf("repeat"), segments("repeat", address(1)))
        }
        assertEquals(3, reads)
        assertEquals("", filter.text("repeat"))
    }

    @Test fun I03I07_compactAndFullAreBothCandidates() {
        replace(row(text("😀A", 2..2), image), row(text("😀A")))
        assertEquals("😀", filter.text("😀A"))
        assertEquals(listOf("😀"), parts("😀A"))
        assertEquals(listOf("😀", null), parts("😀A", null))
        assertEquals(listOf("😀A"), segments("😀A", address(1)))
    }

    @Test fun I05I06_staleReceiptNeverFallsBack() {
        replace(row(text("body")))
        val id = address(0)
        assertNull(segments("changed", id))
        assertNull(segments("body", id.copy(token = "10")))
        assertNull(segments("body", id.copy(branch = "other")))
        assertNull(segments("body", id.copy(floor = 2)))
        assertNull(segments("body", id.copy(selectedId = "changed")))
        assertNull(filter.segments("body", "{}", "9"))
        chat = chat.copy(id = Uuid.random())
        assertNull(segments("body", id))
        replace(row(text("body")))
        assertNull(segments("body", id.copy(chat = chat.id.toString())))
    }

    @Test fun T01T02T09_storedClaimWinsEvenWhenEmpty() {
        val next = "<cot>body</cot>"
        replace(row(text("old$next", 0..2)), row(text("L$next", 1 until 1)))
        assertEquals(next, filter.text("old$next"))
        assertEquals(listOf("L", next), segments("L$next", address(1)))
        assertEquals(listOf("L$next"), parts("L$next"))
        val bad = text("oops", 0..30)
        replace(row(bad, text(next)))
        assertEquals(listOf("", next), parts("oops", next))
    }

    @Test fun T07T08T10_matchWithinTheFirstEligibleTextPart() {
        val a = "<cot>A"
        val b = "B</cot>"
        val c = "<cot>C</cot>"
        val d = "<Analysis>ok</Analysis>"
        val expected = listOf(a, b, "", d)
        assertEquals(expected, parts(a, b, c, d))
        replace(row(text(a), text(b), text(c), text(d)))
        assertEquals(expected, parts(a, b, c, d))
        assertEquals(listOf("$a\n$b\n", "\n$d"), segments("$a\n$b\n$c\n$d", address(0)))
        assertEquals(d, filter.text(d))
    }
}
