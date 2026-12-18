package com.baijin.game.core

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test

class AgeRulesTest {
    private val year = 10L // Synthetic clock for boundary tests only.
    private val rules = AgeRules(year)
    private val healthy = CharacterState(
        Gender.FEMALE, Attributes(20, 20, 20, 20), 50, 4,
        health = 150, maxHealth = 150, effectiveMaxHealth = 150, innerPower = 0, maxInnerPower = 120,
    )

    @Test fun countsCompletedYearsAndCreditsOnlyBirthdaysFromFifteenThroughTwentyNine() {
        for (years in 0L..16L) {
            for (time in listOf(years * year, (years + 1) * year - 1)) {
                assertEquals(14 + years, rules.ageAt(time))
                assertEquals(20 * minOf(years.toInt(), 15), rules.healthBonusAt(time))
            }
        }
        assertEquals(59L, rules.ageAt(46 * year - 1))
        assertEquals(60L, rules.ageAt(46 * year))
        assertEquals(300, AgeRules(1).healthBonusAt(Long.MAX_VALUE))
        assertEquals(15L, AgeRules(Long.MAX_VALUE).ageAt(Long.MAX_VALUE))
    }

    @Test fun growthPreservesWoundsAndCurrentHealthAcrossOneOrSeveralBoundaries() {
        val wounded = healthy.copy(effectiveMaxHealth = 130, health = 124)
        for (initial in listOf(healthy, wounded)) {
            val before = rules.grow(initial, 0, 4 * year - 1)
            assertEquals(initial.copy(maxHealth = 210, effectiveMaxHealth = initial.effectiveMaxHealth + 60), before)
            val adult = rules.grow(before, 4 * year - 1, 4 * year)
            assertEquals(before.copy(maxHealth = 230, effectiveMaxHealth = before.effectiveMaxHealth + 20), adult)
            assertSame(adult, rules.grow(adult, 4 * year, 4 * year))
            val final = rules.grow(adult, 4 * year, 15 * year)
            assertEquals(initial.copy(maxHealth = 450, effectiveMaxHealth = initial.effectiveMaxHealth + 300), final)
            assertEquals(final, rules.grow(initial, 0, 16 * year))
            assertSame(final, rules.grow(final, 15 * year, Long.MAX_VALUE))
        }
    }

    @Test fun calibrationIntersectsIntegerRangesAndLeavesMissingSamplesUndecided() {
        // Q651 examples are fictional accumulated game units, never a bundled year length.
        assertNull(AgeRules.candidateUnitsPerYear(emptyList()))
        assertEquals(770L..1250L, AgeRules.candidateUnitsPerYear(listOf(10000L)))
        assertEquals(924L..1500L, AgeRules.candidateUnitsPerYear(listOf(12000L)))
        val times = listOf(12000L, 10000L, 11000L)
        assertEquals(924L..1250L, AgeRules.candidateUnitsPerYear(times))
        assertEquals(1L..1L, AgeRules.candidateUnitsPerYear(listOf(8L, 12L)))
        assertTrue(requireNotNull(AgeRules.candidateUnitsPerYear(listOf(8L, 13L))).isEmpty())
    }

    @Test fun invalidClocksAndReversedIntervalsAreRejected() {
        assertThrows(IllegalArgumentException::class.java) { AgeRules(0) }
        assertThrows(IllegalArgumentException::class.java) { AgeRules(-1) }
        assertThrows(IllegalArgumentException::class.java) { rules.ageAt(-1) }
        assertThrows(IllegalArgumentException::class.java) { rules.grow(healthy, year, year - 1) }
        assertThrows(IllegalArgumentException::class.java) { AgeRules.candidateUnitsPerYear(listOf(-1L)) }
    }
}
