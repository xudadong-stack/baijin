package com.baijin.game.core

internal data class PlatinumRecipe(val npcNumber: Int, val material: Int, val quantity: Int, val reward: Int)

internal object PlatinumExchangeCatalog {
    val recipes = listOf(
        PlatinumRecipe(2, 6, 2, 40),
        PlatinumRecipe(5, 5, 1, 12),
        PlatinumRecipe(13, 7, 18, 54),
        PlatinumRecipe(20, 74, 30, 33),
        PlatinumRecipe(30, 40, 1, 43),
        PlatinumRecipe(37, 10, 1, 62),
        PlatinumRecipe(47, 69, 1, 68),
        PlatinumRecipe(64, 72, 1, 71),
        PlatinumRecipe(68, 29, 1, 28),
        PlatinumRecipe(90, 2, 10, 70),
    ).associateBy(PlatinumRecipe::npcNumber)
}

internal data class PlatinumExchangeResult(val state: GameState, val rewardAdded: Boolean)

internal class PlatinumExchanges(private val itemIds: Map<Int, String>, private val bag: PlatinumBag) {
    // Invoke after the regular dialogue line. The dialogue controller owns the pending confirmation.
    fun offer(state: GameState, presentNpc: Int?): PlatinumRecipe? {
        val recipe = PlatinumExchangeCatalog.recipes[presentNpc] ?: return null
        val material = itemIds[recipe.material] ?: return null
        if (recipe.reward !in itemIds || bag.available(state, material) < recipe.quantity) return null
        return recipe
    }

    fun confirm(state: GameState, presentNpc: Int?, request: PlatinumRecipe): PlatinumExchangeResult? {
        if (offer(state, presentNpc) != request) return null
        val material = itemIds.getValue(request.material)
        val remaining = state.inventory.getValue(material) - request.quantity
        val inventory = if (remaining == 0) state.inventory - material else state.inventory + (material to remaining)
        val consumed = state.copy(inventory = inventory)
        val received = bag.add(consumed, itemIds.getValue(request.reward))
        return PlatinumExchangeResult(received ?: consumed, received != null)
    }
}
