package com.baijin.game.core

import com.baijin.game.core.content.SectStudyTier
import com.baijin.game.core.content.loadBundledSample
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class PlatinumTeacherVisitTest {
    private val content = PlatinumContent.create(loadBundledSample())
    private val learning = checkNotNull(PlatinumLearning.create(content))
    private val start = GameAction.Start(Gender.FEMALE, content.creation.balancedAttributes)
    private val pupil = (GameEngine(content) { it.first }.dispatch(null, start) as ActionResult.Changed).state
        .copy(experience = 200_000, potential = 10)

    private fun at(number: Int, state: GameState = pupil): GameState {
        val npc = content.npcs.single { platinumNumber(it.id) == number }
        val place = content.locations.single { it.id == npc.locationId }
        return state.copy(position = WorldPosition(place.sceneId, place.tile))
    }

    private fun visit(number: Int, state: GameState = pupil) = checkNotNull(learning.teacher(at(number, state), number)).visit

    @Test fun enrollmentUsesOnlyTheSixDesignatedTeachersAndChecksIdentityBeforeReferral() {
        val mentors = mapOf(
            39 to listOf(44, 48), 57 to listOf(58, 59, 67), 74 to listOf(81),
            91 to listOf(88, 95), 102 to listOf(97, 98), 123 to listOf(111, 119),
        )
        val male = pupil.copy(character = pupil.character.copy(gender = Gender.MALE))
        val independent = pupil.copy(martialTraining = MartialTrainingState(formalMembership = FormalSectMembership("xiaoyao")))
        for ((master, others) in mentors) {
            val state = at(master)
            val teacher = checkNotNull(learning.teacher(state, master))
            assertEquals(TeacherVisit.Enroll, teacher.visit)
            assertEquals(if (master == 57) TeacherVisit.Refused else TeacherVisit.Enroll, visit(master, male))
            val enrolled = checkNotNull(learning.changeSchool(state, master, SectStudyTier.ENTRY).proposed)
            assertEquals(TeacherVisit.Lessons, visit(master, enrolled))
            assertNull(learning.changeSchool(enrolled, master, SectStudyTier.ENTRY).proposed)
            for (other in others) {
                assertEquals(TeacherVisit.Refer(teacher.name, SectStudyTier.ENTRY, true), visit(other))
                assertNull(learning.changeSchool(at(other), other, SectStudyTier.ENTRY).proposed)
                assertEquals(TeacherVisit.Xiaoyao, visit(other, independent))
            }
            assertEquals(TeacherVisit.OtherSect, visit(if (master == 57) 102 else 57, enrolled))
            assertEquals(TeacherVisit.Xiaoyao, visit(master, independent))
        }
        assertEquals(TeacherVisit.Refused, visit(58, male))
        val absent = pupil.copy(platinum = pupil.platinum.copy(removed = setOf("qingxu_daozhang")))
        assertEquals(TeacherVisit.Refer("清虚道长", SectStudyTier.ENTRY, false), visit(97, absent))
        assertNull(learning.teacher(at(102, absent), 102))
    }

    @Test fun coTeachersFollowTheCurrentTierAndOnlyTheirMentorCanPromote() {
        val entry = checkNotNull(learning.changeSchool(at(57), 57, SectStudyTier.ENTRY).proposed)
        val referral = TeacherVisit.Refer("唐晚词", SectStudyTier.ADVANCED, true)
        assertEquals(referral, visit(58, entry))
        assertEquals(referral, visit(59, entry))
        assertEquals(TeacherVisit.Promote, visit(67, entry))
        assertNull(learning.changeSchool(at(67, entry), 67, SectStudyTier.ADVANCED).proposed)
        val qualified = entry.copy(martialTraining = entry.martialTraining.copy(levels = mapOf("huajian_butterfly_steps" to 200)))
        assertNull(learning.changeSchool(at(59, qualified), 59, SectStudyTier.CORE).proposed)
        val advanced = checkNotNull(learning.changeSchool(at(67, qualified), 67, SectStudyTier.ADVANCED).proposed)
        assertEquals(TeacherVisit.Lessons, visit(58, advanced))
        assertEquals(TeacherVisit.Promote, visit(59, advanced))
        val core = checkNotNull(learning.changeSchool(at(59, advanced), 59, SectStudyTier.CORE).proposed)
        assertEquals(TeacherVisit.Lessons, visit(58, core))
        assertEquals(TeacherVisit.Lessons, visit(59, core))
        assertEquals(qualified.martialTraining.levels, core.martialTraining.levels)

        val taiji = checkNotNull(learning.changeSchool(at(102), 102, SectStudyTier.ENTRY).proposed)
        for (number in 97..98) {
            assertEquals(TeacherVisit.Lessons, visit(number, taiji))
            assertNull(learning.teacher(at(number, taiji), number)?.training?.promotion)
        }
        assertEquals(SectStudyTier.ADVANCED, learning.teacher(taiji, 102)?.training?.promotion?.tier)
    }

    @Test fun teachersAndOriginalBooksWaitAtTheGoalAndContinueToANewLevelOnlyOnConsent() {
        assertEquals(TeacherVisit.Refused, visit(7, pupil.copy(experience = 199_999)))
        assertEquals(TeacherVisit.Lessons, visit(7))
        assertEquals(TeacherVisit.Lessons, visit(31))
        val originals = checkNotNull(content.study?.platinum).originalBooks
        assertEquals(5, originals.size)
        val readings = originals.map { book ->
            val literate = pupil.copy(inventory = mapOf(book.itemId to 1),
                cultivation = pupil.cultivation.copy(sunflowerRitualCompleted = true),
                martialTraining = MartialTrainingState(levels = mapOf("literacy" to 1)))
            val reader = checkNotNull(learning.openBook(literate, book.itemId).proposed)
            Triple(reader, LearningSource.Book(book.itemId), book.courses.keys.first())
        }
        val enrolled = checkNotNull(learning.changeSchool(at(39), 39, SectStudyTier.ENTRY).proposed)
        val teachers = listOf(
            Triple(at(31), LearningSource.Teacher(31), "literacy"),
            Triple(at(7), LearningSource.Teacher(7), "basic_unarmed"),
            Triple(enrolled, LearningSource.Teacher(39), "basic_saber"),
        )
        for ((origin, source, art) in teachers + readings) {
            val state = origin.copy(martialTraining = origin.martialTraining.copy(levels = origin.martialTraining.levels + (art to 5)),
                platinum = origin.platinum.copy(studyProgress = mapOf(art to SavedPlatinumStudyProgress(35, 36))))
            val first = learning.round(state, source, art) { 0 }
            val saved = checkNotNull(first.proposed)
            val fee = if (art == "literacy") 5 else 0
            assertEquals(6, saved.martialTraining.levelOf(art))
            assertEquals(state.coins - fee, saved.coins)
            assertEquals(state.potential - 1, saved.potential)
            assertEquals(state.gameTime + 4, saved.gameTime)
            assertNull(saved.platinum.studyProgress[art])
            for (goal in listOf(null, 6, 9)) {
                val paused = checkNotNull(PlatinumLessonRun(source, art, goal).afterSave(first))
                assertTrue(paused.awaitingContinuation)
                assertNull(paused.answerContinuation(false, 6))
                assertNull(learning.round(saved, source, art, paused.session) { error("Still paused") }.proposed)
                val next = checkNotNull(paused.answerContinuation(true, 6))
                assertFalse(next.awaitingContinuation)
                assertEquals(if (goal == 6) 7 else goal, next.target)
                val second = learning.round(saved, source, art, next.session) { 0 }
                val after = checkNotNull(second.proposed)
                assertFalse(second.upgraded)
                assertEquals(saved.coins - fee, after.coins)
                assertEquals(saved.potential - 1, after.potential)
                assertEquals(saved.gameTime + 4, after.gameTime)
                if (goal == null) assertNull(next.afterSave(second))
                else assertEquals(next.target, checkNotNull(next.afterSave(second)).target)
            }
        }
    }

    @Test fun practiceAndStandardReadingStillStopAtTheGoalWithoutAContinuationDialog() {
        val practitioner = pupil.copy(
            character = pupil.character.copy(maxInnerPower = 500),
            martialTraining = MartialTrainingState(levels = mapOf("basic_unarmed" to 20, "taiji_fist" to 1),
                appliedUnarmedArtId = "taiji_fist"),
        )
        val practice = learning.round(practitioner, LearningSource.Practice, "taiji_fist")
        assertTrue(practice.upgraded)
        assertNull(PlatinumLessonRun(LearningSource.Practice, "taiji_fist", 2).afterSave(practice))

        val standard = LearningSource.Book("pattern_step_manual")
        val reader = pupil.copy(inventory = mapOf(standard.itemId to 1),
            martialTraining = MartialTrainingState(levels = mapOf("literacy" to 80, "basic_lightness" to 1)),
            platinum = pupil.platinum.copy(studyProgress = mapOf("basic_lightness" to SavedPlatinumStudyProgress(104, 105))))
        val reading = learning.round(reader, standard, "basic_lightness")
        assertTrue(reading.upgraded)
        assertEquals(2, checkNotNull(reading.proposed).martialTraining.levelOf("basic_lightness"))
        assertNull(PlatinumLessonRun(standard, "basic_lightness", 2).afterSave(reading))
    }

    @Test fun consentingAtTheTeachingLimitRechecksTheLimitAndCannotChargeAnotherRound() {
        val source = LearningSource.Teacher(31)
        val art = "literacy"
        val state = at(31).copy(experience = 600_000, coins = 2000,
            martialTraining = MartialTrainingState(levels = mapOf(art to 180)),
            platinum = pupil.platinum.copy(studyProgress = mapOf(art to SavedPlatinumStudyProgress(32760, 32761))))
        val change = learning.round(state, source, art) { 0 }
        val saved = checkNotNull(change.proposed)
        assertEquals(181, saved.martialTraining.levelOf(art))
        val paused = checkNotNull(PlatinumLessonRun(source, art, 181).afterSave(change))
        assertTrue(paused.awaitingContinuation)
        val next = checkNotNull(paused.answerContinuation(true, 181))
        val stopped = learning.round(saved, source, art, next.session) { error("Capped") }
        assertEquals(PlatinumStudyRules.Stop.TEACHING_LIMIT, stopped.stop)
        assertNull(stopped.proposed)
        assertNull(next.afterSave(stopped))
    }
}
