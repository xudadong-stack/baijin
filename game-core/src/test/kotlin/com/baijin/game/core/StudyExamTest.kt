package com.baijin.game.core

import com.baijin.game.core.content.QuestDefinition
import com.baijin.game.core.content.loadBundledSample
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class StudyExamTest {
    private val content = loadBundledSample()
    private val config = checkNotNull(content.study)
    private val engine = GameEngine(content) { 44 }
    private val player = changed(null, GameAction.Start(Gender.MALE, engine.creation.balancedAttributes)).state

    @Test
    fun literacyExamsRequireTheirOwnReadingAndTurnInBeforeUnlockingTheNextTier() {
        val teacher = config.literacyTeacher
        val exams = teacher.examQuestIds.map { id -> content.quests.single { it.id == id } }
        val art = config.literacyArtId
        val atTeacher = atNpc(player, teacher.npcId)
        fun grade(state: GameState, level: Int) = state.copy(martialTraining = MartialTrainingState(
            levels = mapOf(art to level), studiedArts = setOf(art),
        ))
        assertEquals(ActionResult.Blocked(ActionRequirement.MartialLevelRequired("读书识字", 100)),
            engine.dispatch(grade(atTeacher, 99), accept(exams.first())))
        assertEquals(ActionResult.Blocked(ActionRequirement.StudyExamPreviousRequired),
            engine.dispatch(grade(atTeacher, 200), accept(exams.last())))
        var state = atTeacher
        for ((index, exam) in exams.withIndex()) {
            val required = 100 * (index + 1)
            val started = changed(grade(state, required), accept(exam))
            assertEquals(required, started.exploration.publicLessons.single().levelLimit)
            val objective = exam.objectives.single()
            val read = GameAction.CompleteQuestObjective(exam.id, objective.id, 1)
            assertEquals(ActionResult.Blocked(ActionRequirement.QuestLocation), engine.dispatch(started.state, read))
            val marked = changed(at(started.state, checkNotNull(objective.locationId)), read)
            val restored = engine.restoreSavedGame(marked.state) as ActionResult.Display
            val finished = changed(atNpc(restored.state, teacher.npcId), GameAction.TurnInQuest(exam.id, 1))
            assertEquals(required + 100, finished.exploration.publicLessons.single().levelLimit)
            assertEquals(0, finished.state.experience)
            assertNull(finished.state.martialTraining.sectId)
            assertEquals(ActionResult.Blocked(ActionRequirement.QuestAlreadyTurnedIn),
                engine.dispatch(finished.state, accept(exam).copy(previousRound = 1)))
            state = finished.state
        }
    }

    @Test
    fun basicExamNeedsAnAcceptedQuestAndAConfirmedCombatWin() {
        val teacher = config.basicTeacher
        val art = "basic_unarmed"
        val exam = content.quests.single { it.id == teacher.examQuestIds.first() }
        val bout = checkNotNull(exam.objectives.single().encounterId)
        val gear = mapOf(EquipmentSlot.WEAPON to "broad_chopping_saber", EquipmentSlot.BODY to "rattan_armour",
            EquipmentSlot.FEET to "lined_boots", EquipmentSlot.HEAD to "padded_cap", EquipmentSlot.HANDS to "tied_handguard")
        val state = atNpc(player.copy(publicTrialPrepared = true,
            inventory = gear.values.associateWith { 1 }, equipped = gear,
            martialTraining = MartialTrainingState(levels = mapOf(art to 100, "basic_saber" to 100),
                studiedArts = setOf(art, "basic_saber"))), teacher.npcId)
        val begin = GameAction.BeginFormalBattle(bout, 4)
        assertEquals(ActionResult.Blocked(ActionRequirement.SparringUnavailable), engine.dispatch(state, begin))
        val accepted = changed(state, accept(exam))
        assertTrue(bout in accepted.exploration.formalBattleIds)
        var result = changed(accepted.state, begin)
        repeat(20) {
            val battle = checkNotNull(result.sparring)
            if (battle.result == null) result = changed(result.state, GameAction.ActInBattle(battle.boutId,
                battle.fight.rounds.size + 1, CombatAction.Attack()), battle)
        }
        val won = checkNotNull(result.sparring)
        assertTrue(won.result is SparringResult.Victory)
        assertEquals(QuestStage.IN_PROGRESS, result.state.questRounds[exam.id]?.stage)
        val acknowledged = changed(result.state, GameAction.ClaimSparringLoot(won.boutId), won)
        assertEquals(QuestStage.READY, acknowledged.state.questRounds[exam.id]?.stage)
        assertEquals(ActionResult.Blocked(ActionRequirement.SparringUnavailable), engine.dispatch(acknowledged.state, begin))
        val finished = changed(acknowledged.state, GameAction.TurnInQuest(exam.id, 1))
        assertTrue(finished.exploration.publicLessons.all { it.levelLimit == 200 })
    }

    @Test
    fun allFourNewBooksAreClaimableAndIndependentArtRemainsAfterJoining() {
        val bookIds = setOf("faded_pages", "fist_classic", "handwritten_manual", "thunder_blade_manual")
        var state = player.copy(potential = 70, experience = 20,
            martialTraining = MartialTrainingState(
                levels = mapOf(config.literacyArtId to 150, "basic_unarmed" to 2, "basic_saber" to 2, "basic_inner" to 2),
                studiedArts = setOf(config.literacyArtId, "basic_unarmed", "basic_saber", "basic_inner")))
        for (book in config.books.filter { it.itemId in bookIds }) {
            val take = GameAction.TakeHiddenBook(book.itemId)
            state = changed(at(state, book.locationId), take).state
            assertEquals(ActionResult.Blocked(ActionRequirement.BookAlreadyTaken), engine.dispatch(state, take))
            val restricted = book.independentArts.singleOrNull() ?: continue
            val read = GameAction.StudyArt(restricted, StudyMethod.READING, book.itemId)
            val otherSchool = state.copy(martialTraining = state.martialTraining.copy(sectId = "duchuan"))
            assertEquals(ActionResult.Blocked(ActionRequirement.IndependentBookArtRequired), engine.dispatch(otherSchool, read))
            val study = changed(changed(state, read).state, read).state
            assertEquals(1, study.martialTraining.levelOf(restricted))
            assertEquals(1, study.inventory[book.itemId])
            state = study
        }
        val equip = GameAction.SetArtApplication(com.baijin.game.core.content.CombatArtSlot.UNARMED, null, "tiger_fist")
        val applied = changed(state, equip).state
        val introduction = checkNotNull(content.openingTraining?.staff).questId
        val master = content.quests.single { it.id == introduction }.giverNpcId
        val joined = changed(atNpc(applied, master), GameAction.JoinSect(master, "duchuan")).state
        assertEquals("tiger_fist", (engine.restoreSavedGame(joined) as ActionResult.Display).state.martialTraining.appliedUnarmedArtId)
        val readAgain = GameAction.StudyArt("tiger_fist", StudyMethod.READING, "fist_classic")
        assertTrue(changed(joined, readAgain).state.martialTraining.levelOf("tiger_fist") >= 1)
    }

    private fun accept(exam: QuestDefinition) = GameAction.AcceptQuest(exam.id, exam.objectives.single().id, 0)

    private fun atNpc(state: GameState, npc: String) = at(state, content.npcs.single { it.id == npc }.locationId)

    private fun at(state: GameState, id: String): GameState {
        val point = content.locations.single { it.id == id }
        return state.copy(position = WorldPosition(point.sceneId, point.tile))
    }

    private fun changed(state: GameState?, action: GameAction, battle: SavedSparring? = null): ActionResult.Changed {
        val result = engine.dispatch(state, action, battle)
        check(result is ActionResult.Changed) { "$action: $result" }
        return result
    }
}
