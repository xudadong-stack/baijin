package com.baijin.game.core

import com.baijin.game.core.content.GameContent
import kotlinx.serialization.Serializable

@Serializable
enum class GateChoice { PUBLISH_RECORD, SEAL_NAMES }

@Serializable
enum class Ending { PUBLIC_RECORD, RESTITUTION, GATE_ARCHIVE }

@Serializable
data class FinaleProgress(
    val choice: GateChoice? = null,
    val ending: Ending? = null,
    val firstWinGameTime: Long? = null,
    val platinumEnding: FinaleOpponent? = null,
) {
    val completed: Boolean get() = ending != null || platinumEnding != null
}

@Serializable
enum class FinaleOpponent(val npcNumber: Int, val npcId: String, val canReturnBeforeBattle: Boolean = false) {
    WOSHISHUI(126, "finale_woshishui"),
    DONGFANG_QIUBAI(127, "finale_dongfang_qiubai"),
    DAODE_MONK(128, "finale_daode_monk", canReturnBeforeBattle = true),
}

object PlatinumFinale {
    const val LOCATION_ID = "time_end_finale"
    const val TOWN_MONK_NUMBER = 12

    private val byNpcId = FinaleOpponent.entries.associateBy { it.npcId }

    fun isAtEntrance(state: GameState, content: GameContent): Boolean =
        content.locations.any { it.id == LOCATION_ID && state.position == WorldPosition(it.sceneId, it.tile) }

    fun opponentAt(state: GameState, content: GameContent): FinaleOpponent? =
        if (isAtEntrance(state, content)) opponent(
            state.sealTrials, state.finale, state.platinum.morality, PlatinumNpcProfiles.TOWN_MONK_ID in state.platinum.removed,
        ) else null

    fun opponent(
        seals: SealTrialProgress,
        progress: FinaleProgress,
        playerMorality: Int,
        townMonkKilled: Boolean,
    ): FinaleOpponent? {
        if (!SectStones.complete(seals) || progress.completed) return null
        return when {
            playerMorality < 100 && townMonkKilled -> FinaleOpponent.DAODE_MONK
            playerMorality >= 160 -> FinaleOpponent.DONGFANG_QIUBAI
            else -> FinaleOpponent.WOSHISHUI
        }
    }

    fun opponentForBattle(npcId: String): FinaleOpponent? = byNpcId[npcId]

    /** The caller supplies the opponent stored at the start of the winning battle. */
    fun recordVictory(progress: FinaleProgress, opponent: FinaleOpponent, gameTime: Long): FinaleProgress =
        if (progress.completed) progress else progress.copy(platinumEnding = opponent, firstWinGameTime = gameTime)

    fun validProgress(seals: SealTrialProgress, progress: FinaleProgress, gameTime: Long): Boolean {
        val winTime = progress.firstWinGameTime
        if (progress.platinumEnding != null) {
            return progress.ending == null && winTime != null && winTime in 0L..gameTime && SectStones.complete(seals)
        }
        return winTime == null || (progress.ending != null && winTime in 0L..gameTime)
    }
}

enum class FinaleSite { CHOICE, ARENA }

data class FinaleView(val progress: FinaleProgress, val site: FinaleSite?, val encounterId: String)

internal class Finale(content: GameContent) {
    private val rule = content.finale
    private val choicePlace = content.locations.firstOrNull { it.id == rule?.choiceLocationId }
    private val arena = content.locations.firstOrNull { it.id == rule?.arenaLocationId }
    private val opponent = content.formalBattles.firstOrNull { it.id == rule?.encounterId }?.npcId
        ?.let { id -> content.npcs.firstOrNull { it.id == id } }

    fun validState(state: GameState): Boolean {
        if (rule == null) return state.finale == FinaleProgress()
        val firstWinTime = state.finale.firstWinGameTime
        if (firstWinTime != null && (state.finale.ending == null || firstWinTime !in 0L..state.gameTime)) return false
        return (state.finale.ending == null && state.position.sceneId != arena?.sceneId) || gateBlock(state) == null
    }

    fun view(state: GameState, locationId: String?): FinaleView? {
        val rule = rule ?: return null
        val site = when {
            locationId == rule.choiceLocationId -> FinaleSite.CHOICE
            opponentAt(state) != null -> FinaleSite.ARENA
            else -> null
        }
        return FinaleView(state.finale, site, rule.encounterId)
    }

    fun gateBlock(state: GameState, exitId: String): ActionRequirement? =
        if (exitId == rule?.gateExitId) gateBlock(state) else null

    private fun gateBlock(state: GameState): ActionRequirement.FinaleGateRequired? {
        val missingSeal = !state.sealTrials.verified
        val missingChoice = state.finale.choice == null
        return if (missingSeal || missingChoice) ActionRequirement.FinaleGateRequired(missingSeal, missingChoice) else null
    }

    fun choose(state: GameState, choice: GateChoice, changed: (GameState) -> ActionResult): ActionResult {
        if (choicePlace == null || state.position != WorldPosition(choicePlace.sceneId, choicePlace.tile)) {
            return ActionResult.Blocked(ActionRequirement.QuestLocation)
        }
        if (state.finale.choice != null) return ActionResult.Blocked(ActionRequirement.FinaleAlreadyChosen)
        return changed(state.copy(finale = state.finale.copy(choice = choice)))
    }

    fun isEncounter(id: String) = id == rule?.encounterId

    fun opponentAt(state: GameState) = opponent?.takeIf {
        arena != null && state.position.canReachNpc(arena) && gateBlock(state) == null
    }

    fun marker(sceneId: String): NpcMarker? {
        val place = arena?.takeIf { it.sceneId == sceneId } ?: return null
        val occupied = place.objectTile ?: return null
        val monk = opponent ?: return null
        return NpcMarker(monk.name, occupied, place.tile, monk.id)
    }

    fun win(state: GameState, encounterId: String): GameState {
        if (!isEncounter(encounterId) || state.finale.ending != null) return state
        check(gateBlock(state) == null)
        val story = state.story
        val noWanted = story.wantedIncidents.isEmpty()
        val ending = when {
            state.finale.choice == GateChoice.PUBLISH_RECORD && story.herbDispute == HerbDisputeStage.REPORTED &&
                story.reputation >= 0 && noWanted -> Ending.PUBLIC_RECORD
            story.clearedIncidents.isNotEmpty() && noWanted -> Ending.RESTITUTION
            else -> Ending.GATE_ARCHIVE
        }
        return state.copy(finale = state.finale.copy(ending = ending, firstWinGameTime = state.gameTime))
    }
}
