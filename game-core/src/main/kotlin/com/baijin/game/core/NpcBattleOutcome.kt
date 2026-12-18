package com.baijin.game.core

internal const val NEUTRAL_PLAYER_MORALITY = 128

internal fun npcSparesDefeatedPlayer(playerMorality: Int, npcMorality: Int): Boolean =
    playerMorality >= NEUTRAL_PLAYER_MORALITY && npcMorality > 0

internal fun playerMoralityAfterNpcKill(playerMorality: Int, npcMorality: Int): Int = when {
    playerMorality >= NEUTRAL_PLAYER_MORALITY && npcMorality > 0 ->
        (playerMorality - 2 * npcMorality).coerceAtLeast(0)
    playerMorality >= NEUTRAL_PLAYER_MORALITY ->
        (playerMorality - npcMorality).coerceAtMost(255)
    npcMorality > 0 -> (playerMorality - npcMorality).coerceAtLeast(0)
    else -> playerMorality
}

internal data class NpcLootAttempt(val itemId: String, val received: Boolean)

internal data class NpcLootSettlement(val state: GameState, val attempts: List<NpcLootAttempt>)

/**
 * Runs on a proposed state. The caller submits the resulting state and receipt together.
 * [beforeItem] can skip a previously registered sect stone or register a first stone
 * before [tryAddOne] tests capacity.
 */
internal fun settleNpcLoot(
    state: GameState,
    coins: Int,
    carriedItemIds: List<String?>,
    beforeItem: (GameState, String) -> GameState?,
    tryAddOne: (GameState, String) -> GameState?,
): NpcLootSettlement? {
    require(coins >= 0)
    if (state.coins > Int.MAX_VALUE - coins) return null

    var next = state.copy(coins = state.coins + coins)
    val attempts = buildList {
        for (itemId in carriedItemIds.take(4)) {
            if (itemId == null) continue
            next = beforeItem(next, itemId) ?: continue
            val received = tryAddOne(next, itemId)
            if (received != null) next = received
            add(NpcLootAttempt(itemId, received != null))
        }
    }
    return NpcLootSettlement(next, attempts)
}
