package com.baijin.game.core

import com.baijin.game.core.content.loadBundledSample
import kotlinx.serialization.json.Json
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class InnerCultivationTest {
    private val content = loadBundledSample()
    private val study = checkNotNull(content.study)
    private val engine = GameEngine(content) { 44 }
    private val new = changed(null, GameAction.Start(Gender.FEMALE, engine.creation.balancedAttributes)).state
    private val teacher = study.basicTeacher.npcId
    private val instruction = GameAction.ReceiveInnerInstruction(teacher)

    @Test
    fun instructionRequiresLevelThirtyAndTheCorrectTeacherOnce() {
        val near = atNpc(ready(29), teacher)
        assertEquals(ActionResult.Blocked(ActionRequirement.MartialLevelRequired("基本内功", 30)), engine.dispatch(near, instruction))
        assertEquals(ActionResult.Blocked(ActionRequirement.QuestLocation), engine.dispatch(ready(), instruction))
        val mastered = changed(atNpc(ready(), teacher), instruction).state
        assertEquals(atNpc(ready(), teacher).copy(cultivation = InnerCultivationState(instructed = true)), mastered)
        assertEquals(ActionResult.Blocked(ActionRequirement.CultivationAlreadyInstructed), engine.dispatch(restored(mastered), instruction))
        val noInstruction = changed(ready(), GameAction.Meditate).state
        assertEquals(0, noInstruction.cultivation.numerator.toInt())
    }

    @Test
    fun recoveryUsesTheExistingCapacityBeforeGrowingItAndKeepsTheExactRemainder() {
        val before = taught().let { it.copy(character = it.character.copy(innerPower = 95)) }
        val preview = (engine.dispatch(before, GameAction.InspectLocation) as ActionResult.Display).exploration.meditation!!
        assertEquals(35, preview.recovery)
        assertEquals("1.5", preview.gain)
        val first = changed(before, GameAction.Meditate).state
        assertEquals(4L, first.gameTime)
        assertEquals(130, first.character.innerPower)
        assertEquals(131, first.character.maxInnerPower)
        assertEquals(InnerCultivationState(true, "3", "2"), first.cultivation)
        val second = changed(restored(first), GameAction.Meditate).state
        assertEquals(131, second.character.innerPower)
        assertEquals(134, second.character.maxInnerPower)
        assertEquals(InnerCultivationState(true, "156", "35"), second.cultivation)
    }

    @Test
    fun woundsAndSupplyLimitsPauseCultivationAndTheLastFractionStopsAtTheCap() {
        val taught = taught()
        val wounded = taught.copy(character = taught.character.copy(health = 31, effectiveMaxHealth = 35, innerPower = 20))
        val rested = changed(wounded, GameAction.Meditate).state
        assertEquals(90, rested.character.innerPower)
        assertEquals(taught.cultivation, rested.cultivation)
        val limited = taught.copy(gameTime = 27, water = 1,
            character = taught.character.copy(innerPower = taught.character.maxInnerPower))
        val partial = changed(limited, GameAction.Meditate).state
        assertEquals(InnerCultivationState(true, "3", "1"), partial.cultivation)
        assertEquals(31L, partial.gameTime)
        assertEquals(ActionResult.Blocked(ActionRequirement.StudyNeedsSupplies), engine.dispatch(partial.copy(water = 0), GameAction.Meditate))

        val nearCap = taught.copy(cultivation = InnerCultivationState(true, "197", "3"),
            character = taught.character.copy(maxInnerPower = 195, innerPower = 195))
        val full = changed(nearCap, GameAction.Meditate)
        assertEquals(InnerCultivationState(true, "66", "1"), full.state.cultivation)
        assertEquals(196, full.state.character.maxInnerPower)
        assertEquals(195, full.state.character.innerPower)
        assertTrue(full.exploration.meditation!!.limitReached)
        val recovered = changed(full.state, GameAction.Meditate).state
        assertEquals(196, recovered.character.innerPower)
        assertEquals(full.state.cultivation, recovered.cultivation)
    }

    @Test
    fun theHighestLearnedInnerArtSetsTheLimitWhileTheAppliedArtSetsTheBudget() {
        val trained = taught()
        val inward = trained.martialTraining.copy(
            levels = trained.martialTraining.levels + ("three_flowers_inner" to 30),
            studiedArts = trained.martialTraining.studiedArts + "three_flowers_inner",
        )
        val depleted = trained.copy(character = trained.character.copy(innerPower = 0), martialTraining = inward)
        val unused = (engine.dispatch(depleted, GameAction.InspectLocation) as ActionResult.Display).exploration.meditation!!
        val used = (engine.dispatch(depleted.copy(martialTraining = inward.copy(appliedInnerArtId = "three_flowers_inner")),
            GameAction.InspectLocation) as ActionResult.Display).exploration.meditation!!
        assertEquals(132, unused.limit)
        assertEquals(unused.limit, used.limit)
        assertEquals(70, unused.recovery)
        assertEquals(76, used.recovery)
        assertFalse(used.limitReached)
    }

    private fun ready(level: Int = 30) = restored(new.copy(character = new.character.copy(maxInnerPower = 120), martialTraining = MartialTrainingState(
        levels = mapOf(study.basicInnerArtId to level), studiedArts = setOf(study.basicInnerArtId))))

    private fun taught() = ready().copy(cultivation = InnerCultivationState(instructed = true))

    private fun atNpc(state: GameState, npcId: String): GameState {
        val id = content.npcs.single { it.id == npcId }.locationId
        val place = content.locations.single { it.id == id }
        return state.copy(position = WorldPosition(place.sceneId, place.tile))
    }

    private fun restored(state: GameState): GameState =
        (engine.restoreSavedGame(Json.decodeFromString<GameState>(Json.encodeToString(GameState.serializer(), state)))
            as ActionResult.Display).state

    private fun changed(state: GameState?, action: GameAction): ActionResult.Changed {
        val result = engine.dispatch(state, action)
        check(result is ActionResult.Changed) { "$action: $result" }
        return result
    }
}
