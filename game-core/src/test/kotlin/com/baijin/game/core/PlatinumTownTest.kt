package com.baijin.game.core

import com.baijin.game.core.content.ItemDefinition
import com.baijin.game.core.content.LandmarkKind
import com.baijin.game.core.content.LocationDefinition
import com.baijin.game.core.content.loadBundledSample
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.random.Random

class PlatinumTownTest {
    private val legacy = loadBundledSample()
    private val pond = LocationDefinition("test_south_pond", "南郊鱼塘", "south_fork", Tile(6, 3), LandmarkKind.FISHING)
    private val originalItems = PlatinumGoods.all.map { good ->
        ItemDefinition(good.id, good.name, foodGain = good.effect?.takeIf {
            it.kind == PlatinumGoodEffectKind.FOOD_AND_WATER
        }?.amount, faceValue = good.faceValue)
    }
    private val content = legacy.copy(contentVersion = 6, locations = legacy.locations + pond,
        items = (originalItems + legacy.items + PlatinumTownContent.fishingItems).distinctBy { it.id })
    private val town = PlatinumTown(content)
    private val start = batchHero(coins = 0).copy(contentVersion = 6)
    private fun id(number: Int) = checkNotNull(PlatinumGoods.byOriginalNumber(number)).id
    private fun site(siteId: String, state: GameState = start): GameState {
        val location = content.locations.single { it.id == siteId }
        return state.copy(position = WorldPosition(location.sceneId, location.tile))
    }
    private fun meet(number: Int, state: GameState = start): GameState {
        val person = checkNotNull(PlatinumNpcProfiles.byOriginalNumber(number))
        return site(content.npcs.single { it.id == person.id }.locationId, state)
    }

    @Test
    fun onlyFormalContentAndReachablePresentPeopleHaveOfficialDialogue() {
        assertFalse(PlatinumTown(legacy).isAvailable(start))
        val lady = meet(25)
        assertFalse(town.isAvailable(lady.copy(contentVersion = 5)))
        assertNull(town.talk(start, 25, BatchDraws()).proposed)
        assertEquals(29, PlatinumDialogue.topics.keys.count { it != 125 })
        assertEquals(43, PlatinumDialogue.topics.filterKeys { it != 125 }.values.sumOf { it.size })
        assertEquals(5, PlatinumDialogue.common.size)
        val seller = meet(35)
        val hidden = seller.copy(platinum = seller.platinum.copy(removed = setOf(
            checkNotNull(PlatinumNpcProfiles.byOriginalNumber(35)).id,
        )))
        assertTrue(town.sales(hidden, 35).isEmpty())
        val heard = town.talk(seller, 35, BatchDraws(1))
        assertEquals(PlatinumDialogue.topics.getValue(35)[1], heard.text)
        assertNull(heard.proposed)
        val generic = meet(7)
        assertEquals("「没看到我在忙吗，你还是找别人 CHAT 去吧。」", town.talk(generic, 7, BatchDraws(3)).text)
    }

    @Test
    fun visitConsumesTalkThenExchangeOpensOnNextTalkAndRechecksLocation() {
        val accepted = checkNotNull(town.talk(meet(6), 6, BatchDraws(0, 0)).proposed)
        val child = meet(2, accepted).copy(inventory = mapOf(id(6) to 2))
        val first = town.talk(child, 2, BatchDraws())
        val answered = checkNotNull(first.proposed)
        assertNull(first.confirmation)
        assertEquals(PlatinumCommissionStage.ACHIEVED, answered.platinum.commissions.visit.stage)
        val second = town.talk(answered, 2, BatchDraws(0))
        assertNull(second.proposed)
        assertEquals(child.inventory, answered.inventory)
        val request = checkNotNull(second.confirmation)
        assertNull(town.confirm(meet(6, answered), request).proposed)
        val exchanged = checkNotNull(town.confirm(answered, request).proposed)
        assertEquals(mapOf(id(40) to 1), exchanged.inventory)
        assertNull(town.confirm(exchanged, request).proposed)
    }

    @Test
    fun commissionDispatchKeepsStoredTimeAndRewardRunsFromPlayedSeconds() {
        val old = PlatinumCommissionSlot(storedSecond = 17, base = 1)
        val mayor = meet(6, start.copy(playedMillis = 400_000, platinum = start.platinum.copy(
            commissions = PlatinumCommissionState(visit = old))))
        val issued = checkNotNull(town.talk(mayor, 6, BatchDraws(1, 2)).proposed)
        assertEquals(17L, issued.platinum.commissions.visit.storedSecond)
        val visited = checkNotNull(town.talk(meet(2, issued), 2, BatchDraws()).proposed)
        val reported = checkNotNull(town.talk(meet(6, visited), 6, BatchDraws()).proposed)
        assertEquals(400L, reported.platinum.commissions.visit.storedSecond)
        val scholar = meet(31, reported.copy(playedMillis = 1_600_000))
        val reward = checkNotNull(town.talk(scholar, 31, BatchDraws(69)).proposed)
        assertEquals(9, reward.experience)
        assertEquals(PlatinumCommissionStage.EMPTY, reward.platinum.commissions.visit.stage)
        assertNull(town.talk(reward, 31, BatchDraws()).proposed)
    }

    @Test
    fun choresPayOnceAndBunCanBePurchasedImmediately() {
        val assigned = checkNotNull(town.talk(meet(25), 25, BatchDraws(0)).proposed)
        assertEquals(PlatinumChore.SWEEP, assigned.platinum.housework.assigned)
        assertNull(town.chore(assigned, PlatinumChore.FIREWOOD))
        var active = checkNotNull(town.chore(site("town_granny_yard", assigned), PlatinumChore.SWEEP)?.proposed)
        assertEquals(70, active.character.health)
        val initial = active.platinum.housework
        repeat(4) {
            active = checkNotNull(town.advanceWork(active, active.platinum.housework)?.proposed)
        }
        assertEquals(start.gameTime, active.gameTime)
        assertEquals(50, active.coins)
        assertNull(town.advanceWork(active, initial))
        val vendor = meet(35, active)
        val goods = town.sales(vendor, 35)
        assertEquals(listOf(id(2), id(1)), goods.map(PlatinumTownSale::itemId))
        val bun = town.buy(vendor, 35, id(2))
        assertTrue(bun.closeShop)
        val fed = checkNotNull(bun.proposed)
        assertEquals(30, fed.coins)
        assertEquals(1, fed.inventory[id(2)])
        assertNull(town.buy(active, 35, id(2)).proposed)
    }

    @Test
    fun migratedChoreStillGetsReminderAboveThresholdAndClearsLegacyMarkerOnCompletion() {
        val legacyWork = PlatinumHouseworkState(assigned = PlatinumChore.WATER, round = 7, legacyCarryover = true)
        val veteran = start.copy(experience = 5_003, platinum = start.platinum.copy(housework = legacyWork))
        val talk = town.talk(meet(25, veteran), 25, BatchDraws())
        assertEquals("老身吩咐你的事做完了么？", talk.text)
        assertTrue(town.journal(veteran).any { it.title == "家务 · 挑水" })
        assertNull(talk.proposed)
        var worker = checkNotNull(town.chore(site("town_well", veteran), PlatinumChore.WATER)?.proposed)
        assertTrue(worker.platinum.housework.legacyCarryover)
        assertTrue(town.talk(meet(25, worker), 25, BatchDraws()).text.contains("没做完"))
        repeat(4) {
            worker = checkNotNull(town.advanceWork(worker, worker.platinum.housework)?.proposed)
        }
        assertFalse(worker.platinum.housework.legacyCarryover)
        assertTrue(town.talk(meet(25, worker), 25, BatchDraws()).text.contains("小有名气"))
    }

    @Test
    fun fishingSitesShareSavedCatchAndBookCanBeTakenOnlyAtItsProp() {
        val hero = start.copy(character = start.character.copy(health = 80),
            equipped = mapOf(EquipmentSlot.HANDS to id(73)), inventory = mapOf(id(73) to 1, id(76) to 1))
        assertNull(town.fish(hero, BatchDraws()).proposed)
        val river = checkNotNull(town.fish(site("wharf_fishing", hero), BatchDraws(49)).proposed)
        assertEquals(1, river.inventory[id(74)])
        val landed = checkNotNull(town.fish(site(pond.id, river), BatchDraws(69, 0, 750, 1)).proposed)
        assertEquals(18L, landed.gameTime)
        assertEquals(0, landed.character.health)
        val opened = checkNotNull(town.useItem(landed, PlatinumFishingItems.BOX, BatchDraws())?.proposed)
        assertTrue(FishingExtra.KILN_MAP in opened.platinum.fishing.discoveries)
        assertNull(opened.inventory[FishingBook.KILN.itemId])
        assertNull(town.claimBook(opened, FishingBook.KILN.itemId)?.proposed)
        val book = checkNotNull(town.claimBook(site("kiln_chest", opened), FishingBook.KILN.itemId)?.proposed)
        assertEquals(1, book.inventory[FishingBook.KILN.itemId])
        assertNull(town.claimBook(book, FishingBook.KILN.itemId)?.proposed)
    }

    @Test
    fun pendingChaseIsVisibleAtTheTimeLimitUntilTheConstableReplacesIt() {
        val constable = meet(3, start.copy(playedMillis = 500L))
        val issued = checkNotNull(town.talk(constable, 3, Random(1)).proposed)
        val target = checkNotNull(issued.platinum.pursuit)
        assertEquals(0L, target.acceptedSecond)
        val atLimit = issued.copy(playedMillis = 1_200_000L)
        assertTrue(town.notice(atLimit).text.contains(target.name))
        val refused = atLimit.copy(platinum = atLimit.platinum.copy(morality = 127))
        assertTrue(town.notice(refused, "华青").text.contains("华青"))
        assertNull(town.talk(refused, 3, BatchDraws()).proposed)
        val next = checkNotNull(town.talk(atLimit, 3, Random(1)).proposed)
        assertEquals(1_200L, next.platinum.pursuit?.acceptedSecond)
        assertNotNull(town.journal(next).firstOrNull { it.title.startsWith("追缉") })
    }

    @Test
    fun hexiCanTellTheSavedStoryAndOfferExchangeInTheSameConversation() {
        val found = PlatinumFishingState(discoveries = setOf(FishingExtra.HEXI_RECEIPT))
        val player = meet(20, start.copy(inventory = mapOf(id(74) to 30), platinum = start.platinum.copy(fishing = found)))
        val opening = town.talk(player, 20, BatchDraws(0))
        val heard = checkNotNull(opening.proposed)
        assertTrue(heard.platinum.fishing.heardHexiStory)
        assertTrue(opening.text.contains("旧渔具铺"))
        assertEquals(player.inventory, heard.inventory)
        assertTrue(opening.confirmation is PlatinumTownConfirmation.Exchange)
        val confirm = checkNotNull(town.confirm(heard, checkNotNull(opening.confirmation)).proposed)
        assertEquals(mapOf(id(33) to 1), confirm.inventory)
        assertNull(town.talk(confirm, 20, BatchDraws(0)).proposed)
    }

    @Test
    fun twoElixirsRaiseOnlyCapacityAndRetainWoundsAndCurrentPower() {
        val item = id(10)
        val made = start.copy(inventory = mapOf(item to 2), character = start.character.copy(
            innerPower = 100, maxInnerPower = 196, maxHealth = 149, effectiveMaxHealth = 129))
        val first = checkNotNull(town.useItem(made, item, BatchDraws())?.proposed)
        val second = checkNotNull(town.useItem(first, item, BatchDraws())?.proposed)
        assertEquals(206, second.character.maxInnerPower)
        assertEquals(100, second.character.innerPower)
        assertEquals(151, second.character.maxHealth)
        assertEquals(131, second.character.effectiveMaxHealth)
        assertEquals(100, second.character.health)
        assertNull(second.inventory[item])
    }

    @Test
    fun teaAndOriginalMedicineDoNotSpendWhenTheirPrimaryConditionFails() {
        val tea = id(3)
        val medicine = id(8)
        val stocked = start.copy(inventory = mapOf(tea to 1, medicine to 1), food = start.maxFood, water = 0)
        assertNull(town.useItem(stocked, tea, BatchDraws())?.proposed)
        assertNull(town.useItem(stocked, medicine, BatchDraws())?.proposed)
        val thirsty = stocked.copy(food = 0)
        val drank = checkNotNull(town.useItem(thirsty, tea, BatchDraws())?.proposed)
        assertEquals(180, drank.food)
        assertEquals(200, drank.water)
        assertFalse(tea in drank.inventory)
        val injured = drank.copy(character = drank.character.copy(health = 50, effectiveMaxHealth = 51))
        val repaired = checkNotNull(town.useItem(injured, medicine, BatchDraws())?.proposed)
        assertEquals(76, repaired.character.effectiveMaxHealth)
        assertEquals(50, repaired.character.health)
        assertFalse(medicine in repaired.inventory)
    }
}
