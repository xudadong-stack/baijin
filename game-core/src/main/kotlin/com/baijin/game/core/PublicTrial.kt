package com.baijin.game.core

import com.baijin.game.core.content.GameContent

data class PublicTrialView(
    val encounterId: String,
    val atEnrollment: Boolean,
    val prepared: Boolean,
    val completed: Boolean,
    val enrollmentBlock: ActionRequirement?,
)

internal val GameState.hasPublicQualification: Boolean get() = publicTrialConfirmed

internal class PublicTrial(content: GameContent) {
    private val rule = content.publicTrial
    private val basic = content.martialArts.firstOrNull { it.id == rule?.basicArtId }

    fun validState(state: GameState): Boolean {
        if (state.publicTrialConfirmed && (!state.publicTrialPrepared || !state.trialTurnedIn)) return false
        return !state.publicTrialPrepared || (rule != null && state.martialTraining.levelOf(rule.basicArtId) >= rule.minimumLevel)
    }

    fun view(state: GameState, npcId: String?): PublicTrialView? {
        val rule = rule ?: return null
        return PublicTrialView(rule.encounterId, npcId == rule.enrollmentNpcId, state.publicTrialPrepared,
            state.trialTurnedIn, enrollmentBlock(state))
    }

    fun enroll(state: GameState, npcId: String?, changed: (GameState) -> ActionResult): ActionResult {
        if (rule == null || npcId != rule.enrollmentNpcId) return ActionResult.Blocked(ActionRequirement.QuestLocation)
        enrollmentBlock(state)?.let { return ActionResult.Blocked(it) }
        return changed(state.copy(publicTrialPrepared = true))
    }

    private fun enrollmentBlock(state: GameState): ActionRequirement? {
        val rule = rule ?: return ActionRequirement.PublicTrialEnrollmentRequired
        if (state.publicTrialPrepared || state.trialTurnedIn) return ActionRequirement.PublicTrialAlreadyEnrolled
        if (state.martialTraining.levelOf(rule.basicArtId) < rule.minimumLevel) {
            return ActionRequirement.MartialLevelRequired(checkNotNull(basic).name, rule.minimumLevel)
        }
        return null
    }

    fun permits(state: GameState, encounterId: String) =
        encounterId != rule?.encounterId || (state.publicTrialPrepared && !state.trialTurnedIn)

    fun confirm(state: GameState, encounterId: String) =
        if (encounterId == rule?.encounterId && state.publicTrialPrepared) {
            state.copy(trialTurnedIn = true, publicTrialConfirmed = true)
        } else state
}
