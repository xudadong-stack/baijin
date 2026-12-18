package com.baijin.game.core

import com.baijin.game.core.content.GameContent
import com.baijin.game.core.content.ItemDefinition
import com.baijin.game.core.content.LandmarkKind
import kotlin.random.Random

data class GatheringView(val kind: LandmarkKind, val reward: ItemDefinition, val remainingTime: Long, val healthCost: Int)

data class ExchangeItem(val item: ItemDefinition, val quantity: Int, val available: Int)

data class ExchangeView(val costs: List<ExchangeItem>, val reward: ExchangeItem, val block: ActionRequirement?)

internal class ExplorationActivities(content: GameContent) {
    private val gatheringSites = content.gatheringSites.associateBy { it.locationId }
    private val locations = content.locations.filter { it.id in gatheringSites }.associateBy { it.id }
    private val exchanges = content.exchanges.associateBy { it.npcId }
    private val items = content.items.associateBy { it.id }
    private val quests = content.quests.associateBy { it.id }
    private val tokenIds = content.sectTokenItems.values.toSet()
    private val introductionQuestId = content.openingTraining?.staff?.questId

    fun validState(state: GameState) = state.gatheringReadyAt.all { (id, next) ->
        (gatheringSites[id]?.cooldown ?: 0) > 0 && next > 0
    }

    fun routeBlock(state: GameState, questId: String?, trialRequired: Boolean, tokenMinimum: Int = 0): ActionRequirement? {
        if (questId != null && !state.completedQuestRound(questId)) {
            return ActionRequirement.ExplorationQuestRequired(quests.getValue(questId).name)
        }
        if (trialRequired && !state.trialTurnedIn) return ActionRequirement.ExplorationTrialRequired
        val tokenCount = tokenIds.count { state.inventory.containsKey(it) }
        if (tokenCount < tokenMinimum) return ActionRequirement.ExplorationTokensRequired(tokenCount, tokenMinimum)
        return null
    }

    fun gatheringView(state: GameState, locationId: String?): GatheringView? {
        val location = locations[locationId] ?: return null
        val site = gatheringSites.getValue(location.id)
        val remaining = ((state.gatheringReadyAt[location.id] ?: 0) - state.gameTime).coerceAtLeast(0)
        return GatheringView(checkNotNull(location.kind), items.getValue(site.reward.itemId), remaining, site.healthCost)
    }

    fun gather(state: GameState, seed: Long, changed: (GameState, Int) -> ActionResult): ActionResult {
        val location = locations.values.firstOrNull { state.position == WorldPosition(it.sceneId, it.tile) }
            ?: return ActionResult.Blocked(ActionRequirement.GatheringUnavailable)
        val site = gatheringSites.getValue(location.id)
        val remaining = checkNotNull(gatheringView(state, location.id)).remainingTime
        if (remaining > 0) return ActionResult.Blocked(ActionRequirement.GatheringRest(remaining))
        val missing = site.tools.filter { state.availableQuantity(it) < 1 }
        if (missing.isNotEmpty()) return ActionResult.Blocked(ActionRequirement.GatheringToolsMissing(missing.map { items.getValue(it).name }))
        if (state.character.health < site.healthCost) {
            return ActionResult.Blocked(ActionRequirement.GatheringHealth(site.healthCost, state.character.health))
        }
        if (state.gameTime > Long.MAX_VALUE - site.duration - site.cooldown) {
            return ActionResult.Blocked(ActionRequirement.TimeLimitReached)
        }
        val caught = site.chancePercent == 100 || Random(seed).nextInt(100) < site.chancePercent
        val amount = state.inventory[site.reward.itemId] ?: 0
        if (caught && amount > Int.MAX_VALUE - site.reward.quantity) return ActionResult.Blocked(ActionRequirement.InventoryFull)
        return changed(state.copy(
            character = state.character.copy(health = state.character.health - site.healthCost),
            inventory = if (caught) state.inventory + (site.reward.itemId to amount + site.reward.quantity) else state.inventory,
            gatheringReadyAt = if (site.cooldown > 0) {
                state.gatheringReadyAt + (site.locationId to state.gameTime + site.duration + site.cooldown)
            } else state.gatheringReadyAt,
        ), site.duration)
    }

    fun exchangeView(state: GameState, npcId: String): ExchangeView? {
        val exchange = exchanges[npcId] ?: return null
        val costs = exchange.costs.map { ExchangeItem(items.getValue(it.itemId), it.quantity, state.availableQuantity(it.itemId)) }
        val result = exchange.reward
        val rewardCount = state.inventory[result.itemId] ?: 0
        val questId = exchange.requiredCompletedQuestId.takeUnless { it == introductionQuestId && state.hasPublicQualification }
        val block = routeBlock(state, questId, exchange.requiresTrialCompletion)
            ?: costs.firstOrNull { it.available < it.quantity }?.let {
                ActionRequirement.ExchangeItemsMissing(it.item.name, it.quantity, it.available)
            } ?: ActionRequirement.InventoryFull.takeIf { rewardCount > Int.MAX_VALUE - result.quantity }
        return ExchangeView(costs, ExchangeItem(items.getValue(result.itemId), result.quantity, rewardCount), block)
    }

    fun exchange(
        state: GameState, nearbyNpc: String?, npcId: String, changed: (GameState) -> ActionResult,
    ): ActionResult {
        if (npcId != nearbyNpc) return ActionResult.Blocked(ActionRequirement.QuestLocation)
        val trade = exchangeView(state, npcId) ?: return ActionResult.Blocked(ActionRequirement.ExchangeUnavailable)
        trade.block?.let { return ActionResult.Blocked(it) }
        val inventory = state.inventory.toMutableMap()
        for (cost in trade.costs) {
            val remaining = inventory.getValue(cost.item.id) - cost.quantity
            if (remaining == 0) inventory.remove(cost.item.id) else inventory[cost.item.id] = remaining
        }
        inventory[trade.reward.item.id] = trade.reward.available + trade.reward.quantity
        return changed(state.copy(inventory = inventory))
    }
}

private fun GameState.completedQuestRound(questId: String): Boolean =
    questRounds[questId]?.let { it.number > 1 || it.stage == QuestStage.TURNED_IN } == true
