package com.baijin.game.core

import com.baijin.game.core.MeditationRules.Input
import com.baijin.game.core.MeditationRules.Outcome
import com.baijin.game.core.MeditationRules.Round
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class MeditationRulesTest {
    private val input = Input(19, 10, 18, 14, 0, 20, 10)

    @Test
    fun eachRoundUsesTheStartingBalanceBeforeCrossingTwiceTheMaximum() {
        val below = MeditationRules.meditate(input)
        assertEquals(Round(25, 10, Outcome.RECOVERED, time = 4), below)
        assertTrue(below.canContinue)
        assertEquals(Round(0, 11, Outcome.EXPANDED, time = 4),
            MeditationRules.meditate(input.copy(currentInnerPower = below.currentInnerPower)))
        assertEquals(Round(0, 11, Outcome.EXPANDED, time = 4),
            MeditationRules.meditate(input.copy(currentInnerPower = 20)))
        assertEquals(Round(0, 1, Outcome.EXPANDED, time = 4),
            MeditationRules.meditate(input.copy(currentInnerPower = 0, maxInnerPower = 0)))
    }

    @Test
    fun stoppedRoundsPreserveCapacityAndAgeBonusStopsAtSixty() {
        assertEquals(Round(19, 10, Outcome.NOT_ENABLED), MeditationRules.meditate(input.copy(enabledSpecialInnerLevel = null)))
        assertEquals(Round(10, 10, Outcome.NO_EFFECTIVE_INNER_ART),
            MeditationRules.meditate(input.copy(basicInnerLevel = null)))
        assertEquals(Round(10, 10, Outcome.NO_EFFECTIVE_INNER_ART),
            MeditationRules.meditate(input.copy(enabledSpecialInnerLevel = 0)))
        val older = input.copy(age = 71, experience = 2_999, currentInnerPower = 2_060, maxInnerPower = 1_030)
        val capped = MeditationRules.meditate(older)
        assertEquals(Round(1030, 1030, Outcome.GROWTH_LIMIT), capped)
        assertFalse(capped.canContinue)
        assertEquals(Round(0, 1030, Outcome.EXPANDED, time = 4),
            MeditationRules.meditate(older.copy(maxInnerPower = 1_029)))
    }
}
