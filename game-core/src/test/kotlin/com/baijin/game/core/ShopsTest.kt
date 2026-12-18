package com.baijin.game.core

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
        assertEquals(newCounter.coins - 4, sale.coins)
    }

    @Test
    fun fullCatalogAndStockAdvanceThroughFourStages() {
        val equipment = content.items.mapNotNull { it.equipment }
        assertEquals(mapOf(WeaponType.SWORD to 12, WeaponType.SABER to 10, WeaponType.STAFF to 3, WeaponType.WHIP to 5),
            equipment.mapNotNull { it.weaponType }.groupingBy { it }.eachCount())
        assertEquals(mapOf(EquipmentSlot.HEAD to 7, EquipmentSlot.BODY to 12, EquipmentSlot.HANDS to 6, EquipmentSlot.FEET to 6),
            equipment.filter { it.weaponType == null }.groupingBy { it.slot }.eachCount())

        val opening = prepare().copy(inventory = tokens.associateWith { 1 })
        val trial = opening.copy(trialTurnedIn = true, inventory = emptyMap())
        val two = trial.copy(inventory = tokens.take(2).associateWith { 1 })
        val four = trial.copy(inventory = tokens.take(4).associateWith { 1 })
        for ((index, state) in listOf(opening, trial, two, four).withIndex()) {
            for (npcId in listOf(master, tailor, doctor)) {
                val stock = content.shops.single { it.npcId == npcId }.stock
                val expected = stock.filter { it.unlock.ordinal <= ShopUnlock.INTRODUCTION.ordinal + index }
                    .mapNotNull { row -> row.buyPrice?.let { row.itemId to it } }.toMap()
                assertEquals(expected, shop(state, npcId).buy.associate { it.item.id to it.price })
            }
        }
        assertEquals(mapOf("ration" to 4), shop(start(), granny).buy.associate { it.item.id to it.price })
        assertEquals(mapOf("ration" to 4, "bamboo_rod" to 16, "woven_creel" to 8),
            shop(trial, granny).buy.associate { it.item.id to it.price })
        assertEquals(listOf("wound_balm" to 14, "trauma_powder" to 18),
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
        assertEquals(equipped.copy(coins = equipped.coins + 1, inventory = equipped.inventory + (worn to 1)), sold)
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
        val state = prepare(Attributes(4, 8, 8, 8))
        val held = change(state, GameAction.Equip("sample_light_wood_staff"))
        val purchased = change(held, GameAction.BuyItem(master, "thick_wood_saber"))
        assertEquals(held.coins - 12, purchased.coins)
        assertEquals(1, purchased.inventory["thick_wood_saber"])
        assertEquals(held.equipped, purchased.equipped)
        assertEquals(ActionResult.Blocked(ActionRequirement.EquipmentAttributeRequired(Attribute.STRENGTH, 6, 4)),
            engine.dispatch(purchased, GameAction.Equip("thick_wood_saber")))

        val sword = "willow_sword"
        val withSword = purchased.copy(inventory = purchased.inventory + (sword to 1))
        fun swordLevel(level: Int) = withSword.copy(martialTraining = withSword.martialTraining.copy(
            levels = withSword.martialTraining.levels + ("basic_sword" to level),
        ))
        assertEquals(ActionResult.Blocked(ActionRequirement.EquipmentArtRequired("基本剑术", 2, 1)),
            engine.dispatch(swordLevel(1), GameAction.Equip(sword)))
        assertEquals(sword, change(swordLevel(2), GameAction.Equip(sword)).equipped[EquipmentSlot.WEAPON])

        val atDoctor = atNpc(purchased, doctor).copy(coins = 13)
        assertEquals(ActionResult.Blocked(ActionRequirement.CoinsMissing(1)),
            engine.dispatch(atDoctor, GameAction.BuyItem(doctor, "wound_balm")))
        val medicine = change(atDoctor.copy(coins = 32), GameAction.BuyItem(doctor, "wound_balm"))
        val both = change(medicine, GameAction.BuyItem(doctor, "trauma_powder"))
        assertEquals(0, both.coins)
        assertEquals(3, change(both, GameAction.SellItem(doctor, "wound_balm")).coins)
        assertEquals(4, change(both, GameAction.SellItem(doctor, "trauma_powder")).coins)
    }

    private fun start(attributes: Attributes = engine.creation.balancedAttributes) =
        change(null, GameAction.Start(Gender.MALE, attributes))

    private fun prepare(attributes: Attributes = engine.creation.balancedAttributes): GameState {
        val state = atNpc(start(attributes), master).copy(coins = 0, potential = 26)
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
