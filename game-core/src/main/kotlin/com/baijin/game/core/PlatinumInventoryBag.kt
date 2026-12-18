package com.baijin.game.core

internal object PlatinumInventoryBag : PlatinumBag {
    override fun available(state: GameState, itemId: String): Int = available(state, itemId, unrecovered = 0)

    fun available(state: GameState, itemId: String, unrecovered: Int): Int = BagCapacity.available(
        held = state.inventory[itemId] ?: 0,
        equipped = state.equipped.values.count { it == itemId },
        unrecovered = unrecovered,
    )

    override fun add(state: GameState, itemId: String): GameState? {
        val receipt = BagCapacity.receive(state.inventory, itemId, 1, PlatinumContent.equipmentIds::contains)
        if (!receipt.canAcceptAll) return null
        val total = (state.inventory[itemId] ?: 0) + receipt.accepted
        return state.copy(inventory = state.inventory + (itemId to total))
    }
}
