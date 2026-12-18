package com.baijin.game.core

import com.baijin.game.core.content.ContentLoadResult
import com.baijin.game.core.content.ContentLoader
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class SuppliesTest {
    private val content = (ContentLoader.load(checkNotNull(javaClass.getResource("/content/sample.json"))
        .readText(Charsets.UTF_8)) as ContentLoadResult.Loaded).content
    private val engine = GameEngine(content) { 44 }
    private val rules = content.supplies
    private val buy = GameAction.BuyFood(rules.sellerNpcId)
    private val eat = GameAction.Eat(rules.foodItemId)
    private fun at(id: String): GameState = (engine.restoreLegacyLocation(1, id) as ActionResult.Display).state
    private fun change(state: GameState, action: GameAction) = (engine.dispatch(state, action) as ActionResult.Changed).state
    private fun blocked(state: GameState, action: GameAction, reason: ActionRequirement) {
        assertEquals(ActionResult.Blocked(reason), engine.dispatch(state, action))
    }

    @Test fun purchasesStackAndCostTwentyCoinsWithoutAdvancingTime() {
        val initial = at("granny_service")
        assertTrue(initial.inventory.isEmpty())
        val first = change(initial, buy)
        assertEquals(initial.copy(coins = 80, inventory = mapOf("ration" to 1)), first)
        val third = change(change(first, buy), buy)
        assertEquals(40, third.coins)
        assertEquals(mapOf("ration" to 3), third.inventory)
        val fifth = change(change(third, buy), buy)
        assertEquals(0, fifth.coins)
        blocked(fifth, buy, ActionRequirement.CoinsMissing(20))
        blocked(initial.copy(coins = 19), buy, ActionRequirement.CoinsMissing(1))
        blocked(initial, GameAction.BuyFood("sample_master"), ActionRequirement.SellerUnavailable)
        blocked(at("town_start"), buy, ActionRequirement.SellerTooFar)
        blocked(initial.copy(inventory = mapOf("ration" to Int.MAX_VALUE)), buy, ActionRequirement.InventoryFull)
    }

    @Test fun eatingConsumesOneAndRemovesEmptyEntriesWhilePreservingOtherItems() {
        val initial = at("granny_service").copy(food = 0,
            inventory = mapOf("ration" to 2, "sample_light_wood_staff" to 1))
        val first = change(initial, eat)
        assertEquals(initial.copy(food = 120, inventory = mapOf("ration" to 1, "sample_light_wood_staff" to 1)), first)
        val last = change(first.copy(food = 373), eat)
        assertEquals(mapOf("sample_light_wood_staff" to 1), last.inventory)
        assertEquals(375, last.food)
        blocked(first.copy(food = first.maxFood), eat, ActionRequirement.FoodFull)
        blocked(last, eat, ActionRequirement.FoodMissing)
        blocked(initial, GameAction.Eat("sample_light_wood_staff"), ActionRequirement.ItemNotEdible)
    }

    @Test fun onlyTheDesignatedWellTileInTheCorrectSceneAllowsDrinking() {
        val initial = at("town_well").copy(water = 0)
        assertEquals(initial.copy(water = 20), change(initial, GameAction.Drink))
        assertEquals(initial.copy(water = 360), change(initial.copy(water = 358), GameAction.Drink))
        blocked(initial.copy(water = initial.maxWater), GameAction.Drink, ActionRequirement.WaterFull)
        for (position in listOf(WorldPosition("town", Tile(6, 7)), WorldPosition("town", Tile(7, 5)),
            WorldPosition("player_home", Tile(4, 4)))) {
            blocked(initial.copy(position = position), GameAction.Drink, ActionRequirement.WellTooFar)
        }
        assertTrue((engine.dispatch(initial, GameAction.InspectLocation) as ActionResult.Display).exploration.wellHere)
        assertFalse((engine.dispatch(at("town_start"), GameAction.InspectLocation) as ActionResult.Display).exploration.wellHere)
    }

    @Test fun aFishCanBeEatenIndividuallyAndTheRestRemainAvailableForExchange() {
        val fish = "crucian_carp"
        val initial = at("town_well").copy(inventory = mapOf(fish to 2))
        val eaten = change(initial, GameAction.Eat(fish))
        assertEquals(initial.copy(food = 350, inventory = mapOf(fish to 1)), eaten)
    }

    @Test fun butterTeaPreviewAndConsumptionAgreeAtEachLimit() {
        val tea = "butter_tea"
        val drink = GameAction.Eat(tea)
        val base = at("town_start").copy(inventory = mapOf(tea to 1, "ration" to 2))
        for ((before, expected) in listOf(
            (0 to 0) to (180 to 200),
            (375 to 100) to (375 to 300),
            (100 to 360) to (280 to 360),
            (373 to 355) to (375 to 360),
            (375 to 360) to (375 to 360),
        )) {
            val state = base.copy(food = before.first, water = before.second)
            val view = (engine.dispatch(state, GameAction.InspectLocation) as ActionResult.Display).exploration
            val use = checkNotNull(view.inventory.stacks.single { it.item.id == tea }.use)
            val water = checkNotNull(use.water)
            assertEquals(180 to 200, use.primary.amount to water.amount)
            assertEquals(expected, use.primary.after to water.after)
            assertEquals(before != expected, use.canUse)
            if (!use.canUse) {
                blocked(state, drink, ActionRequirement.SuppliesFull)
            } else {
                val result = change(state, drink)
                assertEquals(state.copy(food = expected.first, water = expected.second, inventory = mapOf("ration" to 2)), result)
                blocked(result, drink, ActionRequirement.FoodMissing)
            }
        }
        blocked(base.copy(food = base.maxFood, water = 1), eat, ActionRequirement.FoodFull)
    }

    @Test fun repeatedDrinksCanFillTheWaterReserve() {
        val initial = at("town_well")
        val filled = (1..13).fold(initial) { state, _ -> change(state, GameAction.Drink) }
        assertEquals(initial.copy(water = 360), filled)
        blocked(filled, GameAction.Drink, ActionRequirement.WaterFull)
    }

    @Test fun invalidInventoryIsRejectedBeforeAnyAction() {
        for (inventory in listOf(mapOf("unknown" to 1), mapOf("ration" to 0), mapOf("ration" to -1))) {
            blocked(at("town_well").copy(inventory = inventory), GameAction.Drink, ActionRequirement.InvalidInventory)
        }
    }

    @Test fun suppliesAllowMeditationRecoveryAfterBothReservesRunOut() {
        val start = at("town_well").copy(gameTime = 48, food = 0, water = 0,
            inventory = mapOf("ration" to 1))
        val injured = start.copy(character = start.character.copy(health = 10, effectiveMaxHealth = 35, innerPower = 0, maxInnerPower = 100))
        val supplied = change(change(injured, eat), GameAction.Drink)
        val recovered = change(supplied, GameAction.Meditate)
        assertEquals(120, recovered.food)
        assertEquals(20, recovered.water)
        assertEquals(10, recovered.character.health)
        assertEquals(60, recovered.character.innerPower)
        assertEquals(52L, recovered.gameTime)
    }
}
