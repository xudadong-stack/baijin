package com.baijin.game.core

import com.baijin.game.core.content.loadBundledSample
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class GameEngineTest {
    private val content = loadBundledSample()
    private val engine = GameEngine(content) { 44 }
    private val balanced = Attributes(20, 20, 20, 20)

    @Test
    fun startSetsTheHomeSpawnAndFullResources() {
        val start = start()
        assertEquals(content.contentVersion, start.state.contentVersion)
        assertEquals(WorldPosition("player_home", Tile(6, 2)), start.state.position)
        assertEquals("player_home_start", start.exploration.currentLocation?.id)
        assertEquals(
            CharacterState(Gender.MALE, balanced, 50, 4, 100, 100, 100, 0, 0),
            start.state.character,
        )
        assertEquals(100, start.state.coins)
        assertEquals(0L, start.state.gameTime)
        assertEquals(100, start.state.food)
        assertEquals(100, start.state.water)
        assertEquals(0, start(Attributes(30, 30, 10, 10)).state.character.innerPower)
        assertEquals(0, start(Attributes(10, 10, 30, 30)).state.character.innerPower)
        assertEquals(0, start(Attributes(23, 23, 23, 11)).state.character.innerPower)
        assertEquals(0, start(Attributes(17, 17, 17, 29)).state.character.innerPower)
    }

    @Test
    fun restoringLegacyExplorationUpgradesCapacityWithoutRefillingInnerPower() {
        val initial = start().state
        val legacy = initial.copy(character = initial.character.copy(attributes = Attributes(7, 7, 7, 7), health = 31, maxHealth = 51, effectiveMaxHealth = 41, innerPower = 7, maxInnerPower = 22))
        val restored = (engine.restoreSavedGame(legacy) as ActionResult.Display).state
        assertEquals(initial.copy(character = initial.character.copy(health = 31, maxHealth = 105, effectiveMaxHealth = 95, innerPower = 7, maxInnerPower = 22)), restored)
        assertEquals(restored, (engine.restoreSavedGame(restored) as ActionResult.Display).state)
        val invalid = legacy.copy(character = legacy.character.copy(innerPower = 23))
        assertEquals(ActionResult.Blocked(ActionRequirement.InvalidCharacterState), engine.restoreSavedGame(invalid))
    }

    @Test
    fun invalidAllocationIsRejectedBeforeDrawingLuck() {
        val noDraw = GameEngine(content) { error("Invalid creation must not draw luck") }
        fun attempt(attributes: Attributes) = noDraw.dispatch(null, GameAction.Start(Gender.MALE, attributes))
        assertEquals(ActionResult.Blocked(ActionRequirement.AttributeOutOfRange(10, 30)), attempt(Attributes(31, 10, 19, 20)))
        assertEquals(ActionResult.Blocked(ActionRequirement.AttributeOutOfRange(10, 30)), attempt(Attributes(9, 11, 30, 30)))
        assertEquals(ActionResult.Blocked(ActionRequirement.AttributeBudgetMismatch), attempt(Attributes(10, 10, 10, 10)))
        assertEquals(ActionResult.Blocked(ActionRequirement.AttributeBudgetMismatch), attempt(Attributes(30, 30, 30, 30)))
    }

    @Test
    fun fixedDrawsCoverLuckEndpointsAndBalancedAppearance() {
        assertEquals(1, start(Attributes(30, 30, 10, 10), draw = 1).state.character.luck)
        assertEquals(100, start(Attributes(10, 10, 30, 30), draw = 80).state.character.luck)
        assertEquals(listOf(11, 50, 90), listOf(1, 40, 80).map { start(draw = it).state.character.luck })
        assertEquals(listOf(2, 4, 6), listOf(1, 40, 80).map { start(draw = it).state.character.appearanceTier })
        val strengthAndInsight = start(Attributes(30, 10, 30, 10))
        val agilityAndConstitution = start(Attributes(10, 30, 10, 30))
        assertEquals(listOf(50, 50), listOf(strengthAndInsight, agilityAndConstitution).map { it.state.character.luck })
        assertEquals(listOf(3, 5), listOf(strengthAndInsight, agilityAndConstitution).map { it.state.character.appearanceTier })
    }

    @Test
    fun fixedDrawsExerciseBothSidesOfAllSixAppearanceThresholds() {
        val lowerScoring = Attributes(30, 10, 30, 10)
        val higherScoring = Attributes(10, 30, 10, 30)
        // Scores with these builds are 18 + (draw + 10) / 2 and 42 + (draw + 10) / 2.
        val tiersAt30Through62 = listOf(14, 16, 32, 34, 48, 50, 76, 78).map {
            start(lowerScoring, draw = it).state.character.appearanceTier
        }
        val tiersAt69Through79 = listOf(44, 46, 62, 64).map {
            start(higherScoring, draw = it).state.character.appearanceTier
        }
        assertEquals(listOf(1, 2, 2, 3, 3, 4, 4, 5, 5, 6, 6, 7), tiersAt30Through62 + tiersAt69Through79)
    }

    @Test
    fun inspectUsesTheSavedAppearanceAfterAttributesChange() {
        val male = start()
        val female = start(gender = Gender.FEMALE)
        assertNull(male.exploration.appearanceDescription)
        assertNull(female.exploration.appearanceDescription)
        assertEquals(male.state.character.appearanceTier, female.state.character.appearanceTier)
        val grown = female.state.copy(playedMillis = 4 * 43200_000L, character = female.state.character.copy(attributes = Attributes(18, 18, 24, 20)))
        val noDraw = GameEngine(content) { error("Inspecting must not draw luck") }
        val resumed = noDraw.dispatch(grown, GameAction.InspectLocation) as ActionResult.Display
        assertEquals(grown, resumed.state)
        assertEquals(50, resumed.state.character.luck)
        assertEquals("五官匀称，仪态端方。", resumed.exploration.appearanceDescription)
    }

    @Test
    fun inspectReportsMissingOrIncompatibleState() {
        val state = start().state
        assertEquals(ActionResult.Blocked(ActionRequirement.StartRequired), engine.dispatch(null, GameAction.InspectLocation))
        assertEquals(
            ActionResult.Blocked(ActionRequirement.ContentVersionMismatch(content.contentVersion, content.contentVersion + 1)),
            engine.dispatch(state.copy(contentVersion = content.contentVersion + 1), GameAction.InspectLocation),
        )
        assertEquals(
            ActionResult.Blocked(ActionRequirement.UnknownScene("missing_scene")),
            engine.dispatch(state.copy(position = state.position.copy(sceneId = "missing_scene")), GameAction.InspectLocation),
        )
        assertEquals(
            ActionResult.Blocked(ActionRequirement.InvalidPosition),
            engine.dispatch(state.copy(position = state.position.copy(tile = Tile(4, 10))), GameAction.InspectLocation),
        )
    }

    @Test
    fun movementOnlyAdvancesActionTime() {
        val initial = start().state
        var state = initial.copy(character = initial.character.copy(health = 34, effectiveMaxHealth = 35, innerPower = 117, maxInnerPower = 120))
        repeat(120) { step ->
            state = move(state, if (step % 2 == 0) Direction.SOUTH else Direction.NORTH).state
            assertEquals((step + 1).toLong(), state.gameTime)
            assertEquals(100, state.food)
            assertEquals(100, state.water)
            assertEquals(34, state.character.health)
            assertEquals(117, state.character.innerPower)
        }
    }

    @Test
    fun emptyReservesStopRecoveryButDoNotPreventWalking() {
        val initial = start().state
        val injured = initial.character.copy(health = 20, innerPower = 1, maxInnerPower = 120)
        for (low in listOf(initial.copy(food = 0), initial.copy(water = 0))) {
            val moved = move(low.copy(character = injured), Direction.SOUTH).state
            assertEquals(injured, engine.elapse(moved, 15_000).character)
            assertEquals(ActionResult.Blocked(ActionRequirement.StudyNeedsSupplies),
                engine.dispatch(moved, GameAction.Meditate))
        }
    }

    @Test
    fun meditationStillChecksSuppliesInContentWithoutStudyRules() {
        val simple = GameEngine(content.copy(study = null)) { 44 }
        val state = (simple.dispatch(null, GameAction.Start(Gender.FEMALE, balanced)) as ActionResult.Changed).state
        assertEquals(ActionResult.Blocked(ActionRequirement.StudyNeedsSupplies),
            simple.dispatch(state.copy(water = 0), GameAction.Meditate))
    }

    @Test
    fun meditationRequiresSuppliesButDoesNotConsumeTheLastUnit() {
        val initial = start().state
        val depleted = initial.character.copy(health = 20, innerPower = 2, maxInnerPower = 120)
        val healthyNeeds = initial.copy(character = depleted)
        val lastSupplies = healthyNeeds.copy(gameTime = 27, food = 1, water = 1)
        val fullSession = (engine.dispatch(healthyNeeds, GameAction.Meditate) as ActionResult.Changed).state
        val lastSession = (engine.dispatch(lastSupplies, GameAction.Meditate) as ActionResult.Changed).state
        assertEquals(healthyNeeds.position, fullSession.position)
        assertEquals(4L, fullSession.gameTime)
        assertEquals(20, fullSession.character.health)
        assertEquals(62, fullSession.character.innerPower)
        assertEquals(31L, lastSession.gameTime)
        assertEquals(1, lastSession.food)
        assertEquals(1, lastSession.water)
        assertEquals(20, lastSession.character.health)
        assertEquals(62, lastSession.character.innerPower)
        val fullVitals = (engine.dispatch(initial, GameAction.Meditate) as ActionResult.Changed).state
        assertEquals(initial.character, fullVitals.character)
        assertEquals(4L, fullVitals.gameTime)
    }

    private fun start(
        attributes: Attributes = balanced,
        gender: Gender = Gender.MALE,
        draw: Int = 40,
    ) = GameEngine(content) { range ->
        assertEquals(1..80, range)
        draw
    }.dispatch(null, GameAction.Start(gender, attributes)) as ActionResult.Changed

    private fun move(state: GameState, direction: Direction) =
        engine.dispatch(state, GameAction.Move(direction)) as ActionResult.Changed

    private fun atTownStart() =
        (engine.restoreLegacyLocation(content.contentVersion, "town_start") as ActionResult.Display).state
}
