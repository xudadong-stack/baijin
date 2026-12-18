package com.baijin.game.core

import kotlinx.serialization.Serializable
import kotlin.random.Random

@Serializable
enum class PlatinumChore(val healthCost: Int, val steps: List<String>) {
    SWEEP(30, listOf("拢落叶", "扫尘土", "装入簸箕", "倒净归置")),
    WATER(40, listOf("放桶", "灌水", "提桶", "搁上井沿")),
    FIREWOOD(50, listOf("立木", "劈开", "分成细柴", "码整齐")),
}

@Serializable
data class PlatinumHouseworkState(
    val assigned: PlatinumChore? = null,
    val working: PlatinumChore? = null,
    val step: Int = 0,
    val round: Long = 0,
    val legacyCarryover: Boolean = false,
) {
    init {
        require(round >= 0)
        require(assigned == null || working == null)
        require(!legacyCarryover || assigned != null || working != null)
        require(step in 0 until (working?.steps?.size ?: 1))
    }
}

internal enum class HouseworkDispatch { RETIRED, WORKING, REMINDER, ASSIGNED, UNAVAILABLE }

internal enum class HouseworkContact { UNRELATED, INSUFFICIENT_HEALTH, STARTED }

internal data class HouseworkTransition(val state: GameState, val work: PlatinumHouseworkState)

internal object PlatinumHousework {
    const val ISSUER = 25
    const val STEP_MILLIS = 1_875L

    fun dispatch(
        work: PlatinumHouseworkState, experience: Int, presentNpc: Int?, random: Random,
    ): Pair<PlatinumHouseworkState, HouseworkDispatch> = when {
        presentNpc != ISSUER -> work to HouseworkDispatch.UNAVAILABLE
        work.legacyCarryover && work.working != null -> work to HouseworkDispatch.WORKING
        work.legacyCarryover && work.assigned != null -> work to HouseworkDispatch.REMINDER
        experience >= 5_000 -> work to HouseworkDispatch.RETIRED
        work.working != null -> work to HouseworkDispatch.WORKING
        work.assigned != null -> work to HouseworkDispatch.REMINDER
        work.round == Long.MAX_VALUE -> work to HouseworkDispatch.UNAVAILABLE
        else -> work.copy(assigned = PlatinumChore.entries.random(random), round = work.round + 1) to
            HouseworkDispatch.ASSIGNED
    }

    fun touch(
        state: GameState, work: PlatinumHouseworkState, objectChore: PlatinumChore,
    ): Pair<HouseworkTransition, HouseworkContact> {
        if (work.assigned != objectChore) return HouseworkTransition(state, work) to HouseworkContact.UNRELATED
        val cleared = work.copy(assigned = null, legacyCarryover = false)
        if (state.character.health < objectChore.healthCost) {
            return HouseworkTransition(state, cleared) to HouseworkContact.INSUFFICIENT_HEALTH
        }
        val worker = state.character.copy(health = state.character.health - objectChore.healthCost)
        return HouseworkTransition(state.copy(character = worker), cleared.copy(working = objectChore, legacyCarryover = work.legacyCarryover)) to
            HouseworkContact.STARTED
    }

    fun advance(
        state: GameState, work: PlatinumHouseworkState, expected: PlatinumHouseworkState,
    ): HouseworkTransition? {
        val chore = work.working ?: return null
        if (work != expected) return null
        if (work.step < chore.steps.lastIndex) return HouseworkTransition(state, work.copy(step = work.step + 1))
        return HouseworkTransition(state.copy(
            coins = (state.coins.toLong() + 50).coerceAtMost(Int.MAX_VALUE.toLong()).toInt(),
            potential = (state.potential.toLong() + 10).coerceAtMost(Int.MAX_VALUE.toLong()).toInt(),
            experience = (state.experience.toLong() + 20).coerceAtMost(Int.MAX_VALUE.toLong()).toInt(),
        ), work.copy(working = null, step = 0, legacyCarryover = false))
    }
}
