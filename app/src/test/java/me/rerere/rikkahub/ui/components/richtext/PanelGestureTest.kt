package me.rerere.rikkahub.ui.components.richtext

import org.junit.Assert.assertEquals
import org.junit.Test

class PanelGestureTest {
    private val gesture = PanelGesture(8)
    private val noRoot: (Int) -> Boolean = { false }

    private fun start(up: Boolean = false, down: Boolean = false): Int {
        val id = gesture.down(20f, 100f)
        gesture.update(id, up, down, latched = false)
        return id
    }

    @Test fun rootKeepsConsecutiveMovesUntilBottomThenReverses() {
        start()
        val directions = mutableListOf<Int>()
        for (y in listOf(80f, 60f, 40f)) {
            assertEquals(0f, gesture.move(20f, y) { directions.add(it); it == 1 })
        }
        assertEquals(listOf(1, 1, 1), directions)
        assertEquals(12f, gesture.move(20f, 28f) { it < 0 })
        assertEquals(1, gesture.outerDirection)
        assertEquals(0f, gesture.move(20f, 32f) { it < 0 })
        assertEquals(0, gesture.outerDirection)
    }

    @Test fun topAndBottomUseOnlyOverSlopThenIncrementalDistance() {
        start()
        assertEquals(0f, gesture.move(20f, 108f, noRoot))
        assertEquals(-4f, gesture.move(20f, 112f) { it > 0 })
        assertEquals(-12f, gesture.move(20f, 124f, noRoot))
        assertEquals(5f, gesture.move(20f, 119f, noRoot))
        start()
        assertEquals(4f, gesture.move(20f, 88f) { it < 0 })
    }

    @Test fun cssWorksWhenDocumentHasNoRangeAndExitsBothEdges() {
        val id = start(down = true)
        assertEquals(0f, gesture.move(20f, 80f, noRoot))
        gesture.update(id, up = true, down = false, latched = true)
        assertEquals(15f, gesture.move(20f, 65f, noRoot))
        assertEquals(0f, gesture.move(20f, 70f, noRoot))
        gesture.update(id, up = false, down = true, latched = true)
        assertEquals(-20f, gesture.move(20f, 90f, noRoot))
        assertEquals(0f, gesture.move(20f, 89f, noRoot))
    }

    @Test fun newGestureMayChainToDocumentButLatchedEdgeDoesNotStall() {
        val id = start(up = true)
        assertEquals(0f, gesture.move(20f, 80f) { true })
        gesture.update(id, up = true, down = false, latched = true)
        assertEquals(20f, gesture.move(20f, 60f) { true })
        gesture.update(id, up = false, down = false, latched = false)
        assertEquals(0f, gesture.move(20f, 40f) { true })
    }

    @Test fun shortPanelAndHorizontalAxis() {
        start()
        assertEquals(0f, gesture.move(21f, 96f, noRoot))
        assertEquals(0f, gesture.move(38f, 90f, noRoot))
        assertEquals(0f, gesture.move(38f, 20f, noRoot))
        start()
        assertEquals(22f, gesture.move(21f, 70f, noRoot))
    }

    @Test fun secondPointerRetainsNativeStreamUntilNextDown() {
        val id = start()
        assertEquals(12f, gesture.move(20f, 80f, noRoot))
        gesture.nativeOnly()
        gesture.update(id, false, false, false)
        assertEquals(0f, gesture.move(20f, 40f, noRoot))
        assertEquals(0, gesture.outerDirection)
        start()
        assertEquals(52f, gesture.move(20f, 40f, noRoot))
    }

    @Test fun lateRangeAfterCancelOrParkingCannotClaimNextGesture() {
        val old = start(down = true)
        gesture.reset()
        gesture.update(old, true, true, true)
        assertEquals(0f, gesture.move(20f, 10f, noRoot))
        start()
        gesture.update(old, true, true, true)
        assertEquals(-12f, gesture.move(20f, 120f, noRoot))
        gesture.reset()
        assertEquals(0, gesture.outerDirection)
    }

    @Test fun shortPanelRecoversInitialDragExactlyOnceAndNeverAfterUp() {
        val id = gesture.down(20f, 100f)
        assertEquals(0f, gesture.move(20f, 80f, noRoot))
        assertEquals(0f, gesture.move(20f, 72f, noRoot))
        assertEquals(20f, gesture.update(id, false, false, false))
        assertEquals(0f, gesture.update(id, false, false, false))
        assertEquals(-2f, gesture.move(20f, 74f, noRoot))
        val next = gesture.down(20f, 100f)
        gesture.move(20f, 72f, noRoot)
        gesture.reset()
        assertEquals(0f, gesture.update(next, false, false, false))
    }

    @Test fun delayedHitTestAndIndependentPanels() {
        val other = PanelGesture(8)
        val id = gesture.down(20f, 100f)
        other.update(other.down(20f, 100f), false, false, false)
        assertEquals(0f, gesture.move(20f, 70f, noRoot))
        assertEquals(22f, other.move(20f, 70f, noRoot))
        gesture.update(id, false, true, false)
        assertEquals(0f, gesture.move(20f, 60f, noRoot))
    }
}
