package com.baijin.game.core

object MeditationRules {
    enum class Outcome { NOT_ENABLED, NO_EFFECTIVE_INNER_ART, RECOVERED, EXPANDED, GROWTH_LIMIT }

    data class Input(
        val currentInnerPower: Int,
        val maxInnerPower: Int,
        val innateConstitution: Int,
        val age: Int,
        val experience: Int,
        val basicInnerLevel: Int?,
        val enabledSpecialInnerLevel: Int?,
    )

    data class Round(
        val currentInnerPower: Int,
        val maxInnerPower: Int,
        val outcome: Outcome,
        val time: Int = 0,
    ) {
        val canContinue: Boolean get() = outcome == Outcome.RECOVERED || outcome == Outcome.EXPANDED
    }

    fun meditate(input: Input): Round {
        val (current, maximum, constitution, age, experience, basic, special) = input
        require(current >= 0 && maximum >= 0 && constitution >= 0 && age >= 14 && experience >= 0)
        require((basic ?: 0) >= 0 && (special ?: 0) >= 0)
        if (special == null) return Round(current, maximum, Outcome.NOT_ENABLED)
        val effective = if (basic == null || special == 0) 0L else basic / 2L + special
        if (effective == 0L) return Round(maximum, maximum, Outcome.NO_EFFECTIVE_INNER_ART)
        if (current < 2L * maximum) {
            val currentConstitution = constitution + checkNotNull(basic) / 10L
            val recovered = (current + effective / 10L + currentConstitution / 5L)
                .coerceAtMost(Int.MAX_VALUE.toLong()).toInt()
            return Round(recovered, maximum, Outcome.RECOVERED, PlatinumStudyRules.ROUND_TIME)
        }

        val limit = 10L * effective + constitution.toLong() * (age.coerceAtMost(60) - 14) + experience / 1000
        return if (maximum < limit && maximum < Int.MAX_VALUE) {
            Round(0, maximum + 1, Outcome.EXPANDED, PlatinumStudyRules.ROUND_TIME)
        } else {
            Round(maximum, maximum, Outcome.GROWTH_LIMIT)
        }
    }
}
