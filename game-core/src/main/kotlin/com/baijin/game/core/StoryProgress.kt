package com.baijin.game.core

import com.baijin.game.core.content.GameContent
import com.baijin.game.core.content.NpcDefinition
import com.baijin.game.core.content.OpeningSparringDefinition
import kotlinx.serialization.Serializable

@Serializable
data class StoryState(
    val reputation: Int = 0,
    val deaths: Map<String, String> = emptyMap(),
    val clearedIncidents: Set<String> = emptySet(),
    val closedQuests: Map<String, String> = emptyMap(),
    val herbDispute: HerbDisputeStage? = null,
    val heardHerbCarrier: Boolean = false,
) {
    val wantedIncidents: Set<String> get() = deaths.values.toSet() - clearedIncidents
}

enum class Disposition { SPARE, KILL }

data class DispositionView(val name: String, val reputationLoss: Int, val closedQuestNames: List<String>)

data class RestitutionView(val eventId: String, val name: String, val cost: ExchangeItem)

internal class StoryProgress(content: GameContent) {
    private val npcs = content.npcs.associateBy { it.id }
    private val quests = content.quests.associateBy { it.id }
    private val effects = content.formalBattles.mapNotNull { battle ->
        battle.defeatDisposition?.let { it.deathEventId to battle.npcId }
    }.toMap()
    private val restitution = content.restitution
    private val compensationItem = content.items.firstOrNull { it.id == restitution?.cost?.itemId }

    fun present(state: GameState, npc: NpcDefinition) = npc.id !in state.story.deaths

    fun validState(state: GameState): Boolean = state.story.deaths.all { (npcId, eventId) -> effects[eventId] == npcId } &&
        state.story.clearedIncidents.all { it in state.story.deaths.values } &&
        state.story.closedQuests.all { (quest, npc) -> quest in quests && npc in state.story.deaths }

    private fun closures(state: GameState, npcId: String): Set<String> = quests.values.filter { quest ->
        val round = state.questRounds[quest.id]
        val unfinished = round?.stage != QuestStage.TURNED_IN || quest.repeats
        val objective = quest.objectives.firstOrNull { it.id == round?.objectiveId }
        unfinished && (quest.giverNpcId == npcId || quest.turnInNpcId == npcId || objective?.npcId == npcId)
    }.mapTo(mutableSetOf()) { it.id }

    fun view(state: GameState, battle: OpeningSparringDefinition): DispositionView? {
        val effect = battle.defeatDisposition ?: return null
        return DispositionView(npcs.getValue(battle.npcId).name, effect.reputationLoss,
            closures(state, battle.npcId).map { quests.getValue(it).name })
    }

    fun kill(state: GameState, battle: OpeningSparringDefinition): GameState {
        val effect = checkNotNull(battle.defeatDisposition)
        val story = state.story
        return state.copy(story = story.copy(
            reputation = (story.reputation.toLong() - effect.reputationLoss).coerceAtLeast(Int.MIN_VALUE.toLong()).toInt(),
            deaths = story.deaths + (battle.npcId to effect.deathEventId),
            closedQuests = story.closedQuests + closures(state, battle.npcId).associateWith { battle.npcId },
        ))
    }

    fun restitutionViews(state: GameState, npcId: String?): List<RestitutionView> {
        val rule = restitution ?: return emptyList()
        if (npcId != rule.npcId) return emptyList()
        val item = checkNotNull(compensationItem)
        val cost = ExchangeItem(item, rule.cost.quantity, state.availableQuantity(item.id))
        return state.story.wantedIncidents.map { id -> RestitutionView(id, npcs.getValue(effects.getValue(id)).name, cost) }
    }

    fun pay(state: GameState, npcId: String?, eventId: String, changed: (GameState) -> ActionResult): ActionResult {
        val fee = restitutionViews(state, npcId).firstOrNull { it.eventId == eventId }
            ?: return ActionResult.Blocked(ActionRequirement.RestitutionUnavailable)
        val cost = fee.cost
        if (cost.available < cost.quantity) {
            return ActionResult.Blocked(ActionRequirement.ExchangeItemsMissing(cost.item.name, cost.quantity, cost.available))
        }
        val count = state.inventory.getValue(cost.item.id) - cost.quantity
        val inventory = if (count == 0) state.inventory - cost.item.id else state.inventory + (cost.item.id to count)
        return changed(state.copy(inventory = inventory, story = state.story.copy(clearedIncidents = state.story.clearedIncidents + eventId)))
    }
}
