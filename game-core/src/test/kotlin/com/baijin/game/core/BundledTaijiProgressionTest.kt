package com.baijin.game.core

import com.baijin.game.core.content.SectStudyTier
import com.baijin.game.core.content.loadBundledSample
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class BundledTaijiProgressionTest {
    private val content = loadBundledSample()
    private val engine = GameEngine(content) { 44 }
    private val mentor = "qingxu_daozhang"
    private val advanced = "taiji_advanced_exam"
    private val core = "taiji_core_exam"
    private val swordLesson = GameAction.StudyArt("taiji_sword", StudyMethod.SECT_LESSON)

    @Test
    fun theBundledExamsUnlockOnlyAfterWinningAndTurningInAtSanqing() {
        val location = content.locations.single { it.id == content.npcs.single { npc -> npc.id == mentor }.locationId }
        val player = change(null, GameAction.Start(Gender.FEMALE, engine.creation.balancedAttributes)).state
        val joined = change(player.copy(position = WorldPosition(location.sceneId, location.tile)), GameAction.JoinFormalSect(mentor, "taiji"))
        assertEquals(SectStudyTier.ENTRY, joined.exploration.formalSectTraining?.tier)
        assertEquals(advanced, joined.exploration.formalSectTraining?.nextExamId)
        val armour = mapOf(EquipmentSlot.HEAD to "padded_cap", EquipmentSlot.BODY to "rattan_armour",
            EquipmentSlot.HANDS to "tied_handguard", EquipmentSlot.FEET to "lined_boots", EquipmentSlot.WEAPON to "folded_ridge_sword")
        val nearAdvanced = mapOf("basic_unarmed" to 100, "taiji_fist" to 99, "basic_sword" to 100,
            "basic_inner" to 100, "literacy" to 150)
        val atTemple = joined.state.copy(experience = 10_000, publicTrialPrepared = true,
            potential = 100, inventory = armour.values.associateWith { 1 } + ("wound_balm" to 4),
            martialTraining = joined.state.martialTraining.copy(levels = nearAdvanced, studiedArts = nearAdvanced.keys))
        val equipped = armour.values.fold(restore(atTemple).state) { state, item ->
            change(state, GameAction.Equip(item)).state
        }
        val trainee = restore(equipped).state
        assertBlocked(trainee, accept(advanced), ActionRequirement.MartialLevelRequired("任一本门特殊武学", 100))
        assertBlocked(trainee, accept(core), ActionRequirement.StudyExamPreviousRequired)

        val eligible = prepareNextLesson(trainee, "taiji_fist", 100)
        assertEquals(100, eligible.martialTraining.levelOf("taiji_fist"))
        val advancedPassed = pass(eligible, advanced, SectStudyTier.ENTRY, seed = 4)
        assertEquals(SectStudyTier.ADVANCED, advancedPassed.exploration.formalSectTraining?.tier)
        assertEquals(core, advancedPassed.exploration.formalSectTraining?.nextExamId)
        assertEquals(200, advancedPassed.exploration.sectLessons.single { it.artId == "basic_sword" }.levelLimit)
        val swordsman = change(advancedPassed.state, swordLesson).state
        assertTrue(swordsman.martialTraining.levelOf("taiji_sword") > 0)

        // The next checkpoint represents regular study in the newly unlocked tier.
        val nearCore = swordsman.martialTraining.levels + mapOf("basic_unarmed" to 200, "taiji_fist" to 199)
        val advancedStudent = restore(swordsman.copy(experience = 80_000, food = 100, water = 100,
            martialTraining = swordsman.martialTraining.copy(levels = nearCore))).state
        assertBlocked(advancedStudent, accept(core), ActionRequirement.MartialLevelRequired("任一本门特殊武学", 200))
        val coreCandidate = prepareNextLesson(advancedStudent, "taiji_fist", 200)
        val corePassed = pass(coreCandidate, core, SectStudyTier.ADVANCED, seed = 4)
        val restored = restore(corePassed.state)
        assertEquals(SectStudyTier.CORE, restored.exploration.formalSectTraining?.tier)
        assertEquals(null, restored.exploration.formalSectTraining?.nextExamId)
        assertEquals(300, restored.exploration.sectLessons.single { it.artId == "taiji_sword" }.levelLimit)
        assertFalse("three_rings" in restored.state.martialTraining.masteredSectMoves)
        assertBlocked(restored.state, GameAction.BeginFormalBattle(core + "_bout", 4), ActionRequirement.SparringUnavailable)
    }

    private fun prepareNextLesson(state: GameState, artId: String, targetLevel: Int): GameState {
        val goal = ((targetLevel + 100) * (targetLevel + 100) + 99) / 100 * STUDY_PROGRESS_SCALE
        val training = state.martialTraining.copy(studyProgress = state.martialTraining.studyProgress + (artId to goal - 1))
        return change(state.copy(martialTraining = training), GameAction.StudyArt(artId, StudyMethod.SECT_LESSON)).state
    }

    private fun pass(state: GameState, questId: String, beforeTier: SectStudyTier, seed: Long): ActionResult.Changed {
        val boutId = questId + "_bout"
        assertBlocked(state, GameAction.BeginFormalBattle(boutId, seed), ActionRequirement.SparringUnavailable)
        val accepted = change(state, accept(questId)).state
        assertBlocked(accepted, GameAction.CompleteQuestObjective(questId, "win_exam", 1), ActionRequirement.QuestUnavailable)
        var result = change(accepted, GameAction.BeginFormalBattle(boutId, seed))
        var battle = checkNotNull(result.sparring)
        repeat(30) {
            if (battle.result == null) {
                val action = if (result.state.character.health < 24 && result.state.inventory.getOrDefault("wound_balm", 0) > 0)
                    CombatAction.Medicine("wound_balm") else CombatAction.Attack()
                result = change(result.state, GameAction.ActInBattle(battle.boutId, battle.fight.rounds.size + 1, action), battle)
                battle = checkNotNull(result.sparring) { "The legal exam did not produce a victory: $questId" }
            }
        }
        assertTrue("$questId did not finish with a victory", battle.result is SparringResult.Victory)
        assertEquals(QuestStage.IN_PROGRESS, result.state.questRounds.getValue(questId).stage)
        val pending = restore(result.state, battle)
        val verified = change(pending.state, GameAction.ClaimSparringLoot(battle.boutId), pending.sparring)
        assertEquals(QuestStage.READY, verified.state.questRounds.getValue(questId).stage)
        assertEquals(beforeTier, verified.exploration.formalSectTraining?.tier)
        return change(verified.state, GameAction.TurnInQuest(questId, 1))
    }

    private fun accept(questId: String) = GameAction.AcceptQuest(questId, "win_exam", 0)

    private fun restore(state: GameState, battle: SavedSparring? = null): ActionResult.Display {
        val restored = engine.restoreSavedGame(state, battle)
        check(restored is ActionResult.Display) { "Restore did not open: $restored" }
        return restored
    }

    private fun assertBlocked(state: GameState, action: GameAction, requirement: ActionRequirement) {
        assertEquals(ActionResult.Blocked(requirement), engine.dispatch(state, action))
    }

    private fun change(state: GameState?, action: GameAction, battle: SavedSparring? = null): ActionResult.Changed {
        val result = engine.dispatch(state, action, battle)
        check(result is ActionResult.Changed) { "$action did not advance: $result" }
        return result
    }
}
