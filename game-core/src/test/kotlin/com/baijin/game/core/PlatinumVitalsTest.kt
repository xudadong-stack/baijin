package com.baijin.game.core

import com.baijin.game.core.content.loadBundledSample
import kotlinx.serialization.json.Json
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class PlatinumVitalsTest {
    private val content = loadBundledSample()
    private val study = checkNotNull(content.study)
    private val engine = GameEngine(content) { 40 }
    private val year = 43_200_000L

    private fun start(root: Int = 20): GameState =
        (engine.dispatch(null, GameAction.Start(Gender.FEMALE, Attributes(20, 20, 40 - root, root)))
            as ActionResult.Changed).state

    @Test fun reservesStartAtOneHundredAndCapacitiesDependOnInnateStrength() {
        for ((strength, foodLimit, waterLimit) in listOf(Triple(10, 225, 210), Triple(20, 375, 360), Triple(30, 525, 510))) {
            val attrs = Attributes(strength, 40 - strength, 20, 20)
            val state = (engine.dispatch(null, GameAction.Start(Gender.FEMALE, attrs)) as ActionResult.Changed).state
            assertEquals(100 to 100, state.food to state.water)
            assertEquals(foodLimit to waterLimit, state.maxFood to state.maxWater)
            val full = state.copy(food = foodLimit, water = waterLimit)
            assertTrue(engine.restoreSavedGame(full) is ActionResult.Display)
            assertTrue(engine.restoreSavedGame(full.copy(food = foodLimit + 1)) is ActionResult.Blocked)
            assertTrue(engine.restoreSavedGame(full.copy(water = waterLimit + 1)) is ActionResult.Blocked)
        }
    }

    @Test fun healthyCharactersUseTheStartingReservesInTwentyFiveMinutesOfEligibleTime() {
        val base = start()
        val busy = engine.elapse(base, 60_000, busy = true)
        assertEquals(100 to 100, busy.food to busy.water)
        val last = engine.elapse(busy, 1_499_999)
        assertEquals(1 to 1, last.food to last.water)
        val empty = engine.elapse(last, 1)
        assertEquals(0 to 0, empty.food to empty.water)
        val full = base.copy(food = base.maxFood, water = base.maxWater)
        val dry = engine.elapse(full, 90 * 60_000L)
        assertEquals(15 to 0, dry.food to dry.water)
    }

    @Test fun recoveryUsesOnlyEligibleForegroundTimeAndCarriesFractionsThroughSaves() {
        for ((root, amount) in mapOf(10 to 5, 15 to 7, 20 to 10, 25 to 12, 30 to 15)) {
            val full = start(root)
            assertEquals(100, full.character.health)
            assertEquals(0, full.character.maxInnerPower)
            val hurt = full.copy(character = full.character.copy(health = 0))
            val almost = engine.elapse(hurt, 14_999)
            val busy = engine.elapse(almost, 60_000, busy = true)
            assertEquals(14_999, busy.recoveryMillis)
            assertEquals(hurt.character, busy.character)
            val loaded = engine.restoreSavedGame(Json.decodeFromString<GameState>(Json.encodeToString(busy))) as ActionResult.Display
            val healed = engine.elapse(loaded.state, 1)
            assertEquals(amount, healed.character.health)
            assertEquals(99, healed.food)
            assertEquals(99, healed.water)
            assertEquals(0, healed.recoveryMillis)
            assertEquals(75_000L, healed.playedMillis)
            assertEquals(0L, healed.gameTime)
            assertEquals(healed.character, engine.elapse(hurt, 15_000).character)
        }
    }

    @Test fun theLastRationHealsBeforeDepletionAndWoundsRecoverOnePointAfterReachingTheCap() {
        val base = start()
        val hurt = base.copy(character = base.character.copy(health = 25, effectiveMaxHealth = 35))
        val tick = engine.elapse(hurt, 15_000)
        assertEquals(hurt.character.copy(health = 35, effectiveMaxHealth = 36), tick.character)
        assertEquals(hurt.character.copy(health = 36, effectiveMaxHealth = 37), engine.elapse(hurt, 30_000).character)
        for (barely in listOf(hurt.copy(food = 1), hurt.copy(water = 1))) {
            val last = engine.elapse(barely, 15_000)
            assertEquals(tick.character, last.character)
            val later = engine.elapse(last, 75_000)
            assertEquals(last.character, later.character)
            assertEquals(last.water, later.water)
            assertEquals(maxOf(0, last.food - 5), later.food)
        }
    }

    @Test fun basicInnerAndCapacityAffectRecoveryIndependently() {
        val base = start(15)
        val trained = base.copy(character = base.character.copy(health = 2, maxInnerPower = 47, innerPower = 12),
            martialTraining = MartialTrainingState(levels = mapOf(study.basicInnerArtId to 30)))
        val tick = engine.elapse(trained, 15_000)
        assertEquals(2 + (15 + 3) / 2 + 47 / 16, tick.character.health)
        assertEquals(42, tick.character.innerPower)
        assertEquals(47, engine.elapse(tick, 15_000).character.innerPower)
    }

    @Test fun crossLeggedRecoveryDoublesBothAmountsAtTheSameIntervalAndCost() {
        val production = PlatinumContent.create(content)
        val formalEngine = GameEngine(production, content)
        val formalStart = (formalEngine.dispatch(null, GameAction.Start(Gender.FEMALE, formalEngine.creation.balancedAttributes))
            as ActionResult.Changed).state
        for ((rules, base) in listOf(engine to start(), formalEngine to formalStart)) {
            val trained = base.copy(character = base.character.copy(health = 10, maxInnerPower = 96, innerPower = 10),
                martialTraining = MartialTrainingState(levels = mapOf(study.basicInnerArtId to 20)))
            val standing = rules.elapse(trained, 15_000)
            assertEquals(27 to 30, standing.character.health to standing.character.innerPower)
            val partial = rules.elapse(standing, 14_999, posture = ExplorationPosture.CROSS_LEGGED)
            assertEquals(standing.character, partial.character)
            val seated = rules.elapse(partial, 1, posture = ExplorationPosture.CROSS_LEGGED)
            assertEquals(61 to 70, seated.character.health to seated.character.innerPower)
            assertEquals(98 to 98, seated.food to seated.water)
            assertEquals(0, seated.recoveryMillis)
            assertEquals(trained.gameTime, seated.gameTime)
            val stoodUp = rules.elapse(seated, 15_000, posture = ExplorationPosture.STANDING)
            assertEquals(78 to 90, stoodUp.character.health to stoodUp.character.innerPower)
            assertEquals(97 to 97, stoodUp.food to stoodUp.water)
        }
    }

    @Test fun seatedRecoveryHonorsCapsSuppliesAndPausedTime() {
        val base = start()
        val hurt = base.copy(character = base.character.copy(health = 20, effectiveMaxHealth = 31,
            maxInnerPower = 96, innerPower = 95),
            martialTraining = MartialTrainingState(levels = mapOf(study.basicInnerArtId to 20)))
        val seated = ExplorationPosture.CROSS_LEGGED
        val lastRation = hurt.copy(food = 1, water = 1)
        val partial = engine.elapse(lastRation, 14_999, posture = seated)
        val busy = engine.elapse(partial, 60_000, busy = true, posture = seated)
        assertEquals(partial.character, busy.character)
        assertEquals(14_999, busy.recoveryMillis)
        assertEquals(1 to 1, busy.food to busy.water)
        val recovered = engine.elapse(busy, 1, posture = seated)
        assertEquals(hurt.character.copy(health = 31, effectiveMaxHealth = 32, innerPower = 96), recovered.character)
        assertEquals(0 to 0, recovered.food to recovered.water)
        assertEquals(recovered.character, engine.elapse(recovered, 15_000, posture = seated).character)
        for ((food, water) in listOf(0 to 1, 1 to 0)) {
            val dry = engine.elapse(hurt.copy(food = food, water = water), 15_000, posture = seated)
            assertEquals(hurt.character, dry.character)
            assertEquals(0 to water, dry.food to dry.water)
        }
        val excess = hurt.copy(character = hurt.character.copy(innerPower = 110))
        assertEquals(110, engine.elapse(excess, 15_000, posture = seated).character.innerPower)
    }

    @Test fun birthdaysAreBoundedAndRedLotusNeedsBothAgeAndKnowledge() {
        val base = start()
        fun maximum(years: Long, level: Int): Int {
            val trained = base.copy(character = base.character.copy(maxInnerPower = 39),
                martialTraining = MartialTrainingState(levels = mapOf("red_lotus_doctrine" to level)))
            return engine.elapse(trained, years * year, busy = true).character.maxHealth
        }
        assertEquals(209, maximum(5, 80))
        assertEquals(229, maximum(6, 79))
        assertEquals(389, maximum(6, 80))
        assertEquals(569, maximum(15, 80))
        assertEquals(569, maximum(16, 80))
        assertEquals(100, engine.elapse(base, year - 1, busy = true).character.maxHealth)
        assertEquals(120, engine.elapse(base, year, busy = true).character.maxHealth)
    }

    @Test fun allLegacyAllocationsPreserveTheirOrderAndMigrateExactlyOnce() {
        val base = start()
        var count = 0
        for (a in 4..10) for (b in 4..10) for (c in 4..10) {
            val d = 28 - a - b - c
            if (d !in 4..10) continue
            val old = Attributes(a, b, c, d)
            val hero = base.character.copy(attributes = old, health = 21, effectiveMaxHealth = 30, maxHealth = 42)
            val updated = (engine.restoreSavedGame(base.copy(character = hero)) as ActionResult.Display).state
            val current = updated.character.attributes
            assertEquals(0L, engine.creation.remainingPoints(current))
            for (i in Attribute.entries) {
                assertTrue(current[i] in 10..30)
                for (j in Attribute.entries) assertEquals(old[i].compareTo(old[j]), current[i].compareTo(current[j]))
            }
            assertEquals(hero.copy(attributes = current, maxHealth = 100, effectiveMaxHealth = 88), updated.character)
            assertEquals(updated, (engine.restoreSavedGame(updated) as ActionResult.Display).state)
            count++
        }
        assertEquals(231, count)
    }

    @Test fun lessonsCanBootstrapInnerPowerFromZeroEvenForMinimumConstitution() {
        val teacher = content.npcs.single { it.id == study.basicTeacher.npcId }
        val place = content.locations.single { it.id == teacher.locationId }
        var state = start(10).copy(position = WorldPosition(place.sceneId, place.tile),
            experience = 5000, potential = 5000, coins = 5000)
        val lesson = GameAction.StudyArt(study.basicInnerArtId, StudyMethod.LESSON)
        repeat(150) {
            if (state.character.maxInnerPower == 0) {
                val result = engine.dispatch(state, lesson)
                check(result is ActionResult.Changed) { result }
                state = result.state
            }
        }
        assertEquals(30, state.martialTraining.levelOf(study.basicInnerArtId))
        assertEquals(5, state.character.maxInnerPower)
        assertEquals(101, state.character.maxHealth)
        assertEquals(5, engine.elapse(state, 15_000).character.innerPower)
    }
}
