package com.baijin.game.core

import com.baijin.game.core.content.loadBundledSample
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class DispositionTest {
    private val content = loadBundledSample()
    private val engine = GameEngine(content) { 44 }
    private val opening = (engine.dispatch(null, GameAction.Start(Gender.MALE, engine.creation.balancedAttributes)) as ActionResult.Changed).state

    @Test
    fun aDecisiveHitAwaitsDispositionAndCannotBeRestoredAsASavedRound() {
        val started = begin(opening, "sample_master")
        val pending = win(started)
        assertEquals(SparringOutcome.VICTORY, pending.battle.fight.outcome)
        assertEquals(started.state.story, pending.state.story)
        assertNotNull(pending.exploration.disposition)
        assertTrue("师门接引" in checkNotNull(pending.exploration.disposition).closedQuestNames)
        assertEquals(ActionResult.Blocked(ActionRequirement.InvalidSparring),
            engine.restoreSavedGame(pending.state, pending.battle))
        assertTrue(engine.restoreSavedGame(started.state, started.sparring) is ActionResult.Display)

        val spared = resolve(pending, Disposition.SPARE)
        assertEquals(started.state.story, spared.state.story)
        assertNotNull(spared.exploration.dialogue)
        assertNull(spared.sparring)
        val wrongSelection = GameAction.ResolveDisposition(pending.battle.boutId, Disposition.KILL)
        assertEquals(ActionResult.Blocked(ActionRequirement.SparringChanged), engine.dispatch(spared.state, wrongSelection))
    }

    @Test
    fun permanentDepartureClosesOnlyUpcomingServicesAndRestitutionClearsOneIncidentAtATime() {
        val starting = opening.copy(story = StoryState(reputation = 80), inventory = mapOf("ration" to 4))
        val constable = resolve(win(begin(starting, "town_constable")), Disposition.KILL)
        assertEquals(50, constable.state.story.reputation)
        assertEquals(setOf("challenge_constable_killed"), constable.state.story.wantedIncidents)
        assertNull(constable.exploration.dialogue)
        assertEquals(starting.experience, constable.state.experience)
        assertEquals(starting.potential, constable.state.potential)

        val master = resolve(win(begin(constable.state, "sample_master")), Disposition.KILL)
        val state = master.state
        assertEquals(30, state.story.reputation)
        assertEquals(2, state.story.wantedIncidents.size)
        assertEquals("sample_master", state.story.closedQuests["sample_sect_introduction"])
        val attempt = GameAction.AcceptQuest("training_message", "confirm_arrangement", 0)
        assertEquals(ActionResult.Blocked(ActionRequirement.NpcServicesClosed("师父")), engine.dispatch(state, attempt))
        val entrance = content.scenes.single { it.id == "east_fields" }.exits.single { it.requiresIntroduction }
        assertEquals(ActionResult.Blocked(ActionRequirement.NpcServicesClosed("师父")), engine.dispatch(
            state.copy(position = WorldPosition("east_fields", entrance.tile)), GameAction.Move(entrance.direction),
        ))

        val action = GameAction.PayRestitution("challenge_master_killed")
        assertEquals(ActionResult.Blocked(ActionRequirement.RestitutionUnavailable), engine.dispatch(state, action))
        val first = changed(atNpc(state, "town_chief"), action).state
        assertEquals(2, first.inventory["ration"])
        assertEquals(setOf("challenge_constable_killed"), first.story.wantedIncidents)
        assertEquals(ActionResult.Blocked(ActionRequirement.RestitutionUnavailable), engine.dispatch(first, action))
        val second = changed(first, GameAction.PayRestitution("challenge_constable_killed")).state
        assertNull(second.inventory["ration"])
        assertTrue(second.story.wantedIncidents.isEmpty())
        assertEquals(state.story.deaths, second.story.deaths)
        assertEquals(30, second.story.reputation)
        assertTrue(engine.restoreSavedGame(second) is ActionResult.Display)
    }

    private fun atNpc(state: GameState, npcId: String): GameState {
        val actor = content.npcs.single { it.id == npcId }
        val place = content.locations.single { it.id == actor.locationId }
        return state.copy(position = WorldPosition(place.sceneId, place.tile))
    }

    private fun begin(state: GameState, npcId: String): ActionResult.Changed {
        val place = atNpc(state, npcId)
        val npc = content.npcs.single { it.id == npcId }
        val boosted = place.copy(character = place.character.copy(attributes = place.character.attributes.copy(strength = 140)))
        return changed(boosted, GameAction.BeginFormalBattle(npc.challengeEncounterId, 2))
    }

    private fun win(started: ActionResult.Changed): ActionResult.PendingDisposition {
        var active = started
        repeat(8) {
            val fight = checkNotNull(active.sparring)
            val result = engine.dispatch(active.state, GameAction.ActInBattle(fight.boutId, fight.fight.rounds.size + 1,
                CombatAction.Attack()), fight)
            if (result is ActionResult.PendingDisposition) return result
            active = result as ActionResult.Changed
        }
        error("Challenge did not reach disposition")
    }

    private fun resolve(pending: ActionResult.PendingDisposition, disposition: Disposition) =
        engine.dispatch(pending.state, GameAction.ResolveDisposition(pending.battle.boutId, disposition), pending.battle) as ActionResult.Changed

    private fun changed(state: GameState, action: GameAction) = engine.dispatch(state, action) as ActionResult.Changed
}
