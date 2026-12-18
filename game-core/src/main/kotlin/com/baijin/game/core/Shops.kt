package com.baijin.game.core

import com.baijin.game.core.content.GameContent
import com.baijin.game.core.content.ItemDefinition
import com.baijin.game.core.content.ItemKind
import com.baijin.game.core.content.NpcService
import com.baijin.game.core.content.ShopStock
import com.baijin.game.core.content.ShopUnlock

data class ShopOffer(
    val item: ItemDefinition,
    val price: Int,
    val block: ActionRequirement?,
    val requiredArtName: String? = null,
)

data class ShopView(
    val buy: List<ShopOffer>,
    val sell: List<ShopOffer>,
    val nextUnlock: ActionRequirement?,
    val sellBlock: ActionRequirement?,
    val offersPurchases: Boolean,
)

internal class Shops(content: GameContent, private val inventory: Inventory) {
    private val items = content.items.associateBy { it.id }
    private val arts = content.martialArts.associateBy { it.id }
    private val tokenIds = content.sectTokenItems.values.toSet()
    private val supplies = content.supplies
    private val earlyBuyback = content.shops.filter { it.earlyBuyback }.map { it.npcId }.toSet()
    private val stockByNpc = content.shops.associate { shop -> shop.npcId to shop.stock.associateBy { it.itemId } }
    private val foodStockByNpc = content.npcs
        .filter { it.id == supplies.sellerNpcId || NpcService.FOOD in it.services }
        .associate { npc ->
            val stock = stockByNpc[npc.id].orEmpty()
            val food = supplies.foodItemId
            npc.id to (stock + (food to ShopStock(food, forSale = true, buysBack = stock[food]?.buysBack == true, unlock = ShopUnlock.START)))
        }

    fun servesFood(npcId: String): Boolean = npcId in foodStockByNpc

    fun view(state: GameState, npcId: String): ShopView? {
        val stock = stock(npcId) ?: return null
        val phase = phase(state)
        val buy = stock.values.mapNotNull { row ->
            if (!row.forSale || row.unlock > phase) return@mapNotNull null
            offer(row.itemId, row.price, buyBlock(state, row, phase))
        }
        val sell = stock.values.mapNotNull { row ->
            if (!row.buysBack || row.itemId !in state.inventory) return@mapNotNull null
            offer(row.itemId, row.resale, sellBlock(state, npcId, row))
        }
        val nextUnlock = stock.values.filter { it.forSale && it.unlock > phase }.minOfOrNull { it.unlock }
        val sellBlock = saleAccess(state, npcId)
        return ShopView(buy, sell, nextUnlock?.let { progressBlock(phase, it) }, sellBlock,
            offersPurchases = stock.values.any { it.forSale })
    }

    fun buy(
        state: GameState, nearbyNpc: String?, npcId: String, itemId: String, changed: (GameState) -> ActionResult,
    ): ActionResult {
        val row = stock(npcId)?.get(itemId)?.takeIf { it.forSale }
            ?: return ActionResult.Blocked(ActionRequirement.ItemNotSoldHere)
        if (nearbyNpc != npcId) return ActionResult.Blocked(ActionRequirement.SellerTooFar)
        buyBlock(state, row, phase(state))?.let { return ActionResult.Blocked(it) }
        val count = state.inventory[itemId] ?: 0
        return changed(state.copy(coins = state.coins - row.price,
            inventory = state.inventory + (itemId to count + 1)))
    }

    fun sell(
        state: GameState, nearbyNpc: String?, npcId: String, itemId: String, changed: (GameState) -> ActionResult,
    ): ActionResult {
        val stock = stock(npcId) ?: return ActionResult.Blocked(ActionRequirement.SellerUnavailable)
        if (nearbyNpc != npcId) return ActionResult.Blocked(ActionRequirement.SellerTooFar)
        if (items[itemId]?.kind == ItemKind.QUEST) return ActionResult.Blocked(ActionRequirement.ItemQuestBound)
        val row = stock[itemId]?.takeIf { it.buysBack }
            ?: return ActionResult.Blocked(ActionRequirement.ItemNotBoughtHere)
        sellBlock(state, npcId, row)?.let { return ActionResult.Blocked(it) }
        return changed(state.consumeOne(itemId).copy(coins = state.coins + row.resale))
    }

    private fun offer(itemId: String, price: Int, block: ActionRequirement?): ShopOffer {
        val item = items.getValue(itemId)
        val artName = item.equipment?.requiredArt?.let { arts.getValue(it.martialArtId).name }
        return ShopOffer(item, price, block, artName)
    }

    private fun stock(npcId: String) = foodStockByNpc[npcId] ?: stockByNpc[npcId]

    private fun phase(state: GameState): ShopUnlock {
        if (!inventory.equipmentUnlocked(state)) return ShopUnlock.START
        if (!state.trialTurnedIn) return ShopUnlock.INTRODUCTION
        val count = tokenIds.count { it in state.inventory }
        return when {
            count >= 4 -> ShopUnlock.FOUR_TOKENS
            count >= 2 -> ShopUnlock.TWO_TOKENS
            else -> ShopUnlock.TRIAL
        }
    }

    private fun progressBlock(phase: ShopUnlock, unlock: ShopUnlock) = when {
        phase >= unlock -> null
        phase < ShopUnlock.INTRODUCTION -> ActionRequirement.ShopProgressRequired(ShopUnlock.INTRODUCTION)
        phase < ShopUnlock.TRIAL -> ActionRequirement.ShopProgressRequired(ShopUnlock.TRIAL)
        else -> ActionRequirement.ShopProgressRequired(unlock)
    }

    private fun buyBlock(state: GameState, row: ShopStock, phase: ShopUnlock): ActionRequirement? {
        progressBlock(phase, row.unlock)?.let { return it }
        val price = row.price
        return when {
            state.coins < price -> ActionRequirement.CoinsMissing(price - state.coins)
            state.inventory[row.itemId] == Int.MAX_VALUE -> ActionRequirement.InventoryFull
            else -> null
        }
    }

    private val ShopStock.price get() = checkNotNull(items.getValue(itemId).faceValue)
    private val ShopStock.resale get() = checkNotNull(items.getValue(itemId).resaleValue)

    private fun saleAccess(state: GameState, npcId: String) =
        ActionRequirement.EquipmentLocked.takeIf { npcId !in earlyBuyback && !inventory.equipmentUnlocked(state) }

    private fun sellBlock(state: GameState, npcId: String, row: ShopStock): ActionRequirement? = saleAccess(state, npcId) ?: when {
        row.itemId !in state.inventory -> ActionRequirement.ItemMissing
        state.availableQuantity(row.itemId) < 1 -> ActionRequirement.ItemWorn
        state.coins > Int.MAX_VALUE - row.resale -> ActionRequirement.TradeCoinLimit
        else -> null
    }
}
