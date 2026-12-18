package com.baijin.game.core

// The inventory owner supplies capacity and the count excluding worn and unreturned equipment.
internal interface PlatinumBag {
    fun available(state: GameState, itemId: String): Int
    fun add(state: GameState, itemId: String): GameState?
}

internal data class PlatinumOffer(val itemNumber: Int, val price: Int)

internal object PlatinumShopCatalog {
    const val PAWNBROKER = 11
    const val BUTTER_TEA = 3

    val shops = mapOf(
        1 to listOf(PlatinumOffer(7, 35), PlatinumOffer(4, 55)),
        9 to listOf(PlatinumOffer(48, 20), PlatinumOffer(46, 20), PlatinumOffer(41, 20)),
        19 to listOf(PlatinumOffer(22, 500), PlatinumOffer(17, 600), PlatinumOffer(13, 50),
            PlatinumOffer(21, 700), PlatinumOffer(11, 600), PlatinumOffer(44, 1_000)),
        20 to listOf(PlatinumOffer(73, 300), PlatinumOffer(76, 100)),
        26 to listOf(PlatinumOffer(8, 2_000), PlatinumOffer(9, 3_000)),
        27 to listOf(PlatinumOffer(6, 50)),
        29 to listOf(PlatinumOffer(42, 8)),
        34 to listOf(PlatinumOffer(5, 100)),
        35 to listOf(PlatinumOffer(2, 20), PlatinumOffer(1, 30)),
        38 to listOf(PlatinumOffer(18, 70)),
        53 to listOf(PlatinumOffer(49, 40)),
        112 to listOf(PlatinumOffer(BUTTER_TEA, 150)),
    )

    fun pawnPrice(faceValue: Int): Int = ((faceValue and 0xffff) * 7) / 10

    // Food is the entry condition for both effects of this item.
    fun butterTeaUse(state: GameState): InventoryUse {
        val food = InventoryReading(180, state.food, state.maxFood)
        val water = InventoryReading(200, state.water, state.maxWater, state.water +
            if (food.gain == 0) 0 else minOf(200, state.maxWater - state.water))
        return InventoryUse(InventoryEffect.FOOD, food, water)
    }

    fun woundRepair(itemNumber: Int, maxHealth: Int): Int? = when (itemNumber) {
        8 -> maxHealth / 4
        9 -> maxHealth / 2
        else -> null
    }
}

internal data class PlatinumPawnLine(
    val itemId: String,
    val quantity: Int,
    val available: Int,
    val price: Int,
)

internal sealed interface PlatinumTradeResult {
    data class Completed(val state: GameState, val closeList: Boolean) : PlatinumTradeResult
    data class Blocked(val requirement: ActionRequirement) : PlatinumTradeResult
}

internal class PlatinumTrade(
    private val itemIds: Map<Int, String>,
    private val faceValues: Map<Int, Int>,
    private val bag: PlatinumBag,
) {
    private val originalNumbers = itemIds.entries.associate { (number, id) -> id to number }

    fun buy(state: GameState, presentNpc: Int?, seller: Int, itemNumber: Int): PlatinumTradeResult {
        if (presentNpc != seller) return PlatinumTradeResult.Blocked(ActionRequirement.SellerTooFar)
        val offer = PlatinumShopCatalog.shops[seller]?.firstOrNull { it.itemNumber == itemNumber }
        val itemId = itemIds[itemNumber]
        if (offer == null || itemId == null) return PlatinumTradeResult.Blocked(ActionRequirement.ItemNotSoldHere)
        if (state.coins < offer.price) {
            return PlatinumTradeResult.Blocked(ActionRequirement.CoinsMissing(offer.price - state.coins))
        }
        val packed = bag.add(state, itemId) ?: return PlatinumTradeResult.Blocked(ActionRequirement.InventoryFull)
        return PlatinumTradeResult.Completed(packed.copy(coins = state.coins - offer.price), closeList = true)
    }

    fun pawnLines(state: GameState): List<PlatinumPawnLine> = state.inventory.mapNotNull { (id, quantity) ->
        val price = resale(id) ?: return@mapNotNull null
        PlatinumPawnLine(id, quantity, bag.available(state, id), price)
    }.sortedWith(compareBy({ originalNumbers[it.itemId] ?: Int.MAX_VALUE }, { it.itemId }))

    // A selection of a worn original cannot be redirected to a spare of the same kind.
    fun pawn(state: GameState, presentNpc: Int?, itemId: String, selectedWorn: Boolean): PlatinumTradeResult {
        if (presentNpc != PlatinumShopCatalog.PAWNBROKER) {
            return PlatinumTradeResult.Blocked(ActionRequirement.SellerTooFar)
        }
        val price = resale(itemId) ?: return PlatinumTradeResult.Blocked(ActionRequirement.ItemNotBoughtHere)
        val quantity = state.inventory[itemId] ?: return PlatinumTradeResult.Blocked(ActionRequirement.ItemMissing)
        if (selectedWorn || bag.available(state, itemId) < 1) {
            return PlatinumTradeResult.Blocked(ActionRequirement.ItemWorn)
        }
        if (state.coins > Int.MAX_VALUE - price) return PlatinumTradeResult.Blocked(ActionRequirement.TradeCoinLimit)
        return PlatinumTradeResult.Completed(state.consumeOne(itemId).copy(coins = state.coins + price),
            closeList = quantity == 1)
    }

    private fun resale(itemId: String): Int? {
        val originalNumber = originalNumbers[itemId]
        return when (originalNumber) {
            77 -> null
            null -> fishingResale[itemId]
            else -> faceValues[originalNumber]?.let(PlatinumShopCatalog::pawnPrice)
        }
    }

    private companion object {
        val fishingResale = mapOf(
            PlatinumFishingItems.PEARL to 200,
            PlatinumFishingItems.PLAIN_CLOTH to 28,
            PlatinumFishingItems.WOUND_BALM to 35,
            PlatinumFishingItems.JACKET to 350,
            PlatinumFishingItems.WILLOW_SWORD to 420,
        )
    }
}
