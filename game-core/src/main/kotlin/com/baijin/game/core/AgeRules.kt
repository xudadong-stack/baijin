package com.baijin.game.core

/** The clock is absent until a year length has been calibrated from completed games. */
class AgeRules(val unitsPerYear: Long) {
    init {
        require(unitsPerYear > 0)
    }

    fun ageAt(gameTime: Long): Long {
        require(gameTime >= 0)
        // A one-unit test year at the clock limit must never wrap back into childhood.
        return START_AGE + (gameTime / unitsPerYear).coerceAtMost(Long.MAX_VALUE - START_AGE)
    }

    fun healthBonusAt(gameTime: Long): Int =
        (ageAt(gameTime) - START_AGE).coerceAtMost(GROWTH_YEARS).toInt() * HEALTH_PER_YEAR

    /** The starting time is already credited. Use zero only for a previously uncredited save. */
    fun grow(character: CharacterState, fromGameTime: Long, toGameTime: Long): CharacterState {
        require(toGameTime >= fromGameTime)
        return creditHealth(character, healthBonusAt(fromGameTime), toGameTime)
    }

    fun creditHealth(character: CharacterState, alreadyGranted: Int, gameTime: Long): CharacterState {
        val gain = healthBonusAt(gameTime) - alreadyGranted
        require(gain >= 0)
        if (gain == 0) return character
        return character.copy(
            maxHealth = Math.addExact(character.maxHealth, gain),
            effectiveMaxHealth = Math.addExact(character.effectiveMaxHealth, gain),
        )
    }

    companion object {
        private const val START_AGE = 14L
        const val ADULT_AGE = 18L
        private const val GROWTH_YEARS = 8L
        private const val HEALTH_PER_YEAR = 5

        /** Q651: no samples leave the clock undecided. An empty intersection calls for a pacing review. */
        fun candidateUnitsPerYear(completionTimes: Collection<Long>): LongRange? {
            val shortest = completionTimes.minOrNull() ?: return null
            require(shortest >= 0)
            val longest = completionTimes.max()
            return (longest / 13 + 1)..(shortest / 8)
        }
    }
}
