package com.baijin.game.core

import com.baijin.game.core.content.loadBundledSample
import com.baijin.game.core.content.pursuitEncounterId
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test

class PlatinumLegacyQuestsTest {
    private val legacy = loadBundledSample()
    private val formal = legacy.copy(contentVersion = 6)
    private val engine = GameEngine(legacy) { 44 }
    private val hero = (engine.dispatch(null, GameAction.Start(Gender.FEMALE, engine.creation.balancedAttributes))
        as ActionResult.Changed).state
    private val quests = PlatinumLegacyQuests(legacy, formal)

    @Test
    fun oldVisitUsesItsSavedTargetAndPotentialBranchThenLeavesOnlyHistory() {
        val round = QuestRound(2, "visit_granny", QuestStage.IN_PROGRESS, commission = CommissionPayment(20, true))
        val old = hero.copy(contentVersion = 6, questRounds = mapOf("town_visit" to round))
        val issuer = atNpc(old, "town_chief")
        val reminder = checkNotNull(quests.commissionAt(issuer, "town_chief"))
        assertEquals("sample_granny", reminder.contactNpcId)
        assertNull(quests.confirmCommission(issuer, "town_chief", reminder))

        val atTarget = atNpc(old, "sample_granny")
        val view = checkNotNull(quests.commissionAt(atTarget, "sample_granny"))
        val paid = checkNotNull(quests.confirmCommission(atTarget, "sample_granny", view))
        assertNull(paid.requirement)
        assertEquals(old.potential + 30, paid.state.potential)
        assertEquals(old.experience, paid.state.experience)
        assertEquals(round.copy(stage = QuestStage.TURNED_IN), paid.state.questRounds["town_visit"])
        assertEquals(old.platinum.commissions, paid.state.platinum.commissions)
        assertEquals(paid, quests.confirmCommission(atTarget, "sample_granny", view))
        assertNull(quests.confirmCommission(paid.state, "sample_granny", view))
        assertTrue(quests.commissions(paid.state).isEmpty())
    }

    @Test
    fun oldFindRequiresItsOtherItemAndAwardsTheSavedExperienceOnce() {
        val round = QuestRound(1, "bring_cloth", QuestStage.IN_PROGRESS, commission = CommissionPayment(20, false))
        val old = atNpc(hero.copy(contentVersion = 6, questRounds = mapOf("mending_cloth" to round)), "town_seamstress")
        val missing = checkNotNull(quests.commissionAt(old, "town_seamstress"))
        val declined = checkNotNull(quests.confirmCommission(old, "town_seamstress", missing))
        assertTrue(declined.requirement is ActionRequirement.QuestItemMissing)
        assertSame(old, declined.state)
        assertFalse(missing.instruction.contains("工地"))

        val carrying = old.copy(inventory = mapOf("ordinary_cloth" to 2))
        val view = checkNotNull(quests.commissionAt(carrying, "town_seamstress"))
        val overflow = carrying.copy(experience = Int.MAX_VALUE)
        val refused = checkNotNull(quests.confirmCommission(overflow, "town_seamstress", view))
        assertEquals(ActionRequirement.RewardLimit, refused.requirement)
        assertSame(overflow, refused.state)
        val paid = checkNotNull(quests.confirmCommission(carrying, "town_seamstress", view))
        assertEquals(carrying.experience + 60, paid.state.experience)
        assertEquals(carrying.potential, paid.state.potential)
        assertEquals(mapOf("ordinary_cloth" to 1), paid.state.inventory)
        assertNull(quests.confirmCommission(paid.state, "town_seamstress", view))
    }

    @Test
    fun anAlreadyRecordedVisitCanStillBeTurnedInAfterItsTargetIsGone() {
        val before = atNpc(hero.copy(
            contentVersion = 6,
            platinum = PlatinumProgress(removed = setOf("sample_granny")),
            questRounds = mapOf("town_visit" to QuestRound(2, "visit_granny", QuestStage.READY,
                commission = CommissionPayment(10, false))),
        ), "town_chief")
        val view = checkNotNull(quests.commissionAt(before, "town_chief"))
        val result = checkNotNull(quests.confirmCommission(before, "town_chief", view))
        assertNull(result.requirement)
        assertEquals(before.experience + 30, result.state.experience)
    }

    @Test
    fun oldPursuitKeepsItsMarkerTimeLimitAndCompletionPayout() {
        val config = checkNotNull(legacy.pursuit)
        val npc = legacy.npcs.first { it.id == config.candidateNpcIds.first() }
        val paidRound = PursuitRound(10, npc.id, npc.locationId, pursuitEncounterId(npc.id, 10), 0, 1_250, bonusCoins = 5_000)
        val old = atNpc(hero.copy(trialTurnedIn = true, pursuitRound = paidRound, gameTime = 300), npc.id)
        val oldStart = engine.dispatch(old, GameAction.BeginFormalBattle(paidRound.encounterId, 8)) as ActionResult.Changed
        val started = checkNotNull(oldStart.sparring)
        val victory = started.copy(fight = started.fight.copy(opponent = started.fight.opponent.copy(health = 0)))
        val state = oldStart.state.copy(contentVersion = 6)

        assertEquals(PursuitStatus.ACTIVE, quests.pursuitView(state)?.status)
        assertEquals(npc.id, quests.pursuitMarker(state, state.position.sceneId)?.id)
        assertEquals(paidRound, quests.pursuitBattleAt(state, paidRound.encounterId)?.round)
        assertNull(quests.pursuitBattleAt(state.copy(position = hero.position), paidRound.encounterId))
        assertTrue(quests.blocksNewPursuit(state))
        assertNotNull(quests.pursuitMarker(state.copy(gameTime = 1_199), state.position.sceneId))
        val expired = state.copy(gameTime = 1_200)
        assertEquals(PursuitStatus.EXPIRED, quests.pursuitView(expired)?.status)
        assertFalse(quests.blocksNewPursuit(expired))
        assertNull(quests.pursuitMarker(expired, state.position.sceneId))
        assertNull(quests.completePursuit(expired, victory))

        val won = checkNotNull(quests.completePursuit(state, victory))
        assertNull(won.requirement)
        assertEquals(state.coins + 5_010, won.state.coins)
        assertEquals(state.experience + 1_250, won.state.experience)
        assertEquals(state.potential + 312, won.state.potential)
        assertEquals(state.inventory, won.state.inventory)
        assertEquals(state.platinum.kills, won.state.platinum.kills)
        assertEquals(paidRound.copy(completed = true), won.state.pursuitRound)
        assertEquals(5_010, won.victory?.coinsGranted)
        assertEquals(PursuitStatus.COOLDOWN, quests.pursuitView(won.state)?.status)
        assertFalse(quests.blocksNewPursuit(won.state.copy(gameTime = 301)))
        assertNull(quests.completePursuit(won.state, victory))
        assertEquals(won, quests.completePursuit(state, victory))
    }

    private fun atNpc(state: GameState, npcId: String): GameState {
        val npc = legacy.npcs.first { it.id == npcId }
        val place = legacy.locations.first { it.id == npc.locationId }
        return state.copy(position = WorldPosition(place.sceneId, place.tile))
    }
}
