package com.baijin.game.core

import com.baijin.game.core.content.loadBundledSample
import kotlinx.serialization.json.Json
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Test

class AgeEngineIntegrationTest {
    private val original = loadBundledSample()
    private val legacy = GameEngine(original) { 44 }
    private val engine = GameEngine(original.copy(time = original.time.copy(unitsPerYear = 2))) { 44 }
    private val start = changed(legacy, null, GameAction.Start(Gender.MALE, legacy.creation.balancedAttributes)).state

    @Test
    fun theBirthdayCreditsHealthBeforeTheSameTicksNaturalRecoveryAndKeepsTheRecord() {
        val young = restored(start)
        assertEquals(14L, young.exploration.age)
        assertNull(young.exploration.appearanceDescription)
        val before = start.copy(playedMillis = 1000, recoveryMillis = 14000)
        val birthday = restored(engine.elapse(before, 1000))
        assertEquals(15L, birthday.exploration.age)
        assertEquals(20, birthday.state.ageHealthCredit)
        assertEquals(120, birthday.state.character.maxHealth)
        assertEquals(120, birthday.state.character.effectiveMaxHealth)
        assertEquals(110, birthday.state.character.health)
        assertEquals(birthday.state, restored(birthday.state).state)
    }

    @Test
    fun aPreexistingExplorationSavePreservesItsHealthAndWoundAcrossRepeatedLoads() {
        val old = start.copy(playedMillis = 8000, character = start.character.copy(health = 26, effectiveMaxHealth = 33))
        val loaded = restored(old)
        assertEquals(18L, loaded.exploration.age)
        assertNotNull(loaded.exploration.appearanceDescription)
        assertEquals(80, loaded.state.ageHealthCredit)
        assertEquals(180, loaded.state.character.maxHealth)
        assertEquals(113, loaded.state.character.effectiveMaxHealth)
        assertEquals(26, loaded.state.character.health)
        assertEquals(loaded.state, restored(loaded.state).state)
    }

    @Test
    fun anOldBattleReceivesItsFirstAgeCreditOnlyOnReturnToExploration() {
        val opening = checkNotNull(original.openingSparring)
        val npc = original.npcs.single { it.id == opening.npcId }
        val place = original.locations.single { it.id == npc.locationId }
        val old = start.copy(recoveryMillis = 12_000, position = WorldPosition(place.sceneId, place.tile),
            character = start.character.copy(health = 1))
        val entered = changed(legacy, old, GameAction.BeginSparring(npc.id, seed = 853))
        val (timed, battle) = engine.elapseInBattle(entered.state, checkNotNull(entered.sparring), 8000)
        val loaded = engine.restoreSavedGame(timed, battle) as ActionResult.Display
        assertEquals(12_000, loaded.state.recoveryMillis)
        assertEquals(1, loaded.state.character.health)
        assertEquals(0, loaded.state.ageHealthCredit)
        assertEquals(100, loaded.state.character.maxHealth)
        var state = loaded.state
        var sparring = loaded.sparring
        repeat(20) {
            val active = sparring ?: return@repeat
            assertEquals(0, state.ageHealthCredit)
            val action = when (active.result) {
                SparringResult.Death -> GameAction.ReadBeforeSparring(active.boutId)
                is SparringResult.Victory -> GameAction.ClaimSparringLoot(active.boutId)
                null -> GameAction.AttackSparring(active.boutId, active.fight.rounds.size + 1)
            }
            val next = changed(engine, state, action, active)
            state = next.state
            sparring = next.sparring
        }
        assertNull(sparring)
        assertEquals(80, state.ageHealthCredit)
        assertEquals(180, state.character.maxHealth)
        assertEquals(state, restored(state).state)
    }

    private fun restored(state: GameState): ActionResult.Display =
        engine.restoreSavedGame(Json.decodeFromString<GameState>(Json.encodeToString(GameState.serializer(), state)))
            as ActionResult.Display

    private fun changed(engine: GameEngine, state: GameState?, action: GameAction, battle: SavedSparring? = null): ActionResult.Changed {
        val result = engine.dispatch(state, action, battle)
        check(result is ActionResult.Changed) { "$action: $result" }
        return result
    }
}
