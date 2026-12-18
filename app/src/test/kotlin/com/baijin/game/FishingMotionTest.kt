package com.baijin.game

import com.baijin.game.core.FishingCatch
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class FishingMotionTest {
    @Test fun castWaitBiteAndReelUseTheSameCommittedOutcome() {
        val caught = FishingCatch.CARP
        assertEquals(FishingMotion.Phase.CAST, FishingMotion.frame(.04f, caught).phase)
        assertEquals(FishingMotion.Phase.WAIT, FishingMotion.frame(.4f, caught).phase)
        val bite = FishingMotion.frame(.66f, caught)
        assertEquals(FishingMotion.Phase.BITE, bite.phase)
        assertTrue(bite.tension > .5f)
        assertTrue(bite.splash > 0f)
        assertFalse(bite.caughtVisible)
        val reeling = FishingMotion.frame(.85f, caught)
        assertEquals(FishingMotion.Phase.REEL, reeling.phase)
        assertTrue(reeling.caughtVisible)
        assertTrue(reeling.lineTravel < 1f)
        assertTrue(FishingMotion.frame(1f, caught).caughtVisible)
    }

    @Test fun emptyAndLostCatchesNeverDisplayAFishOrOtherItem() {
        val empty = FishingMotion.frame(.66f, FishingCatch.EMPTY)
        assertEquals(FishingMotion.Phase.WAIT, empty.phase)
        assertEquals(0f, empty.tension, .001f)
        for (catch in listOf(FishingCatch.EMPTY, FishingCatch.ESCAPED, FishingCatch.NO_ROOM)) {
            for (step in 0..100) assertFalse(FishingMotion.frame(step / 100f, catch).caughtVisible)
            val last = FishingMotion.frame(1f, catch)
            assertEquals(FishingMotion.Phase.FINISHED, last.phase)
            assertEquals(0f, last.lineTravel, .001f)
        }
        assertEquals(FishingMotion.Phase.BITE, FishingMotion.frame(.66f, FishingCatch.ESCAPED).phase)
    }
}
