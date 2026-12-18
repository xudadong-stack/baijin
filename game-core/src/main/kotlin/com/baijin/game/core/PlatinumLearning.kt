package com.baijin.game.core

import com.baijin.game.core.content.GameContent
import com.baijin.game.core.content.LandmarkKind
import com.baijin.game.core.content.NpcDefinition
import com.baijin.game.core.content.SectStudyTier
import kotlin.random.Random

sealed interface LearningSource {
    data class Teacher(val number: Int) : LearningSource
    data class Book(val itemId: String) : LearningSource
    data class Chapter(val chapter: Int) : LearningSource
    data object Practice : LearningSource
}

data class LearningTeacher(
    val name: String,
    val training: FormalSectTrainingView?,
    val requirement: ActionRequirement?,
    val visit: TeacherVisit,
)

sealed interface TeacherVisit {
    data object Lessons : TeacherVisit
    data object Enroll : TeacherVisit
    data object Promote : TeacherVisit
    data object OtherSect : TeacherVisit
    data object Xiaoyao : TeacherVisit
    data object Refused : TeacherVisit
    data class Refer(val name: String, val tier: SectStudyTier, val present: Boolean) : TeacherVisit
}

data class LearningBook(
    val proposed: GameState? = null,
    val refusal: OriginalBookRefusal? = null,
    val ritual: Boolean = false,
)

data class LearningChange(
    val proposed: GameState? = null,
    val requirement: ActionRequirement? = null,
    val stop: PlatinumStudyRules.Stop? = null,
    val full: Boolean = false,
    val session: PlatinumLessonSession? = null,
    val gained: Int = 0,
    val upgraded: Boolean = false,
    val attributeRequirement: Pair<Attribute, Int>? = null,
)

/** Ephemeral: only the completed round is saved. A pending answer never resumes from a save. */
data class PlatinumLessonRun(
    val source: LearningSource,
    val artId: String,
    val target: Int?,
    val session: PlatinumLessonSession? = null,
) {
    val awaitingContinuation: Boolean get() = session?.awaitingContinuation == true

    fun afterSave(change: LearningChange): PlatinumLessonRun? {
        val state = change.proposed ?: return null
        val next = change.session ?: return null
        if (next.artId != artId || change.stop != null) return null
        if (next.awaitingContinuation) return copy(session = next)
        if (target == null || state.martialTraining.levelOf(artId) >= target) return null
        return copy(session = next)
    }

    fun answerContinuation(yes: Boolean, level: Int): PlatinumLessonRun? {
        val next = session?.answerContinuation(yes) ?: return null
        // A completed series needs a fresh goal. The first round still checks the source cap and costs.
        val goal = target?.let { if (level >= it) level + 1 else it }
        return copy(target = goal, session = next)
    }
}

data class LearningTechnique(
    val id: String, val name: String, val potential: Int, val duration: Int, val requirement: ActionRequirement?,
)

internal data class LanghuanTechnique(val art: String, val id: String, val name: String, val level: Int)

internal val langhuanTechniques = listOf(
    LanghuanTechnique("beiming_inner", "beiming_reabsorption", "北冥纳元", 80),
    LanghuanTechnique("lingbo_steps", "lingbo_phantom", "凌波幻影", 60),
    LanghuanTechnique("tianshan_liuyang_palm", "liuyang_unity", "六阳归一", 100),
)

/** Builds one proposed v6 state at a time. The host supplies the compare-and-save boundary. */
class PlatinumLearning private constructor(private val content: GameContent) {
    private val definition = checkNotNull(content.study)
    private val config = checkNotNull(definition.platinum)
    private val growth = PermanentGrowth(content)
    private val formal = FormalSectTraining(content)
    private val study = Study(content, growth, formal, SealTrials(content))
    private val lessons = checkNotNull(study.platinum)
    private val books = PlatinumOriginalBooks(definition)
    private val langhuan = LanghuanStudy(definition)
    private val cultivation = InnerCultivation(content, growth)
    private val martial = MartialTraining(content)
    private val arts = content.martialArts.associateBy { it.id }
    private val items = content.items.associateBy { it.id }
    private val npcs = content.npcs.associateBy { it.id }
    private val locations = content.locations.associateBy { it.id }
    private val scenes = content.scenes.associateBy { it.id }

    fun teacher(state: GameState, number: Int): LearningTeacher? {
        val npc = teacherHere(state, number) ?: return null
        val section = formal.view(state, npc.id)
        if (section == null) {
            val requirement = lessons.publicCourses(state, npc.id).requirement
            return LearningTeacher(npc.name, null, requirement,
                if (requirement == null) TeacherVisit.Lessons else TeacherVisit.Refused)
        }
        val instructor = config.instructors.single { it.npcId == npc.id }
        val tier = section.tier
        val visit = when {
            tier != null && tier >= instructor.firstTier -> TeacherVisit.Lessons
            section.promotion != null -> TeacherVisit.Promote
            section.enrollmentBlock is ActionRequirement.AlreadyInSect ->
                if (state.martialTraining.formalMembership?.sectId == XIAOYAO_SECT_ID) TeacherVisit.Xiaoyao
                else TeacherVisit.OtherSect
            section.enrollmentBlock is ActionRequirement.SectEnrollmentGender -> TeacherVisit.Refused
            tier == null && SectStudyTier.ENTRY in instructor.confirmsTiers -> TeacherVisit.Enroll
            else -> {
                // A core teacher cannot skip the advanced mentor, even for a pupil already at 200.
                val next = if (tier == null) SectStudyTier.ENTRY else SectStudyTier.entries[tier.ordinal + 1]
                val mentor = config.instructors.single { it.sectId == section.sect.id && next in it.confirmsTiers }
                TeacherVisit.Refer(npcs.getValue(mentor.npcId).name, next, mentor.npcId !in state.platinum.removed)
            }
        }
        return LearningTeacher(npc.name, section, section.enrollmentBlock, visit)
    }

    fun changeSchool(state: GameState, number: Int, next: SectStudyTier): LearningChange {
        val npc = teacherHere(state, number) ?: return LearningChange(requirement = ActionRequirement.QuestLocation)
        val training = formal.view(state, npc.id)
            ?: return LearningChange(requirement = ActionRequirement.TrainingUnavailable)
        val block = when {
            next == SectStudyTier.ENTRY && training.tier == null -> training.enrollmentBlock
            training.promotion?.tier == next -> training.promotion.requirement
            else -> ActionRequirement.TrainingUnavailable
        }
        if (block != null) return LearningChange(requirement = block)
        return LearningChange(formal.withMembership(state, training.sect.id, next))
    }

    fun openBook(state: GameState, itemId: String): LearningBook {
        if ((state.inventory[itemId] ?: 0) <= 0 || !active(state)) return LearningBook(refusal = OriginalBookRefusal.NOT_HELD)
        if (definition.books.any { it.itemId == itemId }) return LearningBook()
        val result = books.open(state, itemId)
        return LearningBook(result.state.takeUnless { it == state }, result.refusal, result.askAboutRitual)
    }

    fun confirmRitual(state: GameState, itemId: String): GameState? =
        if (active(state)) books.confirmRitual(state, itemId, true, true).takeUnless { it == state } else null

    fun options(state: GameState, source: LearningSource, session: PlatinumLessonSession? = null): List<StudyOption> {
        if (!active(state)) return emptyList()
        if (source == LearningSource.Practice) {
            return practiceCandidates(state).map { art ->
                val id = art.id
                val level = state.martialTraining.levelOf(id)
                val target = minOf(arts.getValue(id).maxLevel,
                    PlatinumStudyRules.practiceTarget(state.martialTraining.levelOf(art.basicArtId)))
                val trial = round(state, source, id)
                val goal = if (level < PlatinumStudyRules.MAX_LEVEL) PlatinumStudyRules.requiredPoints(level) * STUDY_PROGRESS_SCALE else 0
                val nextLevel = trial.proposed?.martialTraining?.levelOf(id) ?: level
                StudyOption(id, arts.getValue(id).name, level, StudyMethod.PRACTICE, null, null,
                    0, 0, 0, PlatinumStudyRules.ROUND_TIME, nextLevel, 0, goal, trial.gained * STUDY_PROGRESS_SCALE,
                    trial.requirement ?: practiceRequirement(state, art, trial.stop), target, goal, arts[id]?.sectId,
                    currentProgress = if (goal == 0) 0 else lessons.currentProgress(state, state.platinum.studyProgress, id).pointsAt(goal))
            }
        }
        val method = when (source) {
            is LearningSource.Teacher -> if (teacher(state, source.number)?.training == null) StudyMethod.LESSON else StudyMethod.SECT_LESSON
            else -> StudyMethod.READING
        }
        return resolve(state, source).map { lessons.option(state, it, method, state.platinum.studyProgress, session) }
    }

    fun round(
        state: GameState, source: LearningSource, artId: String, session: PlatinumLessonSession? = null,
        draw: (Int) -> Int = { Random.nextInt(it) },
    ): LearningChange {
        if (!active(state)) return LearningChange(requirement = ActionRequirement.TrainingUnavailable)
        val result = if (source == LearningSource.Practice) {
            lessons.practiceRound(state, state.platinum.studyProgress, artId, practiceCandidates(state), actualWeaponClass(state))
        } else {
            val course = resolve(state, source).firstOrNull { it.artId == artId }
                ?: return LearningChange(requirement = ActionRequirement.TrainingUnavailable)
            lessons.lessonRound(state, state.platinum.studyProgress, course, session, draw)
        }
        val round = result.round
        val proposed = result.state.copy(
            gameTime = state.gameTime + (round?.time ?: 0),
            platinum = result.state.platinum.copy(studyProgress = result.progress),
        ).takeUnless { it == state }
        return LearningChange(proposed, result.requirement, round?.stop, result.full, result.session,
            round?.pointsEarned ?: 0, round?.upgraded ?: false, result.attributeRequirement)
    }

    fun meditation(state: GameState): MeditationRules.Round? = if (active(state)) cultivation.platinumRound(state) else null

    fun meditate(state: GameState, round: MeditationRules.Round): LearningChange {
        if (meditation(state) != round) return LearningChange(requirement = ActionRequirement.TrainingUnavailable)
        if (state.gameTime > Long.MAX_VALUE - round.time) return LearningChange(requirement = ActionRequirement.TimeLimitReached)
        val character = state.character.copy(innerPower = round.currentInnerPower, maxInnerPower = round.maxInnerPower)
        return LearningChange(state.copy(character = character, gameTime = state.gameTime + round.time).takeUnless { it == state })
    }

    fun atShelf(state: GameState): Boolean {
        val site = locations[config.sunflowerShelf.locationId] ?: return false
        if (!active(state) || state.position.sceneId != site.sceneId) return false
        return state.position.tile == site.tile || site.objectTile?.let(state.position.tile::isAdjacentTo) == true
    }

    fun shelf(state: GameState): Pair<GameState, SunflowerShelfRefusal?>? {
        if (!atShelf(state)) return null
        val age = content.time.unitsPerYear?.let { AgeRules(it).ageAt(state.playedMillis / 1000) } ?: 14L
        val found = books.takeFromShelf(state, config.sunflowerShelf.locationId, state.platinum.morality, age) { id ->
            PlatinumGoods.byStableId(id)?.occupiesSlotPerUnit ?: (items[id]?.equipment != null)
        } ?: return null
        return found.state to found.refusal
    }

    fun atLanghuan(state: GameState): Boolean = active(state) && state.platinum.langhuan != null &&
        state.position.sceneId.contains("langhuan", ignoreCase = true) && langhuan.accessible(state)

    fun canEnterLanghuan(state: GameState): Boolean = active(state) && state.platinum.langhuan == null && langhuan.accessible(state)

    fun enterLanghuan(state: GameState): GameState? {
        if (!canEnterLanghuan(state)) return null
        val scene = scenes["world_langhuan"] ?: content.scenes.firstOrNull { it.id.contains("langhuan", ignoreCase = true) } ?: return null
        val landmarks = content.locations.filter { it.sceneId == scene.id }
        val occupied = landmarks.mapNotNull { it.objectTile }.toSet()
        val preferred = listOf(Tile(14, 16)) + landmarks.filter { it.kind == LandmarkKind.PRACTICE }.map { it.tile } +
            scene.exits.map { it.returnTile }
        val tile = (preferred.asSequence() + (0 until scene.height).asSequence().flatMap { y ->
            (0 until scene.width).asSequence().map { Tile(it, y) }
        }).firstOrNull { scene.isWalkable(it) && it !in occupied && scene.exits.none { exit -> exit.tile == it } } ?: return null
        val (inside, visit) = langhuan.enter(state, WorldPosition(scene.id, tile)) ?: return null
        return inside.copy(platinum = inside.platinum.copy(langhuan = visit))
    }

    fun leaveLanghuan(state: GameState): GameState? {
        if (!atLanghuan(state)) return null
        val visit = checkNotNull(state.platinum.langhuan)
        if (scenes[visit.returnPosition.sceneId]?.isWalkable(visit.returnPosition.tile) != true) return null
        return langhuan.leave(state, visit, state.position.sceneId)?.copy(platinum = state.platinum.copy(langhuan = null))
    }

    fun applications(state: GameState): List<ArtApplication> =
        if (active(state)) martial.applications(state, weaponType(state)) else emptyList()

    fun apply(state: GameState, action: GameAction.SetArtApplication): GameState? =
        if (active(state)) martial.applicationState(state, action, weaponType(state)) else null

    fun techniques(state: GameState, source: LearningSource): List<LearningTechnique> {
        if (!active(state)) return emptyList()
        return when (source) {
            is LearningSource.Teacher -> teacherHere(state, source.number)?.let { npc ->
                study.sectMoveOptions(state, npc.id).map { LearningTechnique(it.moveId, it.name, it.potential, it.duration, it.requirement) }
            }.orEmpty()
            is LearningSource.Book -> study.bookMoveOptions(state).filter { it.bookId == source.itemId }
                .map { LearningTechnique(it.bookId, it.name, it.potential, it.duration, it.requirement) }
            is LearningSource.Chapter -> if (source.chapter == 1 && atLanghuan(state)) {
                langhuanTechniques.filter { it.art in config.langhuanArts }.map { langhuanTechnique(state, it) }
            } else emptyList()
            LearningSource.Practice -> emptyList()
        }
    }

    fun master(state: GameState, source: LearningSource, id: String): LearningChange {
        val option = techniques(state, source).firstOrNull { it.id == id }
            ?: return LearningChange(requirement = ActionRequirement.TrainingUnavailable)
        option.requirement?.let { return LearningChange(requirement = it) }
        val training = state.martialTraining
        val learned = when (source) {
            is LearningSource.Teacher -> training.copy(masteredSectMoves = training.masteredSectMoves + id)
            is LearningSource.Book -> {
                val move = definition.books.single { it.itemId == source.itemId }.move ?: return LearningChange()
                training.copy(masteredBookMoves = training.masteredBookMoves + move.moveId)
            }
            is LearningSource.Chapter -> training.copy(masteredBookMoves = training.masteredBookMoves + id)
            LearningSource.Practice -> return LearningChange()
        }
        return LearningChange(state.copy(potential = state.potential - option.potential,
            gameTime = state.gameTime + option.duration, martialTraining = learned))
    }

    private fun langhuanTechnique(state: GameState, technique: LanghuanTechnique): LearningTechnique {
        val training = state.martialTraining
        val art = technique.art
        val basic = lessons.supportingArt(art)
        val possible = listOfNotNull(art, basic)
        val unmet = possible.firstOrNull { training.levelOf(it) < technique.level }
        val potential = 3 + (technique.level - 1) / 75
        val requirement = when {
            technique.id in training.masteredBookMoves -> ActionRequirement.BookMoveAlreadyMastered
            training.levelOf(definition.literacyArtId) < 20 ->
                ActionRequirement.MartialLevelRequired(arts.getValue(definition.literacyArtId).name, 20)
            unmet != null -> ActionRequirement.MartialLevelRequired(arts[unmet]?.name ?: unmet, technique.level)
            !state.hasSupplies -> ActionRequirement.StudyNeedsSupplies
            state.character.effectiveMaxHealth < state.character.maxHealth -> ActionRequirement.StudyWounded
            state.gameTime > Long.MAX_VALUE - PlatinumStudyRules.ROUND_TIME -> ActionRequirement.TimeLimitReached
            state.potential < potential -> ActionRequirement.PotentialMissing(potential - state.potential)
            else -> null
        }
        return LearningTechnique(technique.id, technique.name, potential, PlatinumStudyRules.ROUND_TIME, requirement)
    }

    private fun resolve(state: GameState, source: LearningSource): List<PlatinumCourse> = when (source) {
        is LearningSource.Teacher -> teacherHere(state, source.number)?.let { npc ->
            lessons.publicCourses(state, npc.id).courses + lessons.sectCourses(state, npc.id)
        }.orEmpty()
        is LearningSource.Book -> lessons.originalCourses(state, source.itemId) + lessons.standardBookCourses(state, source.itemId)
        is LearningSource.Chapter -> config.langhuanArts.mapNotNull { lessons.langhuanCourse(state, it, source.chapter, atLanghuan(state)) }
        LearningSource.Practice -> emptyList()
    }

    private fun teacherHere(state: GameState, number: Int): NpcDefinition? {
        if (!active(state)) return null
        val id = PlatinumNpcProfiles.byOriginalNumber(number)?.id ?: return null
        val npc = npcs[id] ?: return null
        val place = locations[npc.locationId] ?: return null
        if (id in state.platinum.removed || !state.position.canReachNpc(place)) return null
        return npc.takeIf { id == definition.basicTeacher.npcId || id == definition.literacyTeacher.npcId ||
            config.instructors.any { it.npcId == id } }
    }

    private fun practiceCandidates(state: GameState): List<PlatinumStudyRules.PracticeArt> {
        val equipped = weaponType(state)
        val applied = equipped?.let { martial.appliedAttackArt(state.martialTraining, it) }
        return lessons.practiceCandidates(state, applied)
    }

    private fun practiceRequirement(
        state: GameState, art: PlatinumStudyRules.PracticeArt, stop: PlatinumStudyRules.Stop?,
    ): ActionRequirement? = when (stop) {
        PlatinumStudyRules.Stop.WOUND -> ActionRequirement.StudyWounded
        PlatinumStudyRules.Stop.MISSING_BASIC, PlatinumStudyRules.Stop.BASIC_LEVEL ->
            ActionRequirement.MartialLevelRequired(arts.getValue(art.basicArtId).name, maxOf(1, state.martialTraining.levelOf(art.id)))
        PlatinumStudyRules.Stop.EXPERIENCE ->
            ActionRequirement.StudyExperienceRequired(PlatinumStudyRules.requiredExperience(state.martialTraining.levelOf(art.id)))
        PlatinumStudyRules.Stop.MAXIMUM_LEVEL -> ActionRequirement.StudyLimitReached(PlatinumStudyRules.MAX_LEVEL)
        PlatinumStudyRules.Stop.NOT_ENABLED -> ActionRequirement.ArtApplicationUnavailable
        else -> null
    }

    private fun weaponType(state: GameState) = items[state.equipped[EquipmentSlot.WEAPON]]?.equipment?.weaponType

    private fun actualWeaponClass(state: GameState): PlatinumWeaponClass? {
        val id = state.equipped[EquipmentSlot.WEAPON] ?: return null
        return PlatinumGoods.byStableId(id)?.weaponClass ?: when (weaponType(state)) {
            WeaponType.SWORD -> PlatinumWeaponClass.SWORD
            WeaponType.SABER -> PlatinumWeaponClass.SABER
            WeaponType.STAFF -> PlatinumWeaponClass.CLUB
            WeaponType.WHIP -> PlatinumWeaponClass.WHIP
            null -> null
        }
    }

    private fun active(state: GameState) = state.contentVersion == 6 && state.character.health > 0

    companion object {
        fun create(content: GameContent): PlatinumLearning? =
            if (content.contentVersion == 6 && content.study?.platinum != null) PlatinumLearning(content) else null
    }
}
