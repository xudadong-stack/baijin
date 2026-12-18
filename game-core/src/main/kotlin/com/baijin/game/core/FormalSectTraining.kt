package com.baijin.game.core

import com.baijin.game.core.content.CombatArtSlot
import com.baijin.game.core.content.GameContent
import com.baijin.game.core.content.SectStudyDefinition
import com.baijin.game.core.content.SectStudyTier
import kotlinx.serialization.Serializable

@Serializable
data class FormalSectMembership(val sectId: String, val studyTier: SectStudyTier? = null)

data class FormalSectTrainingView(
    val sect: SectStudyDefinition,
    val tier: SectStudyTier?,
    val enrollmentBlock: ActionRequirement?,
    val nextExamId: String?,
    val promotion: SectPromotion? = null,
)

data class SectPromotion(val npcId: String, val tier: SectStudyTier, val requirement: ActionRequirement?)

internal class FormalSectTraining(content: GameContent) {
    private val platinum = content.study?.platinum
    private val sects = content.study?.sects.orEmpty().associateBy { it.id }
    private val instructors = sects.values.associateBy { it.instructorNpcId }
    private val platinumInstructors = platinum?.instructors.orEmpty().associateBy { it.npcId }
    private val exams = sects.values.flatMap { sect -> sect.examQuestIds.map { it to sect } }.toMap()
    private val arts = content.martialArts.associateBy { it.id }
    private val advanceSlots = setOf(CombatArtSlot.UNARMED, CombatArtSlot.WEAPON, CombatArtSlot.LIGHTNESS, CombatArtSlot.INNER)

    fun validState(state: GameState): Boolean {
        val membership = state.martialTraining.formalMembership
        return membership == null || membership.sectId in sects ||
            (platinum != null && membership.sectId == XIAOYAO_SECT_ID && membership.studyTier == null)
    }

    fun curriculum(state: GameState): SectStudyDefinition? = state.martialTraining.formalMembership?.let { sects[it.sectId] }

    fun tier(state: GameState): SectStudyTier? = curriculum(state)?.let { tierAt(state, it) }

    fun view(state: GameState, npcId: String?): FormalSectTrainingView? {
        if (platinum != null) {
            val instructor = platinumInstructors[npcId] ?: return null
            val sect = sects.getValue(instructor.sectId)
            val tier = tierAt(state, sect)
            val joinBlock = enrollmentBlock(state, sect)
                ?: ActionRequirement.SectRequired.takeIf { SectStudyTier.ENTRY !in instructor.confirmsTiers }
            return FormalSectTrainingView(sect, tier, if (tier == null) joinBlock else null, null,
                promotion(state, npcId))
        }
        val sect = instructors[npcId] ?: return null
        val tier = tierAt(state, sect)
        return FormalSectTrainingView(sect, tier, if (tier == null) enrollmentBlock(state, sect) else null,
            tier?.let { sect.examQuestIds.getOrNull(it.ordinal) })
    }

    fun join(state: GameState, npcId: String?, action: GameAction.JoinFormalSect, changed: (GameState) -> ActionResult): ActionResult {
        val sect = instructors[npcId]?.takeIf { it.id == action.sectId && it.instructorNpcId == action.npcId }
            ?: return ActionResult.Blocked(ActionRequirement.QuestLocation)
        enrollmentBlock(state, sect)?.let { return ActionResult.Blocked(it) }
        val tier = SectStudyTier.ENTRY.takeIf { platinum != null }
        return changed(withMembership(state, sect.id, tier))
    }

    fun promotion(state: GameState, npcId: String?): SectPromotion? {
        val instructor = platinumInstructors[npcId] ?: return null
        val sect = curriculum(state)?.takeIf { it.id == instructor.sectId } ?: return null
        val current = tierAt(state, sect) ?: return null
        val next = SectStudyTier.entries.getOrNull(current.ordinal + 1) ?: return null
        if (next !in instructor.confirmsTiers) return null
        val required = current.lessonLimit
        val eligible = sect.courses.any { course ->
            arts[course.artId]?.combatSlot in advanceSlots && state.martialTraining.levelOf(course.artId) >= required
        }
        val block = if (eligible) null else ActionRequirement.MartialLevelRequired("任一本门特殊武学", required)
        return SectPromotion(instructor.npcId, next, block)
    }

    fun promote(
        state: GameState, nearbyNpc: String?, request: SectPromotion, changed: (GameState) -> ActionResult,
    ): ActionResult {
        val current = promotion(state, nearbyNpc)
            ?.takeIf { it.npcId == request.npcId && it.tier == request.tier }
            ?: return ActionResult.Blocked(ActionRequirement.TrainingUnavailable)
        current.requirement?.let { return ActionResult.Blocked(it) }
        return changed(withMembership(state, checkNotNull(state.martialTraining.formalMembership).sectId, current.tier))
    }

    fun withMembership(state: GameState, sectId: String, tier: SectStudyTier?): GameState =
        state.copy(martialTraining = state.martialTraining.copy(formalMembership = FormalSectMembership(sectId, tier)))

    fun examinationBlock(state: GameState, questId: String): ActionRequirement? {
        val sect = exams[questId] ?: return null
        if (platinum != null) return ActionRequirement.QuestUnavailable
        if (state.martialTraining.formalMembership?.sectId != sect.id) return ActionRequirement.SectRequired
        val index = sect.examQuestIds.indexOf(questId)
        if (index > 0 && state.questRounds[sect.examQuestIds[index - 1]]?.stage != QuestStage.TURNED_IN) {
            return ActionRequirement.StudyExamPreviousRequired
        }
        val level = SectStudyTier.entries[index].lessonLimit
        return if (sect.courses.any { arts[it.artId]?.combatSlot in advanceSlots && state.martialTraining.levelOf(it.artId) >= level }) null
            else ActionRequirement.MartialLevelRequired("任一本门特殊武学", level)
    }

    fun permitsExamBattle(state: GameState, questId: String?): Boolean =
        questId !in exams || platinum == null && state.questRounds[questId]?.stage == QuestStage.IN_PROGRESS

    private fun tierAt(state: GameState, sect: SectStudyDefinition): SectStudyTier? {
        if (state.martialTraining.formalMembership?.sectId != sect.id) return null
        state.martialTraining.formalMembership.studyTier?.let { return it }
        val examIds = if (platinum != null && sect.id == "taiji" && sect.examQuestIds.isEmpty()) {
            listOf("taiji_advanced_exam", "taiji_core_exam")
        } else sect.examQuestIds
        val passed = examIds.takeWhile { state.questRounds[it]?.stage == QuestStage.TURNED_IN }.size
        return SectStudyTier.entries[passed]
    }

    private fun enrollmentBlock(state: GameState, sect: SectStudyDefinition): ActionRequirement? {
        if (platinum != null && state.martialTraining.formalMembership?.sectId == XIAOYAO_SECT_ID) {
            return ActionRequirement.AlreadyInSect("逍遥派")
        }
        curriculum(state)?.let { return ActionRequirement.AlreadyInSect(it.name) }
        return sect.requiredGender?.takeIf {
            it != state.character.gender || platinum != null && state.originalGenderValue == 2
        }?.let(ActionRequirement::SectEnrollmentGender)
    }
}
