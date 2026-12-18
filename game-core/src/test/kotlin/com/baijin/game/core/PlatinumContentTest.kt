package com.baijin.game.core

import com.baijin.game.core.content.ContentLoader
import com.baijin.game.core.content.ContentLoadResult
import com.baijin.game.core.content.LandmarkKind
import com.baijin.game.core.content.NpcService
import com.baijin.game.core.content.SceneDefinition
import com.baijin.game.core.content.spots
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test

class PlatinumContentTest {
    private val resource = checkNotNull(javaClass.getResource("/content/sample.json"))
    private val baseline = (ContentLoader.load(resource.readText()) as ContentLoadResult.Loaded).content
    private val content = PlatinumContent.create(baseline)

    @Test
    fun contentCanInitializeAndStartAndMoveInTheRealEngine() {
        val engine = GameEngine(content) { it.first }
        val start = engine.dispatch(null, GameAction.Start(Gender.FEMALE, content.creation.balancedAttributes))
            as ActionResult.Changed
        assertEquals(6, start.state.contentVersion)
        assertEquals(WorldPosition("player_home", Tile(6, 2)), start.state.position)
        assertEquals(100, start.state.coins)
        val down = engine.dispatch(start.state, GameAction.Move(Direction.SOUTH)) as ActionResult.Changed
        val lower = engine.dispatch(down.state, GameAction.Move(Direction.SOUTH)) as ActionResult.Changed
        val left = engine.dispatch(lower.state, GameAction.Move(Direction.WEST)) as ActionResult.Changed
        val atMat = engine.dispatch(left.state, GameAction.Move(Direction.WEST)) as ActionResult.Changed
        assertEquals(PlatinumContent.STRAW_MAT, atMat.exploration.currentLocation?.id)

        val vendor = content.npcs.single { it.id == content.supplies.sellerNpcId }
        val shopPosition = content.locations.single { it.id == vendor.locationId }
        val atShop = start.state.copy(position = WorldPosition(shopPosition.sceneId, shopPosition.tile))
        val opened = engine.dispatch(atShop, GameAction.InspectNpc(vendor.id)) as ActionResult.Display
        val menu = checkNotNull(opened.exploration.shop)
        assertEquals(listOf("steamed_bun", "roast_chicken_leg"), menu.buy.map { it.item.id })
        assertEquals(listOf(20, 30), menu.buy.map { it.price })
        assertNull(opened.exploration.npcFirstVictory)
        assertTrue(opened.exploration.formalBattleIds.all { it == vendor.challengeEncounterId })
        assertTrue(ContentLoader.load(resource.readText()) is ContentLoadResult.Loaded)
        assertEquals(5, baseline.contentVersion)
        assertThrows(IllegalArgumentException::class.java) { PlatinumContent.create(content) }
    }

    @Test
    fun staticResidentsUseTheApprovedOriginalNumbersNamesLocationsAndChallengeIds() {
        val expected = PlatinumNpcProfiles.all.filterNot { it.isFinale }
        val oldNpcs = baseline.npcs.associateBy { it.id }
        val npcs = content.npcs.associateBy { it.id }
        val locations = content.locations.associateBy { it.id }
        val scenes = content.scenes.associateBy { it.id }
        assertEquals(124, content.npcs.size)
        assertEquals(expected.map { it.id }, content.npcs.map { it.id })
        assertEquals(expected.map { it.morality }, content.npcs.map { it.morality })
        assertTrue(npcs.keys.intersect(PlatinumNpcProfiles.retiredVersion5Ids).isEmpty())
        assertTrue(npcs.keys.intersect(checkNotNull(baseline.pursuit).candidateNpcIds.toSet()).isEmpty())
        assertTrue(content.npcs.all { it.localTopic == null && it.firstVictory == null })

        for (npc in content.npcs) {
            val original = oldNpcs[npc.id]
            val location = locations.getValue(npc.locationId)
            assertEquals(original?.challengeEncounterId ?: "${npc.id}_challenge", npc.challengeEncounterId)
            assertTrue(npc.description.isNotBlank())
            assertTrue(location.tile.isAdjacentTo(checkNotNull(location.objectTile)))
            assertTrue(scenes.getValue(location.sceneId).isWalkable(location.tile))
            assertTrue(npc.dialogue.values.flatten().all { it.service == null || it.service in npc.services })
        }
        assertEquals("胡屠户", npcs.getValue("pingan_butcher").name)
        assertEquals("薛涛", npcs.getValue("yunv_xue_tao").name)
        assertEquals("迎客道童", npcs.getValue("wudang_guest_daoist").name)
        assertEquals("薛千柔", npcs.getValue("snow_xue_qianrou").name)
        assertEquals("镇外采石场", scenes.getValue("quarry").name)
        assertEquals(listOf(48, 59, 81, 95, 102, 111),
            expected.filter { profile -> profile.firstFourGoods.any { it.originalNumber == 77 } }.map { it.originalNumber })
    }

    @Test
    fun replacementSitesAreReachableAndTheirApproachesAvoidCurrentOccupants() {
        val locations = content.locations.associateBy { it.id }
        val scenes = content.scenes.associateBy { it.id }
        val guardedTilePositions = content.npcs.map { locations.getValue(it.locationId) }
            .groupBy { it.sceneId }.mapValues { (_, posts) -> posts.map { checkNotNull(it.objectTile) }.toSet() }
        val changedIds = setOf(
            "pingan_ruffian_post", "pingan_ruffian_leader_post", "pingan_li_yebai_post", "yunv_ruhua_post",
            "wuzhi_chu_hongdeng_post", "binghuo_dakou_muzi_post", "basin_bandit_post", "basin_bandit_leader_post",
            PlatinumContent.BASIN_BOOKCASE, PlatinumContent.SOUTH_POND, PlatinumContent.RIVER_WHARF,
            PlatinumContent.STRAW_MAT, PlatinumContent.COURTHOUSE_NOTICE, PlatinumContent.TIME_END_FINALE,
            PlatinumContent.LANGHUAN_ARRIVAL, PlatinumContent.LANGHUAN_RETURN, PlatinumContent.LANGHUAN_BOOKS,
            PlatinumContent.LANGHUAN_MEDITATION, PlatinumContent.LANGHUAN_PRACTICE, "pavilion_text", "kiln_chest",
        )
        for (id in changedIds) {
            val place = locations.getValue(id)
            val scene = scenes.getValue(place.sceneId)
            val origins = scene.exits.map { it.returnTile }.ifEmpty {
                listOf(locations.getValue(PlatinumContent.LANGHUAN_ARRIVAL).tile)
            }
            val blocked = guardedTilePositions[scene.id].orEmpty() + scene.exits.filter { it.onEntry }.map { it.tile }
            assertTrue("$id must be reachable in ${scene.id}",
                origins.any { reachable(scene, it, blocked).contains(place.tile) })
        }
        assertEquals(LandmarkKind.FISHING, locations[PlatinumContent.SOUTH_POND]?.kind)
        assertEquals(LandmarkKind.FISHING, locations[PlatinumContent.RIVER_WHARF]?.kind)
        assertEquals(Tile(5, 1), baseline.scenes.single { it.id == "old_pass" }.exits.single { it.id == "pass_seal" }.returnTile)
        assertTrue(scenes.getValue("old_pass").isWalkable(Tile(5, 1)))
        assertEquals(baseline.pursuit?.spawnAreas, content.pursuit?.spawnAreas)
        for (area in checkNotNull(content.pursuit).spawnAreas) {
            assertNull(locations.getValue(area.locationId).objectTile)
            assertTrue("${area.locationId} must offer a legal pursuit spawn", area.spots(content, emptySet()).isNotEmpty())
        }
        assertTrue(checkNotNull(content.pursuit).candidateNpcIds.isEmpty())
        assertEquals(content.locations.size, content.locations.distinctBy { WorldPosition(it.sceneId, it.tile) }.size)
        assertTrue(content.scenes.flatMap { it.exits }.none {
            it.requiresIntroduction || it.permitsPublicTrial || it.requiresTrialCompletion ||
                it.requiredCompletedQuestId != null || it.minimumSectTokens != 0 || it.id in setOf("seal_pass", "pass_seal")
        })
    }

    @Test
    fun langhuanArrivalAndReturnTilesAreValidEnginePositions() {
        val engine = GameEngine(content) { it.first }
        val start = engine.dispatch(null, GameAction.Start(Gender.MALE, content.creation.balancedAttributes))
            as ActionResult.Changed
        val arrival = content.locations.single { it.id == PlatinumContent.LANGHUAN_ARRIVAL }
        val state = start.state.copy(position = WorldPosition(arrival.sceneId, arrival.tile))
        val loaded = engine.restoreSavedGame(state) as ActionResult.Display
        assertEquals(PlatinumContent.LANGHUAN, loaded.exploration.scene.id)
        assertEquals(PlatinumContent.LANGHUAN_ARRIVAL, loaded.exploration.currentLocation?.id)
        val next = engine.dispatch(loaded.state, GameAction.Move(Direction.SOUTH)) as ActionResult.Changed
        assertEquals(PlatinumContent.LANGHUAN_RETURN, next.exploration.currentLocation?.id)
        assertEquals(WorldPosition(PlatinumContent.LANGHUAN, Tile(14, 17)), next.state.position)
    }

    @Test
    fun theNewLearningResourceAndEveryGoodsReferenceResolve() {
        val study = checkNotNull(content.study)
        val platinum = checkNotNull(study.platinum)
        val arts = content.martialArts.associateBy { it.id }
        val items = content.items.associateBy { it.id }
        val npcs = content.npcs.associateBy { it.id }
        val locations = content.locations.mapTo(mutableSetOf()) { it.id }
        assertEquals(content.martialArts.size, arts.size)
        assertEquals(content.items.size, items.size)
        assertEquals(18, platinum.instructors.size)
        assertEquals(9, platinum.basicArtIds.size)
        assertTrue(platinum.basicArtIds.all { it in arts })
        assertEquals(15, platinum.instructors.count { it.literacy != null })
        for (instructor in platinum.instructors) {
            assertTrue(NpcService.TRAINING in npcs.getValue(instructor.npcId).services)
            val sect = study.sects.single { it.id == instructor.sectId }
            assertTrue(instructor.artIds.all { id -> id in arts && sect.courses.any { it.artId == id } })
        }
        for ((item, course) in platinum.originalBooks) {
            assertNotNull(items[item])
            assertTrue(course.keys.all { it in arts })
        }
        assertEquals(5, platinum.originalBooks.size)
        assertTrue(platinum.langhuanArts.all { it in arts })
        assertTrue(platinum.sunflowerShelf.locationId in locations)
        assertEquals(setOf("pavilion_text", "kiln_chest"), study.books.map { it.locationId }.toSet())
        assertTrue(study.books.all { it.locationId in locations && it.itemId in items })
        assertEquals(setOf("granny_housework"), content.quests.map { it.id }.toSet())
        assertTrue(content.quests.single().objectives.all { it.locationId in locations && it.housework != null })

        val shops = content.shops.associateBy { it.npcId }
        assertEquals(12, shops.values.count { shop -> shop.stock.any { it.forSale } })
        assertEquals(23, shops.values.sumOf { shop -> shop.stock.count { it.forSale } })
        assertEquals(1, shops.values.count { shop -> shop.stock.any { it.buysBack } })
        assertTrue(shops.values.flatMap { it.stock }.all { it.itemId in items })
        assertEquals(0, items.getValue("hemp_rope").faceValue)
        assertEquals(0, items.getValue("cauliflower_manual").resaleValue)
        assertTrue(shops.values.single { it.earlyBuyback }.stock.none { it.itemId == "triangular_slab" })
        assertEquals(EquipmentSlot.HANDS, items.getValue("fishing_rod").equipment?.slot)
        assertEquals(5, items.getValue("plain_cloth_robe").equipment?.stats?.protection)
        assertEquals(120, content.supplies.foodGainFor(items.getValue("steamed_bun")))
        assertEquals(120, content.supplies.foodGainFor(items.getValue("ration")))
        assertEquals(250, items.getValue("common_carp").foodGain)
        assertTrue(PlatinumGoods.version5ReplacementItemIds.all { (old, new) -> old in items && new in items })
        assertEquals(items.filterValues { it.equipment != null }.keys, PlatinumContent.equipmentIds)
        assertTrue(setOf("river_shrimp", "river_mussel", "mussel_meat", "oilpaper_parcel", "drift_bottle",
            "sunken_wooden_box", "river_pearl").all { it in items })
        assertFalse("seal_event" in locations)
        assertTrue(listOf("yard_rack_binding", "pine_pavilion_niche", "hall_west_archive", "pass_tower_north")
            .none { it in locations })
        assertNull(content.openingTraining?.staff)
        assertNull(content.finale)
        assertNull(content.sealTrials)
        assertTrue(content.gatheringSites.isEmpty())
        assertTrue(content.exchanges.isEmpty())
    }

    @Test
    fun tradingAndLootCanShareTheSameCapacityAndWornCount() {
        val engine = GameEngine(content) { it.first }
        val start = (engine.dispatch(null, GameAction.Start(Gender.MALE, content.creation.balancedAttributes))
            as ActionResult.Changed).state
        val bag = PlatinumInventoryBag
        val full = start.copy(inventory = mapOf("cloth_wristguard" to 18, "fishing_rod" to 1, "common_carp" to 4),
            equipped = mapOf(EquipmentSlot.HANDS to "cloth_wristguard"))
        assertEquals(17, bag.available(full, "cloth_wristguard"))
        assertEquals(16, bag.available(full, "cloth_wristguard", unrecovered = 1))
        assertNull(bag.add(full, "fishing_rod"))
        assertNull(bag.add(full, "hemp_rope"))
        assertEquals(5, bag.add(full, "common_carp")?.inventory?.get("common_carp"))

        val prices = PlatinumGoods.all.associate { it.originalNumber to it.faceValue }
        val trade = PlatinumTrade(PlatinumContent.originalItemIds, prices, bag)
        assertEquals(PlatinumTradeResult.Blocked(ActionRequirement.InventoryFull), trade.buy(full, 35, 35, 2))
        val withSpace = full.copy(inventory = full.inventory - "fishing_rod")
        val bought = trade.buy(withSpace, 35, 35, 2) as PlatinumTradeResult.Completed
        assertEquals(withSpace.coins - 20, bought.state.coins)
        assertEquals(1, bought.state.inventory["steamed_bun"])
    }

    private fun reachable(scene: SceneDefinition, origin: Tile, blocked: Set<Tile>): Set<Tile> {
        val visited = mutableSetOf(origin)
        val pending = ArrayDeque(listOf(origin))
        while (pending.isNotEmpty()) {
            val tile = pending.removeFirst()
            for (direction in Direction.entries) {
                val next = tile.step(direction)
                if (scene.isWalkable(next) && next !in blocked && visited.add(next)) pending.addLast(next)
            }
        }
        return visited
    }
}
