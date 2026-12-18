package com.baijin.game.core

import com.baijin.game.core.content.NpcService
import com.baijin.game.core.content.ShopUnlock
import com.baijin.game.core.content.SparringLootGroup
import com.baijin.game.core.content.loadBundledSample
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ShopsTest {
    private val content = loadBundledSample()
    private val engine = GameEngine(content) { 44 }
    private val master = "sample_master"
    private val tailor = "town_seamstress"
    private val doctor = "town_physician"
    private val granny = "sample_granny"
    private val tokens = content.sectTokenItems.values.toList()

    @Test
    fun seamstressOffersDialogueAndTradeAtTheVillageChiefsHome() {
        val oldCounter = prepare().copy(position = WorldPosition("tailor_shop", Tile(5, 5)))
        val restored = engine.restoreSavedGame(oldCounter) as ActionResult.Display
        assertEquals(oldCounter, restored.state)
        assertFalse(restored.exploration.npcMarkers.any { it.id == tailor })
        assertEquals(ActionResult.Blocked(ActionRequirement.SellerTooFar),
            engine.dispatch(oldCounter, GameAction.BuyItem(tailor, "cloth_cap")))

        val newCounter = oldCounter.copy(position = WorldPosition("chief_home", Tile(5, 5)))
        val visit = engine.dispatch(newCounter, GameAction.InspectLocation) as ActionResult.Display
        assertEquals(tailor, visit.exploration.dialogue?.npc?.id)
        assertEquals(Tile(5, 4), visit.exploration.npcMarkers.single { it.id == tailor }.tile)
        val sale = change(newCounter, GameAction.BuyItem(tailor, "cloth_cap"))
        assertEquals(1, sale.inventory["cloth_cap"])
        assertEquals(newCounter.coins - 8, sale.coins)
    }

    @Test
    fun indoorMerchantsReuseTheExistingFoodPriceAndTradeRequirements() {
        val attendant = "pingan_inn_attendant"
        val generalStore = "pingan_general_merchant"
        val weapons = "pingan_he_tieshou"
        val pawnshop = "pingan_ge_langtai"
        val ration = content.supplies.foodItemId
        val guest = atNpc(start(), attendant).copy(coins = 20)
        val buyFood = GameAction.BuyFood(attendant)
        assertEquals(ActionResult.Blocked(ActionRequirement.SellerTooFar),
            engine.dispatch(atNpc(guest, generalStore), buyFood))
        val fed = change(guest, buyFood)
        assertEquals(fed, change(guest, GameAction.BuyItem(attendant, ration)))
        assertEquals(0, fed.coins)
        assertEquals((guest.inventory[ration] ?: 0) + 1, fed.inventory[ration])
        assertEquals(shop(guest, granny).buy.map { it.item.id to it.price },
            shop(guest, attendant).buy.map { it.item.id to it.price })

        val equipped = prepare().copy(inventory = mapOf("cloth_wristguard" to 2, "trial_token" to 1))
            .let { change(it, GameAction.Equip("cloth_wristguard")) }
        assertEquals(listOf("ordinary_cloth", "bamboo_rod", "woven_creel"), shop(equipped, generalStore).buy.map { it.item.id })
        assertTrue(shop(equipped, weapons).buy.any { it.item.id == "bamboo_training_sword" })
        assertFalse(shop(equipped, pawnshop).offersPurchases)
        val atCounter = atNpc(equipped, pawnshop)
        val sell = GameAction.SellItem(pawnshop, "cloth_wristguard")
        val returned = change(atCounter, sell)
        assertEquals(atCounter.coins + 5, returned.coins)
        assertEquals(1, returned.inventory["cloth_wristguard"])
        assertEquals(ActionResult.Blocked(ActionRequirement.ItemWorn), engine.dispatch(returned, sell))
        assertEquals(ActionResult.Blocked(ActionRequirement.ItemQuestBound),
            engine.dispatch(returned, GameAction.SellItem(pawnshop, "trial_token")))
    }

    @Test
    fun snowGuesthouseKeepsTheLuggageTopicAndSellsButterTeaWithoutProgressGates() {
        val seller = "snow_zhang_fulai"
        val item = "butter_tea"
        val initial = atNpc(start(), seller).copy(coins = 300)
        assertEquals(WorldPosition("world_snow", Tile(27, 5)), initial.position)
        val view = (engine.dispatch(initial, GameAction.InspectLocation) as ActionResult.Display).exploration
        val npc = checkNotNull(view.dialogue).npc
        assertEquals("行囊牌号", npc.localTopic?.label)
        assertTrue(NpcService.SHOP in npc.services)
        val offer = checkNotNull(view.shop).buy.single()
        assertEquals(item, offer.item.id)
        assertEquals(150, offer.price)
        val buy = GameAction.BuyItem(seller, item)
        assertEquals(ActionResult.Blocked(ActionRequirement.SellerTooFar), engine.dispatch(start(), buy))
        assertEquals(ActionResult.Blocked(ActionRequirement.CoinsMissing(1)), engine.dispatch(initial.copy(coins = 149), buy))
        val two = change(change(initial, buy), buy)
        assertEquals(initial.copy(coins = 0, inventory = mapOf(item to 2)), two)
        val away = atNpc(two, granny)
        val drank = change(away, GameAction.Eat(item))
        assertEquals(away.copy(food = 280, water = 300, inventory = mapOf(item to 1)), drank)
        assertEquals(ActionResult.Blocked(ActionRequirement.ItemNotHealing),
            engine.dispatch(away, GameAction.UseMedicine(item)))
    }

    @Test
    fun streetFoodIsSoldByItsKeeperAndUsesTheAdvertisedFoodGain() {
        for ((seller, item, amount) in listOf(
            Triple("pingan_sweet_vendor", "candied_hawthorn", 60),
            Triple("pingan_butcher", "pork", 240),
            Triple("town_tofu_keeper", "white_jade_tofu", 80),
        )) {
            val state = atNpc(start(), seller).copy(food = 100, coins = 100)
            val price = shop(state, seller).buy.single { it.item.id == item }.price
            val buy = GameAction.BuyItem(seller, item)
            assertEquals(ActionResult.Blocked(ActionRequirement.SellerTooFar), engine.dispatch(atNpc(state, granny), buy))
            assertEquals(ActionResult.Blocked(ActionRequirement.CoinsMissing(1)), engine.dispatch(state.copy(coins = price - 1), buy))
            val bought = engine.dispatch(state, buy) as ActionResult.Changed
            assertEquals(state.coins - price, bought.state.coins)
            val use = checkNotNull(bought.exploration.inventory.stacks.single { it.item.id == item }.use)
            assertEquals(amount, use.primary.amount)
            val eat = GameAction.Eat(item)
            assertEquals(ActionResult.Blocked(ActionRequirement.FoodFull), engine.dispatch(bought.state.copy(food = state.maxFood), eat))
            val eaten = change(bought.state, eat)
            assertEquals(minOf(state.food + amount, state.maxFood), eaten.food)
            assertEquals(use.primary.after, eaten.food)
            assertEquals(state.inventory, eaten.inventory)
        }
    }

    @Test
    fun ximenExchangesEighteenUneatenTofuForOneWearableRobe() {
        val seller = "town_tofu_keeper"
        val ximen = "pingan_ximen_guang"
        val tofu = "white_jade_tofu"
        val robe = "green_silk_robe"
        val buy = GameAction.BuyItem(seller, tofu)
        val trade = GameAction.ExchangeItems(ximen)
        val start = atNpc(prepare(), seller).copy(coins = 630, food = 2)
        val full = (1..18).fold(start) { state, _ -> change(state, buy) }
        assertEquals(0, full.coins)
        assertEquals(ActionResult.Blocked(ActionRequirement.QuestLocation), engine.dispatch(full, trade))
        val below = atNpc(change(full, GameAction.Eat(tofu)), ximen)
        assertEquals(ActionResult.Blocked(ActionRequirement.ExchangeItemsMissing("白玉豆腐", 18, 17)),
            engine.dispatch(below, trade))
        val changed = change(atNpc(full, ximen), trade)
        assertEquals(start.inventory + (robe to 1), changed.inventory)
        assertTrue(engine.dispatch(changed, trade) is ActionResult.Blocked)
        val dressed = change(changed, GameAction.Equip(robe))
        assertEquals(robe, dressed.equipped[EquipmentSlot.BODY])
        assertTrue(engine.restoreSavedGame(dressed) is ActionResult.Display)
    }

    @Test
    fun fullCatalogAndStockAdvanceThroughFourStages() {
        val equipment = content.items.mapNotNull { it.equipment }
        assertEquals(mapOf(WeaponType.SWORD to 13, WeaponType.SABER to 11, WeaponType.STAFF to 4, WeaponType.WHIP to 6),
            equipment.mapNotNull { it.weaponType }.groupingBy { it }.eachCount())
        assertEquals(mapOf(EquipmentSlot.HEAD to 7, EquipmentSlot.BODY to 20, EquipmentSlot.HANDS to 6, EquipmentSlot.FEET to 6),
            equipment.filter { it.weaponType == null }.groupingBy { it.slot }.eachCount())

        val opening = prepare().copy(inventory = tokens.associateWith { 1 })
        val trial = opening.copy(trialTurnedIn = true, inventory = emptyMap())
        val two = trial.copy(inventory = tokens.take(2).associateWith { 1 })
        val four = trial.copy(inventory = tokens.take(4).associateWith { 1 })
        for ((index, state) in listOf(opening, trial, two, four).withIndex()) {
            for (npcId in listOf(master, tailor, doctor)) {
                val stock = content.shops.single { it.npcId == npcId }.stock
                val expected = stock.filter { it.unlock.ordinal <= ShopUnlock.INTRODUCTION.ordinal + index }
                    .filter { it.forSale }.associate { row -> row.itemId to content.items.single { it.id == row.itemId }.faceValue }
                assertEquals(expected, shop(state, npcId).buy.associate { it.item.id to it.price })
            }
        }
        assertEquals(mapOf("ration" to 20), shop(start(), granny).buy.associate { it.item.id to it.price })
        assertEquals(mapOf("ration" to 20, "bamboo_rod" to 300, "woven_creel" to 100),
            shop(trial, granny).buy.associate { it.item.id to it.price })
        assertEquals(listOf("wound_balm" to 50, "trauma_powder" to 400),
            shop(opening, doctor).buy.map { it.item.id to it.price })
        val lateSaber = GameAction.BuyItem(master, "narrow_long_saber")
        assertEquals(ActionResult.Blocked(ActionRequirement.ShopProgressRequired(ShopUnlock.TRIAL)),
            engine.dispatch(atNpc(opening, master), lateSaber))
        assertEquals(ActionResult.Blocked(ActionRequirement.ShopProgressRequired(ShopUnlock.FOUR_TOKENS)),
            engine.dispatch(atNpc(two, master), lateSaber))
    }

    @Test
    fun pendingLootCountsOnlyAfterClaimAndEachSectCountsOnce() {
        val before = prepare().copy(trialTurnedIn = true)
        val gates = listOf(
            Triple(1, tailor, "road_leather_armour"),
            Triple(3, master, "narrow_long_saber"),
        )
        for ((owned, npcId, gear) in gates) {
            val state = before.copy(inventory = tokens.take(owned).associateWith { 6 })
            val config = checkNotNull(content.openingSparring)
            val fixture = GameEngine(content.copy(openingSparring = config.copy(
                opponent = config.opponent.copy(maxHealth = 1),
                lootGroups = listOf(SparringLootGroup(1, mapOf(tokens[owned] to 1))),
            ))) { 44 }
            val fight = atNpc(state, config.npcId)
            var result = fixture.dispatch(fight, GameAction.BeginSparring(config.npcId, seed = 13L)) as ActionResult.Changed
            for (round in 1..12) {
                val battle = checkNotNull(result.sparring)
                if (battle.result != null) break
                result = fixture.dispatch(result.state, GameAction.AttackSparring(battle.boutId, round), battle)
                    as ActionResult.Changed
            }
            val pending = checkNotNull(result.sparring)
            assertEquals(SparringResult.Victory(mapOf(tokens[owned] to 1)), pending.result)
            assertFalse(shop(result.state, npcId).buy.any { it.item.id == gear })
            val claimed = fixture.dispatch(result.state, GameAction.ClaimSparringLoot(pending.boutId), pending)
                as ActionResult.Changed
            assertTrue(shop(claimed.state, npcId).buy.any { it.item.id == gear })
        }
    }

    @Test
    fun onlySpareEquipmentCanBeSoldAndTradeRechecksLocationAndLimits() {
        val worn = "cloth_wristguard"
        val replacement = "thin_leather_wrap"
        val sale = GameAction.SellItem(tailor, worn)
        val before = atNpc(start(), tailor).copy(inventory = mapOf(worn to 1))
        assertEquals(ActionResult.Blocked(ActionRequirement.EquipmentLocked), engine.dispatch(before, sale))

        val state = atNpc(prepare(), tailor).copy(inventory = mapOf(worn to 2, replacement to 1, "trial_token" to 1))
        val equipped = change(state, GameAction.Equip(worn))
        assertEquals(ActionResult.Blocked(ActionRequirement.SellerTooFar), engine.dispatch(atNpc(equipped, master), sale))
        assertEquals(ActionResult.Blocked(ActionRequirement.TradeCoinLimit), engine.dispatch(equipped.copy(coins = Int.MAX_VALUE), sale))
        val sold = change(equipped, sale)
        assertEquals(equipped.copy(coins = equipped.coins + 5, inventory = equipped.inventory + (worn to 1)), sold)
        assertEquals(ActionResult.Blocked(ActionRequirement.ItemWorn), engine.dispatch(sold, sale))
        assertEquals(ActionRequirement.ItemWorn, shop(sold, tailor).sell.single { it.item.id == worn }.block)
        assertEquals(ActionResult.Blocked(ActionRequirement.ItemQuestBound),
            engine.dispatch(sold, GameAction.SellItem(tailor, "trial_token")))

        val swapped = change(sold, GameAction.Equip(replacement))
        val available = change(swapped, sale)
        assertEquals(mapOf(EquipmentSlot.HANDS to replacement), available.equipped)
        assertFalse(worn in available.inventory)
        assertEquals(ActionResult.Blocked(ActionRequirement.ItemMissing), engine.dispatch(available, sale))
    }

    @Test
    fun buyingUsesFundsAndLaterEquippingUsesAttributesAndTheSpecifiedSkill() {
        val state = prepare(Attributes(11, 23, 23, 23))
        val held = change(state, GameAction.Equip("sample_light_wood_staff"))
        val purchased = change(held, GameAction.BuyItem(master, "thick_wood_saber"))
        assertEquals(held.coins - 70, purchased.coins)
        assertEquals(1, purchased.inventory["thick_wood_saber"])
        assertEquals(held.equipped, purchased.equipped)
        assertEquals(ActionResult.Blocked(ActionRequirement.EquipmentAttributeRequired(Attribute.STRENGTH, 16, 11)),
            engine.dispatch(purchased, GameAction.Equip("thick_wood_saber")))

        val sword = "willow_sword"
        val withSword = purchased.copy(inventory = purchased.inventory + (sword to 1))
        fun swordLevel(level: Int) = withSword.copy(martialTraining = withSword.martialTraining.copy(
            levels = withSword.martialTraining.levels + ("basic_sword" to level),
        ))
        assertEquals(ActionResult.Blocked(ActionRequirement.EquipmentArtRequired("基本剑术", 2, 1)),
            engine.dispatch(swordLevel(1), GameAction.Equip(sword)))
        assertEquals(sword, change(swordLevel(2), GameAction.Equip(sword)).equipped[EquipmentSlot.WEAPON])

        val atDoctor = atNpc(purchased, doctor).copy(coins = 49)
        assertEquals(ActionResult.Blocked(ActionRequirement.CoinsMissing(1)),
            engine.dispatch(atDoctor, GameAction.BuyItem(doctor, "wound_balm")))
        val medicine = change(atDoctor.copy(coins = 450), GameAction.BuyItem(doctor, "wound_balm"))
        val both = change(medicine, GameAction.BuyItem(doctor, "trauma_powder"))
        assertEquals(0, both.coins)
        assertEquals(35, change(both, GameAction.SellItem(doctor, "wound_balm")).coins)
        assertEquals(280, change(both, GameAction.SellItem(doctor, "trauma_powder")).coins)
    }

    private fun start(attributes: Attributes = engine.creation.balancedAttributes) =
        change(null, GameAction.Start(Gender.MALE, attributes))

    @Test
    fun pawnshopPaysSeventyPercentOnEveryListedItemAndNoTradeLoopMintsMoney() {
        val pawn = "pingan_ge_langtai"
        val prices = content.items.mapNotNull { item -> item.faceValue?.let { item.id to it } }.toMap()
        val stock = atNpc(start(), pawn).copy(coins = 0, inventory = prices.mapValues { 1 })
        val offers = shop(stock, pawn).sell.associate { it.item.id to it.price }
        assertEquals(prices.mapValues { it.value * 7 / 10 }, offers)
        assertEquals(24, offers["white_jade_tofu"])
        assertEquals(105, offers["butter_tea"])
        assertEquals(175, offers["crucian_carp"])
        for ((id, price) in offers) {
            val sold = change(stock, GameAction.SellItem(pawn, id))
            assertEquals(price, sold.coins)
            assertFalse(id in sold.inventory)
        }
        val costs = content.shops.flatMap { it.stock }.filter { it.forSale }.associate {
            it.itemId to prices.getValue(it.itemId)
        }.toMutableMap()
        costs[content.supplies.foodItemId] = prices.getValue(content.supplies.foodItemId)
        repeat(content.exchanges.size) {
            for (exchange in content.exchanges) {
                if (!exchange.costs.all { it.itemId in costs }) continue
                val expense = exchange.costs.sumOf { costs.getValue(it.itemId) * it.quantity }
                val id = exchange.reward.itemId
                val perItem = expense / exchange.reward.quantity
                costs[id] = minOf(costs[id] ?: Int.MAX_VALUE, perItem)
                assertTrue(id, (offers[id] ?: 0) <= perItem)
            }
        }
    }

    private fun prepare(attributes: Attributes = engine.creation.balancedAttributes): GameState {
        val state = atNpc(start(attributes), master).copy(potential = 26)
        val quest = "sample_sect_introduction"
        return listOf(
            GameAction.JoinSect(master, "qingheng"),
            GameAction.LearnMartialArt(master, "basic_unarmed", 1),
            GameAction.LearnMartialArt(master, "shouxian_palm", 1),
            GameAction.AcceptQuest(quest, "confirm_trial", 0),
            GameAction.CompleteQuestObjective(quest, "confirm_trial", 1),
            GameAction.TurnInQuest(quest, 1),
        ).fold(state, ::change)
    }

    private fun change(state: GameState?, action: GameAction) = (engine.dispatch(state, action) as ActionResult.Changed).state

    private fun shop(state: GameState, id: String) =
        checkNotNull((engine.dispatch(atNpc(state, id), GameAction.InspectLocation) as ActionResult.Display).exploration.shop)

    private fun atNpc(state: GameState, id: String): GameState {
        val npc = content.npcs.single { it.id == id }
        val location = content.locations.single { it.id == npc.locationId }
        return state.copy(position = WorldPosition(location.sceneId, location.tile))
    }
}
