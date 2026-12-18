package com.baijin.game.core

import com.baijin.game.core.content.ItemDefinition

internal class PlatinumEquipmentBag(
    items: List<ItemDefinition>,
    private val unrecoveredQuantity: (GameState, String) -> Int = { _, _ -> 0 },
) : PlatinumBag {
    private val itemsById = items.associateBy(ItemDefinition::id)

    override fun available(state: GameState, itemId: String): Int =
        BagCapacity.available(
            held = state.inventory[itemId] ?: 0,
            equipped = state.equipped.values.count { it == itemId },
            unrecovered = unrecoveredQuantity(state, itemId),
        )

    override fun add(state: GameState, itemId: String): GameState? {
        if (PlatinumGoods.byStableId(itemId) == null && itemId !in itemsById) return null
        val receipt = BagCapacity.receive(state.inventory, itemId, 1, ::occupiesSlotPerUnit)
        if (!receipt.canAcceptAll) return null
        return state.copy(inventory = state.inventory + (itemId to (state.inventory[itemId] ?: 0) + receipt.accepted))
    }

    private fun occupiesSlotPerUnit(itemId: String): Boolean =
        PlatinumGoods.byStableId(itemId)?.occupiesSlotPerUnit ?: (itemsById[itemId]?.equipment != null)
}
