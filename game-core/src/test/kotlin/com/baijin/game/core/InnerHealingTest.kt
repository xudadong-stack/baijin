package com.baijin.game.core

import com.baijin.game.core.content.loadBundledSample
import kotlinx.serialization.json.Json
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class InnerHealingTest {
    private val sample = loadBundledSample()
    private val content = sample.copy(time = sample.time.copy(
        hungerInterval = 8,
        thirstInterval = 8,
        healthRecoveryInterval = 8,
        innerPowerRecoveryInterval = 8,
        healthRecovery = 2,
        innerPowerRecovery = 2,
    ))
    private val engine = GameEngine(content) { 44 }
    private val basic = checkNotNull(content.study).basicInnerArtId
    private val special = "three_flowers_inner"
    private val action = GameAction.HealWounds
    private val created = (engine.dispatch(null, GameAction.Start(Gender.FEMALE, engine.creation.balancedAttributes))
        as ActionResult.Changed).state

    @Test
    fun previewsAndRunsOneActionUsingCurrentVitalsAndSharedRecovery() {
        val before = ready().copy(gameTime = 4)
        val preview = inspect(before)
        assertEquals(before, preview.state)
        assertEquals(InnerHealingView(50, 4, 19, 80, null), preview.exploration.innerHealing)

        val after = heal(before)
        assertEquals(8L, after.gameTime)
        assertEquals(99, after.character.effectiveMaxHealth)
        assertEquals(82, after.character.health)
        assertEquals(52, after.character.innerPower)
        assertEquals(1, after.hunger - before.hunger)
        assertEquals(1, after.thirst - before.thirst)
        assertEquals(before.character.maxHealth, after.character.maxHealth)
        assertEquals(before.character.maxInnerPower, after.character.maxInnerPower)
        assertEquals(before.cultivation, after.cultivation)

        val saved = Json.decodeFromString<GameState>(Json.encodeToString(after))
        assertEquals(after, (engine.restoreSavedGame(saved) as ActionResult.Display).state)
        assertBlocked(saved, ActionRequirement.InnerHealingPowerRequired(52, 100))
        assertBlocked(before.copy(character = before.character.copy(innerPower = 99)),
            ActionRequirement.InnerHealingPowerRequired(99, 100))
    }

    @Test
    fun identifiesNoWoundSevereWoundArtEffectiveLevelAndActualCapacity() {
        val before = ready()
        val character = before.character
        val training = before.martialTraining
        assertBlocked(before.copy(character = character.copy(effectiveMaxHealth = 150)), ActionRequirement.NoWound)
        assertBlocked(before.copy(character = character.copy(health = 49, effectiveMaxHealth = 49)),
            ActionRequirement.InnerHealingSevereWound(49, 50))
        assertNull(inspect(before.copy(character = character.copy(health = 50, effectiveMaxHealth = 50)))
            .exploration.innerHealing?.requirement)
        assertBlocked(before.copy(martialTraining = training.copy(
            levels = training.levels + (basic to 90), appliedInnerArtId = null)), ActionRequirement.InnerHealingArtRequired)
        assertBlocked(ready(specialLevel = 29), ActionRequirement.InnerHealingLevelRequired(44, 45))
        assertBlocked(before.copy(character = character.copy(maxInnerPower = 149)),
            ActionRequirement.InnerHealingCapacityRequired(149, 150))
        assertBlocked(before.copy(gameTime = Long.MAX_VALUE - 3), ActionRequirement.TimeLimitReached)
    }

    @Test
    fun capsRepairAndKeepsDirectEffectAvailableAtBothSupplyLimits() {
        val before = ready()
        val character = before.character
        val nearFull = before.copy(character = character.copy(health = 140, effectiveMaxHealth = 145))
        assertEquals(InnerHealingView(50, 4, 5, 145, null), inspect(nearFull).exploration.innerHealing)
        val after = heal(nearFull)
        assertEquals(character.copy(effectiveMaxHealth = 150, health = 140, innerPower = 50), after.character)
        val cases = listOf(
            before.copy(hunger = content.time.maxHunger),
            before.copy(thirst = content.time.maxThirst),
            before.copy(thirst = content.time.maxThirst - 1),
        )
        for (state in cases) {
            val result = heal(state.copy(gameTime = 4))
            assertEquals(8L, result.gameTime)
            assertEquals(character.copy(effectiveMaxHealth = 99, innerPower = 50), result.character)
        }

        for ((level, expected) in listOf(150 to 40, 300 to 70, 450 to 100)) {
            val basicLevel = minOf(300, level * 2 - 60)
            val state = ready(basicLevel, level - basicLevel / 2)
            val widerWound = state.copy(character = state.character.copy(maxHealth = 300, effectiveMaxHealth = 100))
            assertEquals(expected, checkNotNull(inspect(widerWound).exploration.innerHealing).repair)
            assertEquals(100 + expected, heal(widerWound).character.effectiveMaxHealth)
        }
    }

    @Test
    fun allowsHomeTownAndWildButRejectsActiveCombat() {
        val before = ready()
        for (id in listOf(created.position.sceneId, "town_east", "south_road")) {
            val scene = content.scenes.single { it.id == id }
            val y = scene.tiles.indexOfFirst { '.' in it }
            val tile = Tile(scene.tiles[y].indexOf('.'), y)
            val there = before.copy(position = WorldPosition(id, tile))
            assertEquals(there.position, heal(there).position)
        }
        val encounter = checkNotNull(content.openingSparring)
        val npc = content.npcs.single { it.id == encounter.npcId }
        val location = content.locations.single { it.id == npc.locationId }
        val nearby = before.copy(position = WorldPosition(location.sceneId, location.tile))
        val battle = engine.dispatch(nearby, GameAction.BeginSparring(npc.id, 44)) as ActionResult.Changed
        assertEquals(ActionResult.Blocked(ActionRequirement.InnerHealingUnavailable),
            engine.dispatch(battle.state, action, checkNotNull(battle.sparring)))
    }

    private fun ready(basicLevel: Int = 30, specialLevel: Int = 30): GameState {
        val trained = created.copy(
            character = created.character.copy(maxHealth = 150, effectiveMaxHealth = 80,
                health = 80, maxInnerPower = 150, innerPower = 100),
            martialTraining = MartialTrainingState(
                levels = mapOf(basic to basicLevel, special to specialLevel),
                studiedArts = setOf(basic, special),
                appliedInnerArtId = special,
            ),
        )
        return trained.copy(constitutionGrowthCredit = PermanentGrowth(content).constitutionBonus(trained))
    }

    private fun inspect(state: GameState) = engine.dispatch(state, GameAction.InspectLocation) as ActionResult.Display

    private fun heal(state: GameState) = (engine.dispatch(state, action) as ActionResult.Changed).state

    private fun assertBlocked(state: GameState, reason: ActionRequirement) {
        assertEquals(reason, inspect(state).exploration.innerHealing?.requirement)
        assertEquals(ActionResult.Blocked(reason), engine.dispatch(state, action))
    }
}
