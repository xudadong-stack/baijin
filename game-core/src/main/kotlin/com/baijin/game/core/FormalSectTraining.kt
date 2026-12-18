package com.baijin.game.core

import com.baijin.game.core.content.CombatArtSlot
import com.baijin.game.core.content.GameContent
import com.baijin.game.core.content.SectStudyDefinition
import com.baijin.game.core.content.SectStudyTier
import kotlinx.serialization.Serializable

@Serializable
data class FormalSectMembership(val sectId: String)

data class FormalSectTrainingView(
    val sect: SectStudyDefinition,
    val tier: SectStudyTier?,
    val enrollmentBlock: ActionRequirement?,
    val nextExamId: String?,
)

internal class FormalSectTraining(content: GameContent) {
    private val sects = content.study?.sects.orEmpty().associateBy { it.id }
    private val instructors = sects.values.associateBy { it.instructorNpcId }
    private val exams = sects.values.flatMap { sect -> sect.examQuestIds.map { it to sect } }.toMap()
    private val arts = content.martialArts.associateBy { it.id }
    private val advanceSlots = setOf(CombatArtSlot.UNARMED, CombatArtSlot.WEAPON, CombatArtSlot.LIGHTNESS, CombatArtSlot.INNER)

    fun validState(state: GameState): Boolean {
        val membership = state.martialTraining.formalMembership
        return membership == null || membership.sectId in sects
    }

    fun curriculum(state: GameState): SectStudyDefinition? = state.martialTraining.formalMembership?.let { sects[it.sectId] }

    fun tier(state: GameState): SectStudyTier? = curriculum(state)?.let { tierAt(state, it) }

    fun view(state: GameState, npcId: String?): FormalSectTrainingView? {
        val sect = instructors[npcId] ?: return null
        val tier = tierAt(state, sect)
        return FormalSectTrainingView(sect, tier, if (tier == null) enrollmentBlock(state, sect) else null,
            tier?.let { sect.examQuestIds.getOrNull(it.ordinal) })
    }

    fun join(state: GameState, npcId: String?, action: GameAction.JoinFormalSect, changed: (GameState) -> ActionResult): ActionResult {
        val sect = instructors[npcId]?.takeIf { it.id == action.sectId && it.instructorNpcId == action.npcId }
            ?: return ActionResult.Blocked(ActionRequirement.QuestLocation)
        enrollmentBlock(state, sect)?.let { return ActionResult.Blocked(it) }
        return changed(state.copy(martialTraining = state.martialTraining.copy(formalMembership = FormalSectMembership(sect.id))))
    }

    fun examinationBlock(state: GameState, questId: String): ActionRequirement? {
        val sect = exams[questId] ?: return null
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
        questId !in exams || state.questRounds[questId]?.stage == QuestStage.IN_PROGRESS

    private fun tierAt(state: GameState, sect: SectStudyDefinition): SectStudyTier? {
        if (state.martialTraining.formalMembership?.sectId != sect.id) return null
        val passed = sect.examQuestIds.takeWhile { state.questRounds[it]?.stage == QuestStage.TURNED_IN }.size
        return SectStudyTier.entries[passed]
    }

    private fun enrollmentBlock(state: GameState, sect: SectStudyDefinition): ActionRequirement? {
        curriculum(state)?.let { return ActionRequirement.AlreadyInSect(it.name) }
        return sect.requiredGender?.takeIf { it != state.character.gender }?.let(ActionRequirement::SectEnrollmentGender)
    }
}
