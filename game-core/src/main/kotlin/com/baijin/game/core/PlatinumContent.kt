package com.baijin.game.core

import com.baijin.game.core.content.AffinityBand
import com.baijin.game.core.content.DialogueTopic
import com.baijin.game.core.content.GameContent
import com.baijin.game.core.content.ItemDefinition
import com.baijin.game.core.content.ItemKind
import com.baijin.game.core.content.LandmarkKind
import com.baijin.game.core.content.LocationDefinition
import com.baijin.game.core.content.MartialArtDefinition
import com.baijin.game.core.content.NpcDefinition
import com.baijin.game.core.content.NpcService
import com.baijin.game.core.content.SceneDefinition
import com.baijin.game.core.content.ShopDefinition
import com.baijin.game.core.content.ShopStock
import com.baijin.game.core.content.ShopUnlock
import com.baijin.game.core.content.StudyDefinition
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json

object PlatinumContent {
    const val VERSION = 6
    const val BASIN_BOOKCASE = "basin_bookcase"
    const val SOUTH_POND = "south_pond_fishing"
    const val RIVER_WHARF = "wharf_fishing"
    const val STRAW_MAT = "player_home_straw_mat"
    const val COURTHOUSE_NOTICE = "town_hall_notice"
    const val TIME_END_FINALE = "time_end_finale"
    const val LANGHUAN = "world_langhuan"
    const val LANGHUAN_ARRIVAL = "langhuan_arrival"
    const val LANGHUAN_RETURN = "langhuan_return"
    const val LANGHUAN_BOOKS = "langhuan_books"
    const val LANGHUAN_MEDITATION = "langhuan_meditation"
    const val LANGHUAN_PRACTICE = "langhuan_practice"

    @Serializable
    private data class Learning(
        val study: StudyDefinition,
        val martialArtsAdditions: List<MartialArtDefinition>,
        val retiredQuestIds: List<String>,
        val retiredBookSiteIds: List<String>,
    )

    @Serializable
    private data class MapAndEquipment(
        val langhuan: SceneDefinition,
        val legacyEquipmentIds: Set<String>,
        val relocatedLocations: List<LocationDefinition>,
    )

    private val learning by lazy { resource<Learning>("platinum-learning.json") }
    private val mapAndEquipment by lazy { resource<MapAndEquipment>("platinum-map-and-equipment.json") }
    private val fishingItems by lazy { resource<List<ItemDefinition>>("platinum-fishing-items.json") }
    private val residentDescriptions by lazy {
        resource<Map<String, String>>("platinum-resident-descriptions.json").also { descriptions ->
            val ids = PlatinumNpcProfiles.all.filterNot { it.isFinale }.mapTo(mutableSetOf()) { it.id }
            require(descriptions.keys == ids && descriptions.values.none { it.isBlank() }) {
                "Expected one description per platinum resident"
            }
        }
    }

    internal val equipmentIds: Set<String> by lazy {
        mapAndEquipment.legacyEquipmentIds + PlatinumGoods.all.filter { it.occupiesSlotPerUnit }.map { it.id }
    }

    internal val originalItemIds: Map<Int, String> by lazy {
        PlatinumGoods.all.associate { it.originalNumber to it.id }
    }

    fun create(legacy: GameContent): GameContent {
        require(legacy.contentVersion == 5) { "Platinum content must be derived from validated content version 5" }
        val oldNpcs = legacy.npcs.associateBy { it.id }
        val residents = PlatinumNpcProfiles.all.filterNot { it.isFinale }
        val npcs = residents.map { profile -> resident(profile, oldNpcs[profile.id]) }
        val locationsById = legacy.locations.associateBy { it.id }
        val pursuitAnchors = legacy.pursuit?.spawnAreas.orEmpty().mapTo(mutableSetOf()) { it.locationId }
        val retiredLocations = PlatinumNpcProfiles.retiredVersion5Ids.mapNotNull { oldNpcs[it]?.locationId }.toSet() +
            learning.retiredBookSiteIds + setOf("seal_event", "pass_verify", "pass_choice")
        val renamedLocations = residents.mapNotNull { profile ->
            if (profile.oldName == null) return@mapNotNull null
            val old = locationsById.getValue(checkNotNull(profile.version5LocationId))
            old.id to old.name.replace(profile.oldName, profile.name)
        }.toMap()
        val relocatedLocations = mapAndEquipment.relocatedLocations.associateBy { it.id }
        val locations = legacy.locations.filterNot { it.id in retiredLocations }.map { old ->
            relocatedLocations[old.id] ?: old.copy(
                name = renamedLocations[old.id] ?: old.name,
                objectTile = old.objectTile.takeUnless { old.id in pursuitAnchors },
            )
        } + addedLocations(npcs)

        val supplies = legacy.supplies.copy(sellerNpcId = residentId(35), foodItemId = originalItemIds.getValue(2))
        val items = items(legacy, supplies.foodItemId)
        return legacy.copy(
            contentVersion = VERSION,
            locations = locations,
            npcs = npcs,
            scenes = legacy.scenes.filterNot { it.id == "seal_gate" }.map(::openExplorationRoutes) + mapAndEquipment.langhuan,
            items = items,
            supplies = supplies,
            study = learning.study,
            martialArts = legacy.martialArts + learning.martialArtsAdditions,
            basicWeaponArts = legacy.basicWeaponArts + (WeaponType.STAFF to "basic_staff"),
            quests = legacy.quests.filter { it.id == "granny_housework" && it.id !in learning.retiredQuestIds },
            openingTraining = legacy.openingTraining?.copy(sects = emptyList(), staff = null),
            openingSparring = null,
            publicTrial = null,
            restitution = null,
            herbDispute = null,
            sealTrials = null,
            exchanges = emptyList(),
            gatheringSites = emptyList(),
            shops = shops(),
            pursuit = legacy.pursuit?.copy(candidateNpcIds = emptyList()),
            finale = null,
            // Version 6 resolves encounters from the original profiles at the battle entry.
            formalBattles = emptyList(),
        )
    }

    private fun resident(profile: PlatinumNpcProfile, old: NpcDefinition?): NpcDefinition {
        val services = services(profile.originalNumber)
        val dialogue = old?.dialogue?.mapValues { (_, topics) ->
            topics.map { topic ->
                topic.copy(
                    title = replaceOldName(topic.title, profile),
                    text = replaceOldName(topic.text, profile),
                    service = topic.service?.takeIf { it in services },
                    ageVariants = topic.ageVariants.map { it.copy(text = replaceOldName(it.text, profile)) },
                )
            }
        } ?: commonDialogue
        return NpcDefinition(
            id = profile.id,
            name = profile.name,
            locationId = old?.locationId ?: "${profile.id}_post",
            description = residentDescriptions.getValue(profile.id),
            challengeEncounterId = old?.challengeEncounterId ?: "${profile.id}_challenge",
            morality = profile.morality,
            initialAffinity = old?.initialAffinity ?: 0,
            luck = profile.attributes.luck.coerceAtLeast(1),
            dialogue = dialogue,
            services = services,
        )
    }

    private fun replaceOldName(text: String, profile: PlatinumNpcProfile): String =
        profile.oldName?.let { text.replace(it, profile.name) } ?: text

    private fun services(number: Int): List<NpcService> = buildList {
        if (number in PlatinumShopCatalog.shops || number == PlatinumShopCatalog.PAWNBROKER) add(NpcService.SHOP)
        if (number in PlatinumExchangeCatalog.recipes) add(NpcService.EXCHANGE)
        if (number == 25) add(NpcService.HOUSEWORK)
        if (number == 3) add(NpcService.PURSUIT)
        if (number in setOf(6, 10, 26, 31)) add(NpcService.COMMISSION)
        if (number == 7 || number == 31) add(NpcService.PUBLIC_STUDY)
        if (learning.study.platinum?.instructors.orEmpty().any { it.npcId == residentId(number) }) {
            add(NpcService.TRAINING)
        }
    }

    private fun shops(): List<ShopDefinition> {
        val sellers = PlatinumShopCatalog.shops.map { (number, offers) ->
            ShopDefinition(residentId(number), offers.map {
                ShopStock(originalItemIds.getValue(it.itemNumber), forSale = true, buysBack = false,
                    unlock = ShopUnlock.START)
            })
        }
        val resaleIds = PlatinumGoods.all.filter { it.pawnValue != null }.map { it.id } +
            fishingItems.filter { it.faceValue != null }.map { it.id }
        val pawnbroker = ShopDefinition(residentId(PlatinumShopCatalog.PAWNBROKER),
            resaleIds.map { ShopStock(it, unlock = ShopUnlock.START) }, earlyBuyback = true)
        return sellers + pawnbroker
    }

    private fun items(legacy: GameContent, supplyFoodId: String): List<ItemDefinition> {
        val oldItems = legacy.items.associateBy { it.id }
        val originals = PlatinumGoods.all.map { good ->
            val old = oldItems[good.id]
            ItemDefinition(
                id = good.id,
                name = good.name,
                equipment = good.toEquipment(),
                description = when (good.originalNumber) {
                    5 -> old?.description?.let { replaceOldName(it, checkNotNull(PlatinumNpcProfiles.byOriginalNumber(34))) }
                    else -> old?.description
                },
                kind = when (good.kind) {
                    PlatinumGoodKind.MEDICINE -> ItemKind.MEDICINE
                    else -> if (good.originalNumber == 77) ItemKind.QUEST else ItemKind.GENERAL
                },
                foodGain = good.effect?.amount?.takeIf { good.kind == PlatinumGoodKind.FOOD && good.id != supplyFoodId },
                waterGain = good.effect?.water?.takeIf { it > 0 },
                faceValue = good.faceValue.takeIf { good.pawnValue != null },
            )
        }
        val originalIds = originals.mapTo(mutableSetOf()) { it.id }
        return legacy.items.filterNot { it.id in originalIds }.map { item ->
            when {
                item.id == legacy.supplies.foodItemId -> item.copy(foodGain = legacy.supplies.foodGain)
                item.id in retiredItemHints || item.id.endsWith("_sect_token") -> item.copy(description = null)
                else -> item
            }
        } + originals + fishingItems
    }

    // The items remain loadable. Only the retired NPC exchanges and errands are gone.
    private val retiredItemHints = setOf(
        PlatinumFishingItems.PLAIN_CLOTH, "crucian_carp", "dried_herbs", "trial_token", "roadwork_stone",
    )

    private fun PlatinumGood.toEquipment(): EquipmentDefinition? {
        val slot = equipmentSlot ?: return null
        val weapon = when (weaponClass) {
            PlatinumWeaponClass.SWORD -> WeaponType.SWORD
            PlatinumWeaponClass.SABER -> WeaponType.SABER
            PlatinumWeaponClass.WHIP -> WeaponType.WHIP
            PlatinumWeaponClass.STAFF -> WeaponType.STAFF
            null -> null
            else -> error("Unsupported equipment class $weaponClass for $id")
        }
        val modifiers = if (weapon == null) {
            EquipmentStats(protection = equipmentModifiers[0])
        } else {
            EquipmentStats(power = equipmentModifiers[0], hit = equipmentModifiers[1])
        }
        return EquipmentDefinition(slot, weapon, modifiers)
    }

    private fun openExplorationRoutes(scene: SceneDefinition): SceneDefinition = scene.copy(
        name = if (scene.id == "world_north_road") "北路岔口" else scene.name,
        exits = scene.exits.filterNot { it.id == "pass_seal" }.map {
            it.copy(requiresIntroduction = false, permitsPublicTrial = false, requiredCompletedQuestId = null,
                requiresTrialCompletion = false, minimumSectTokens = 0)
        },
    )

    private fun addedLocations(npcs: List<NpcDefinition>): List<LocationDefinition> {
        val residents = npcs.associateBy { it.id }
        val newPosts = newResidents.map { (number, spot) ->
            val npc = residents.getValue(residentId(number))
            LocationDefinition(npc.locationId, npc.name, spot.scene, spot.approach, objectTile = spot.occupied)
        }
        return newPosts + listOf(
            location(BASIN_BOOKCASE, "山间盆地书架", "world_wudang", 25, 19, Tile(25, 20), LandmarkKind.RACK),
            location(SOUTH_POND, "南郊鱼塘", "south_road", 7, 3, Tile(7, 4), LandmarkKind.FISHING),
            location(STRAW_MAT, "家中草席", "player_home", 4, 4, Tile(4, 3)),
            location(COURTHOUSE_NOTICE, "衙门告示", "town_hall", 5, 7, Tile(5, 6)),
            location(TIME_END_FINALE, "时空的尽头", "world_time_end", 24, 9, Tile(24, 8)),
            location(LANGHUAN_ARRIVAL, "琅嬛福地", LANGHUAN, 14, 16),
            location(LANGHUAN_RETURN, "回传台", LANGHUAN, 14, 17),
            location(LANGHUAN_BOOKS, "岩壁藏书龛", LANGHUAN, 7, 8, kind = LandmarkKind.RACK),
            location(LANGHUAN_MEDITATION, "静坐台", LANGHUAN, 22, 5, kind = LandmarkKind.PRACTICE),
            location(LANGHUAN_PRACTICE, "自练坪", LANGHUAN, 23, 13, kind = LandmarkKind.PRACTICE),
        )
    }

    private fun location(
        id: String, name: String, scene: String, x: Int, y: Int, objectTile: Tile? = null,
        kind: LandmarkKind = LandmarkKind.LANDMARK,
    ) = LocationDefinition(id, name, scene, Tile(x, y), kind, objectTile)

    private fun residentId(number: Int) = checkNotNull(PlatinumNpcProfiles.byOriginalNumber(number)).id

    private inline fun <reified T> resource(name: String): T =
        checkNotNull(PlatinumContent::class.java.getResourceAsStream("/content/$name")) { "Missing content/$name" }
            .bufferedReader(Charsets.UTF_8).use { Json.decodeFromString<T>(it.readText()) }

    private data class ResidentSpot(val scene: String, val occupied: Tile, val approach: Tile)

    private val newResidents = mapOf(
        21 to ResidentSpot("west_orchard", Tile(3, 10), Tile(2, 10)),
        22 to ResidentSpot("west_orchard", Tile(3, 6), Tile(2, 6)),
        24 to ResidentSpot("town_east", Tile(10, 5), Tile(10, 6)),
        60 to ResidentSpot("world_yunv", Tile(21, 17), Tile(21, 18)),
        73 to ResidentSpot("world_wuzhi", Tile(12, 5), Tile(13, 5)),
        87 to ResidentSpot("world_island", Tile(32, 9), Tile(32, 10)),
        105 to ResidentSpot("world_wudang", Tile(22, 19), Tile(23, 19)),
        106 to ResidentSpot("world_wudang", Tile(24, 17), Tile(24, 18)),
    )

    private val commonDialogue = AffinityBand.entries.associateWith {
        listOf(
            DialogueTopic("打招呼", "来了。有什么事？"),
            DialogueTopic("问候", "近来可好？"),
            DialogueTopic("闲谈", "这里来往的人不算多。"),
            DialogueTopic("道别", "路上当心。"),
        )
    }
}
