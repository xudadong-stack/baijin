package com.baijin.game.core

import com.baijin.game.core.content.loadBundledSample
import kotlinx.serialization.json.Json
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class StudyAndPublicTrialTest {
    private val content = loadBundledSample()
    private val engine = GameEngine(content) { 44 }
    private val config = checkNotNull(content.study)
    private val trial = checkNotNull(content.publicTrial)
    private val basic = trial.basicArtId
    private val teacher = config.basicTeacher.npcId

    @Test
    fun publicLessonsAccumulateAndContinueAsPracticeWithoutChangingAffiliation() {
        val initial = atNpc(start().copy(experience = 20, potential = 12), teacher)
        val study = GameAction.StudyArt(basic, StudyMethod.LESSON)
        val first = change(initial, study).state
        assertEquals(0, first.martialTraining.levelOf(basic))
        assertEquals(80 * STUDY_PROGRESS_SCALE, first.martialTraining.studyProgress[basic])
        assertEquals(4L, first.gameTime)
        assertEquals(initial.potential - 4, first.potential)
        assertEquals(initial.coins - 2, first.coins)

        val second = change(restored(first), study).state
        assertEquals(1, second.martialTraining.levelOf(basic))
        assertEquals(57 * STUDY_PROGRESS_SCALE, second.martialTraining.studyProgress[basic])
        assertEquals(20, second.experience)
        assertNull(second.martialTraining.sectId)

        val elsewhere = second.copy(position = start().position)
        val third = change(elsewhere, GameAction.StudyArt(basic, StudyMethod.PRACTICE)).state
        assertEquals(97 * STUDY_PROGRESS_SCALE, third.martialTraining.studyProgress[basic])
        assertEquals(second.potential, third.potential)
        assertEquals(second.coins, third.coins)
        assertEquals(second.gameTime + 4, third.gameTime)
        assertEquals(ActionResult.Blocked(ActionRequirement.TrainingUnavailable),
            engine.dispatch(elsewhere, study))
    }

    @Test
    fun aLessonNearTheThirstLimitKeepsOnlyTheUsableFractionAndThenRefusesTheNextAction() {
        val initial = atNpc(start().copy(gameTime = 2, thirst = content.time.maxThirst - 1, potential = 8), config.literacyTeacher.npcId)
        val action = GameAction.StudyArt(config.literacyArtId, StudyMethod.LESSON)
        val view = (engine.dispatch(initial, GameAction.InspectLocation) as ActionResult.Display).exploration.publicLessons.single()
        assertEquals(20 * STUDY_PROGRESS_SCALE, view.gain)
        val partial = change(initial, action).state
        assertEquals(6L, partial.gameTime)
        assertEquals(initial.potential - 4, partial.potential)
        assertEquals(view.gain, partial.martialTraining.studyProgress[config.literacyArtId])
        assertEquals(ActionResult.Blocked(ActionRequirement.StudyNeedsSupplies), engine.dispatch(restored(partial), action))
    }

    @Test
    fun aPublicTrialVictoryUnlocksRoutesOnlyAfterThePlayerConfirmsIt() {
        val prepared = preparedState()
        assertNull(prepared.martialTraining.sectId)
        assertTrue(prepared.publicTrialPrepared)
        assertFalse(prepared.trialTurnedIn)
        assertFalse(prepared.copy(trialTurnedIn = true).hasPublicQualification)

        val fields = content.scenes.single { it.id == "east_fields" }
        val exit = fields.exits.single { it.permitsPublicTrial }
        val atFields = prepared.copy(position = WorldPosition(fields.id, exit.tile))
        assertEquals(ActionResult.Blocked(ActionRequirement.RoadIntroductionRequired),
            engine.dispatch(atFields, GameAction.Move(exit.direction)))

        val qualified = qualify(prepared)
        assertTrue(qualified.hasPublicQualification)
        assertNull(qualified.martialTraining.sectId)
        val afterMove = change(qualified.copy(position = atFields.position), GameAction.Move(exit.direction)).state
        assertEquals("quarry", afterMove.position.sceneId)
        val host = checkNotNull(content.sealTrials).hostNpcId
        val tracks = change(atNpc(qualified, host), GameAction.OpenSealTrials).state
        assertTrue(restored(tracks).sealTrials.opened)
    }

    @Test
    fun theTwoBooksAreSingleClaimsAndReadingUsesTheSameSavedProgressAsLessons() {
        val regular = qualify(preparedState())
        val book = config.books.first()
        val tile = content.locations.single { it.id == book.locationId }
        val location = WorldPosition(tile.sceneId, tile.tile)
        val nearBook = regular.copy(position = location)
        val take = GameAction.TakeHiddenBook(book.itemId)
        assertTrue(engine.dispatch(nearBook, take) is ActionResult.Blocked)
        val equipment = checkNotNull(book.neededEquipmentId)
        val equipped = change(nearBook.copy(inventory = nearBook.inventory + (equipment to 1)), GameAction.Equip(equipment)).state
        val claimed = change(equipped, take).state
        assertEquals(ActionResult.Blocked(ActionRequirement.BookAlreadyTaken), engine.dispatch(restored(claimed), take))
        val art = book.artIds.first()
        val read = GameAction.StudyArt(art, StudyMethod.READING, book.itemId)
        assertEquals(ActionResult.Blocked(ActionRequirement.MartialLevelRequired("读书识字", 80)), engine.dispatch(claimed, read))

        val literate = claimed.copy(hunger = 0, thirst = 0, martialTraining = claimed.martialTraining.copy(
            levels = claimed.martialTraining.levels + (config.literacyArtId to 80),
            studiedArts = claimed.martialTraining.studiedArts + config.literacyArtId,
        ))
        val readOnce = change(literate, read).state
        assertEquals(75 * STUDY_PROGRESS_SCALE, readOnce.martialTraining.studyProgress[art])
        val asked = change(atNpc(restored(readOnce), teacher), GameAction.StudyArt(art, StudyMethod.LESSON)).state
        assertEquals(1, asked.martialTraining.levelOf(art))
        assertEquals(72 * STUDY_PROGRESS_SCALE, asked.martialTraining.studyProgress[art])
        assertEquals(1, asked.inventory[book.itemId])
    }

    @Test
    fun bookMoveMasteryRequiresTheWholeSessionAndSurvivesReloadWithoutChangingArtProgress() {
        val lightness = checkNotNull(content.basicLightnessArtId)
        val sword = content.basicWeaponArts.getValue(WeaponType.SWORD)
        val saber = content.basicWeaponArts.getValue(WeaponType.SABER)
        val book = config.books.single { it.move?.moveId == "seek_opening" }
        val blades = config.books.single { it.move?.moveId == "return_edge" }
        val seek = GameAction.MasterBookMove(book.itemId)
        val edge = GameAction.MasterBookMove(blades.itemId)
        val ready = start().copy(inventory = mapOf(book.itemId to 1, blades.itemId to 1), potential = 7,
            martialTraining = MartialTrainingState(levels = mapOf(config.literacyArtId to 80, lightness to 60, sword to 80),
                studyProgress = mapOf(sword to 300), studiedArts = setOf(config.literacyArtId, lightness, sword)))
        assertEquals(ActionResult.Blocked(ActionRequirement.TrainingUnavailable),
            engine.dispatch(ready.copy(inventory = emptyMap()), seek))
        assertEquals(ActionResult.Blocked(ActionRequirement.PotentialMissing(1)), engine.dispatch(ready.copy(potential = 2), seek))
        assertEquals(ActionResult.Blocked(ActionRequirement.PotentialMissing(1)), engine.dispatch(ready.copy(potential = 3), edge))
        assertEquals(ActionResult.Blocked(ActionRequirement.StudyWounded),
            engine.dispatch(ready.copy(character = ready.character.copy(effectiveMaxHealth = 48, health = 48)), seek))
        assertEquals(ActionResult.Blocked(ActionRequirement.StudyNeedsSupplies), engine.dispatch(ready.copy(
            gameTime = content.time.thirstInterval.toLong() - 1, thirst = content.time.maxThirst - 1), seek))

        val sought = change(ready, seek).state
        assertEquals(4, sought.potential)
        assertEquals(4L, sought.gameTime)
        assertEquals(ready.martialTraining.levels, sought.martialTraining.levels)
        assertEquals(ready.martialTraining.studyProgress, sought.martialTraining.studyProgress)
        assertEquals(ActionResult.Blocked(ActionRequirement.BookMoveAlreadyMastered), engine.dispatch(restored(sought), seek))
        val learned = change(restored(sought), edge).state
        assertEquals(setOf("seek_opening", "return_edge"), learned.martialTraining.masteredBookMoves)
        assertEquals(0, learned.martialTraining.levelOf(saber))
        assertEquals(0, learned.potential)
        assertEquals(ready.inventory, learned.inventory)
        assertEquals(ready.coins, learned.coins)

        val fullOnFinish = change(ready.copy(gameTime = content.time.hungerInterval.toLong() - 4,
            hunger = content.time.maxHunger - 1), seek).state
        assertEquals(content.time.maxHunger, fullOnFinish.hunger)
        assertTrue("seek_opening" in fullOnFinish.martialTraining.masteredBookMoves)
    }

    @Test
    fun studyUsesTheSameRoundingAndTiePreservationAsTheAcceptedAttributeConversion() {
        assertEquals(20, formalAttribute(Attributes(7, 7, 7, 7), Attribute.INSIGHT))
        assertEquals(23, formalAttribute(Attributes(5, 7, 8, 8), Attribute.INSIGHT))
        assertEquals(14, formalAttribute(Attributes(8, 8, 5, 7), Attribute.INSIGHT))
        assertEquals(26, formalAttribute(Attributes(6, 6, 9, 7), Attribute.INSIGHT))
    }

    private fun qualify(prepared: GameState): GameState {
        val host = checkNotNull(content.sealTrials).hostNpcId
        var armed = prepared.copy(coins = 70)
        val gear = listOf("thick_wood_saber", "padded_coat", "thick_cloth_wristguard", "cloth_cap", "cloth_shoes")
        for (item in gear + listOf("wound_balm", "wound_balm")) {
            val store = content.shops.single { shop -> shop.stock.any { it.itemId == item && it.buyPrice != null } }
            armed = change(atNpc(armed, store.npcId), GameAction.BuyItem(store.npcId, item)).state
            if (item in gear) armed = change(armed, GameAction.Equip(item)).state
        }
        var result = change(atNpc(armed, host), GameAction.BeginFormalBattle(trial.encounterId, 4))
        repeat(24) {
            val saved = checkNotNull(result.sparring)
            if (saved.result == null) {
                val health = result.state.character.health
                val action = if (health <= 20 && "wound_balm" in result.state.inventory) {
                    CombatAction.Medicine("wound_balm")
                } else CombatAction.Attack()
                result = change(result.state, GameAction.ActInBattle(saved.boutId, saved.fight.rounds.size + 1, action), saved)
            }
        }
        val pending = checkNotNull(result.sparring)
        assertTrue(pending.result is SparringResult.Victory)
        assertFalse(result.state.trialTurnedIn)
        val restored = engine.restoreSavedGame(result.state, pending) as ActionResult.Display
        return change(restored.state, GameAction.ClaimSparringLoot(pending.boutId), restored.sparring).state
    }

    private fun preparedState(): GameState {
        val study = GameAction.StudyArt(basic, StudyMethod.LESSON)
        val initial = atNpc(start().copy(experience = 20, potential = 50), teacher)
        return change(change(change(initial, study).state, study).state, GameAction.EnrollPublicTrial).state
    }

    private fun restored(state: GameState): GameState = (engine.restoreSavedGame(Json.decodeFromString<GameState>(
        Json.encodeToString(GameState.serializer(), state))) as ActionResult.Display).state

    private fun start() = change(null, GameAction.Start(Gender.MALE, engine.creation.balancedAttributes)).state

    private fun atNpc(state: GameState, npcId: String): GameState {
        val npc = content.npcs.single { it.id == npcId }
        val place = content.locations.single { it.id == npc.locationId }
        return state.copy(position = WorldPosition(place.sceneId, place.tile))
    }

    private fun change(state: GameState?, action: GameAction, saved: SavedSparring? = null): ActionResult.Changed {
        val result = engine.dispatch(state, action, saved)
        check(result is ActionResult.Changed) { "$action: $result" }
        return result
    }
}
