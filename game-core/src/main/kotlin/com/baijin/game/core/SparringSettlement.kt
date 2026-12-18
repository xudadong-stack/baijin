package com.baijin.game.core

import com.baijin.game.core.content.NpcFirstVictory
import com.baijin.game.core.content.OpeningSparringDefinition
import kotlinx.serialization.Serializable

@Serializable
data class SavedSparring(
    val boutId: String,
    val fight: SparringState,
    val result: SparringResult? = null,
    val historicalSource: HistoricalSparringSource? = null,
    // Locked at battle start. An older battle without this field keeps its original settlement.
    val awardsNpcFirstVictory: Boolean = false,
    val platinum: SavedPlatinumBattle? = null,
)

@Serializable
data class SavedPlatinumBattle(
    val npcNumber: Int,
    val openingSeed: Long,
    // Absent in early v14 fights, which retain the original fixed pursuit roll and generic attacks.
    val npcActionSeed: Long? = null,
)

@Serializable
enum class HistoricalSparringSource { V9_CONTENT_3_OPENING }

data class NpcFirstVictoryView(
    val reward: NpcFirstVictory,
    val separateChallenge: Boolean,
    val unlocked: Boolean,
    val granted: Boolean,
)

@Serializable
sealed interface SparringResult {
    @Serializable
    data class Victory(
        val loot: Map<String, Int>,
        val experienceGranted: Int = 0,
        val potentialGranted: Int = 0,
        val coinsGranted: Int = 0,
    ) : SparringResult

    @Serializable
    data object Death : SparringResult
}

@Serializable
data class SparringReceipt(
    val boutId: String,
    val sparedNotice: String? = null,
    val escapeNotice: String? = null,
    val disposition: DispositionReceipt? = null,
) {
    val notice get() = sparedNotice ?: escapeNotice
}

@Serializable
data class DispositionReceipt(val encounterId: String, val choice: Disposition, val finalRound: SparringRound)

internal fun OpeningSparringDefinition.drawLoot(
    state: GameState,
    draw: (Long) -> Long,
): Map<String, Int>? {
    var roll = draw(lootGroups.sumOf { it.weight.toLong() })
    val drawn = lootGroups.first { group ->
        roll -= group.weight
        roll < 0
    }
    val loot = drawn.items.toMutableMap()
    for (drop in requiredLoot) {
        val round = state.questRounds[drop.questId] ?: continue
        if (round.stage != drop.stage || (drop.objectiveId != null && round.objectiveId != drop.objectiveId)) continue
        for ((id, quantity) in drop.items) {
            val added = (loot[id] ?: 0).toLong() + quantity
            if (added > Int.MAX_VALUE) return null
            loot[id] = added.toInt()
        }
    }
    return loot
}

internal fun GameState.afterRound(fighter: SparringFighter, health: Int = fighter.health): GameState =
    copy(character = character.copy(
        health = health,
        effectiveMaxHealth = fighter.effectiveMaxHealth,
        innerPower = fighter.innerPower,
    ))
