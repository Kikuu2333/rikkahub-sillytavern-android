package me.rerere.rikkahub.data.st.regex

import java.util.BitSet

/**
 * Source offsets stay immutable during one findAll, even for lookbehind captures
 * of text already replaced. Only the following rule sees the new coordinates.
 */
class RegexOrigins internal constructor(
    ranges: List<IntRange>,
    internal val readOnly: (String, (String) -> String) -> String,
) {
    private var input = BitSet().apply { ranges.forEach { set(it.first, it.last + 1) } }
    private var output = BitSet()
    // A deleted span survives as a cut between characters, including at either end.
    private var cuts = BitSet().apply { ranges.filter { it.isEmpty() }.forEach { set(it.first) } }
    private var nextCuts = BitSet()
    private var cursor = 0
    private var delta = 0

    private fun touches(start: Int, end: Int): Boolean {
        if (start == end) return cuts[start] || input[start] || (start > 0 && input[start - 1])
        // Bound the scan to this match. nextSetBit alone could scan the entire
        // remaining plain prefix for every single-character match.
        for (i in start until end) if (input[i] || (i > start && cuts[i])) return true
        return false
    }

    private fun copyUntil(end: Int) {
        for (i in cursor until end) if (input[i]) output.set(i + delta)
        for (i in cursor..end) if (cuts[i]) nextCuts.set(i + delta)
        cursor = end
    }

    private fun record(start: Int, end: Int, length: Int, protected: Boolean) {
        copyUntil(start)
        if (protected) {
            if (length == 0) nextCuts.set(start + delta)
            else output.set(start + delta, start + delta + length)
        }
        cursor = end
        delta += length - (end - start)
    }

    internal fun replace(match: MatchResult, offset: Int, render: (Boolean) -> String): String {
        // Some shield and backtick matches run on a substring.
        val start = offset - delta
        val base = start - match.range.first
        val protected = match.groups.any { group ->
            group != null && touches(base + group.range.first, base + group.range.last + 1)
        }
        return render(protected).also { record(start, start + match.value.length, it.length, protected) }
    }

    internal fun remap(range: IntRange, length: Int) {
        record(range.first, range.last + 1, length, touches(range.first, range.last + 1))
    }

    internal fun finish() {
        copyUntil(maxOf(cursor, input.length(), cuts.length() - 1))
        cuts = nextCuts
        nextCuts = BitSet()
        input = output
        output = BitSet()
        cursor = 0
        delta = 0
    }

    internal fun ranges(): List<IntRange> = buildList {
        var cut = cuts.nextSetBit(0)
        while (cut >= 0) {
            if (!input[cut] && (cut == 0 || !input[cut - 1])) add(cut until cut)
            cut = cuts.nextSetBit(cut + 1)
        }
        var start = input.nextSetBit(0)
        while (start >= 0) {
            val end = input.nextClearBit(start)
            add(start until end)
            start = input.nextSetBit(end)
        }
    }.sortedBy { it.first }
}
