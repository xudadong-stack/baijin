package com.baijin.game.core

import com.baijin.game.core.content.GameContent

/** Capacity is derived from age and training. Wounds are an absolute deficit, not a percentage. */
internal class VitalRules(
    private val content: GameContent,
    private val growth: PermanentGrowth,
    private val ageRules: AgeRules?,
) {
    private val time = content.time
    private val period = time.recoverySeconds * 1000L

    fun refresh(state: GameState): GameState {
        val player = state.character
        val bonus = growth.constitutionBonus(state)
        val gained = if (content.contentVersion == PLATINUM_CONTENT_VERSION) 0 else (bonus - state.constitutionGrowthCredit).coerceAtLeast(0) * 5
        val capacity = player.maxInnerPower + minOf(gained, Int.MAX_VALUE - player.maxInnerPower)
        val seconds = state.playedMillis / 1000
        val ageBonus = ageRules?.healthBonusAt(seconds) ?: 0
        val doctrine = state.martialTraining.levelOf("red_lotus_doctrine")
        val extra = if ((ageRules?.ageAt(seconds) ?: 14L) >= 20 && doctrine >= 80) {
            doctrine * player.attributes.constitution / 10
        } else 0
        val maximum = content.creation.healthBase + ageBonus + capacity / 4 + extra
        val effective = (maximum - (player.maxHealth - player.effectiveMaxHealth)).coerceAtLeast(1)
        return state.copy(
            character = player.copy(maxInnerPower = capacity, maxHealth = maximum,
                effectiveMaxHealth = effective, health = minOf(player.health, effective)),
            constitutionGrowthCredit = bonus,
            ageHealthCredit = ageBonus,
        )
    }

    fun elapse(state: GameState, millis: Long, busy: Boolean, posture: ExplorationPosture): GameState {
        require(millis >= 0)
        val elapsed = minOf(millis, Long.MAX_VALUE - state.playedMillis)
        if (elapsed == 0L) return state
        val end = state.playedMillis + elapsed
        val progress = state.recoveryMillis + elapsed % period
        val ticks = if (busy) 0L else elapsed / period + progress / period
        val remainder = if (busy) state.recoveryMillis else (progress % period).toInt()
        // When a delayed callback spans a birthday, credit it only from the first eligible tick.
        var next = state
        // The original checks and consumes food first, then checks water.
        val meals = minOf(ticks, state.food.toLong()).toInt()
        val drinks = minOf(meals, state.water)
        repeat(drinks) { index ->
            val due = state.playedMillis + period * (index + 1L) - state.recoveryMillis
            next = recover(atTime(next, due), posture)
        }
        return atTime(next, end).copy(recoveryMillis = remainder,
            food = state.food - meals, water = state.water - drinks)
    }

    private fun atTime(state: GameState, millis: Long): GameState {
        val next = state.copy(playedMillis = millis)
        val before = ageRules?.ageAt(state.playedMillis / 1000)
        return if (before != ageRules?.ageAt(millis / 1000)) refresh(next) else next
    }

    fun healthPerTick(state: GameState): Int {
        val constitution = state.character.attributes.constitution + basicInner(state) / 10
        return constitution / 2 + state.character.maxInnerPower / 16
    }

    private fun basicInner(state: GameState): Int =
        content.study?.let { state.martialTraining.levelOf(it.basicInnerArtId) } ?: 0

    private fun recover(state: GameState, posture: ExplorationPosture): GameState {
        val player = state.character
        val gain = healthPerTick(state) * posture.recoveryMultiplier
        val health = player.health + minOf(gain, player.effectiveMaxHealth - player.health)
        val repair = if (health == player.effectiveMaxHealth && health < player.maxHealth) 1 else 0
        val innerGain = basicInner(state) * posture.recoveryMultiplier
        val power = player.innerPower + minOf(innerGain, (player.maxInnerPower - player.innerPower).coerceAtLeast(0))
        return state.copy(character = player.copy(health = health, effectiveMaxHealth = player.effectiveMaxHealth + repair,
                innerPower = power))
    }
}
