package com.baijin.game.core

import com.baijin.game.core.PlatinumStudyRules.PracticeSlot
import com.baijin.game.core.content.CombatArtSlot
import com.baijin.game.core.content.GameContent
import com.baijin.game.core.content.SectStudyCourse
import kotlinx.serialization.Serializable

internal data class PlatinumCourse(
    val artId: String,
    val source: String,
    val rule: PlatinumStudyRules.Course,
    val requirement: ActionRequirement? = null,
    val standardReading: Boolean = false,
    val attributeRequirement: Pair<Attribute, Int>? = null,
) {
    val levelLimit: Int get() = rule.limit + if (rule.studyAtLimit) 1 else 0
}

internal data class PlatinumCourseList(
    val courses: List<PlatinumCourse> = emptyList(),
    val requirement: ActionRequirement? = null,
)

@Serializable
data class SavedPlatinumStudyProgress(val numerator: Long, val denominator: Long) {
    internal fun fraction() = PlatinumStudyProgress(numerator, denominator)
}

@ConsistentCopyVisibility
data class PlatinumLessonSession internal constructor(
    val artId: String,
    val source: String,
    val registration: PlatinumStudyRules.Registration,
    val pendingProgress: PlatinumStudyProgress = PlatinumStudyProgress(),
    val awaitingContinuation: Boolean = false,
) {
    fun answerContinuation(yes: Boolean): PlatinumLessonSession? =
        if (yes && awaitingContinuation) copy(awaitingContinuation = false) else null
}

internal data class PlatinumLessonResult(
    val state: GameState,
    val progress: Map<String, SavedPlatinumStudyProgress>,
    val session: PlatinumLessonSession?,
    val round: PlatinumStudyRules.Round? = null,
    val requirement: ActionRequirement? = null,
    val full: Boolean = false,
    val attributeRequirement: Pair<Attribute, Int>? = null,
)

/** Resolves teachers and book sources, and delegates each ordinary round to N04. */
internal class PlatinumLessons(
    private val content: GameContent,
    private val formalSect: FormalSectTraining,
    private val growth: PermanentGrowth,
) {
    private val definition = checkNotNull(content.study)
    private val config = checkNotNull(definition.platinum)
    private val books = PlatinumOriginalBooks(definition)
    private val langhuan = LanghuanStudy(definition)
    private val arts = content.martialArts.associateBy { it.id }
    private val instructors = config.instructors.associateBy { it.npcId }
    private val originals = config.originalBooks.map { it.itemId }.toSet()
    private val literacy = definition.literacyArtId

    fun publicCourses(state: GameState, npcId: String?): PlatinumCourseList = when (npcId) {
        definition.basicTeacher.npcId -> if (state.experience < 200_000) {
            PlatinumCourseList(requirement = ActionRequirement.StudyExperienceRequired(200_000))
        } else {
            PlatinumCourseList(config.basicArtIds.map { course(it, npcId, 250, inclusive = true) })
        }
        definition.literacyTeacher.npcId -> PlatinumCourseList(listOf(course(literacy, npcId, 180, inclusive = true)))
        else -> PlatinumCourseList()
    }

    fun sectCourses(state: GameState, npcId: String?): List<PlatinumCourse> {
        val instructor = instructors[npcId] ?: return emptyList()
        val sect = formalSect.curriculum(state)?.takeIf { it.id == instructor.sectId } ?: return emptyList()
        val tier = formalSect.tier(state)?.takeIf { it >= instructor.firstTier } ?: return emptyList()
        val cap = minOf(tier, instructor.lastTier)
        val available = sect.courses.associateBy { it.artId }
        return buildList {
            for (artId in instructor.artIds) {
                val lesson = available.getValue(artId)
                if (lesson.earliestTier <= cap) add(course(artId, instructor.npcId, cap.lessonLimit,
                    requirement = artRequirement(state, artId, lesson),
                    attributeRequirement = lesson.initialAttributes.entries.firstOrNull { (attribute, minimum) ->
                        state.martialTraining.levelOf(artId) == 0 && growth.value(state, attribute) < minimum
                    }?.toPair()))
            }
            instructor.literacy?.let { add(course(literacy, instructor.npcId, it, inclusive = true)) }
        }
    }

    fun originalCourses(state: GameState, itemId: String): List<PlatinumCourse> =
        books.courses(state, itemId).map { (art, cap) -> course(art, itemId, cap, inclusive = true) }

    fun standardBookCourses(state: GameState, itemId: String): List<PlatinumCourse> {
        if (itemId in originals || (state.inventory[itemId] ?: 0) == 0) return emptyList()
        val book = definition.books.firstOrNull { it.itemId == itemId } ?: return emptyList()
        val block = if (state.martialTraining.levelOf(literacy) < book.literacyLevel) {
            ActionRequirement.MartialLevelRequired(arts.getValue(literacy).name, book.literacyLevel)
        } else null
        return book.artIds.map { id ->
            course(id, itemId, book.lessonLimit, requirement = block ?: artRequirement(state, id), standard = true)
        }
    }

    fun langhuanCourse(state: GameState, artId: String, chapter: Int, atLanghuan: Boolean): PlatinumCourse? {
        if (!atLanghuan) return null
        val limit = langhuan.chapterLimit(state, artId, chapter) ?: return null
        return course(artId, "langhuan_$chapter", limit, requirement = artRequirement(state, artId), standard = true)
    }

    fun option(
        state: GameState,
        course: PlatinumCourse,
        method: StudyMethod,
        progress: Map<String, SavedPlatinumStudyProgress> = emptyMap(),
        session: PlatinumLessonSession? = null,
    ): StudyOption {
        val level = state.martialTraining.levelOf(course.artId)
        val art = arts.getValue(course.artId)
        val goal = if (level >= course.levelLimit) 0 else if (course.standardReading) {
            legacyStudyGoal(level + 1)
        } else PlatinumStudyRules.requiredPoints(level) * STUDY_PROGRESS_SCALE
        val current = session?.takeIf {
            it.artId == art.id && it.source == course.source && it.registration.discardOnExit(level)
        }?.pendingProgress ?: currentProgress(state, progress, art.id)
        val sourceBlock = if (goal == 0) ActionRequirement.StudyLimitReached(course.levelLimit) else course.requirement
        val standard = course.standardReading
        val estimate = if (standard && sourceBlock == null) standardRound(state, course, PlatinumStudyRules.StudyState(level, current))
            else null
        val block = sourceBlock ?: when (estimate?.stop) {
            PlatinumStudyRules.Stop.WOUND -> ActionRequirement.StudyWounded
            PlatinumStudyRules.Stop.EXPERIENCE -> ActionRequirement.StudyExperienceRequired(standardExperience(level))
            PlatinumStudyRules.Stop.POTENTIAL -> ActionRequirement.PotentialMissing(3 + level / 75 - state.potential)
            else -> null
        }
        val nextLevel = estimate?.study?.level ?: level
        val nextGoal = if (nextLevel >= course.levelLimit) 0 else if (standard) legacyStudyGoal(nextLevel + 1) else goal
        val nextProgress = if (estimate != null && nextGoal > 0) estimate.study.progress.pointsAt(nextGoal) else 0
        val fee = if (course.rule.literacy) PlatinumStudyRules.literacyTuition(level) else 0
        val book = course.source.takeIf { method == StudyMethod.READING }
        return StudyOption(
            art.id, art.name, level, method, book, null, if (standard) 3 + level / 75 else 1, fee,
            0, PlatinumStudyRules.ROUND_TIME, nextLevel, nextProgress, nextGoal,
            (estimate?.pointsEarned ?: 0) * STUDY_PROGRESS_SCALE, block, course.levelLimit, goal, art.sectId,
            randomRound = !standard, currentProgress = if (goal > 0) current.pointsAt(goal) else 0,
        )
    }

    fun lessonRound(
        state: GameState,
        progress: Map<String, SavedPlatinumStudyProgress>,
        course: PlatinumCourse,
        session: PlatinumLessonSession?,
        draw: (Int) -> Int,
    ): PlatinumLessonResult {
        val artId = course.artId
        val matchingSession = session?.takeIf { it.artId == artId && it.source == course.source }
        if (matchingSession?.awaitingContinuation == true) return PlatinumLessonResult(state, progress, matchingSession)
        val training = state.martialTraining
        val registration = matchingSession?.registration ?: PlatinumStudyRules.registration(
            training.levels, artId, training.studiedArts + training.studyProgress.keys + progress.keys,
        )
        if (registration == PlatinumStudyRules.Registration.FULL) {
            return PlatinumLessonResult(state, progress, null, full = true)
        }
        val level = state.martialTraining.levelOf(artId)
        val current = PlatinumStudyRules.StudyState(level, matchingSession?.pendingProgress?.takeIf { level == 0 &&
            registration == PlatinumStudyRules.Registration.TEMPORARY } ?: currentProgress(state, progress, artId))
        if (level >= course.levelLimit) {
            val stop = PlatinumStudyRules.Round(current, stop = PlatinumStudyRules.Stop.TEACHING_LIMIT)
            return PlatinumLessonResult(state, progress, null, stop)
        }
        val requirement = course.requirement ?: timeBlock(state)
        if (requirement != null) return PlatinumLessonResult(state, progress, null, requirement = requirement)
        course.attributeRequirement?.let { return PlatinumLessonResult(state, progress, null, attributeRequirement = it) }
        val round = if (course.standardReading) standardRound(state, course, current) else PlatinumStudyRules.study(
            course.rule, current, state.experience, state.potential, state.coins, insight(state), state.character.luck, draw,
        )
        return settle(state, progress, artId, course.source, registration, round, pauseOnUpgrade = !course.standardReading)
    }

    fun practiceCandidates(
        state: GameState, weaponArtId: String?,
    ): List<PlatinumStudyRules.PracticeArt> {
        val training = state.martialTraining
        val enabled = mapOf(
            PracticeSlot.UNARMED to training.appliedUnarmedArtId,
            PracticeSlot.WEAPON to weaponArtId,
            PracticeSlot.LIGHTNESS to training.appliedLightnessArtId,
        ).mapNotNull { (slot, art) -> art?.let { slot to it } }.toMap()
        val candidates = enabled.mapNotNull { (slot, id) ->
            val art = arts[id] ?: return@mapNotNull null
            val basic = supportingArt(id) ?: return@mapNotNull null
            val weapon = if (slot == PracticeSlot.WEAPON) practiceWeapon(id, art.weaponType) ?: return@mapNotNull null else null
            if (!supportsPracticeSlot(art.combatSlot, slot)) return@mapNotNull null
            id to PlatinumStudyRules.PracticeArt(id, slot, basic, weapon)
        }.toMap()
        return PlatinumStudyRules.practiceCandidates(enabled, candidates, training.levels)
    }

    fun practiceRound(
        state: GameState,
        progress: Map<String, SavedPlatinumStudyProgress>,
        artId: String,
        candidates: List<PlatinumStudyRules.PracticeArt>,
        wornWeapon: PlatinumWeaponClass?,
    ): PlatinumLessonResult {
        timeBlock(state)?.let { return PlatinumLessonResult(state, progress, null, requirement = it) }
        val art = arts[artId]
        if (art != null && candidates.any { it.id == artId } && state.martialTraining.levelOf(artId) >= art.maxLevel) {
            return PlatinumLessonResult(state, progress, null, requirement = ActionRequirement.StudyLimitReached(art.maxLevel))
        }
        val character = state.character
        val round = PlatinumStudyRules.practice(artId, candidates, state.martialTraining.levels,
            currentProgress(state, progress, artId), wornWeapon, character.effectiveMaxHealth, character.maxHealth,
            state.experience, character.maxInnerPower)
        return settle(state, progress, artId, "practice", PlatinumStudyRules.Registration.EXISTING, round)
    }

    private fun course(
        id: String, source: String, cap: Int, inclusive: Boolean = false,
        requirement: ActionRequirement? = null, standard: Boolean = false, attributeRequirement: Pair<Attribute, Int>? = null,
    ): PlatinumCourse {
        val max = arts.getValue(id).maxLevel
        return PlatinumCourse(id, source, PlatinumStudyRules.Course(minOf(cap, max), inclusive && cap < max,
            literacy = !standard && id == literacy), requirement, standard, attributeRequirement)
    }

    private fun artRequirement(state: GameState, id: String, course: SectStudyCourse? = null): ActionRequirement? {
        val training = state.martialTraining
        val level = training.levelOf(id)
        if (level == 0 && course != null) {
            val unmet = course.initialRequirements.entries.firstOrNull { (art, minimum) -> training.levelOf(art) < minimum }
            if (unmet != null) return ActionRequirement.MartialLevelRequired(arts.getValue(unmet.key).name, unmet.value)
            if (course.initialInsight > insight(state)) return ActionRequirement.SectStudyInsightRequired(course.initialInsight)
        }
        val basic = supportingArt(id) ?: return null
        return ActionRequirement.MartialLevelRequired(arts.getValue(basic).name, level + 1)
            .takeIf { training.levelOf(basic) <= level }
    }

    fun supportingArt(id: String): String? {
        config.supportingArtIds[id]?.let { return it }
        val art = arts[id] ?: return null
        return when (art.combatSlot) {
            CombatArtSlot.UNARMED -> content.openingTraining?.basicUnarmedArtId
            CombatArtSlot.WEAPON -> if (art.weaponType == WeaponType.STAFF) {
                content.openingTraining?.staff?.basicArtId ?: "sample_basic_staff".takeIf(arts::containsKey)
            }
                else content.basicWeaponArts[art.weaponType]
            CombatArtSlot.LIGHTNESS -> content.basicLightnessArtId
            CombatArtSlot.INNER -> definition.basicInnerArtId
            else -> null
        }
    }

    private fun insight(state: GameState) =
        if (content.contentVersion == 6) growth.value(state, Attribute.INSIGHT)
        else growth.view(state).innate.insight + state.martialTraining.levelOf(literacy) / 10

    private fun timeBlock(state: GameState): ActionRequirement? =
        ActionRequirement.TimeLimitReached.takeIf { state.gameTime > Long.MAX_VALUE - PlatinumStudyRules.ROUND_TIME }

    fun currentProgress(
        state: GameState, progress: Map<String, SavedPlatinumStudyProgress>, id: String,
    ): PlatinumStudyProgress {
        progress[id]?.let { return it.fraction() }
        val previous = state.martialTraining.studyProgress[id] ?: return PlatinumStudyProgress()
        return PlatinumStudyProgress(previous.toLong(), legacyStudyGoal(state.martialTraining.levelOf(id) + 1).toLong())
    }

    private fun settle(
        state: GameState, progress: Map<String, SavedPlatinumStudyProgress>, id: String, source: String,
        registration: PlatinumStudyRules.Registration, round: PlatinumStudyRules.Round, pauseOnUpgrade: Boolean = false,
    ): PlatinumLessonResult {
        val paid = state.copy(potential = state.potential - round.potentialSpent, coins = state.coins - round.coinsSpent)
        if (round.stop != null) return PlatinumLessonResult(paid, progress, null, round)
        if (registration.discardOnExit(round.study.level)) {
            return PlatinumLessonResult(paid, progress, PlatinumLessonSession(id, source, registration, round.study.progress), round)
        }
        val training = state.martialTraining
        val levels = if (round.study.level > 0) training.levels + (id to round.study.level) else training.levels
        val saved = round.study.progress
        val after = if (saved.numerator == 0L) progress - id
            else progress + (id to SavedPlatinumStudyProgress(saved.numerator, saved.denominator))
        val learned = paid.copy(martialTraining = training.copy(
            levels = levels, studyProgress = training.studyProgress - id, studiedArts = training.studiedArts + id,
        ))
        val session = PlatinumLessonSession(id, source, PlatinumStudyRules.Registration.EXISTING,
            awaitingContinuation = pauseOnUpgrade && round.upgraded)
        return PlatinumLessonResult(learned, after, session, round)
    }

    private fun standardRound(
        state: GameState, course: PlatinumCourse, current: PlatinumStudyRules.StudyState,
    ): PlatinumStudyRules.Round {
        val level = current.level
        fun stop(reason: PlatinumStudyRules.Stop) = PlatinumStudyRules.Round(current, stop = reason)
        if (state.character.effectiveMaxHealth < state.character.maxHealth) return stop(PlatinumStudyRules.Stop.WOUND)
        if (level >= course.rule.limit) return stop(PlatinumStudyRules.Stop.TEACHING_LIMIT)
        if (state.experience < standardExperience(level)) return stop(PlatinumStudyRules.Stop.EXPERIENCE)
        val cost = 3 + level / 75
        if (state.potential < cost) return stop(PlatinumStudyRules.Stop.POTENTIAL)
        val result = standardProgress(state, course, current)
        return result.copy(potentialSpent = cost, time = PlatinumStudyRules.ROUND_TIME)
    }

    private fun standardProgress(
        state: GameState, course: PlatinumCourse, current: PlatinumStudyRules.StudyState,
    ): PlatinumStudyRules.Round {
        val gained = 3 * insight(state)
        val support = supportingArt(course.artId)?.let(state.martialTraining::levelOf) ?: course.rule.limit
        val limit = minOf(support, course.rule.limit)
        var remaining = gained
        var level = current.level
        var fraction = current.progress
        while (remaining > 0 && level < limit) {
            val target = level + 1
            if (state.experience < standardExperience(level)) break
            val goal = legacyStudyGoal(target) / STUDY_PROGRESS_SCALE
            val applied = minOf(remaining, goal - fraction.pointsAt(goal))
            val next = fraction.add(applied, goal)
            remaining -= applied
            if (next != null) {
                fraction = next
            } else {
                level++
                fraction = PlatinumStudyProgress()
            }
        }
        return PlatinumStudyRules.Round(PlatinumStudyRules.StudyState(level, fraction), pointsEarned = gained - remaining,
            upgraded = level > current.level)
    }

    private fun standardExperience(level: Int): Int {
        val target = level + 1
        return (target * target * target + 99) / 100
    }

    private fun supportsPracticeSlot(combatSlot: CombatArtSlot?, slot: PlatinumStudyRules.PracticeSlot) = when (slot) {
        PlatinumStudyRules.PracticeSlot.UNARMED -> combatSlot == CombatArtSlot.UNARMED
        PlatinumStudyRules.PracticeSlot.WEAPON -> combatSlot == CombatArtSlot.WEAPON
        PlatinumStudyRules.PracticeSlot.LIGHTNESS -> combatSlot == CombatArtSlot.LIGHTNESS
    }

    private fun practiceWeapon(id: String, type: WeaponType?): PlatinumWeaponClass? = when (type) {
        WeaponType.SWORD -> PlatinumWeaponClass.SWORD
        WeaponType.SABER -> PlatinumWeaponClass.SABER
        WeaponType.STAFF -> if (id in config.supportingArtIds) PlatinumWeaponClass.STAFF else PlatinumWeaponClass.CLUB
        WeaponType.WHIP -> PlatinumWeaponClass.WHIP
        null -> null
    }
}
