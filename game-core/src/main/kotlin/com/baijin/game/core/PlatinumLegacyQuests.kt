package com.baijin.game.core

import com.baijin.game.core.content.GameContent
import com.baijin.game.core.content.NpcDefinition
import com.baijin.game.core.content.OpeningSparringDefinition
import com.baijin.game.core.content.QuestDefinition
import com.baijin.game.core.content.QuestObjective
import kotlin.random.Random

data class LegacyCommissionView(
    val questId: String,
    val title: String,
    val round: QuestRound,
    val contactNpcId: String,
    val instruction: String,
    val confirmation: String,
    val requirement: ActionRequirement?,
)

data class LegacyCommissionSettlement(
    val state: GameState,
    val notice: String? = null,
    val requirement: ActionRequirement? = null,
)

data class LegacyPursuitBattle(
    val round: PursuitRound,
    val npc: NpcDefinition,
    val definition: OpeningSparringDefinition,
)

data class LegacyPursuitSettlement(
    val state: GameState,
    val victory: SparringResult.Victory? = null,
    val requirement: ActionRequirement? = null,
)

/** Uses archived content only to finish rounds that were actually accepted in version 5. */
class PlatinumLegacyQuests(legacy: GameContent, private val formal: GameContent) {
    private val quests = legacy.quests.filter { it.id in setOf("town_visit", "mending_cloth") }
        .associateBy { it.id }
    private val legacyNpcs = legacy.npcs.associateBy { it.id }
    private val locations = formal.locations.associateBy { it.id }
    private val residents = formal.npcs.associateBy { it.id }
    private val items = formal.items.associateBy { it.id }
    private val pursuit = Pursuit(legacy)
    private val growth = PermanentGrowth(legacy)

    fun commissions(state: GameState): List<LegacyCommissionView> {
        if (state.contentVersion != formal.contentVersion) return emptyList()
        return quests.values.mapNotNull { quest -> commission(state, quest) }
    }

    fun commissionAt(state: GameState, npcId: String): LegacyCommissionView? {
        if (!nearby(state, npcId)) return null
        return commissions(state).firstOrNull { view ->
            view.contactNpcId == npcId || quests.getValue(view.questId).giverNpcId == npcId
        }
    }

    fun confirmCommission(
        state: GameState, npcId: String, expected: LegacyCommissionView,
    ): LegacyCommissionSettlement? {
        val quest = quests[expected.questId] ?: return null
        val view = commission(state, quest) ?: return null
        if (!nearby(state, npcId) || npcId != view.contactNpcId || expected.round != view.round) return null
        view.requirement?.let { return LegacyCommissionSettlement(state, requirement = it) }
        val objective = quest.objectives.first { it.id == view.round.objectiveId }
        val round = view.round
        val payment = round.commission ?: objective.commissionTarget?.draw(
            state.experience, state.character.luck, growth.value(state, Attribute.INSIGHT),
            Random(31L * round.number + round.objectiveId.hashCode()),
        )
        val experience = payment?.experience ?: quest.reward.experience
        val potential = payment?.potential ?: quest.reward.potential
        val coins = quest.reward.coins
        if (!canCredit(state, coins, experience, potential)) {
            return LegacyCommissionSettlement(state, requirement = ActionRequirement.RewardLimit)
        }
        val inventory = state.inventory.toMutableMap()
        for (cost in quest.turnInItems) {
            val itemId = activeItemId(cost.itemId)
            val remaining = inventory.getValue(itemId) - cost.quantity
            if (remaining == 0) inventory.remove(itemId) else inventory[itemId] = remaining
        }
        val settledRound = round.copy(stage = QuestStage.TURNED_IN, commission = payment)
        return LegacyCommissionSettlement(
            state.copy(coins = state.coins + coins, experience = state.experience + experience,
                potential = state.potential + potential, inventory = inventory,
                questRounds = state.questRounds + (quest.id to settledRound)),
            notice = objective.completionText,
        )
    }

    fun pursuitView(state: GameState): PursuitView? {
        if (state.contentVersion != formal.contentVersion || state.pursuitRound == null || state.platinum.pursuit != null) return null
        return pursuit.view(state)
    }

    fun blocksNewPursuit(state: GameState): Boolean = when (pursuitView(state)?.status) {
        PursuitStatus.ACTIVE, PursuitStatus.COOLDOWN -> true
        else -> false
    }

    fun pursuitMarker(state: GameState, sceneId: String): NpcMarker? =
        if (pursuitView(state)?.status == PursuitStatus.ACTIVE) pursuit.marker(state, sceneId) else null

    fun pursuitBattleAt(state: GameState, encounterId: String): LegacyPursuitBattle? {
        if (pursuitView(state)?.status != PursuitStatus.ACTIVE || !pursuit.canStart(state, encounterId)) return null
        val npc = pursuit.targetAt(state) ?: return null
        val definition = pursuit.encounter(encounterId) ?: return null
        return LegacyPursuitBattle(checkNotNull(state.pursuitRound), npc, definition)
    }

    fun completePursuit(state: GameState, battle: SavedSparring): LegacyPursuitSettlement? {
        val fight = battle.fight
        if (state.contentVersion != formal.contentVersion || state.platinum.pursuit != null ||
            battle.result != null || fight.outcome != SparringOutcome.VICTORY || !pursuit.matchesBattle(state, battle)
        ) return null
        val definition = pursuit.encounter(fight.encounterId) ?: return null
        val round = pursuit.complete(state, fight.encounterId) ?: return null
        if (!canCredit(state, round.totalCoins, round.experience, round.potential)) {
            return LegacyPursuitSettlement(state, requirement = ActionRequirement.RewardLimit)
        }
        val loot = definition.drawLoot(state, Random(fight.nextRoundSeed)::nextLong)
            ?: return LegacyPursuitSettlement(state, requirement = ActionRequirement.InventoryFull)
        val migratedLoot = buildMap<String, Int> {
            for ((oldId, amount) in loot) {
                val id = activeItemId(oldId)
                if (id !in items) return LegacyPursuitSettlement(state, requirement = ActionRequirement.InvalidInventory)
                val total = getOrDefault(id, 0).toLong() + amount
                if (total > Int.MAX_VALUE) return LegacyPursuitSettlement(state, requirement = ActionRequirement.InventoryFull)
                put(id, total.toInt())
            }
        }
        return LegacyPursuitSettlement(
            state.copy(coins = state.coins + round.totalCoins, experience = state.experience + round.experience,
                potential = state.potential + round.potential, pursuitRound = round),
            SparringResult.Victory(migratedLoot, round.experience, round.potential, round.totalCoins),
        )
    }

    private fun commission(state: GameState, quest: QuestDefinition): LegacyCommissionView? {
        if (state.contentVersion != formal.contentVersion) return null
        val round = state.questRounds[quest.id]?.takeUnless { it.stage == QuestStage.TURNED_IN } ?: return null
        val objective = quest.objectives.firstOrNull { it.id == round.objectiveId } ?: return null
        val contact = if (round.stage == QuestStage.READY) quest.turnInNpcId else objective.npcId ?: return null
        val institutionClosed = quest.turnInNpcId in state.platinum.removed
        val targetGone = round.stage == QuestStage.IN_PROGRESS && contact in state.platinum.removed
        val unavailable = when {
            institutionClosed -> ActionRequirement.NpcServicesClosed(npcName(quest.turnInNpcId))
            targetGone -> ActionRequirement.NpcServicesClosed(npcName(contact))
            else -> missingMaterials(state, quest)
        }
        val instruction = when {
            round.stage == QuestStage.READY -> "回去向${npcName(contact)}交付。"
            quest.id == "mending_cloth" -> "带一份普通布给中年妇人。"
            else -> objective.assignmentText ?: objective.name
        }
        val label = if (round.stage == QuestStage.READY) "交付" else objective.actionLabel
        return LegacyCommissionView(quest.id, quest.name, round, contact, instruction, label, unavailable)
    }

    private fun missingMaterials(state: GameState, quest: QuestDefinition): ActionRequirement? =
        quest.turnInItems.firstNotNullOfOrNull { cost ->
            val id = activeItemId(cost.itemId)
            if (state.availableQuantity(id) >= cost.quantity) null
            else ActionRequirement.QuestItemMissing(items[id]?.name ?: id, id in state.equipped.values)
        }

    private fun nearby(state: GameState, npcId: String): Boolean =
        npcId !in state.platinum.removed && residents[npcId]?.let { locations[it.locationId] }
            ?.let(state.position::canReachNpc) == true

    private fun npcName(id: String): String = residents[id]?.name ?: legacyNpcs[id]?.name ?: id

    private fun activeItemId(oldId: String): String = PlatinumGoods.version5ReplacementItemIds[oldId] ?: oldId

    private fun canCredit(state: GameState, coins: Int, experience: Int, potential: Int): Boolean =
        state.coins <= Int.MAX_VALUE - coins && state.experience <= Int.MAX_VALUE - experience &&
            state.potential <= Int.MAX_VALUE - potential
}
