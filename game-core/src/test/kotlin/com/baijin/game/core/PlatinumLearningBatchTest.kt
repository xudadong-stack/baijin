package com.baijin.game.core

import com.baijin.game.core.content.GameContent
import com.baijin.game.core.content.MartialArtDefinition
import com.baijin.game.core.content.SectStudyTier
import com.baijin.game.core.content.StudyDefinition
import com.baijin.game.core.content.loadBundledSample
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import org.junit.Assert.*
import org.junit.Test

class PlatinumLearningBatchTest {
    @Serializable
    private data class Candidate(
        val study: StudyDefinition,
        val martialArtsAdditions: List<MartialArtDefinition>,
        val retiredQuestIds: List<String>,
        val retiredBookSiteIds: List<String>,
    )

    private val baseline = loadBundledSample()
    private val candidate = javaClass.getResourceAsStream("/content/platinum-learning-candidate.json")!!
        .bufferedReader().use { Json.decodeFromString<Candidate>(it.readText()) }
    private val config = checkNotNull(candidate.study.platinum)
    private val content: GameContent = baseline.copy(
        study = candidate.study,
        martialArts = baseline.martialArts + candidate.martialArtsAdditions,
    )
    private val formal = FormalSectTraining(content)
    private val growth = PermanentGrowth(content)
    private val lessons = PlatinumLessons(content, formal, growth)
    private val books = PlatinumOriginalBooks(candidate.study)
    private val initial = GameEngine(baseline).dispatch(
        null, GameAction.Start(Gender.MALE, baseline.creation.balancedAttributes),
    ) as ActionResult.Changed
    private val state = initial.state.copy(experience = 3_000_000, potential = 10, coins = 1000)
    private val drawZero: (Int) -> Int = { 0 }

    @Test
    fun publicTeachersUseSeparateEntranceAndNineIndependentBasicArts() {
        val teacher = candidate.study.basicTeacher.npcId
        assertEquals(ActionRequirement.StudyExperienceRequired(200_000),
            lessons.publicCourses(state.copy(experience = 199_999), teacher).requirement)
        val basics = lessons.publicCourses(state.copy(experience = 200_000), teacher).courses
        assertEquals(9, basics.size)
        assertEquals(9, basics.map { it.artId }.toSet().size)
        assertTrue(basics.map { it.artId }.containsAll(listOf("basic_staff", "sample_basic_staff")))
        for (course in basics) {
            val id = course.artId
            val at250 = state.withLevels(id to 250).copy(coins = 0)
            val ready = mapOf(id to SavedPlatinumStudyProgress(63_000, 63_001))
            val learned = lessons.lessonRound(at250, ready, course, null, drawZero)
            assertEquals(251, learned.state.martialTraining.levelOf(id))
            assertEquals(4, learned.round!!.time)
            val stopped = lessons.lessonRound(learned.state, learned.progress, course,
                learned.session?.answerContinuation(true), drawZero)
            assertEquals(PlatinumStudyRules.Stop.TEACHING_LIMIT, stopped.round!!.stop)
            assertEquals(learned.state, stopped.state)
        }
    }

    @Test
    fun scholarTuitionAt180SpendsPotentialOnlyWhenShortAndStopsAfter181() {
        val start = state.withLevels("literacy" to 180).copy(experience = 583_199, coins = 999, food = 0, water = 0)
        val course = lessons.publicCourses(start, candidate.study.literacyTeacher.npcId).courses.single()
        val early = lessons.lessonRound(start, emptyMap(), course, null) { error("Ineligible round drew randomness") }
        assertEquals(PlatinumStudyRules.Stop.EXPERIENCE, early.round!!.stop)
        assertEquals(start, early.state)
        val short = start.copy(experience = 583_200)
        val charged = lessons.lessonRound(short, emptyMap(), course, null) { error("Underpaid round drew randomness") }
        assertEquals(PlatinumStudyRules.Stop.TUITION, charged.round!!.stop)
        assertEquals(0, charged.round.time)
        assertEquals(short.copy(potential = short.potential - 1), charged.state)
        val level = lessons.lessonRound(short.copy(coins = 1000), mapOf("literacy" to SavedPlatinumStudyProgress(32_760, 32_761)),
            course, null, drawZero)
        assertEquals(181, level.state.martialTraining.levelOf("literacy"))
        assertEquals(0, level.state.coins)
        assertEquals(PlatinumStudyRules.Stop.TEACHING_LIMIT,
            lessons.lessonRound(level.state, level.progress, course, level.session?.answerContinuation(true), drawZero).round!!.stop)
    }

    @Test
    fun eachTeachersCoursesArePersonalAndLiteracyIgnoresSectCap() {
        assertEquals(18, config.instructors.size)
        assertEquals(15, config.instructors.count { it.literacy != null })
        for (teacher in config.instructors) {
            val enrolled = state.asMember(teacher.sectId, SectStudyTier.CORE)
            val offered = lessons.sectCourses(enrolled, teacher.npcId)
            val martial = offered.filterNot { it.rule.literacy }
            assertEquals(teacher.artIds.toSet(), martial.map { it.artId }.toSet())
            assertTrue(martial.all { it.levelLimit == teacher.lastTier.lessonLimit })
            assertEquals(teacher.literacy?.plus(1), offered.singleOrNull { it.rule.literacy }?.levelLimit)
            assertTrue(lessons.sectCourses(state.asMember("xiaoyao", null), teacher.npcId).isEmpty())
            if (teacher.firstTier != SectStudyTier.ENTRY) {
                assertTrue(lessons.sectCourses(state.asMember(teacher.sectId, SectStudyTier.ENTRY), teacher.npcId).isEmpty())
            }
        }
        assertFalse(lessons.sectCourses(state.asMember("snow", SectStudyTier.CORE), "snow_bai_ruide")
            .any { it.artId == "snow_thirteen_forms" })
        assertFalse(lessons.sectCourses(state.asMember("huajian", SectStudyTier.CORE), "yunv_li_qingzhao")
            .any { it.artId == "eternal_youth" })
        assertEquals(200, lessons.sectCourses(state.asMember("huajian", SectStudyTier.CORE), "yunv_tang_wanci")
            .single { it.artId == "eternal_youth" }.levelLimit)
    }

    @Test
    fun sixSectsPromoteOnlyInOrderThroughTheirNamedTeachers() {
        for (sect in candidate.study.sects) {
            val teachers = config.instructors.filter { it.sectId == sect.id }
            val testArt = sect.courses.first { it.artId in listOf(
                "taiji_wanliu_lightness", "bagua_dragon_steps", "snow_traceless_steps",
                "yinga_shadow_steps", "honglian_crane_steps", "huajian_butterfly_steps",
            ) }.artId
            val entry = teachers.single { SectStudyTier.ENTRY in it.confirmsTiers }
            val join = GameAction.JoinFormalSect(entry.npcId, sect.id)
            val male = formal.join(state, entry.npcId, join, ::changed)
            assertEquals(sect.requiredGender == Gender.FEMALE, male is ActionResult.Blocked)
            var pupil = (formal.join(state.copy(character = state.character.copy(gender = Gender.FEMALE)),
                entry.npcId, join, ::changed) as ActionResult.Changed).state.copy(experience = 0, potential = 0, coins = 0)
            for (tier in listOf(SectStudyTier.ADVANCED, SectStudyTier.CORE)) {
                val mentor = teachers.single { tier in it.confirmsTiers }
                val limit = (tier.ordinal * 100)
                val low = pupil.withLevels(testArt to limit - 1)
                val refused = formal.promotion(low, mentor.npcId)!!
                assertEquals(ActionRequirement.MartialLevelRequired("任一本门特殊武学", limit), refused.requirement)
                assertTrue(formal.promote(low, mentor.npcId, refused, ::changed) is ActionResult.Blocked)
                val eligible = low.withLevels(testArt to limit)
                val offer = formal.promotion(eligible, mentor.npcId)!!
                assertNull(offer.requirement)
                assertNotEquals(tier, formal.tier(eligible))
                assertTrue(formal.promote(eligible, "town_scholar", offer, ::changed) is ActionResult.Blocked)
                pupil = (formal.promote(eligible, mentor.npcId, offer, ::changed) as ActionResult.Changed).state
                assertEquals(eligible.martialTraining.levels, pupil.martialTraining.levels)
                assertEquals(eligible.gameTime, pupil.gameTime)
                assertEquals(0, pupil.potential)
                assertEquals(0, pupil.coins)
                assertEquals(tier, formal.tier(pupil))
                assertEquals(tier, Json.decodeFromString<FormalSectMembership>(
                    Json.encodeToString(FormalSectMembership.serializer(), pupil.martialTraining.formalMembership!!)).studyTier)
                assertTrue(formal.promote(pupil, mentor.npcId, offer, ::changed) is ActionResult.Blocked)
            }
        }
    }

    @Test
    fun originalBooksJoinBeforeLearningAndRequireAnExistingLiteracyRecord() {
        val itemId = "handwritten_manual"
        val holder = state.copy(inventory = mapOf(itemId to 1), food = 0, water = 0, potential = 0,
            character = state.character.copy(effectiveMaxHealth = state.character.maxHealth - 1))
        assertNull(holder.martialTraining.formalMembership)
        assertEquals(OriginalBookRefusal.LITERACY, books.open(holder, itemId).refusal)
        val literate = holder.copy(martialTraining = holder.martialTraining.copy(studiedArts = setOf("literacy")))
        for (sect in candidate.study.sects) {
            assertEquals(OriginalBookRefusal.SECT, books.open(literate.asMember(sect.id, SectStudyTier.ENTRY), itemId).refusal)
        }
        val ready = books.open(literate, itemId).state
        assertEquals("xiaoyao", ready.martialTraining.formalMembership?.sectId)
        assertEquals(ready, books.open(ready, itemId).state)
        assertEquals(holder.inventory, ready.inventory)
        val course = lessons.originalCourses(ready, itemId).single { it.artId == "three_flowers_inner" }
        assertEquals(201, course.levelLimit)
        val refused = lessons.lessonRound(ready, emptyMap(), course, null, drawZero)
        assertEquals(PlatinumStudyRules.Stop.POTENTIAL, refused.round!!.stop)
        assertEquals(ready, refused.state)
        val earned = lessons.lessonRound(ready.copy(potential = 1), emptyMap(), course, null, drawZero)
        assertEquals(1, earned.state.martialTraining.levelOf(course.artId))
        assertEquals(4, earned.round!!.time)
        assertEquals(1, earned.state.inventory[itemId])
        val full = ready.withLevels(*((1..19).map { "other_$it" to 1 }.toTypedArray()))
        val blocked = lessons.lessonRound(full, emptyMap(), course, null, drawZero)
        assertTrue(blocked.full)
        assertEquals("xiaoyao", blocked.state.martialTraining.formalMembership?.sectId)
    }

    @Test
    fun failedFirstLessonDoesNotPersistNewRecordAndExistingZeroLevelSurvives() {
        val course = lessons.publicCourses(state, candidate.study.basicTeacher.npcId).courses.single { it.artId == "basic_parry" }
        val dim = state.copy(character = state.character.copy(attributes = state.character.attributes.copy(insight = 10), luck = 0))
        // Simulate an existing zero-level study from an older save, including a real part-level fraction.
        val older = dim.copy(martialTraining = dim.martialTraining.copy(studiedArts = setOf("basic_parry")))
        val progress = mapOf("basic_parry" to SavedPlatinumStudyProgress(1, 2))
        val out = lessons.lessonRound(older.copy(potential = 0), progress, course, null, drawZero)
        assertEquals(progress, out.progress)
        assertTrue("basic_parry" in out.state.martialTraining.studiedArts)
        val failed = lessons.lessonRound(dim.copy(potential = 0), emptyMap(), course, null, drawZero)
        assertNull(failed.session)
        assertFalse(failed.state.martialTraining.hasStudyRecord("basic_parry"))
        val almostFull = dim.withLevels(*((1..20).map { "older_$it" to 1 }.toTypedArray()))
        assertTrue(lessons.lessonRound(almostFull, emptyMap(), course, null, drawZero).full)
        val known = almostFull.withLevels("basic_parry" to 1)
        assertFalse(lessons.lessonRound(known, emptyMap(), course, null, drawZero).full)
    }

    @Test
    fun originalStudyCarriesLegacyFractionAndUsesDifferentGainFromStandardBooks() {
        val start = state.asMember("bagua", SectStudyTier.ADVANCED).withLevels("basic_saber" to 100).copy(
            experience = 100_000, character = state.character.copy(attributes = Attributes(20, 20, 20, 20), luck = 20),
        )
        val old = start.copy(martialTraining = start.martialTraining.copy(studyProgress = mapOf("basic_saber" to 135 * 40)))
        val teaching = lessons.sectCourses(old, "shang_shang_jianming").single { it.artId == "basic_saber" }
        val draws = listOf(4, 1).iterator()
        val after = lessons.lessonRound(old, emptyMap(), teaching, null) { draws.next() }
        assertEquals(8, after.round!!.pointsEarned)
        val saved = after.progress.getValue("basic_saber").fraction()
        assertEquals(3408, saved.pointsAt(10_201))
        assertEquals(135, saved.pointsAt(405))
        val reader = state.withLevels("literacy" to 80).copy(inventory = mapOf("pattern_step_manual" to 1), food = 0, water = 0)
        val book = lessons.standardBookCourses(reader, "pattern_step_manual").single()
        val reading = lessons.lessonRound(reader, emptyMap(), book, null) { error("Standard reading drew randomness") }
        assertEquals(3, reading.round!!.potentialSpent)
        assertNull(reading.state.martialTraining.formalMembership)
        val wound = reader.copy(character = reader.character.copy(effectiveMaxHealth = reader.character.maxHealth - 1))
        assertEquals(PlatinumStudyRules.Stop.WOUND, lessons.lessonRound(wound, emptyMap(), book, null, drawZero).round!!.stop)
    }

    @Test
    fun anUpgradeWaitsForConsentBeforeRecheckingTheNextLevelsExperience() {
        val pupil = state.asMember("bagua", SectStudyTier.ADVANCED).withLevels("basic_saber" to 100).copy(experience = 100_000)
        val course = lessons.sectCourses(pupil, "shang_shang_jianming").single { it.artId == "basic_saber" }
        val edge = mapOf("basic_saber" to SavedPlatinumStudyProgress(10_200, 10_201))
        val upgraded = lessons.lessonRound(pupil, edge, course, null, drawZero)
        assertEquals(101, upgraded.state.martialTraining.levelOf("basic_saber"))
        assertTrue(upgraded.session!!.awaitingContinuation)
        assertNull(upgraded.session.answerContinuation(false))
        val waiting = lessons.lessonRound(upgraded.state, upgraded.progress, course, upgraded.session, drawZero)
        assertNull(waiting.round)
        assertEquals(upgraded.state, waiting.state)
        val continued = lessons.lessonRound(upgraded.state, upgraded.progress, course,
            upgraded.session.answerContinuation(true), drawZero)
        assertEquals(PlatinumStudyRules.Stop.EXPERIENCE, continued.round!!.stop)
        assertEquals(upgraded.state, continued.state)
    }

    @Test
    fun onlyEnabledSpecialArtsPracticeAndEqualBasicLevelAllowsOneMoreLevel() {
        val trainee = state.withLevels("basic_lightness" to 251, "lingbo_steps" to 251, "taiji_fist" to 200,
            "taiji_divine_inner" to 100, "basic_unarmed" to 200).copy(food = 0, water = 0, potential = 0,
            character = state.character.copy(innerPower = 0, maxInnerPower = 4000))
        val training = trainee.martialTraining.copy(appliedLightnessArtId = "lingbo_steps", appliedParryArtId = "taiji_fist",
            appliedInnerArtId = "taiji_divine_inner")
        val ready = trainee.copy(martialTraining = training)
        val candidates = lessons.practiceCandidates(ready, null)
        assertEquals(listOf("lingbo_steps"), candidates.map { it.id })
        val almost = mapOf("lingbo_steps" to SavedPlatinumStudyProgress(63_503, 63_504))
        val round = lessons.practiceRound(ready, almost, "lingbo_steps", candidates, null)
        assertEquals(51, round.round!!.pointsEarned)
        assertEquals(252, round.state.martialTraining.levelOf("lingbo_steps"))
        assertEquals(ready.character, round.state.character)
        assertEquals(0, round.state.potential)
        val blocked = lessons.practiceRound(round.state, round.progress, "lingbo_steps", candidates, null)
        assertEquals(PlatinumStudyRules.Stop.BASIC_LEVEL, blocked.round!!.stop)
        val wounded = ready.copy(character = ready.character.copy(effectiveMaxHealth = ready.character.maxHealth - 1))
        assertEquals(PlatinumStudyRules.Stop.WOUND,
            lessons.practiceRound(wounded, almost, "lingbo_steps", candidates, null).round!!.stop)
    }

    @Test
    fun sunflowerShelfAndRitualRespectTheirSeparateOrdering() {
        val shelf = config.sunflowerShelf
        val item = shelf.itemId
        val equipped = state.copy(inventory = mapOf(shelf.glassesId to 1), equipped = mapOf(EquipmentSlot.HEAD to shelf.glassesId))
        fun shelfAttempt(s: GameState, alignment: Int = 127, age: Long = 17) =
            books.takeFromShelf(s, shelf.locationId, alignment, age) { false }!!
        assertEquals(SunflowerShelfRefusal.FEMALE,
            shelfAttempt(equipped.copy(character = equipped.character.copy(gender = Gender.FEMALE)), 128, 18).refusal)
        assertEquals(SunflowerShelfRefusal.DISPOSITION, shelfAttempt(equipped, 128).refusal)
        assertEquals(SunflowerShelfRefusal.AGE, shelfAttempt(equipped, age = 18).refusal)
        assertEquals(SunflowerShelfRefusal.GLASSES, shelfAttempt(equipped.copy(equipped = emptyMap())).refusal)
        val full = equipped.copy(inventory = equipped.inventory + (1..19).associate { "older_$it" to 1 })
        assertEquals(SunflowerShelfRefusal.FULL, shelfAttempt(full).refusal)
        val held = shelfAttempt(equipped).state
        assertEquals(2, shelfAttempt(held).state.inventory[item])
        assertEquals(held, books.confirmRitual(held, item, false, true))
        assertEquals(held, books.confirmRitual(held, item, true, false))
        assertTrue(books.open(held, item).askAboutRitual)
        val after = books.confirmRitual(held, item, true, true)
        assertEquals(held.martialTraining, after.martialTraining)
        assertTrue(after.cultivation.sunflowerRitualCompleted)
        assertEquals(OriginalBookRefusal.LITERACY, books.open(after, item).refusal)
        val read = after.withLevels("literacy" to 1)
        assertEquals(OriginalBookRefusal.SECT, books.open(read.asMember("taiji", SectStudyTier.ENTRY), item).refusal)
        val xiaoyao = books.open(read, item).state
        assertEquals(listOf(251, 101), lessons.originalCourses(xiaoyao, item).map { it.levelLimit })
    }

    @Test
    fun langhuanChecksLiteracyPerChapterAndReturnsToTheDepartureTile() {
        val langhuan = LanghuanStudy(candidate.study)
        val destination = WorldPosition("langhuan", state.position.tile)
        assertNull(langhuan.enter(state, destination))
        val member = state.asMember("xiaoyao", null)
        val (inside, visit) = langhuan.enter(member, destination)!!
        assertEquals(member.gameTime, inside.gameTime)
        assertEquals(member.position, langhuan.leave(inside, visit, "langhuan")!!.position)
        for ((chapter, minimum) in listOf(20, 80, 150).withIndex()) {
            for (art in config.langhuanArts) {
                assertNull(langhuan.chapterLimit(inside.withLevels("literacy" to minimum - 1), art, chapter + 1))
                assertEquals((chapter + 1) * 100, langhuan.chapterLimit(inside.withLevels("literacy" to minimum), art, chapter + 1))
            }
        }
    }

    @Test
    fun meditationAndBloodDrainRespectWoundsWithoutRepairingThem() {
        val meditator = state.withLevels("basic_inner" to 20, "taiji_divine_inner" to 10).copy(
            food = 0, water = 0, experience = 0, playedMillis = 0,
            character = state.character.copy(attributes = Attributes(20, 20, 20, 20), innerPower = 19,
                maxInnerPower = 10, effectiveMaxHealth = state.character.maxHealth - 1),
        )
        val applied = meditator.copy(martialTraining = meditator.martialTraining.copy(appliedInnerArtId = "taiji_divine_inner"))
        val cultivation = InnerCultivation(content, growth)
        val recovered = cultivation.platinumRound(applied)!!
        assertEquals(25, recovered.currentInnerPower)
        assertEquals(10, recovered.maxInnerPower)
        val expanded = cultivation.platinumRound(applied.copy(character = applied.character.copy(innerPower = 20)))!!
        assertEquals(MeditationRules.Outcome.EXPANDED, expanded.outcome)
        assertEquals(0, expanded.currentInnerPower)
        assertEquals(11, expanded.maxInnerPower)
        assertEquals(4, expanded.time)
        assertEquals(MeditationRules.Outcome.NOT_ENABLED, cultivation.platinumRound(meditator)!!.outcome)
        assertEquals(20, BloodDrain.restored(60, 34, 40, 80))
        assertEquals(101, BloodDrain.restored(101, 100, 1, 200))
        assertEquals(2, BloodDrain.restored(101, Int.MAX_VALUE, 78, 80))
        assertEquals(0, BloodDrain.restored(60, 0, 40, 80))
    }

    private fun changed(state: GameState) = ActionResult.Changed(state, initial.exploration)

    private fun GameState.asMember(id: String, tier: SectStudyTier?) =
        copy(martialTraining = martialTraining.copy(formalMembership = FormalSectMembership(id, tier)))

    private fun GameState.withLevels(vararg levels: Pair<String, Int>) =
        copy(martialTraining = martialTraining.copy(levels = martialTraining.levels + levels))
}
