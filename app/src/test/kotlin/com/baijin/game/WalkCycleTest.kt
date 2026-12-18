package com.baijin.game

import org.junit.Assert.assertEquals
import org.junit.Test

class WalkCycleTest {
    @Test fun successfulStepsAlternateFeetAndReturnToRest() {
        val cycle = WalkCycle()
        repeat(4) { step ->
            cycle.begin()
            cycle.advance(0f)
            assertEquals(0, cycle.frame)
            cycle.advance(.5f)
            assertEquals(if (step % 2 == 0) 1 else 2, cycle.frame)
            cycle.advance(1f)
            assertEquals(0, cycle.frame)
        }
    }

    @Test fun streetCrossingUsesThreeOrdinaryStepsWithoutSpeedingUp() {
        val cycle = WalkCycle()
        cycle.begin()
        val movingMs = cycle.durationMs
        cycle.begin(3)
        assertEquals(2 * WalkCycle.STEP_INTERVAL_MS + movingMs, cycle.durationMs)
        for (tile in 0..2) {
            val start = tile * WalkCycle.STEP_INTERVAL_MS
            val midpoint = (start + movingMs / 2f) / cycle.durationMs
            assertEquals((tile + .5f) / 3f, cycle.advance(midpoint), .0001f)
            assertEquals(.5f, cycle.phase, .0001f)
            assertEquals(if (tile == 1) 1 else 2, cycle.frame)
            assertEquals((tile + 1f) / 3f, cycle.advance((start + movingMs).toFloat() / cycle.durationMs), .0001f)
            assertEquals(0, cycle.frame)
        }
        cycle.begin()
        cycle.advance(.5f)
        assertEquals(1, cycle.frame)
    }

    @Test fun crossingDoesNotSkipRestWhenAFrameIsLate() {
        val cycle = WalkCycle()
        cycle.begin(3)
        val pause = (WalkCycle.STEP_INTERVAL_MS - 1f) / cycle.durationMs
        assertEquals(1f / 3f, cycle.advance(pause), .0001f)
        assertEquals(0, cycle.frame)
        assertEquals(1f, cycle.advance(1f), .0001f)
        assertEquals(0, cycle.frame)
    }

    @Test fun cancelledOrSnappedMovementReturnsToRest() {
        val cycle = WalkCycle()
        cycle.begin()
        cycle.advance(.5f)
        cycle.rest()
        assertEquals(0, cycle.frame)
    }
}
