package com.baijin.game.core

import com.baijin.game.core.PlatinumStudyRules.Course
import com.baijin.game.core.PlatinumStudyRules.PracticeArt
import com.baijin.game.core.PlatinumStudyRules.PracticeSlot
import com.baijin.game.core.PlatinumStudyRules.Registration
import com.baijin.game.core.PlatinumStudyRules.Stop
import com.baijin.game.core.PlatinumStudyRules.StudyState
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class PlatinumStudyRulesTest {
    @Test
    fun tuitionFailureSpendsOnlyPotentialAfterRangeAndExperienceChecks() {
        val course = Course(180, studyAtLimit = true, literacy = true)
        val current = StudyState(180, PlatinumStudyProgress(32760, 32761))
        fun study(coins: Int, experience: Int = 583_200, potential: Int = 1) =
            PlatinumStudyRules.study(course, current, experience, potential, coins, 20, 20) { 0 }

        assertEquals(Stop.EXPERIENCE, study(999, 583_199).stop)
        assertEquals(Stop.POTENTIAL, study(999, potential = 0).stop)
        val failure = PlatinumStudyRules.study(course, current, 583_200, 1, 999, 20, 20) { error("draw on failure") }
        assertEquals(PlatinumStudyRules.Round(current, potentialSpent = 1, stop = Stop.TUITION), failure)

        val passed = study(1_000)
        assertEquals(StudyState(181), passed.study)
        assertEquals(1_000, passed.coinsSpent)
        assertEquals(4, passed.time)
        assertTrue(passed.upgraded)

        val next = PlatinumStudyRules.study(course, passed.study, 1_000_000, 1, 2_000, 20, 20) { error("draw above limit") }
        assertEquals(PlatinumStudyRules.Round(passed.study, stop = Stop.TEACHING_LIMIT), next)
        val levels = listOf(0, 19, 20, 29, 30, 59, 60, 79, 80, 99, 100, 119, 120, 180)
        assertEquals(listOf(5, 5, 10, 10, 50, 50, 150, 150, 300, 300, 500, 500, 1000, 1000),
            levels.map(PlatinumStudyRules::literacyTuition))
    }

    @Test
    fun drawsAreIndependentAndOnlyOneLevelCanBeEarnedBeforeARecheck() {
        val course = Course(200, studyAtLimit = false)
        val bounds = mutableListOf<Int>()
        val start = StudyState(100, PlatinumStudyProgress(10198, 10201))
        val failed = PlatinumStudyRules.study(course, start, 99_999, 1, 0, 20, 20) { error("draw on failure") }
        assertEquals(PlatinumStudyRules.Round(start, stop = Stop.EXPERIENCE), failed)
        val result = PlatinumStudyRules.study(course, start, 100_000, 1, 0, 20, 20) { bound ->
            bounds += bound
            if (bounds.size == 1) 4 else 1
        }
        assertEquals(listOf(20, 4), bounds)
        assertEquals(8, result.pointsEarned)
        assertEquals(StudyState(101), result.study)
        assertTrue(result.upgraded)
        assertEquals(0, result.coinsSpent)
        assertEquals(103_030, PlatinumStudyRules.requiredExperience(result.study.level))
        assertEquals(Stop.TEACHING_LIMIT, PlatinumStudyRules.study(
            Course(100, studyAtLimit = false), start, 100_000, 1, 0, 20, 20,
        ) { error("draw at six-sect limit") }.stop)

        val cap = PlatinumStudyRules.study(Course(300, studyAtLimit = false),
            StudyState(299, PlatinumStudyProgress(89_999, 90_000)), 2_673_089, 1, 0, 20, 0) { 0 }
        assertEquals(90_000, PlatinumStudyRules.requiredPoints(299))
        assertEquals(StudyState(300), cap.study)
        val publicBasic = PlatinumStudyRules.study(Course(250, studyAtLimit = true),
            StudyState(250, PlatinumStudyProgress(63000, 63001)), 1_562_500, 1, 0, 20, 0) { 0 }
        assertEquals(StudyState(251), publicBasic.study)
    }

    @Test
    fun progressSurvivesChangingDenominatorsAndExistingSkillsCanResumeAtCapacity() {
        val original = PlatinumStudyProgress(135, 405)
        assertEquals(3400, original.pointsAt(10_201))
        assertEquals(135, original.pointsAt(405))
        val result = PlatinumStudyRules.study(Course(200, studyAtLimit = false),
            StudyState(100, original), 100_000, 1, 0, 20, 20) { if (it == 20) 4 else 1 }
        assertFalse(result.upgraded)
        assertEquals(3408, result.study.progress.pointsAt(10_201))
        assertEquals(135, result.study.progress.pointsAt(405))

        val levels = (1..19).associate { "art_$it" to 1 }
        val fresh = PlatinumStudyRules.registration(levels, "new")
        assertEquals(Registration.TEMPORARY, fresh)
        assertTrue(fresh.discardOnExit(0))
        assertFalse(fresh.discardOnExit(1))
        val progressOnly = setOf("old_zero_with_progress", "art_1")
        assertEquals(Registration.EXISTING, PlatinumStudyRules.registration(levels, "old_zero_with_progress", progressOnly))
        assertEquals(Registration.FULL, PlatinumStudyRules.registration(levels, "new", progressOnly))
        val full = levels + ("old_zero_with_progress" to 0)
        assertEquals(Registration.FULL, PlatinumStudyRules.registration(full, "new"))
        assertFalse(PlatinumStudyRules.registration(full, "old_zero_with_progress").discardOnExit(0))
        assertEquals(Registration.EXISTING, PlatinumStudyRules.registration(full + ("older_overflow" to 1), "art_1"))
    }

    @Test
    fun practiceUsesOnlyTheFirstThreeEnabledArtSlotsInOrder() {
        val fist = PracticeArt("fist", PracticeSlot.UNARMED, "basic_fist")
        val club = PracticeArt("club_art", PracticeSlot.WEAPON, "basic_club", PlatinumWeaponClass.CLUB)
        val light = PracticeArt("light", PracticeSlot.LIGHTNESS, "basic_light")
        val arts = listOf(fist, club, light).associateBy { it.id }
        val levels = arts.keys.associateWith { 100 }
        val enabled = linkedMapOf(PracticeSlot.LIGHTNESS to light.id, PracticeSlot.WEAPON to club.id, PracticeSlot.UNARMED to fist.id)
        assertEquals(listOf(fist, club, light), PlatinumStudyRules.practiceCandidates(enabled, arts, levels))
        assertEquals(emptyList<PracticeArt>(), PlatinumStudyRules.practiceCandidates(emptyMap(), arts, levels))
        assertEquals(listOf(club, light), PlatinumStudyRules.practiceCandidates(enabled - PracticeSlot.UNARMED, arts, levels))
        assertEquals(listOf(fist, light), PlatinumStudyRules.practiceCandidates(enabled, arts, levels - club.id))
    }

    @Test
    fun practiceChecksWoundsEquipmentSupportExperienceAndInnerPowerAtTheStartLevel() {
        val art = PracticeArt("club_art", PracticeSlot.WEAPON, "basic_club", PlatinumWeaponClass.CLUB)
        val fullProgress = PlatinumStudyProgress(10_190, 10_201)
        fun practice(
            basic: Int = 100, experience: Int = 100_000, inner: Int = 1_500, effectiveHealth: Int = 100,
            weapon: PlatinumWeaponClass? = PlatinumWeaponClass.CLUB, level: Int = 100,
            progress: PlatinumStudyProgress = fullProgress,
        ) = PlatinumStudyRules.practice(art.id, listOf(art), mapOf(art.id to level, art.basicArtId to basic),
            progress, weapon, effectiveHealth, 100, experience, inner)

        assertEquals(Stop.WOUND, practice(effectiveHealth = 80, weapon = null).stop)
        assertEquals(Stop.EQUIPMENT, practice(weapon = PlatinumWeaponClass.STAFF).stop)
        assertEquals(Stop.EQUIPMENT, practice(weapon = null).stop)
        assertEquals(Stop.MISSING_BASIC, practice(basic = 0).stop)
        assertEquals(Stop.BASIC_LEVEL, practice(basic = 99).stop)
        assertEquals(Stop.EXPERIENCE, practice(experience = 99_999).stop)
        assertEquals(PlatinumStudyRules.Round(StudyState(100, fullProgress), stop = Stop.INNER_POWER_CAPACITY),
            practice(inner = 1_499))
        val result = practice()
        assertEquals(PlatinumStudyRules.Round(StudyState(101), pointsEarned = 21, time = 4, upgraded = true), result)
        assertEquals(Stop.BASIC_LEVEL, practice(level = result.study.level, progress = result.study.progress).stop)
        assertEquals(21, practice(basic = 104, inner = 1_520).pointsEarned)
        assertEquals(22, practice(basic = 105, inner = 1_520).pointsEarned)
        assertEquals(300, practice(basic = 299, experience = 2_673_089, inner = 4_480, level = 299,
            progress = PlatinumStudyProgress(89999, 90000)).study.level)
        assertEquals(Stop.MAXIMUM_LEVEL, practice(level = 300).stop)
        assertEquals(101, PlatinumStudyRules.practiceTarget(100))
        assertEquals(300, PlatinumStudyRules.practiceTarget(300))
    }
}
