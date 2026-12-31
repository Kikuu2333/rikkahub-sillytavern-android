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

    @Test fun delayedRootAtEitherEdgeChecksOnlyDragDirection() {
        for (direction in listOf(-1, 1)) {
            val id = gesture.down(20f, 100f)
            val queries = mutableListOf<Int>()
            assertEquals(0f, gesture.move(20f, 100f - direction * 24f) {
                queries.add(it)
                it == -direction
            })
            assertEquals(listOf(direction), queries)
            assertEquals(direction * 16f, gesture.update(id, false, false, false))
            assertEquals(direction, gesture.outerDirection)
        }
    }

    @Test fun delayedInnerOppositeRoomThenReverseOnSameFinger() {
        val id = gesture.down(20f, 100f)
        gesture.move(20f, 120f, noRoot)
        gesture.move(20f, 125f, noRoot)
        assertEquals(-17f, gesture.update(id, up = false, down = true, latched = false))
        assertEquals(0f, gesture.move(20f, 118f, noRoot))
        assertEquals(0, gesture.outerDirection)
        assertEquals(-3f, gesture.move(20f, 121f, noRoot))
    }

    @Test fun reversalBeforeHitOnlyOffsetsUnusedMotion() {
        val id = gesture.down(20f, 100f)
        gesture.move(20f, 80f, noRoot)
        gesture.move(20f, 95f, noRoot)
        assertEquals(12f, gesture.update(id, true, false, false))
        assertEquals(0, gesture.outerDirection)
        assertEquals(0f, gesture.update(id, false, false, false))
        assertEquals(-5f, gesture.move(20f, 100f, noRoot))
    }

    @Test fun rootAndInnerMovesAreNeverReplayedOnEdgeNotification() {
        val id = gesture.down(20f, 100f)
        gesture.move(20f, 80f) { it > 0 }
        gesture.move(20f, 70f, noRoot)
        assertEquals(10f, gesture.update(id, true, false, false))
        assertEquals(0f, gesture.update(id, true, false, false))
        val second = gesture.down(20f, 100f)
        gesture.move(20f, 75f, noRoot)
        assertEquals(0f, gesture.update(second, false, true, false))
        assertEquals(0f, gesture.update(second, true, false, true))
        assertEquals(5f, gesture.move(20f, 70f, noRoot))
    }

    @Test fun cssBarrierExcludesEvenAScrollableRootDuringAndAfterHit() {
        val id = gesture.down(20f, 100f)
        gesture.move(20f, 80f) { true }
        assertEquals(12f, gesture.update(id, true, false, false, blocksRoot = true))
        assertEquals(10f, gesture.move(20f, 70f) { true })
        assertEquals(0f, gesture.move(20f, 80f) { true })
        assertEquals(0f, gesture.update(id, true, false, false))
        assertEquals(0f, gesture.move(20f, 60f) { true })
    }

    @Test fun quickUpBeforeHitCannotDispatchIntoNextDrag() {
        val old = gesture.down(20f, 100f)
        gesture.move(20f, 130f) { it > 0 }
        gesture.reset()
        assertEquals(0f, gesture.update(old, false, true, false))
        val id = gesture.down(20f, 100f)
        gesture.move(20f, 80f, noRoot)
        assertEquals(0f, gesture.update(old, true, true, true))
        assertEquals(12f, gesture.update(id, true, false, false))
    }

    @Test fun fastMovesAtAsyncBoundaryOnlyForwardConfirmedRemainder() {
        val old = start(down = true)
        // Model 3 x 6 px with just 6 px left in Blink. Two more MOVE samples
        // (12 px) may be lost before the bridge responds. Do not replay them.
        for (y in listOf(86f, 80f, 74f)) assertEquals(0f, gesture.move(20f, y, noRoot))
        assertEquals(0f, gesture.update(old, true, false, true))
        for (y in listOf(68f, 62f, 56f)) assertEquals(6f, gesture.move(20f, y) { true })
        assertEquals(0f, gesture.move(20f, 62f) { true })
        start(down = true)
        assertEquals(0f, gesture.update(old, true, false, true))
        assertEquals(0f, gesture.move(20f, 80f, noRoot))
    }

    private fun report(
        id: Int,
        seq: Int = 1,
        start: Int = 3,
        chain: Int = 3,
        barrier: Boolean = false,
        selecting: Boolean = false,
        owner: Int = 0,
        room: Int = 0,
        direction: Int = 0,
    ) = gesture.report(id, seq, start, chain, barrier, selecting, owner, room, direction)

    @Test fun singleDirectionStartsThenReversesWithAndWithoutDelayedHit() {
        for (allowed in listOf(-1, 1)) for (initial in listOf(-1, 1)) for (late in listOf(false, true)) {
            val id = gesture.down(20f, 100f)
            val mask = if (allowed < 0) 1 else 2
            if (!late) report(id, start = mask)
            val move = gesture.move(20f, 100f - initial * 20f) { true }
            val first = if (late) report(id, start = mask) else move
            assertEquals(if (allowed == initial) 0f else initial * 12f, first)
            // A later style update cannot change the initial permission.
            report(id, 2, start = 3 - mask)
            assertEquals(if (allowed == initial) 0f else -initial * 20f, gesture.move(20f, 100f) { true })
        }
    }

    @Test fun delayedMaskUsesFirstDirectionAndSettlesOnce() {
        val id = gesture.down(20f, 100f)
        gesture.move(20f, 80f) { true }
        gesture.move(20f, 95f) { true }
        assertEquals(-3f, report(id, start = 1))
        assertEquals(-1, gesture.outerDirection)
        assertEquals(0f, report(id, start = 1))
        val next = gesture.down(20f, 100f)
        gesture.move(20f, 80f, noRoot)
        gesture.move(20f, 95f, noRoot)
        assertEquals(-15f, report(next, start = 2, chain = 2))
    }

    @Test fun blockedStartBypassesEvenScrollableRootAndInner() {
        val id = gesture.down(20f, 100f)
        report(id, start = 0)
        assertEquals(12f, gesture.move(20f, 80f) { error("unreachable root") })
        val next = gesture.down(20f, 100f)
        report(next, chain = 0, barrier = true)
        assertEquals(12f, gesture.move(20f, 80f) { error("barrier") })
        report(next, 2, chain = 0)
        assertEquals(0f, gesture.move(20f, 75f) { true })
    }

    @Test fun staleOrOwnedFirstReportCannotClaimTheGesture() {
        val id = gesture.down(20f, 100f)
        gesture.move(20f, 80f, noRoot)
        assertEquals(0f, report(id, owner = 1, direction = 1))
        assertEquals(0f, report(id, 3, chain = 0))
        assertEquals(12f, report(id, chain = 0))
        report(id, 3, chain = 2)
        report(id, 2, chain = 0)
        assertEquals(0f, gesture.move(20f, 65f, noRoot))
        gesture.reset()
        assertEquals(0f, report(id, 4, start = 0))
    }

    @Test fun noOwnerWithoutMatchingOverSlopNativeMove() {
        for (y in listOf(100f, 96f, 120f)) {
            val id = gesture.down(20f, 100f)
            report(id)
            gesture.move(20f, y, noRoot)
            report(id, 2, owner = 1, room = 1, direction = 1)
            assertEquals(0f, gesture.move(20f, 70f, noRoot))
            report(id, 3, owner = 1, room = 1, direction = 1)
            assertEquals(0f, gesture.move(20f, 60f, noRoot))
        }
    }

    @Test fun inferredInnerExcludesRootUntilInvalidatedAndKeepsReverse() {
        val id = gesture.down(20f, 100f)
        gesture.move(20f, 80f) { true }
        report(id, start = 2)
        report(id, 2, owner = 1, room = 1, direction = 1)
        assertEquals(10f, gesture.move(20f, 70f) { true })
        assertEquals(0f, gesture.move(20f, 85f, noRoot))
        report(id, 3, owner = 1, room = 2, direction = 1)
        assertEquals(-5f, gesture.move(20f, 90f) { true })
        report(id, 4)
        assertEquals(0f, gesture.move(20f, 95f, noRoot))
    }

    @Test fun rootGrantRequiresMoveOfferedToRoot() {
        val id = gesture.down(20f, 100f)
        report(id, chain = 1)
        gesture.move(20f, 80f) { true }
        report(id, 2, chain = 1, owner = -1, direction = 1)
        assertEquals(-10f, gesture.move(20f, 90f, noRoot))
        val next = gesture.down(20f, 100f)
        report(next)
        gesture.move(20f, 80f) { true }
        report(next, 2, owner = -1, direction = 1)
        assertEquals(0f, gesture.move(20f, 70f, noRoot))
    }

    @Test fun selectionPrecedesPolicyAndClearsPendingAndFling() {
        val id = gesture.down(20f, 100f)
        gesture.move(20f, 80f, noRoot)
        assertEquals(0f, report(id, start = 0, selecting = true))
        assertEquals(0f, gesture.move(20f, 70f, noRoot))
        report(id, 2)
        assertEquals(4f, gesture.move(20f, 66f, noRoot))
        report(id, 3, selecting = true)
        assertEquals(0, gesture.outerDirection)
    }

    @Test fun twoViewsWithEqualTokenHaveIndependentOwnersAndPermissions() {
        val other = PanelGesture(8)
        val id = gesture.down(20f, 100f)
        assertEquals(id, other.down(20f, 100f))
        report(id)
        other.report(id, 1, 1, 3, false, false, 0, 0, 0)
        assertEquals(0f, gesture.move(20f, 80f, noRoot))
        assertEquals(12f, other.move(20f, 80f) { true })
        report(id, 2, owner = 1, room = 1, direction = 1)
        other.reset()
        assertEquals(6f, gesture.move(20f, 74f) { true })
    }
}
