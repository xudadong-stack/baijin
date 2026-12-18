package com.baijin.game.core

import kotlinx.serialization.json.Json
import kotlin.random.Random
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

internal val batchItemIds = (1..81).associateWith { "original_$it" }
internal fun batchItem(number: Int) = batchItemIds.getValue(number)

internal fun batchHero(health: Int = 100, coins: Int = 100): GameState = GameState(
    5, WorldPosition("test", Tile(1, 1)), Direction.SOUTH,
    CharacterState(Gender.MALE, Attributes(20, 20, 20, 20), 50, 2, health, 100, 100, 100, 100),
    10, 100, 100, coins,
)

internal class BatchTestBag(
    private val slots: Int = 20,
    private val equipment: Set<String> = emptySet(),
    private val unavailable: Set<String> = emptySet(),
) : PlatinumBag {
    override fun available(state: GameState, itemId: String) =
        (state.availableQuantity(itemId) - if (itemId in unavailable) 1 else 0).coerceAtLeast(0)

    override fun add(state: GameState, itemId: String): GameState? {
        val count = state.inventory[itemId] ?: 0
        val used = state.inventory.entries.sumOf { (id, quantity) -> if (id in equipment) quantity else 1 }
        if (count == Int.MAX_VALUE || (count == 0 || itemId in equipment) && used >= slots) return null
        return state.copy(inventory = state.inventory + (itemId to count + 1))
    }
}

internal class BatchDraws(vararg values: Int) : Random() {
    private val remaining = ArrayDeque(values.toList())
    val bounds = mutableListOf<Int>()

    override fun nextBits(bitCount: Int): Int = error("Unexpected random bits")

    override fun nextInt(until: Int): Int {
        bounds += until
        val value = remaining.removeFirst()
        check(value in 0 until until) { "Draw $value is outside 0 until $until" }
        return value
    }
}

class PlatinumTradeAndFishingTest {
    @Test
    fun twelveSellersChargeOriginalPricesForExactlyOneAndCloseOnSuccess() {
        val expected = mapOf(
            1 to listOf(7 to 35, 4 to 55), 9 to listOf(48 to 20, 46 to 20, 41 to 20),
            19 to listOf(22 to 500, 17 to 600, 13 to 50, 21 to 700, 11 to 600, 44 to 1000),
            20 to listOf(73 to 300, 76 to 100), 26 to listOf(8 to 2000, 9 to 3000),
            27 to listOf(6 to 50), 29 to listOf(42 to 8), 34 to listOf(5 to 100),
            35 to listOf(2 to 20, 1 to 30), 38 to listOf(18 to 70), 53 to listOf(49 to 40),
            112 to listOf(3 to 150),
        )
        assertEquals(expected, PlatinumShopCatalog.shops.mapValues { (_, rows) -> rows.map { it.itemNumber to it.price } })
        val shop = PlatinumTrade(batchItemIds, emptyMap(), BatchTestBag())
        expected.forEach { (seller, lines) ->
            for ((number, price) in lines) {
                val hero = batchHero(coins = price)
                val bought = shop.buy(hero, seller, seller, number) as PlatinumTradeResult.Completed
                assertEquals(mapOf(batchItem(number) to 1), bought.state.inventory)
                assertEquals(0, bought.state.coins)
                assertTrue(bought.closeList)
                assertEquals(PlatinumTradeResult.Blocked(ActionRequirement.CoinsMissing(1)),
                    shop.buy(hero.copy(coins = price - 1), seller, seller, number))
            }
        }
        assertEquals(PlatinumTradeResult.Blocked(ActionRequirement.SellerTooFar),
            shop.buy(batchHero(), null, 35, 2))
        assertEquals(PlatinumTradeResult.Blocked(ActionRequirement.ItemNotSoldHere),
            shop.buy(batchHero(), 25, 25, 2))
    }

    @Test
    fun fullBagAllowsExistingFoodStackButRejectsAnotherGarment() {
        val shop = PlatinumTrade(batchItemIds, emptyMap(), BatchTestBag(2, setOf(batchItem(42))))
        val hero = batchHero().copy(inventory = mapOf(batchItem(42) to 1, batchItem(2) to 1))
        assertEquals(PlatinumTradeResult.Blocked(ActionRequirement.InventoryFull), shop.buy(hero, 29, 29, 42))
        val bought = shop.buy(hero, 35, 35, 2) as PlatinumTradeResult.Completed
        assertEquals(2, bought.state.inventory[batchItem(2)])
        assertEquals(80, bought.state.coins)
    }

    @Test
    fun pawnListsZeroPriceAndBooksAndExcludesTabletAndUnlistedGoods() {
        val face = mapOf(19 to 0, 42 to 8, 53 to 80000, 68 to 500, 77 to 0, 81 to 0)
        val shop = PlatinumTrade(batchItemIds, face, BatchTestBag())
        val hero = batchHero().copy(
            inventory = listOf(19, 42, 53, 68, 77, 81).associate { batchItem(it) to 1 } +
                mapOf(batchItem(42) to 2, PlatinumFishingItems.PEARL to 1, PlatinumFishingItems.SHRIMP to 1),
            equipped = mapOf(EquipmentSlot.BODY to batchItem(42)),
        )
        assertEquals(listOf(0, 5, 10_124, 350, 0, 200), shop.pawnLines(hero).map { it.price })
        assertEquals(PlatinumTradeResult.Blocked(ActionRequirement.ItemWorn),
            shop.pawn(hero, 11, batchItem(42), selectedWorn = true))
        val spare = shop.pawn(hero, 11, batchItem(42), selectedWorn = false) as PlatinumTradeResult.Completed
        assertEquals(hero.equipped, spare.state.equipped)
        assertFalse(spare.closeList)
        assertEquals(PlatinumTradeResult.Blocked(ActionRequirement.ItemWorn),
            shop.pawn(spare.state, 11, batchItem(42), selectedWorn = false))
        for (number in listOf(19, 68, 81)) {
            val sold = shop.pawn(hero, 11, batchItem(number), selectedWorn = false) as PlatinumTradeResult.Completed
            assertTrue(sold.closeList)
            assertNull(sold.state.inventory[batchItem(number)])
        }
    }

    @Test
    fun teaChecksFoodBeforeWaterAndMedicineUsesMaxHealthFractions() {
        val hero = batchHero()
        val full = PlatinumShopCatalog.butterTeaUse(hero.copy(food = hero.maxFood, water = 0))
        assertFalse(full.canUse)
        assertEquals(0, full.water?.gain)
        val partlyFull = PlatinumShopCatalog.butterTeaUse(hero.copy(food = hero.maxFood - 1, water = hero.maxWater))
        assertTrue(partlyFull.canUse)
        assertEquals(1, partlyFull.primary.gain)
        assertEquals(0, partlyFull.water?.gain)
        val hungry = PlatinumShopCatalog.butterTeaUse(hero.copy(food = 0, water = 0))
        assertEquals(180, hungry.primary.gain)
        assertEquals(200, hungry.water?.gain)
        assertEquals(25, PlatinumShopCatalog.woundRepair(8, 103))
        assertEquals(51, PlatinumShopCatalog.woundRepair(9, 103))
    }

    @Test
    fun allTenRecipesUseOwnMaterialAndSupportFreshConfirmations() {
        val exchanges = PlatinumExchanges(batchItemIds, BatchTestBag())
        val expected = listOf(
            PlatinumRecipe(2, 6, 2, 40), PlatinumRecipe(5, 5, 1, 12), PlatinumRecipe(13, 7, 18, 54),
            PlatinumRecipe(20, 74, 30, 33), PlatinumRecipe(30, 40, 1, 43), PlatinumRecipe(37, 10, 1, 62),
            PlatinumRecipe(47, 69, 1, 68), PlatinumRecipe(64, 72, 1, 71), PlatinumRecipe(68, 29, 1, 28),
            PlatinumRecipe(90, 2, 10, 70),
        )
        assertEquals(expected, PlatinumExchangeCatalog.recipes.values.toList())
        expected.forEach { recipe ->
            val hero = batchHero(coins = 0)
            val material = batchItem(recipe.material)
            val reward = batchItem(recipe.reward)
            assertNull(exchanges.offer(hero.copy(inventory = mapOf(material to recipe.quantity - 1)), recipe.npcNumber))
            val sufficient = hero.copy(inventory = mapOf(material to recipe.quantity))
            assertEquals(recipe, exchanges.offer(sufficient, recipe.npcNumber))
            assertNull(exchanges.confirm(sufficient, null, recipe))
            assertEquals(mapOf(material to recipe.quantity), sufficient.inventory)
            val result = checkNotNull(exchanges.confirm(sufficient, recipe.npcNumber, recipe))
            assertTrue(result.rewardAdded)
            assertEquals(mapOf(reward to 1), result.state.inventory)
            assertNull(exchanges.offer(result.state, recipe.npcNumber))
            val twice = sufficient.copy(inventory = mapOf(material to 2 * recipe.quantity))
            val first = checkNotNull(exchanges.confirm(twice, recipe.npcNumber, recipe))
            val fresh = checkNotNull(exchanges.offer(first.state, recipe.npcNumber))
            val second = checkNotNull(exchanges.confirm(first.state, recipe.npcNumber, fresh))
            assertEquals(mapOf(reward to 2), second.state.inventory)
        }
        assertEquals(listOf(20), expected.filter { it.material == 74 }.map { it.npcNumber })
    }

    @Test
    fun exchangeAttemptsPackingAfterDeductingAndNeverConsumesUnavailableOriginals() {
        val costume = batchItem(43)
        val glasses = batchItem(40)
        val recipe = PlatinumExchangeCatalog.recipes.getValue(30)
        val exchanges = PlatinumExchanges(batchItemIds, BatchTestBag(2, setOf(glasses, costume)))
        val two = batchHero().copy(inventory = mapOf(glasses to 2), equipped = mapOf(EquipmentSlot.HEAD to glasses))
        assertNull(exchanges.offer(two.copy(inventory = mapOf(glasses to 1)), 30))
        assertTrue(checkNotNull(exchanges.confirm(two, 30, recipe)).rewardAdded)
        assertNull(PlatinumExchanges(batchItemIds, BatchTestBag(unavailable = setOf(glasses))).offer(
            two.copy(inventory = mapOf(glasses to 1), equipped = emptyMap()), 30))
        val oneSlot = PlatinumExchanges(batchItemIds, BatchTestBag(1))
        val held = batchHero().copy(inventory = mapOf(glasses to 2))
        val result = checkNotNull(oneSlot.confirm(held, 30, recipe))
        assertFalse(result.rewardAdded)
        assertEquals(mapOf(glasses to 1), result.state.inventory)
    }

    private val fishing = PlatinumFishing(batchItemIds, BatchTestBag())
    private val rodHero = batchHero(health = 40).copy(equipped = mapOf(EquipmentSlot.HANDS to batchItem(73)),
        inventory = mapOf(batchItem(73) to 1))

    private fun cast(hero: GameState, progress: PlatinumFishingState, vararg draws: Int) =
        (fishing.cast(hero, progress, atFishingSite = true, BatchDraws(*draws)) as FishingCastResult.Cast).change

    @Test
    fun castRequiresWornRodAndFortyHealthAndOnlyCarpNeedsCreel() {
        val progress = PlatinumFishingState()
        assertTrue(fishing.cast(rodHero, progress, false, BatchDraws()) is FishingCastResult.Blocked)
        assertTrue(fishing.cast(rodHero.copy(equipped = emptyMap()), progress, true, BatchDraws()) is FishingCastResult.Blocked)
        assertTrue(fishing.cast(rodHero.copy(character = rodHero.character.copy(health = 39)), progress,
            true, BatchDraws()) is FishingCastResult.Blocked)
        assertEquals(FishingCatch.ESCAPED, cast(rodHero, progress, 49).catch)
        val withCreel = rodHero.copy(inventory = rodHero.inventory + (batchItem(76) to 1))
        for ((roll, expected) in listOf(0 to FishingCatch.CARP, 49 to FishingCatch.CARP,
            50 to FishingCatch.SHRIMP, 57 to FishingCatch.SHRIMP, 58 to FishingCatch.MUSSEL, 62 to FishingCatch.MUSSEL,
            63 to FishingCatch.PARCEL, 66 to FishingCatch.PARCEL, 67 to FishingCatch.BOTTLE, 68 to FishingCatch.BOTTLE,
            70 to FishingCatch.EMPTY, 99 to FishingCatch.EMPTY)) {
            val landed = cast(if (roll < 50) withCreel else rodHero, progress, roll)
            assertEquals(expected, landed.catch)
            assertEquals(0, landed.state.character.health)
            assertEquals(4, landed.duration)
        }
        assertEquals(FishingCatch.BOX, cast(rodHero, progress, 69, 10).catch)
    }

    @Test
    fun boxLocksRewardOnCatchAndExistingWoodenBoxesAffectSharedWeights() {
        val initial = PlatinumFishingState()
        val first = cast(rodHero, initial, 69, 9, 0)
        assertEquals(FishingExtra.WILLOW_SWORD, first.fishing.boxes.single().extra)
        val draws = BatchDraws(500, 1)
        assertEquals(FishingExtra.KILN_MAP, fishing.drawExtra(first.fishing, 50, draws))
        assertEquals(listOf(1250, 2), draws.bounds)
        val ready = first.state.copy(character = rodHero.character)
        val second = cast(ready, first.fishing, 69, 0, 1249)
        assertEquals(FishingExtra.HEXI_RECEIPT, second.fishing.boxes.last().extra)
        val saved = Json.decodeFromString<PlatinumFishingState>(Json.encodeToString(second.fishing))
        assertEquals(second.fishing, saved)
        assertTrue(fishing.validState(second.state, saved))
        assertFalse(fishing.validState(ready, saved))
        assertNull(fishing.hearHexiStory(saved, 20))
        val opened = checkNotNull(fishing.open(second.state, saved, PlatinumFishingItems.BOX, BatchDraws()))
        assertEquals(listOf(PlatinumFishingItems.JACKET, PlatinumFishingItems.WILLOW_SWORD), opened.granted)
        val storyBox = checkNotNull(fishing.open(opened.state, opened.fishing, PlatinumFishingItems.BOX, BatchDraws()))
        assertNotNull(fishing.hearHexiStory(storyBox.fishing, 20))
        assertNull(fishing.hearHexiStory(checkNotNull(fishing.hearHexiStory(storyBox.fishing, 20)), 20))
        assertEquals(FishingExtra.WILLOW_SWORD, fishing.drawExtra(
            storyBox.fishing.copy(claimedBooks = FishingBook.entries.toSet()), 100, BatchDraws(499)))
    }

    @Test
    fun mapDrawPrioritizesUnseenMapAndDoesNotGrantBook() {
        val progress = PlatinumFishingState(discoveries = setOf(FishingExtra.BRIDGE_MAP))
        val map = cast(rodHero, progress, 69, 0, 750)
        val opened = checkNotNull(fishing.open(map.state, map.fishing, PlatinumFishingItems.BOX, BatchDraws()))
        assertEquals(FishingExtra.KILN_MAP, opened.extra)
        assertEquals(listOf(PlatinumFishingItems.JACKET), opened.granted)
        assertNull(fishing.claimBook(opened.state, opened.fishing, FishingBook.BRIDGE))
        val kiln = checkNotNull(fishing.claimBook(opened.state, opened.fishing, FishingBook.KILN))
        assertEquals(listOf(FishingBook.KILN.itemId), kiln.granted)
        assertNull(fishing.claimBook(kiln.state, kiln.fishing, FishingBook.KILN))
    }

    @Test
    fun fullBagCastSpendsResourcesAndFullBagOpeningPreservesTheBox() {
        val tight = PlatinumFishing(batchItemIds, BatchTestBag(1))
        val attempted = (tight.cast(rodHero, PlatinumFishingState(), true, BatchDraws(69)) as FishingCastResult.Cast).change
        assertEquals(FishingCatch.NO_ROOM, attempted.catch)
        assertEquals(0, attempted.state.character.health)
        assertEquals(4, attempted.duration)
        assertTrue(attempted.fishing.boxes.isEmpty())
        val landed = cast(rodHero, PlatinumFishingState(), 69, 0, 0)
        val boxOnly = landed.state.copy(inventory = mapOf(PlatinumFishingItems.BOX to 1))
        assertNull(tight.open(boxOnly, landed.fishing, PlatinumFishingItems.BOX, BatchDraws()))
        assertTrue(tight.validState(boxOnly, landed.fishing))
    }

    @Test
    fun openingProvidesLandedContentsAndAvoidsReadClues() {
        val start = batchHero().copy(inventory = mapOf(
            PlatinumFishingItems.MUSSEL to 2, PlatinumFishingItems.BOTTLE to 2, PlatinumFishingItems.PARCEL to 2))
        val opened = checkNotNull(fishing.open(start, PlatinumFishingState(),
            PlatinumFishingItems.MUSSEL, BatchDraws(19)))
        assertEquals(listOf(PlatinumFishingItems.MUSSEL_MEAT, PlatinumFishingItems.PEARL), opened.granted)
        val plain = checkNotNull(fishing.open(opened.state, opened.fishing, PlatinumFishingItems.MUSSEL, BatchDraws(20)))
        assertEquals(listOf(PlatinumFishingItems.MUSSEL_MEAT), plain.granted)
        val cloth = checkNotNull(fishing.open(plain.state, plain.fishing, PlatinumFishingItems.PARCEL, BatchDraws(49)))
        assertEquals(listOf(PlatinumFishingItems.PLAIN_CLOTH), cloth.granted)
        val balm = checkNotNull(fishing.open(cloth.state, cloth.fishing, PlatinumFishingItems.PARCEL, BatchDraws(50)))
        assertEquals(listOf(PlatinumFishingItems.WOUND_BALM), balm.granted)
        val clue = checkNotNull(fishing.open(balm.state, balm.fishing, PlatinumFishingItems.BOTTLE, BatchDraws(0), setOf(2)))
        assertEquals(2, clue.exchangeClue)
        val rumor = checkNotNull(fishing.open(clue.state, clue.fishing, PlatinumFishingItems.BOTTLE, BatchDraws(), setOf(2)))
        assertNull(rumor.exchangeClue)
        assertEquals(setOf(2), rumor.fishing.readExchangeClues)
    }
}
