package com.baijin.game.core

import com.baijin.game.core.content.ContentValidator
import com.baijin.game.core.content.SectStudyTier
import com.baijin.game.core.content.loadBundledSample
import kotlinx.serialization.json.Json
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class SectMoveTeachingTest {
    private val sample = loadBundledSample()
    private val publicStudy = checkNotNull(sample.study)
    private val sect = publicStudy.sects.single { it.id == "taiji" }
    private val instructor = sample.npcs.single { it.id == sect.instructorNpcId }
    private val location = sample.locations.single { it.id == instructor.locationId }
    private val exams = sect.examQuestIds.map { id -> sample.quests.single { it.id == id } }
    private val move = sample.combatMoves.single { it.id == "three_rings" }
    private val config = sample.copy(time = sample.time.copy(hungerInterval = 4, thirstInterval = 40))
    private val engine = GameEngine(config) { 44 }
    private val learn = GameAction.MasterSectMove(move.id)

    @Test
    fun teachesOnceAtCoreEvenWhenWoundedUnarmedAndWithoutInnerPower() {
        assertTrue(ContentValidator().validate(config).isEmpty())
        val ready = ready().let {
            it.copy(hunger = config.time.maxHunger - 1, character = it.character.copy(
                innerPower = 0, health = 20, effectiveMaxHealth = 35,
            ))
        }
        val option = (engine.dispatch(ready, GameAction.InspectLocation) as ActionResult.Display)
            .exploration.sectMoveOptions.single()
        assertNull(option.requirement)
        assertEquals(7, option.potential)
        assertEquals(4, option.duration)

        val learned = engine.dispatch(ready, learn) as ActionResult.Changed
        assertEquals(ready.gameTime + 4, learned.state.gameTime)
        assertEquals(0, learned.state.potential)
        assertEquals(ready.coins, learned.state.coins)
        assertEquals(config.time.maxHunger, learned.state.hunger)
        assertEquals(ready.martialTraining.levels, learned.state.martialTraining.levels)
        assertEquals(ready.martialTraining.studyProgress, learned.state.martialTraining.studyProgress)
        assertEquals(setOf(move.id), learned.state.martialTraining.masteredSectMoves)

        val decoded = Json.decodeFromString<GameState>(Json.encodeToString(learned.state))
        val restored = engine.restoreSavedGame(decoded) as ActionResult.Display
        assertEquals(learned.state, restored.state)
        assertEquals(ActionRequirement.SectMoveAlreadyMastered, restored.exploration.sectMoveOptions.single().requirement)
        assertEquals(ActionResult.Blocked(ActionRequirement.SectMoveAlreadyMastered), engine.dispatch(restored.state, learn))
    }

    @Test
    fun rejectsMissingRankSkillPotentialOrCompleteLearningTime() {
        val ready = ready()
        val earlierTier = ready.copy(questRounds = ready.questRounds - exams.last().id)
        val lowSkill = ready.copy(martialTraining = ready.martialTraining.copy(
            levels = ready.martialTraining.levels + ("taiji_sword" to 199),
        ))
        val away = ready.copy(position = start().position)
        val interrupted = ready.copy(gameTime = 1, hunger = config.time.maxHunger - 1)
        val cases = listOf(
            earlierTier to ActionRequirement.SectMoveTierRequired(SectStudyTier.CORE),
            lowSkill to ActionRequirement.MartialLevelRequired("太极剑", 200),
            away to ActionRequirement.SectMoveTeacherRequired,
            interrupted to ActionRequirement.StudyNeedsSupplies,
            ready.copy(potential = 6) to ActionRequirement.PotentialMissing(1),
        )
        for ((state, expected) in cases) {
            assertEquals(ActionResult.Blocked(expected), engine.dispatch(state, learn))
            assertTrue(state.martialTraining.masteredSectMoves.isEmpty())
        }
    }

    @Test
    fun rejectsUnknownMovesAndInsufficientTeachingTierOnRestore() {
        val ready = ready()
        val unknownMove = ready.copy(martialTraining = ready.martialTraining.copy(masteredSectMoves = setOf("not_a_move")))
        val earlyMastery = ready.copy(
            questRounds = ready.questRounds - exams.last().id,
            martialTraining = ready.martialTraining.copy(masteredSectMoves = setOf(move.id)),
        )
        for (invalid in listOf(unknownMove, earlyMastery)) {
            assertEquals(ActionResult.Blocked(ActionRequirement.InvalidMartialTraining), engine.restoreSavedGame(invalid))
        }
    }

    private fun start() = (engine.dispatch(null, GameAction.Start(Gender.FEMALE, engine.creation.balancedAttributes))
        as ActionResult.Changed).state

    private fun ready(): GameState {
        val created = start()
        val levels = move.requirements.associate { it.artId to it.level }
        val fixture = created.copy(
            position = WorldPosition(location.sceneId, location.tile),
            potential = 7,
            questRounds = exams.associate { it.id to QuestRound(1, it.objectives.single().id, QuestStage.TURNED_IN) },
            martialTraining = MartialTrainingState(
                levels = levels, studiedArts = levels.keys, studyProgress = mapOf("taiji_sword" to 12),
                formalMembership = FormalSectMembership(sect.id),
            ),
        )
        return (engine.restoreSavedGame(fixture) as ActionResult.Display).state
    }
}
