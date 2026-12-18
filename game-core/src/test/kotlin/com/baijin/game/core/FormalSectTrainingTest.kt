package com.baijin.game.core

import com.baijin.game.core.content.CombatArtSlot
import com.baijin.game.core.content.ContentValidator
import com.baijin.game.core.content.MartialArtDefinition
import com.baijin.game.core.content.QuestDefinition
import com.baijin.game.core.content.QuestObjective
import com.baijin.game.core.content.QuestReward
import com.baijin.game.core.content.SectStudyCourse
import com.baijin.game.core.content.SectStudyDefinition
import com.baijin.game.core.content.SectStudyTier
import com.baijin.game.core.content.loadBundledSample
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test

class FormalSectTrainingTest {
    private val sample = loadBundledSample()
    private val study = checkNotNull(sample.study)
    private val mentor = "sample_master"
    private val mentorLocation = sample.npcs.single { it.id == mentor }.locationId
    private val entry = SectStudyDefinition("test_taiji", "太极门", mentor, listOf(
        SectStudyCourse("basic_unarmed"), SectStudyCourse("basic_inner"), SectStudyCourse("basic_sword"), SectStudyCourse("test_taiji_fist"),
        SectStudyCourse("test_taiji_sword", SectStudyTier.ADVANCED, mapOf("test_taiji_fist" to 100, "basic_sword" to 100), initialInsight = 30),
    ))
    private val exams = listOf(settingExam("test_advancement"), settingExam("test_core"))
    private val configured = sample.copy(
        martialArts = sample.martialArts + listOf(
            MartialArtDefinition("test_taiji_fist", "太极拳", 300, combatSlot = CombatArtSlot.UNARMED, sectId = entry.id),
            MartialArtDefinition("test_taiji_sword", "太极剑", 300, combatSlot = CombatArtSlot.WEAPON, weaponType = WeaponType.SWORD, sectId = entry.id),
        ),
        quests = sample.quests.filterNot { quest -> study.sects.any { quest.id in it.examQuestIds } } + exams,
        formalBattles = sample.formalBattles.filterNot { battle -> study.sects.any { battle.requiresQuestId in it.examQuestIds } },
        study = study.copy(sects = listOf(entry.copy(examQuestIds = exams.map { it.id }))),
    )
    private val engine = GameEngine(configured) { 44 }

    @Test
    fun joiningAtTheBoundMentorPreservesLegacyMembershipAndChargesNoCopperForLessons() {
        assertTrue(ContentValidator().validate(configured).isEmpty())
        val join = GameAction.JoinFormalSect(mentor, entry.id)
        val old = start().let { it.copy(martialTraining = it.martialTraining.copy(sectId = "qingheng"), coins = 0) }
        assertEquals(ActionResult.Blocked(ActionRequirement.QuestLocation), engine.dispatch(old, join))
        val here = at(old, mentorLocation)
        assertEquals(ActionResult.Blocked(ActionRequirement.TrainingUnavailable), engine.dispatch(here, GameAction.JoinSect(mentor, "duchuan")))
        val enrolled = changed(here, join)
        assertEquals(here.copy(martialTraining = here.martialTraining.copy(formalMembership = FormalSectMembership(entry.id))), enrolled.state)
        assertEquals("太极门", enrolled.exploration.martialTraining.formalSectName)
        assertEquals(SectStudyTier.ENTRY, enrolled.exploration.formalSectTraining?.tier)
        assertEquals(ActionResult.Blocked(ActionRequirement.AlreadyInSect("太极门")), engine.dispatch(enrolled.state, join))
        assertEquals(ActionRequirement.MartialLevelRequired("基本拳脚", 1),
            enrolled.exploration.sectLessons.single { it.artId == "test_taiji_fist" }.requirement)
        assertFalse(enrolled.exploration.sectLessons.any { it.artId == "test_taiji_sword" })
        assertEquals(listOf("basic_unarmed", "basic_inner", "basic_sword"),
            enrolled.exploration.sectLessons.filter { it.sectId == null }.map { it.artId })
        assertEquals(listOf("test_taiji_fist"),
            enrolled.exploration.sectLessons.filter { it.sectId == entry.id }.map { it.artId })

        val studyBasics = GameAction.StudyArt("basic_unarmed", StudyMethod.SECT_LESSON)
        val first = changed(enrolled.state, studyBasics).state
        assertEquals(80 * STUDY_PROGRESS_SCALE, first.martialTraining.studyProgress["basic_unarmed"])
        assertEquals(0, first.coins)
        assertEquals(enrolled.state.potential - 1, first.potential)
        assertEquals(enrolled.state.gameTime + 4, first.gameTime)
        val loaded = (engine.restoreSavedGame(first) as ActionResult.Display).state
        val basics = changed(loaded, studyBasics).state
        assertEquals(1, basics.martialTraining.levelOf("basic_unarmed"))
        assertEquals(ActionResult.Blocked(ActionRequirement.TrainingUnavailable),
            engine.dispatch(at(basics, configured.startLocationId), studyBasics))
        val studyFist = GameAction.StudyArt("test_taiji_fist", StudyMethod.SECT_LESSON)
        val fist = changed(changed(basics, studyFist).state, studyFist).state
        val applied = changed(fist, GameAction.SetArtApplication(CombatArtSlot.UNARMED, null, "test_taiji_fist")).state
        assertEquals("test_taiji_fist", applied.martialTraining.appliedUnarmedArtId)
        assertEquals(applied, (engine.restoreSavedGame(applied) as ActionResult.Display).state)
    }

    @Test
    fun tierExamsUseSpecialSkillAndTaijiSwordChecksInitialPermanentInsight() {
        val join = GameAction.JoinFormalSect(mentor, entry.id)
        val enrolled = changed(at(start(), mentorLocation), join).state
        val typed = enrolled.copy(martialTraining = enrolled.martialTraining.copy(
            levels = mapOf("basic_unarmed" to 100, "basic_sword" to 100, "test_taiji_fist" to 99),
            studiedArts = setOf("basic_unarmed", "basic_sword", "test_taiji_fist"),
        ))
        val advanced = exams.first()
        val core = exams.last()
        assertEquals(ActionResult.Blocked(ActionRequirement.MartialLevelRequired("任一本门特殊武学", 100)),
            engine.dispatch(typed, accept(advanced)))
        assertEquals(ActionResult.Blocked(ActionRequirement.StudyExamPreviousRequired), engine.dispatch(typed, accept(core)))
        val eligible = typed.copy(martialTraining = typed.martialTraining.copy(levels = typed.martialTraining.levels + ("test_taiji_fist" to 100)))
        val accepted = changed(eligible, accept(advanced)).state
        val passed = changed(accepted, GameAction.CompleteQuestObjective(advanced.id, advanced.objectives.single().id, 1))
        assertEquals(SectStudyTier.ENTRY, passed.exploration.formalSectTraining?.tier)
        val confirmed = changed(passed.state, GameAction.TurnInQuest(advanced.id, 1))
        assertEquals(SectStudyTier.ADVANCED, confirmed.exploration.formalSectTraining?.tier)
        assertTrue(confirmed.exploration.sectLessons.all { it.levelLimit == 200 })
        assertEquals(ActionRequirement.SectStudyInsightRequired(30),
            confirmed.exploration.sectLessons.single { it.artId == "test_taiji_sword" }.requirement)
        val wise = confirmed.state.copy(martialTraining = confirmed.state.martialTraining.copy(
            levels = confirmed.state.martialTraining.levels + (study.literacyArtId to 150),
            studiedArts = confirmed.state.martialTraining.studiedArts + study.literacyArtId,
        ))
        val sword = changed(wise, GameAction.StudyArt("test_taiji_sword", StudyMethod.SECT_LESSON))
        assertEquals(1, sword.state.martialTraining.levelOf("test_taiji_sword"))
        assertNotNull(sword.exploration.sectLessons.find { it.artId == "test_taiji_fist" })
        assertEquals(ActionResult.Blocked(ActionRequirement.MartialLevelRequired("任一本门特殊武学", 200)),
            engine.dispatch(sword.state, accept(core)))
    }

    private fun start(): GameState = changed(null, GameAction.Start(Gender.FEMALE, engine.creation.balancedAttributes)).state.copy(
        potential = 300, experience = 10000,
    )

    private fun at(state: GameState, id: String): GameState {
        val location = configured.locations.single { it.id == id }
        return state.copy(position = WorldPosition(location.sceneId, location.tile))
    }

    private fun settingExam(id: String) = QuestDefinition(id, "师承验收夹具", mentor, mentor,
        QuestReward(0, 0, 0, emptyList(), emptyList()),
        objectives = listOf(QuestObjective("confirm", "核验", "核验", locationId = mentorLocation, completionText = "完成。")))

    private fun accept(quest: QuestDefinition) = GameAction.AcceptQuest(quest.id, quest.objectives.single().id, 0)

    private fun changed(state: GameState?, action: GameAction): ActionResult.Changed =
        engine.dispatch(state, action) as ActionResult.Changed
}
