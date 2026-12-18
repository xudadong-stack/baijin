package com.baijin.game.core

import com.baijin.game.core.content.loadBundledSample
import kotlinx.serialization.json.Json
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class HerbDisputeTest {
    private val content = loadBundledSample()
    private val engine = GameEngine(content) { 44 }
    private val rule = checkNotNull(content.herbDispute)
    private val opening = (engine.dispatch(null, GameAction.Start(Gender.MALE, engine.creation.balancedAttributes)) as ActionResult.Changed).state

    @Test
    fun aPlayerMustHearBothSidesAndExplicitlyChooseThePrivateCommissionBeforeADeathCanPay() {
        assertNull(inspect(atNpc(opening, rule.carrierId)).exploration.dialogue)
        val investigative = choose(atNpc(opening, rule.physicianId), HerbDisputeChoice.OPEN)
        assertEquals(ActionResult.Blocked(ActionRequirement.HerbDisputeUnavailable), engine.dispatch(investigative,
            GameAction.ChooseHerbDispute(HerbDisputeChoice.BACK_PHYSICIAN)))
        val heard = talkToCarrier(investigative)
        val hired = choose(atNpc(heard, rule.physicianId), HerbDisputeChoice.BACK_PHYSICIAN)
        val spared = resolve(hired, Disposition.SPARE)
        assertEquals(HerbDisputeStage.HUNT, spared.story.herbDispute)
        assertEquals(opening.inventory, spared.inventory)
        val finished = resolve(spared, Disposition.KILL)
        assertEquals(HerbDisputeStage.HUNT_DONE, finished.story.herbDispute)
        assertEquals(rule.reward.experience, finished.experience)
        assertEquals(rule.reward.potential, finished.potential)
        assertEquals(2, finished.inventory["trauma_powder"])
        assertEquals(-10, finished.story.reputation)
        assertEquals(setOf("herb_dispute_carrier_killed"), finished.story.wantedIncidents)
        val died = inspect(finished)
        assertNull(died.exploration.dialogue)
        assertEquals(finished, died.state)
        assertEquals(ActionResult.Blocked(ActionRequirement.SparringUnavailable),
            engine.dispatch(finished, GameAction.BeginFormalBattle(rule.encounterId, 1)))
    }

    @Test
    fun theReportAndAnEarlyDepartureCannotPayTheHuntReward() {
        val heard = talkToCarrier(choose(atNpc(opening, rule.physicianId), HerbDisputeChoice.OPEN))
        val killedEarly = resolve(heard, Disposition.KILL)
        assertEquals(HerbDisputeStage.TARGET_GONE, killedEarly.story.herbDispute)
        assertEquals(0, killedEarly.experience)
        assertNull(killedEarly.inventory["trauma_powder"])
        assertEquals(ActionResult.Blocked(ActionRequirement.HerbDisputeUnavailable),
            engine.dispatch(atNpc(killedEarly, rule.physicianId), GameAction.ChooseHerbDispute(HerbDisputeChoice.BACK_PHYSICIAN)))
        val heldReport = choose(atNpc(killedEarly, rule.physicianId), HerbDisputeChoice.REPORT)
        assertEquals(ActionResult.Blocked(ActionRequirement.HerbReportSuspended), engine.dispatch(atNpc(heldReport, rule.constableId),
            GameAction.ChooseHerbDispute(HerbDisputeChoice.SUBMIT_REPORT)))
        val reported = choose(atNpc(choose(atNpc(heard, rule.physicianId), HerbDisputeChoice.REPORT), rule.constableId),
            HerbDisputeChoice.SUBMIT_REPORT)
        assertEquals(HerbDisputeStage.REPORTED, reported.story.herbDispute)
        assertEquals(5, reported.story.reputation)
        assertEquals(0, reported.experience)
        assertTrue(reported.story.wantedIncidents.isEmpty())
    }

    private fun talkToCarrier(state: GameState) =
        (engine.dispatch(atNpc(state, rule.carrierId), GameAction.TalkToNpc(rule.carrierId, 9)) as ActionResult.Changed).also {
            assertEquals(NpcOpening.HerbCarrierStatement, it.exploration.dialogue?.opening)
        }.state

    private fun choose(state: GameState, choice: HerbDisputeChoice) =
        (engine.dispatch(state, GameAction.ChooseHerbDispute(choice)) as ActionResult.Changed).state

    private fun inspect(state: GameState) = engine.restoreSavedGame(Json.decodeFromString<GameState>(
        Json.encodeToString(GameState.serializer(), state))) as ActionResult.Display

    private fun atNpc(state: GameState, npcId: String): GameState {
        val actor = content.npcs.single { it.id == npcId }
        val place = content.locations.single { it.id == actor.locationId }
        return state.copy(position = WorldPosition(place.sceneId, place.tile))
    }

    private fun resolve(start: GameState, choice: Disposition): GameState {
        val place = atNpc(start, rule.carrierId)
        val boosted = place.copy(character = place.character.copy(attributes = place.character.attributes.copy(strength = 140)))
        var active = engine.dispatch(boosted, GameAction.BeginFormalBattle(rule.encounterId, 2)) as ActionResult.Changed
        repeat(8) {
            val battle = checkNotNull(active.sparring)
            val result = engine.dispatch(active.state, GameAction.ActInBattle(battle.boutId, battle.fight.rounds.size + 1,
                CombatAction.Attack()), battle)
            if (result is ActionResult.PendingDisposition) {
                return (engine.dispatch(result.state, GameAction.ResolveDisposition(result.battle.boutId, choice), result.battle)
                    as ActionResult.Changed).state
            }
            active = result as ActionResult.Changed
        }
        error("Dispute battle did not reach disposition")
    }
}
