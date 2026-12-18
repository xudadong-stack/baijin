package com.baijin.game.core

import com.baijin.game.core.content.CombatArtSlot
import com.baijin.game.core.content.GameContent
import com.baijin.game.core.content.StudyBook

enum class StudyMethod { LESSON, PRACTICE, READING, SECT_LESSON }

const val STUDY_PROGRESS_SCALE = 40

data class StudyOption(
    val artId: String,
    val name: String,
    val level: Int,
    val method: StudyMethod,
    val bookId: String?,
    val sourceName: String?,
    val potential: Int,
    val coins: Int,
    val innerPower: Int,
    val elapsed: Int,
    val nextLevel: Int,
    val nextProgress: Int,
    val nextGoal: Int,
    val gain: Int,
    val requirement: ActionRequirement?,
    val levelLimit: Int,
    val currentGoal: Int,
    val sectId: String? = null,
    val randomRound: Boolean = false,
    val currentProgress: Int? = null,
)

data class HiddenBookView(val itemId: String, val name: String, val requirement: ActionRequirement?)

data class BookMoveOption(
    val bookId: String,
    val name: String,
    val potential: Int,
    val duration: Int,
    val requirement: ActionRequirement?,
)

data class SectMoveOption(
    val moveId: String,
    val name: String,
    val potential: Int,
    val duration: Int,
    val requirement: ActionRequirement?,
)

internal class Study(
    private val content: GameContent,
    private val growth: PermanentGrowth,
    private val formalSect: FormalSectTraining,
    private val sealTrials: SealTrials,
) {
    private val config = content.study
    val platinum = config?.platinum?.let { PlatinumLessons(content, formalSect, growth) }
    private val arts = content.martialArts.associateBy { it.id }
    private val items = content.items.associateBy { it.id }
    private val books = config?.books.orEmpty().associateBy { it.itemId }
    private val moves = content.combatMoves.associateBy { it.id }
    private val bookMoves = books.values.mapNotNull { it.move?.moveId }.toSet() +
        if (content.contentVersion == 6) langhuanTechniques.map { it.id } else emptyList()
    private val teachers = listOfNotNull(config?.basicTeacher, config?.literacyTeacher)
    private val publicArts = teachers.flatMap { it.artIds }.toSet()
    private val studiedArts = publicArts + books.values.flatMap { it.artIds } +
        config?.platinum?.originalBooks.orEmpty().flatMap { it.courses.keys } +
        config?.platinum?.langhuanArts.orEmpty()
    private val examTeachers = teachers.flatMap { teacher -> teacher.examQuestIds.map { it to teacher } }.toMap()

    fun validState(state: GameState): Boolean {
        val training = state.martialTraining
        val curriculum = formalSect.curriculum(state)
        val allowedArts = studiedArts + curriculum?.courses.orEmpty().map { it.artId }
        val tier = formalSect.tier(state)
        val sectMastery = training.masteredSectMoves.all { id ->
            val style = moves[id]?.sectMoveStyle
            style != null && style.sectId == curriculum?.id && tier != null && tier >= style.teachingTier
        }
        val activeVersion = content.contentVersion == 6
        val fractionsValid = !activeVersion || state.platinum.studyProgress.all { (id, saved) ->
            id in arts && training.hasStudyRecord(id) && training.levelOf(id) < arts.getValue(id).maxLevel &&
                saved.denominator > 0 && saved.numerator in 1 until saved.denominator && id !in training.studyProgress
        }
        return sectMastery && fractionsValid && training.masteredBookMoves.all { it in bookMoves } &&
            training.studiedArts.all { if (activeVersion) it in arts else it in allowedArts } &&
            training.studyProgress.all { (id, stored) ->
            val art = arts[id] ?: return@all false
            val level = training.levelOf(id)
            (id in training.studiedArts || (canPractice(id) && level > 0)) &&
                level < art.maxLevel && stored in 1 until goal(level + 1)
        }
    }

    fun lessons(state: GameState, npcId: String?): List<StudyOption> {
        platinum?.let { study ->
            return study.publicCourses(state, npcId).courses.map { study.option(state, it, StudyMethod.LESSON) }
        }
        val teacher = teachers.firstOrNull { it.npcId == npcId }
            ?: return emptyList()
        val completed = teacher.examQuestIds.takeWhile { state.questRounds[it]?.stage == QuestStage.TURNED_IN }.size
        val limit = teacher.lessonLimit + 100 * completed
        return teacher.artIds.map { option(state, it, StudyMethod.LESSON, limit) }
    }

    fun sectLessons(state: GameState, npcId: String?): List<StudyOption> {
        platinum?.let { study ->
            return study.sectCourses(state, npcId).map { study.option(state, it, StudyMethod.SECT_LESSON) }
        }
        val instructor = formalSect.view(state, npcId) ?: return emptyList()
        val tier = instructor.tier ?: return emptyList()
        return instructor.sect.courses.filter { it.earliestTier <= tier }.map { course ->
            val initialBlock = if (state.martialTraining.levelOf(course.artId) != 0) null else {
                val unmet = course.initialRequirements.entries.firstOrNull { (id, level) -> state.martialTraining.levelOf(id) < level }
                when {
                    unmet != null -> ActionRequirement.MartialLevelRequired(arts.getValue(unmet.key).name, unmet.value)
                    course.initialInsight > growth.value(state, Attribute.INSIGHT) -> ActionRequirement.SectStudyInsightRequired(course.initialInsight)
                    else -> null
                }
            }
            option(state, course.artId, StudyMethod.SECT_LESSON, tier.lessonLimit, initialBlock = initialBlock)
        }
    }

    fun examinationBlock(state: GameState, questId: String): ActionRequirement? {
        val teacher = examTeachers[questId] ?: return formalSect.examinationBlock(state, questId)
        val entry = teacher.examQuestIds.indexOf(questId)
        val previous = teacher.examQuestIds.getOrNull(entry - 1)
        if (previous != null && state.questRounds[previous]?.stage != QuestStage.TURNED_IN) return ActionRequirement.StudyExamPreviousRequired
        val level = teacher.lessonLimit + 100 * entry
        if (teacher.artIds.any { state.martialTraining.levelOf(it) >= level }) return null
        val name = if (teacher.artIds.size == 1) arts.getValue(teacher.artIds.single()).name else "任一公共基本功"
        return ActionRequirement.MartialLevelRequired(name, level)
    }

    fun permitsExamBattle(state: GameState, questId: String?): Boolean =
        (questId !in examTeachers || state.questRounds[questId]?.stage == QuestStage.IN_PROGRESS) &&
            formalSect.permitsExamBattle(state, questId)

    fun examsAt(npcId: String?): List<String> =
        if (platinum != null) emptyList() else teachers.firstOrNull { it.npcId == npcId }?.examQuestIds.orEmpty()

    fun practices(state: GameState): List<StudyOption> = if (config == null) emptyList() else state.martialTraining.levels.keys
        .filter(::canPractice).map { id ->
            val legacyInitialArt = content.openingTraining?.sects.orEmpty().any { it.unarmedArtId == id }
            val introduced = content.openingTraining?.staff?.preparation(state)?.unlocked == true
            val limit = if (legacyInitialArt && !introduced) 2 else arts.getValue(id).maxLevel
            option(state, id, StudyMethod.PRACTICE, limit)
        }

    fun readings(state: GameState): List<StudyOption> = books.values.filter { it.itemId in state.inventory }.flatMap { book ->
        book.artIds.map { option(state, it, StudyMethod.READING, book.lessonLimit, book) }
    }

    fun bookMoveOptions(state: GameState): List<BookMoveOption> = books.values.mapNotNull { book ->
        if (book.itemId !in state.inventory) return@mapNotNull null
        val lesson = book.move ?: return@mapNotNull null
        val move = moves.getValue(lesson.moveId)
        val training = state.martialTraining
        val block = if (move.id in training.masteredBookMoves) ActionRequirement.BookMoveAlreadyMastered
            else readiness(state, StudyMethod.READING, book) ?: when {
                move.requirements.none { training.levelOf(it.artId) >= it.level } ->
                    ActionRequirement.MartialLevelRequired(move.requirements.joinToString("或") { arts.getValue(it.artId).name },
                        move.requirements.first().level)
                state.potential < lesson.potential -> ActionRequirement.PotentialMissing(lesson.potential - state.potential)
                else -> null
            }
        BookMoveOption(book.itemId, move.name, lesson.potential, DURATION, block)
    }

    fun masterMove(state: GameState, bookId: String, changed: (GameState, Int) -> ActionResult): ActionResult {
        val option = bookMoveOptions(state).firstOrNull { it.bookId == bookId }
            ?: return ActionResult.Blocked(ActionRequirement.TrainingUnavailable)
        option.requirement?.let { return ActionResult.Blocked(it) }
        val moveId = checkNotNull(books.getValue(bookId).move).moveId
        val training = state.martialTraining
        return changed(state.copy(
            potential = state.potential - option.potential,
            martialTraining = training.copy(masteredBookMoves = training.masteredBookMoves + moveId),
        ), option.duration)
    }

    fun sectMoveOptions(state: GameState, npcId: String?): List<SectMoveOption> {
        val instructor = formalSect.view(state, npcId) ?: return emptyList()
        val tier = instructor.tier ?: return emptyList()
        val training = state.martialTraining
        val courses = config?.platinum?.instructors?.firstOrNull { it.npcId == npcId }?.artIds
        return moves.values.mapNotNull { move ->
            val style = move.sectMoveStyle?.takeIf { it.sectId == instructor.sect.id } ?: return@mapNotNull null
            if (courses != null && style.teachingArtId !in courses) return@mapNotNull null
            val minimum = move.requirements.firstOrNull { it.artId == style.teachingArtId }?.level ?: return@mapNotNull null
            val potential = 4 + (minimum - 1) / 50
            val unmet = move.requirements.firstOrNull { training.levelOf(it.artId) < it.level }
            val block = when {
                move.id in training.masteredSectMoves -> ActionRequirement.SectMoveAlreadyMastered
                tier < style.teachingTier -> ActionRequirement.SectMoveTierRequired(style.teachingTier)
                unmet != null -> ActionRequirement.MartialLevelRequired(arts.getValue(unmet.artId).name, unmet.level)
                else -> readiness(state, StudyMethod.SECT_LESSON, null) ?: when {
                    state.potential < potential -> ActionRequirement.PotentialMissing(potential - state.potential)
                    else -> null
                }
            }
            SectMoveOption(move.id, move.name, potential, DURATION, block)
        }
    }

    fun masterSectMove(
        state: GameState, moveId: String, npcId: String?, changed: (GameState, Int) -> ActionResult,
    ): ActionResult {
        if (formalSect.view(state, npcId) == null) return ActionResult.Blocked(ActionRequirement.SectMoveTeacherRequired)
        val option = sectMoveOptions(state, npcId).firstOrNull { it.moveId == moveId }
            ?: return ActionResult.Blocked(ActionRequirement.TrainingUnavailable)
        option.requirement?.let { return ActionResult.Blocked(it) }
        val training = state.martialTraining
        return changed(state.copy(
            potential = state.potential - option.potential,
            martialTraining = training.copy(masteredSectMoves = training.masteredSectMoves + moveId),
        ), option.duration)
    }

    fun hiddenBook(state: GameState, locationId: String?): HiddenBookView? {
        val book = books.values.firstOrNull { it.locationId == locationId } ?: return null
        val item = items.getValue(book.itemId)
        val requirement = when {
            book.itemId in state.inventory -> ActionRequirement.BookAlreadyTaken
            book.neededEquipmentId != null && book.neededEquipmentId !in state.equipped.values ->
                ActionRequirement.BookEquipmentRequired(items.getValue(book.neededEquipmentId).name)
            else -> null
        }
        return HiddenBookView(item.id, item.name, requirement)
    }

    fun takeBook(state: GameState, locationId: String?, itemId: String): ActionResult.Blocked? {
        val book = hiddenBook(state, locationId)?.takeIf { it.itemId == itemId }
            ?: return ActionResult.Blocked(ActionRequirement.QuestLocation)
        return book.requirement?.let(ActionResult::Blocked)
    }

    fun learn(state: GameState, action: GameAction.StudyArt, nearbyNpc: String?,
        changed: (GameState, Int) -> ActionResult,
    ): ActionResult {
        // The platinum caller also commits exact fractions and per-interaction session state.
        if (platinum != null) return ActionResult.Blocked(ActionRequirement.TrainingUnavailable)
        val options = when (action.method) {
            StudyMethod.LESSON -> lessons(state, nearbyNpc)
            StudyMethod.SECT_LESSON -> sectLessons(state, nearbyNpc)
            StudyMethod.PRACTICE -> practices(state)
            StudyMethod.READING -> readings(state)
        }
        val option = options.firstOrNull { it.artId == action.artId && it.bookId == action.bookId }
            ?: return ActionResult.Blocked(ActionRequirement.TrainingUnavailable)
        option.requirement?.let { return ActionResult.Blocked(it) }
        val training = state.martialTraining
        val levels = if (option.nextLevel == 0) training.levels else training.levels + (option.artId to option.nextLevel)
        val progress = if (option.nextProgress == 0) training.studyProgress - option.artId
            else training.studyProgress + (option.artId to option.nextProgress)
        return changed(state.copy(
            potential = state.potential - option.potential,
            coins = state.coins - option.coins,
            character = state.character.copy(innerPower = state.character.innerPower - option.innerPower),
            martialTraining = training.copy(levels = levels, studyProgress = progress,
                studiedArts = if (option.artId in studiedArts || action.method == StudyMethod.SECT_LESSON)
                    training.studiedArts + option.artId else training.studiedArts),
        ), option.elapsed)
    }

    private fun canPractice(id: String): Boolean = when (id) {
        config?.basicInnerArtId, config?.literacyArtId -> false
        else -> id in publicArts || arts[id]?.combatSlot in PRACTICE_SLOTS || id == content.openingTraining?.staff?.appliedArtId
    }

    private fun option(
        state: GameState, id: String, method: StudyMethod, limit: Int, book: StudyBook? = null,
        initialBlock: ActionRequirement? = null,
    ): StudyOption {
        val art = arts.getValue(id)
        val training = state.martialTraining
        val level = training.levelOf(id)
        val prior = training.studyProgress[id] ?: 0
        val potential = when (method) {
            StudyMethod.LESSON, StudyMethod.SECT_LESSON -> 1
            StudyMethod.READING -> 3 + level / 75
            StudyMethod.PRACTICE -> 0
        }
        val literacy = checkNotNull(config).literacyArtId
        val literacyLesson = method == StudyMethod.LESSON && id == literacy
        val coins = if (literacyLesson) literacyFee(level) else 0
        val innerPower = if (method == StudyMethod.PRACTICE) 6 + level / 50 else 0
        val insight = growth.value(state, Attribute.INSIGHT)
        val rate = when (method) {
            StudyMethod.LESSON, StudyMethod.SECT_LESSON -> 40 * insight
            StudyMethod.READING -> 30 * insight
            StudyMethod.PRACTICE -> insight * insight
        }
        val cap = minOf(limit, art.maxLevel)
        fun levelBlock(target: Int): ActionRequirement? {
            if (target > cap) return ActionRequirement.StudyLimitReached(cap)
            val foundational = when (val slot = art.combatSlot) {
                CombatArtSlot.UNARMED -> content.openingTraining?.basicUnarmedArtId
                CombatArtSlot.WEAPON -> if (art.weaponType == WeaponType.STAFF) content.openingTraining?.staff?.basicArtId
                    else content.basicWeaponArts[art.weaponType]
                CombatArtSlot.LIGHTNESS -> content.basicLightnessArtId
                CombatArtSlot.INNER -> config.basicInnerArtId
                else -> if (id == content.openingTraining?.staff?.appliedArtId) content.openingTraining?.staff?.basicArtId else null
            }
            if (foundational != null && training.levelOf(foundational) < target) {
                return ActionRequirement.MartialLevelRequired(arts.getValue(foundational).name, target)
            }
            val experience = (target * target * target + 99) / 100
            if (id != literacy && state.experience < experience) return ActionRequirement.StudyExperienceRequired(experience)
            return null
        }
        val sectId = training.formalMembership?.sectId ?: training.sectId
        var block = readiness(state, method, book) ?: initialBlock ?: when {
            level == 0 && book != null && id in book.independentArts &&
                sectId != null && sectId != "xiaoyao" -> ActionRequirement.IndependentBookArtRequired
            else -> levelBlock(level + 1)
        }
        var after = level
        var progress = prior
        var gained = 0
        if (block == null) {
            var earned = DURATION * rate
            // Like tuition, the bonus uses the level at the start of the lesson.
            if (literacyLesson && level in 120..149 && sealTrials.tokenCount(state) >= 4) {
                earned += earned / 2
            }
            while (earned > 0 && levelBlock(after + 1) == null) {
                val part = minOf(goal(after + 1) - progress, earned)
                progress += part
                gained += part
                earned -= part
                if (progress == goal(after + 1)) {
                    after++
                    progress = 0
                }
            }
        }
        if (block == null) block = when {
            state.potential < potential -> ActionRequirement.PotentialMissing(potential - state.potential)
            state.coins < coins -> ActionRequirement.CoinsMissing(coins - state.coins)
            state.character.innerPower < innerPower -> ActionRequirement.StudyInnerPowerMissing(innerPower)
            else -> null
        }
        return StudyOption(id, art.name, level, method, book?.itemId, book?.let { items.getValue(it.itemId).name },
            potential, coins, innerPower, DURATION, after, progress, if (after < cap) goal(after + 1) else 0, gained, block, cap,
            if (level < cap) goal(level + 1) else 0, art.sectId)
    }

    private fun readiness(state: GameState, method: StudyMethod, book: StudyBook?): ActionRequirement? {
        val literacy = checkNotNull(config).literacyArtId
        return when {
            state.gameTime > Long.MAX_VALUE - DURATION -> ActionRequirement.TimeLimitReached
            !state.hasSupplies -> ActionRequirement.StudyNeedsSupplies
            (method == StudyMethod.READING || method == StudyMethod.PRACTICE) &&
                state.character.effectiveMaxHealth < state.character.maxHealth -> ActionRequirement.StudyWounded
            book != null && state.martialTraining.levelOf(literacy) < book.literacyLevel ->
                ActionRequirement.MartialLevelRequired(arts.getValue(literacy).name, book.literacyLevel)
            else -> null
        }
    }

    // Charge once at the level before the lesson, even if the lesson crosses a fee boundary.
    private fun literacyFee(level: Int) = when {
        level < 20 -> 5
        level < 30 -> 10
        level < 60 -> 50
        level < 80 -> 150
        level < 100 -> 300
        level < 120 -> 500
        else -> 1000
    }

    private fun goal(target: Int) = legacyStudyGoal(target)

    companion object {
        private const val DURATION = 4
        private val PRACTICE_SLOTS = setOf(CombatArtSlot.UNARMED, CombatArtSlot.WEAPON, CombatArtSlot.LIGHTNESS, CombatArtSlot.PARRY)
    }
}

internal fun legacyStudyGoal(target: Int) = (((target + 100) * (target + 100) + 99) / 100) * STUDY_PROGRESS_SCALE

internal fun formalAttribute(attributes: Attributes, attribute: Attribute): Int {
    val old = Attribute.entries.map { attributes[it] }
    if (old.any { it !in 4..10 } || old.sum() != 28) return attributes[attribute].coerceIn(10, 30)
    val rounded = old.map { (10 * (it - 1) + 1) / 3 }
    val correction = 80 - rounded.sum()
    if (correction == 0) return rounded[attribute.ordinal]
    val revised = old.indices.asSequence().filter { i -> old.count { it == old[i] } == 1 }.map { i ->
        rounded.mapIndexed { index, value -> if (i == index) value + correction else value }
    }.filter { result -> result.indices.all { i ->
        result[i] in 10..30 && (old[i] != 7 || result[i] == 20) &&
            result.indices.all { j -> result[i].compareTo(result[j]) == old[i].compareTo(old[j]) }
    } }.minBy { result -> result.indices.sumOf { kotlin.math.abs(3 * result[it] - 10 * (old[it] - 1)) } }
    return revised[attribute.ordinal]
}
