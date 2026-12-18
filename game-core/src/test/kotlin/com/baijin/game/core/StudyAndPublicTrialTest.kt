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
    fun martialMenuShowsTheCurrentGoalAndTheNextLevelRemainderSeparately() {
        val state = trainedPlayer().copy(experience = 20, martialTraining = MartialTrainingState(
            levels = mapOf(basic to 1, config.literacyArtId to 1),
            studyProgress = mapOf(basic to 97 * STUDY_PROGRESS_SCALE),
            studiedArts = setOf(basic, config.literacyArtId),
        ))
        val menu = (engine.dispatch(state, GameAction.InspectLocation) as ActionResult.Display).exploration
        assertEquals(state.martialTraining.levels.keys, menu.martialTraining.learnedArts.map { it.id }.toSet())
        val preview = menu.selfPractice.single()
        assertEquals(basic, preview.artId)
        assertEquals(105 * STUDY_PROGRESS_SCALE, preview.currentGoal)
        assertEquals(2, preview.nextLevel)
        assertEquals(32 * STUDY_PROGRESS_SCALE, preview.nextProgress)
        assertEquals(107 * STUDY_PROGRESS_SCALE, preview.nextGoal)
        val applied = change(state, GameAction.StudyArt(basic, StudyMethod.PRACTICE))
        assertEquals(preview.nextProgress, applied.state.martialTraining.studyProgress[basic])
        assertEquals(preview.nextGoal, applied.exploration.selfPractice.single().currentGoal)
    }

    @Test
    fun publicLessonsAccumulateAndContinueAsPracticeWithoutChangingAffiliation() {
        val initial = atNpc(trainedPlayer().copy(experience = 20, potential = 12), teacher)
        val study = GameAction.StudyArt(basic, StudyMethod.LESSON)
        val first = change(initial, study).state
        assertEquals(0, first.martialTraining.levelOf(basic))
        assertEquals(80 * STUDY_PROGRESS_SCALE, first.martialTraining.studyProgress[basic])
        assertEquals(4L, first.gameTime)
        assertEquals(initial.potential - 1, first.potential)
        assertEquals(initial.coins, first.coins)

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
    fun aLessonWithOneDrinkLeftAwardsFullProgressAndAnEmptyReserveBlocksStudy() {
        val initial = atNpc(start().copy(gameTime = 2, water = 1, potential = 8), config.literacyTeacher.npcId)
        val action = GameAction.StudyArt(config.literacyArtId, StudyMethod.LESSON)
        val view = (engine.dispatch(initial, GameAction.InspectLocation) as ActionResult.Display).exploration.publicLessons.single()
        assertEquals(80 * STUDY_PROGRESS_SCALE, view.gain)
        val partial = change(initial, action).state
        assertEquals(6L, partial.gameTime)
        assertEquals(initial.potential - 1, partial.potential)
        assertEquals(view.gain, partial.martialTraining.studyProgress[config.literacyArtId])
        assertEquals(ActionResult.Blocked(ActionRequirement.StudyNeedsSupplies), engine.dispatch(restored(partial).copy(water = 0), action))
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

        val literate = claimed.copy(martialTraining = claimed.martialTraining.copy(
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
            gameTime = 2, water = 0), seek))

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

        val fullOnFinish = change(ready.copy(food = 1), seek).state
        assertEquals(1, fullOnFinish.food)
        assertTrue("seek_opening" in fullOnFinish.martialTraining.masteredBookMoves)
    }

    @Test
    fun studyUsesTheSameRoundingAndTiePreservationAsTheAcceptedAttributeConversion() {
        assertEquals(20, formalAttribute(Attributes(7, 7, 7, 7), Attribute.INSIGHT))
        assertEquals(23, formalAttribute(Attributes(5, 7, 8, 8), Attribute.INSIGHT))
        assertEquals(14, formalAttribute(Attributes(8, 8, 5, 7), Attribute.INSIGHT))
        assertEquals(26, formalAttribute(Attributes(6, 6, 9, 7), Attribute.INSIGHT))
    }

    @Test
    fun literacyAloneCostsCoinsAndUsesTheLevelBeforeEachLesson() {
        val scholar = config.literacyTeacher
        val literacy = config.literacyArtId
        val lesson = GameAction.StudyArt(literacy, StudyMethod.LESSON)
        val passed = scholar.examQuestIds.associateWith { id ->
            QuestRound(1, content.quests.single { it.id == id }.objectives.single().id, QuestStage.TURNED_IN)
        }
        for ((level, price) in mapOf(0 to 5, 19 to 5, 20 to 10, 29 to 10, 30 to 50, 59 to 50,
            60 to 150, 79 to 150, 80 to 300, 99 to 300, 100 to 500, 119 to 500, 120 to 1000, 299 to 1000)) {
            val training = MartialTrainingState(levels = if (level > 0) mapOf(literacy to level) else emptyMap(),
                studiedArts = setOf(literacy))
            val state = atNpc(start(), scholar.npcId).copy(coins = price, potential = 1, martialTraining = training,
                questRounds = passed.entries.take(level / 100).associate { it.toPair() })
            val inspected = engine.dispatch(state, GameAction.InspectLocation)
            check(inspected is ActionResult.Display) { "level $level: $inspected" }
            val shown = inspected.exploration.publicLessons.single { it.artId == literacy }
            assertEquals(price, shown.coins)
            assertEquals(1, shown.potential)
            assertEquals(ActionResult.Blocked(ActionRequirement.CoinsMissing(1)),
                engine.dispatch(state.copy(coins = price - 1), lesson))
            val paid = change(state, lesson).state
            assertEquals(0, paid.coins)
            assertEquals(0, paid.potential)
        }
        val free = atNpc(start().copy(experience = 20, coins = 0, potential = 1), teacher)
        val taught = change(free, GameAction.StudyArt(basic, StudyMethod.LESSON)).state
        assertEquals(0, taught.coins)
        assertEquals(0, taught.potential)
    }

    @Test
    fun fourDistinctClaimedSealsBoostOnlyLiteracyWithoutChangingLessonCosts() {
        val literacy = config.literacyArtId
        val lesson = GameAction.StudyArt(literacy, StudyMethod.LESSON)
        val tokens = content.sectTokenItems.values.toList()
        for (count in listOf(3, 4, 5, 6)) {
            val state = literacyStudent(120).copy(inventory = tokens.take(count).associateWith { 2 })
            val option = (engine.dispatch(state, GameAction.InspectLocation) as ActionResult.Display)
                .exploration.publicLessons.single()
            val gain = (if (count >= 4) 168 else 112) * STUDY_PROGRESS_SCALE
            assertEquals(gain, option.gain)
            assertEquals(1000, option.coins)
            assertEquals(ActionResult.Blocked(ActionRequirement.CoinsMissing(1)),
                engine.dispatch(state.copy(coins = 999), lesson))
            val after = change(state, lesson).state
            assertEquals(gain, after.martialTraining.studyProgress[literacy])
            assertEquals(state.coins - 1000, after.coins)
            assertEquals(state.potential - 1, after.potential)
            assertEquals(state.gameTime + 4, after.gameTime)
            assertEquals(state.inventory, after.inventory)
            assertEquals(state.questRounds, after.questRounds)
        }
    }

    @Test
    fun fourSealsLeaveMartialLessonsReadingAndPracticeAtTheSameLevelUnchanged() {
        val student = literacyStudent(120)
        val lightness = checkNotNull(content.basicLightnessArtId)
        val exam = content.quests.single { it.id == config.basicTeacher.examQuestIds.first() }
        val state = atNpc(student, teacher).copy(
            character = trainedPlayer().character, experience = 20000, potential = 10,
            inventory = student.inventory + ("pattern_step_manual" to 1),
            questRounds = student.questRounds + (exam.id to QuestRound(1, exam.objectives.single().id, QuestStage.TURNED_IN)),
            martialTraining = student.martialTraining.copy(
                levels = student.martialTraining.levels + (lightness to 120),
                studiedArts = student.martialTraining.studiedArts + lightness,
            ),
        )
        val view = (engine.dispatch(state, GameAction.InspectLocation) as ActionResult.Display).exploration
        val option = view.publicLessons.single { it.artId == lightness }
        assertEquals(0, option.coins)
        assertEquals(112 * STUDY_PROGRESS_SCALE, option.gain)
        assertEquals(84 * STUDY_PROGRESS_SCALE, view.bookStudy.single().gain)
        assertEquals(4 * 28 * 28, view.selfPractice.single().gain)
    }

    @Test
    fun literacyBonusUsesTheStartingLevelOfEachLessonAndKeepsOverflowAcrossReload() {
        val literacy = config.literacyArtId
        val lesson = GameAction.StudyArt(literacy, StudyMethod.LESSON)
        fun cross(level: Int, prior: Int, remainder: Int, price: Int, nextGain: Int) {
            val before = restored(literacyStudent(level, prior))
            val result = change(before, lesson)
            assertEquals(level + 1, result.state.martialTraining.levelOf(literacy))
            assertEquals(remainder * STUDY_PROGRESS_SCALE, result.state.martialTraining.studyProgress[literacy])
            assertEquals(before.coins - price, result.state.coins)
            assertEquals(nextGain * STUDY_PROGRESS_SCALE, result.exploration.publicLessons.single().gain)
            val next = change(restored(result.state), lesson).state
            assertEquals((remainder + nextGain) * STUDY_PROGRESS_SCALE, next.martialTraining.studyProgress[literacy])
            assertEquals(result.state.coins - 1000, next.coins)
        }
        cross(119, prior = 420, remainder = 44, price = 500, nextGain = 168)
        cross(149, prior = 520, remainder = 69, price = 1000, nextGain = 120)
    }

    private fun literacyStudent(level: Int, progress: Int = 0): GameState {
        val scholar = config.literacyTeacher
        val exam = content.quests.single { it.id == scholar.examQuestIds.first() }
        val literacy = config.literacyArtId
        return atNpc(start(), scholar.npcId).copy(
            coins = 2000, potential = 2, trialTurnedIn = true,
            inventory = content.sectTokenItems.values.take(4).associateWith { 1 },
            questRounds = mapOf(exam.id to QuestRound(1, exam.objectives.single().id, QuestStage.TURNED_IN)),
            martialTraining = MartialTrainingState(
                levels = mapOf(literacy to level), studiedArts = setOf(literacy),
                studyProgress = if (progress == 0) emptyMap() else mapOf(literacy to progress * STUDY_PROGRESS_SCALE),
            ),
        )
    }

    private fun qualify(prepared: GameState): GameState {
        val host = checkNotNull(content.sealTrials).hostNpcId
        var armed = prepared.copy(coins = 222)
        val gear = listOf("thick_wood_saber", "padded_coat", "thick_cloth_wristguard", "cloth_cap", "cloth_shoes")
        for (item in gear + listOf("wound_balm", "wound_balm")) {
            val store = content.shops.first { shop -> shop.stock.any { it.itemId == item && it.forSale } }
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
        val initial = atNpc(trainedPlayer().copy(experience = 20, potential = 50), teacher)
        return change(change(change(initial, study).state, study).state, GameAction.EnrollPublicTrial).state
    }

    private fun restored(state: GameState): GameState = (engine.restoreSavedGame(Json.decodeFromString<GameState>(
        Json.encodeToString(GameState.serializer(), state))) as ActionResult.Display).state

    private fun trainedPlayer() = start().let { it.copy(character = it.character.copy(maxInnerPower = 12, innerPower = 12, maxHealth = 103, effectiveMaxHealth = 103)) }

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
