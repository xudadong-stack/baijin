package com.baijin.game.core

import com.baijin.game.core.content.FormalDefenseLevels
import com.baijin.game.core.content.SparringDefenseDefinition
import kotlinx.serialization.json.Json
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class PlatinumBattleRoundsTest {
    @Test
    fun aFatalNpcHitRestoresHealthFromUncappedDamageAndKeepsWounds() {
        val fight = battle(player = fighter(health = 4), opponent = fighter(health = 10, drain = 60))
        val rolls = ArrayDeque(listOf(99, 0, 99, 0, 9999))
        val resolved = fight.settleRound(22) { rolls.removeFirst().also { roll -> require(roll in it) } }
        assertEquals(SparringOutcome.DEFEAT, resolved.outcome)
        assertEquals(37, resolved.rounds.single().strikes.last().damage)
        assertEquals(32, resolved.opponent.health)
        assertEquals(40, resolved.opponent.effectiveMaxHealth)
        val nearFull = fight.copy(opponent = fight.opponent.copy(health = 35))
        val cappedRolls = ArrayDeque(listOf(99, 0, 99, 0, 9999))
        val capped = nearFull.settleRound(22) { cappedRolls.removeFirst() }
        assertEquals(40, capped.opponent.health)
    }

    @Test
    fun aPlayerFinisherReceivesTheFullDrainAndDodgesDoNotHeal() {
        val fight = battle(player = fighter(health = 10, drain = 101), opponent = fighter(health = 4))
        val finishing = ArrayDeque(listOf(0, 99, 0, 9999))
        val won = fight.settleRound(22) { finishing.removeFirst().also { roll -> require(roll in it) } }
        assertEquals(SparringOutcome.VICTORY, won.outcome)
        assertEquals(40, won.player.health)
        assertEquals(37, won.rounds.single().strikes.single().damage)
        val dodged = fight.settleRound(22) { 99 }
        assertEquals(10, dodged.player.health)
        assertEquals(StrikeOutcome.DODGED, dodged.rounds.single().strikes.first().outcome)
    }

    @Test
    fun fleeingUsesAStrictComparisonAndKeepsTheNextBonusInTheSnapshot() {
        val fight = battle(fighter(health = 40), fighter(health = 40))
        val failed = fight.settleRound(23, CombatAction.Flee) { if (it == 0..39) 20 else 99 }
        assertFalse(failed.escaped)
        assertEquals(30, failed.platinumFleeBonus)
        val restored = Json.decodeFromString<SparringState>(Json.encodeToString(failed))
        assertEquals(30, restored.platinumFleeBonus)
        assertTrue(restored.settleRound(24, CombatAction.Flee) { 21 }.escaped)
        assertTrue(fight.settleRound(23, CombatAction.Flee) { 21 }.escaped)
        val zeroRange = fight.copy(platinumFleeBonus = 236)
        assertFalse(zeroRange.settleRound(25, CombatAction.Flee) { range ->
            assertEquals(0..99, range)
            99
        }.escaped)
        val wrapped = fight.copy(platinumFleeBonus = 250)
        assertEquals(4, wrapped.settleRound(25, CombatAction.Flee) { if (it == 0..13) 0 else 99 }.platinumFleeBonus)
    }

    private fun fighter(health: Int, drain: Int = 0) = SparringFighter(
        strength = 20, agility = 20, luck = 50, health = health, maxHealth = 50,
        effectiveMaxHealth = 40, innerPower = 0, maxInnerPower = 0,
        attack = UnarmedAttack(power = 37, hitBonus = 0, criticalBonusBasisPoints = 0),
        defense = SparringDefenseDefinition(0, formalLevels = FormalDefenseLevels(0, 0)),
        platinumAttackLevel = 0, bloodDrainLevel = drain,
    )

    private fun battle(player: SparringFighter, opponent: SparringFighter) = SparringState(
        "test", "test", "虚构对手", player = player, opponent = opponent, damageVariance = 0,
        nextRoundSeed = 22, formal = true, platinumFleeBonus = 20,
    )
}
