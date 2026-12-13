package me.rerere.rikkahub.data.st.runtime

import org.junit.Assert.assertFalse
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test

class RuntimeBindingTest {
    @Test
    fun globalEventsSurviveBindingChangesOnlyOnTheSameRenderer() {
        val a = RuntimeBinding().bind("A", "card")
        val b = a.bind("B", "card")
        val renderer = Any()
        assertTrue(a.accepts(b, renderer, renderer, conversationScoped = false))
        assertFalse(a.accepts(b, renderer, Any(), conversationScoped = false))
        assertFalse(a.accepts(b, renderer, renderer))
    }

    @Test
    fun conversationEventsRequireAnActualMatchingBinding() {
        val empty = RuntimeBinding()
        assertFalse(empty.matches("A"))
        assertTrue(empty.matches(null))
        val a = empty.bind("A", "card")
        assertTrue(a.matches("A"))
        assertFalse(a.matches("B"))
    }

    @Test
    fun duplicateBindingKeepsPendingDeliveryButSwitchAndRendererReplacementInvalidateIt() {
        val a = RuntimeBinding().bind("A", "card")
        val view = Any()
        assertSame(a, a.bind("A", "card"))
        assertTrue(a.accepts(a, view, view))
        assertFalse(a.accepts(a, view, Any()))
        assertFalse(a.accepts(a, view, null))
        assertFalse(a.accepts(a.bind("A", "other"), view, view))
        val b = a.bind("B", "card")
        assertFalse(a.accepts(b, view, view))
        val back = b.bind("A", "card")
        assertFalse(a.accepts(back, view, view))
        assertTrue(back.generation > b.generation)
        assertFalse(back.accepts(back.bind(null, null), view, view))
    }
}
