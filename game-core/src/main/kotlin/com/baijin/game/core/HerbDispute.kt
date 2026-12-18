package com.baijin.game.core

import com.baijin.game.core.content.GameContent
import com.baijin.game.core.content.NpcDefinition
import com.baijin.game.core.content.QuestReward
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

@Serializable
enum class HerbDisputeStage {
    @SerialName("herb_dispute_opened") INVESTIGATE,
    @SerialName("herb_dispute_heard_carrier") HEARD,
    @SerialName("herb_dispute_backed_physician") HUNT,
    @SerialName("herb_dispute_report_pending") REPORT,
    @SerialName("herb_dispute_reported") REPORTED,
    @SerialName("herb_dispute_carrier_killed") HUNT_DONE,
    @SerialName("herb_dispute_target_gone") TARGET_GONE,
}

enum class HerbDisputeChoice { OPEN, BACK_PHYSICIAN, REPORT, SUBMIT_REPORT }

data class HerbDisputeView(
    val stage: HerbDisputeStage?,
    val carrier: String,
    val place: String,
    val reward: QuestReward,
    val physicianHere: Boolean,
    val constableHere: Boolean,
    val constableGone: Boolean,
    val wanted: Boolean,
    val canReport: Boolean,
)

internal class HerbDispute(content: GameContent) {
    private val config = content.herbDispute
    private val npcs = content.npcs.associateBy { it.id }
    private val locations = content.locations.associateBy { it.id }

    fun present(state: GameState, npc: NpcDefinition) = npc.id != config?.carrierId || state.story.herbDispute != null

    fun heard(state: GameState, npcId: String): GameState =
        if (npcId == config?.carrierId && state.story.herbDispute == HerbDisputeStage.INVESTIGATE) {
            state.copy(story = state.story.copy(herbDispute = HerbDisputeStage.HEARD, heardHerbCarrier = true))
        } else state

    fun validState(state: GameState): Boolean {
        val progress = state.story.herbDispute
        val rule = config ?: return progress == null && !state.story.heardHerbCarrier
        val carrierDead = rule.carrierId in state.story.deaths
        return when (progress) {
            null, HerbDisputeStage.INVESTIGATE -> !carrierDead && !state.story.heardHerbCarrier
            HerbDisputeStage.HEARD, HerbDisputeStage.HUNT -> !carrierDead && state.story.heardHerbCarrier
            HerbDisputeStage.REPORT, HerbDisputeStage.REPORTED -> state.story.heardHerbCarrier
            HerbDisputeStage.HUNT_DONE -> carrierDead && state.story.heardHerbCarrier
            HerbDisputeStage.TARGET_GONE -> carrierDead
        }
    }

    private fun canReport(state: GameState) = state.story.herbDispute == HerbDisputeStage.HEARD ||
        (state.story.herbDispute == HerbDisputeStage.TARGET_GONE && state.story.heardHerbCarrier)

    fun view(state: GameState, npcId: String?): HerbDisputeView? {
        val rule = config ?: return null
        val carrier = npcs.getValue(rule.carrierId)
        return HerbDisputeView(state.story.herbDispute, carrier.name, locations.getValue(carrier.locationId).name, rule.reward,
            npcId == rule.physicianId, npcId == rule.constableId, rule.constableId in state.story.deaths,
            state.story.wantedIncidents.isNotEmpty(), canReport(state))
    }

    fun choose(state: GameState, nearbyNpcId: String?, choice: HerbDisputeChoice, changed: (GameState) -> ActionResult): ActionResult {
        val rule = config ?: return ActionResult.Blocked(ActionRequirement.HerbDisputeUnavailable)
        val stage = state.story.herbDispute
        val relevantNpc = if (choice == HerbDisputeChoice.SUBMIT_REPORT) rule.constableId else rule.physicianId
        if (nearbyNpcId != relevantNpc) return ActionResult.Blocked(ActionRequirement.QuestLocation)
        val next = when (choice) {
            HerbDisputeChoice.OPEN -> HerbDisputeStage.INVESTIGATE.takeIf { stage == null }
            HerbDisputeChoice.BACK_PHYSICIAN -> HerbDisputeStage.HUNT.takeIf { stage == HerbDisputeStage.HEARD && rule.carrierId !in state.story.deaths }
            HerbDisputeChoice.REPORT -> {
                if (rule.constableId in state.story.deaths) {
                    return ActionResult.Blocked(ActionRequirement.NpcServicesClosed(npcs.getValue(rule.constableId).name))
                }
                HerbDisputeStage.REPORT.takeIf { canReport(state) }
            }
            HerbDisputeChoice.SUBMIT_REPORT -> {
                if (state.story.wantedIncidents.isNotEmpty()) return ActionResult.Blocked(ActionRequirement.HerbReportSuspended)
                HerbDisputeStage.REPORTED.takeIf { stage == HerbDisputeStage.REPORT }
            }
        } ?: return ActionResult.Blocked(ActionRequirement.HerbDisputeUnavailable)
        val reputation = if (next == HerbDisputeStage.REPORTED) (state.story.reputation.toLong() + 5).coerceAtMost(Int.MAX_VALUE.toLong()).toInt()
            else state.story.reputation
        return changed(state.copy(story = state.story.copy(herbDispute = next, reputation = reputation)))
    }

    fun kill(state: GameState, encounterId: String, changed: (GameState) -> ActionResult): ActionResult {
        val rule = config?.takeIf { it.encounterId == encounterId } ?: return changed(state)
        if (state.story.herbDispute != HerbDisputeStage.HUNT) {
            val progress = when (state.story.herbDispute) {
                HerbDisputeStage.INVESTIGATE, HerbDisputeStage.HEARD -> HerbDisputeStage.TARGET_GONE
                else -> state.story.herbDispute
            }
            return changed(state.copy(story = state.story.copy(herbDispute = progress)))
        }
        val reward = rule.reward
        if (state.coins > Int.MAX_VALUE - reward.coins || state.potential > Int.MAX_VALUE - reward.potential ||
            state.experience > Int.MAX_VALUE - reward.experience) return ActionResult.Blocked(ActionRequirement.RewardLimit)
        val inventory = state.inventory.toMutableMap()
        for ((itemId, quantity) in reward.items) {
            val before = inventory[itemId] ?: 0
            if (before > Int.MAX_VALUE - quantity) return ActionResult.Blocked(ActionRequirement.InventoryFull)
            inventory[itemId] = before + quantity
        }
        return changed(state.copy(story = state.story.copy(herbDispute = HerbDisputeStage.HUNT_DONE), inventory = inventory,
            coins = state.coins + reward.coins, potential = state.potential + reward.potential, experience = state.experience + reward.experience))
    }
}
