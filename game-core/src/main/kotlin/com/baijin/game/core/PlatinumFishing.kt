package com.baijin.game.core

import kotlinx.serialization.Serializable
import kotlin.random.Random

internal object PlatinumFishingItems {
    const val SHRIMP = "river_shrimp"
    const val MUSSEL = "river_mussel"
    const val MUSSEL_MEAT = "mussel_meat"
    const val PARCEL = "oilpaper_parcel"
    const val BOTTLE = "drift_bottle"
    const val BOX = "sunken_wooden_box"
    const val PEARL = "river_pearl"
    const val PLAIN_CLOTH = "ordinary_cloth"
    const val WOUND_BALM = "wound_balm"
    const val JACKET = "stitched_jacket"
    const val WILLOW_SWORD = "willow_sword"
}

@Serializable
enum class FishingExtra { WILLOW_SWORD, BRIDGE_MAP, KILN_MAP, HEXI_RECEIPT }

@Serializable
enum class FishingBook(val itemId: String) {
    BRIDGE("pattern_step_manual"), KILN("joined_blade_manual"),
}

@Serializable
data class FishingBox(val extra: FishingExtra? = null)

@Serializable
data class PlatinumFishingState(
    val boxes: List<FishingBox> = emptyList(),
    val discoveries: Set<FishingExtra> = emptySet(),
    val claimedBooks: Set<FishingBook> = emptySet(),
    val readExchangeClues: Set<Int> = emptySet(),
    val heardHexiStory: Boolean = false,
) {
    init {
        require(boxes.all { it.extra == null || it.extra in discoveries })
        require(!heardHexiStory || FishingExtra.HEXI_RECEIPT in discoveries)
    }
}

internal enum class FishingCatch { CARP, SHRIMP, MUSSEL, PARCEL, BOTTLE, BOX, EMPTY, ESCAPED, NO_ROOM }

internal data class FishingTransition(
    val state: GameState,
    val fishing: PlatinumFishingState,
    val duration: Int = 0,
    val catch: FishingCatch? = null,
    val granted: List<String> = emptyList(),
    val extra: FishingExtra? = null,
    val exchangeClue: Int? = null,
)

internal sealed interface FishingCastResult {
    data class Cast(val change: FishingTransition) : FishingCastResult
    data class Blocked(val requirement: ActionRequirement) : FishingCastResult
}

internal class PlatinumFishing(
    private val itemIds: Map<Int, String>,
    private val bag: PlatinumBag,
) {
    fun validState(state: GameState, fishing: PlatinumFishingState): Boolean =
        fishing.boxes.size == (state.inventory[PlatinumFishingItems.BOX] ?: 0) &&
            fishing.readExchangeClues.all { it in PlatinumExchangeCatalog.recipes }

    fun cast(
        state: GameState, fishing: PlatinumFishingState, atFishingSite: Boolean, random: Random,
    ): FishingCastResult {
        if (!atFishingSite) return FishingCastResult.Blocked(ActionRequirement.GatheringUnavailable)
        if (state.equipped[EquipmentSlot.HANDS] != itemIds.getValue(73)) {
            return FishingCastResult.Blocked(ActionRequirement.GatheringToolsMissing(listOf("钓杆（手部装备）")))
        }
        if (state.character.health < HEALTH_COST) {
            return FishingCastResult.Blocked(ActionRequirement.GatheringHealth(HEALTH_COST, state.character.health))
        }
        if (state.gameTime > Long.MAX_VALUE - DURATION) {
            return FishingCastResult.Blocked(ActionRequirement.TimeLimitReached)
        }
        val spent = state.copy(character = state.character.copy(health = state.character.health - HEALTH_COST))
        val draw = random.nextInt(100)
        if (draw < 50 && bag.available(state, itemIds.getValue(76)) < 1) {
            return FishingCastResult.Cast(FishingTransition(spent, fishing, DURATION, FishingCatch.ESCAPED))
        }
        val (catch, item) = when (draw) {
            in 0..49 -> FishingCatch.CARP to itemIds.getValue(74)
            in 50..57 -> FishingCatch.SHRIMP to PlatinumFishingItems.SHRIMP
            in 58..62 -> FishingCatch.MUSSEL to PlatinumFishingItems.MUSSEL
            in 63..66 -> FishingCatch.PARCEL to PlatinumFishingItems.PARCEL
            in 67..68 -> FishingCatch.BOTTLE to PlatinumFishingItems.BOTTLE
            69 -> FishingCatch.BOX to PlatinumFishingItems.BOX
            else -> return FishingCastResult.Cast(FishingTransition(spent, fishing, DURATION, FishingCatch.EMPTY))
        }
        val packed = bag.add(spent, item)
            ?: return FishingCastResult.Cast(FishingTransition(spent, fishing, DURATION, FishingCatch.NO_ROOM))
        val updated = if (catch == FishingCatch.BOX) catchBox(fishing, state.character.luck, random) else fishing
        return FishingCastResult.Cast(FishingTransition(packed, updated, DURATION, catch, listOf(item)))
    }

    private fun catchBox(fishing: PlatinumFishingState, luck: Int, random: Random): PlatinumFishingState {
        val extra = if (random.nextInt(100) < 10) drawExtra(fishing, luck, random) else null
        return fishing.copy(boxes = fishing.boxes + FishingBox(extra),
            discoveries = if (extra == null) fishing.discoveries else fishing.discoveries + extra)
    }

    internal fun drawExtra(fishing: PlatinumFishingState, luck: Int, random: Random): FishingExtra {
        val mapChoices = buildList {
            if (FishingBook.BRIDGE !in fishing.claimedBooks) add(FishingExtra.BRIDGE_MAP)
            if (FishingBook.KILN !in fishing.claimedBooks) add(FishingExtra.KILN_MAP)
        }
        val newMaps = mapChoices.filterNot(fishing.discoveries::contains)
        val maps = newMaps.ifEmpty { mapChoices }
        fun weight(base: Int, discovered: Boolean) = base * (100 + if (discovered) 0 else luck.coerceIn(1, 100))

        val swordWeight = weight(5, FishingExtra.WILLOW_SWORD in fishing.discoveries)
        val mapWeight = if (maps.isEmpty()) 0 else weight(3, newMaps.isEmpty())
        val receiptWeight = if (FishingExtra.HEXI_RECEIPT in fishing.discoveries || fishing.heardHexiStory) 0
            else weight(2, false)
        val draw = random.nextInt(swordWeight + mapWeight + receiptWeight)
        return when {
            draw < swordWeight -> FishingExtra.WILLOW_SWORD
            draw < swordWeight + mapWeight -> if (maps.size == 1) maps.single() else maps.random(random)
            else -> FishingExtra.HEXI_RECEIPT
        }
    }

    fun open(
        state: GameState, fishing: PlatinumFishingState, item: String, random: Random,
        eligibleClues: Set<Int> = emptySet(),
    ): FishingTransition? {
        if (bag.available(state, item) < 1) return null
        val box = if (item == PlatinumFishingItems.BOX) fishing.boxes.firstOrNull() ?: return null else null
        val clue = if (item == PlatinumFishingItems.BOTTLE) {
            val unread = (eligibleClues intersect PlatinumExchangeCatalog.recipes.keys) - fishing.readExchangeClues
            if (unread.isEmpty()) null else unread.sorted().random(random)
        } else null
        val rewards = when (item) {
            PlatinumFishingItems.MUSSEL -> buildList {
                add(PlatinumFishingItems.MUSSEL_MEAT)
                if (random.nextInt(100) < 20) add(PlatinumFishingItems.PEARL)
            }
            PlatinumFishingItems.PARCEL ->
                listOf(if (random.nextInt(100) < 50) PlatinumFishingItems.PLAIN_CLOTH else PlatinumFishingItems.WOUND_BALM)
            PlatinumFishingItems.BOTTLE -> emptyList()
            PlatinumFishingItems.BOX -> buildList {
                add(PlatinumFishingItems.JACKET)
                if (box?.extra == FishingExtra.WILLOW_SWORD) add(PlatinumFishingItems.WILLOW_SWORD)
            }
            else -> return null
        }
        var next = state.consumeOne(item)
        for (reward in rewards) next = bag.add(next, reward) ?: return null
        val progress = when {
            box != null -> fishing.copy(boxes = fishing.boxes.drop(1))
            clue != null -> fishing.copy(readExchangeClues = fishing.readExchangeClues + clue)
            else -> fishing
        }
        return FishingTransition(next, progress, granted = rewards, extra = box?.extra, exchangeClue = clue)
    }

    fun hearHexiStory(fishing: PlatinumFishingState, speaker: Int?): PlatinumFishingState? =
        fishing.copy(heardHexiStory = true).takeIf {
            speaker == 20 && !fishing.heardHexiStory && FishingExtra.HEXI_RECEIPT in fishing.discoveries &&
                fishing.boxes.none { box -> box.extra == FishingExtra.HEXI_RECEIPT }
        }

    fun claimBook(
        state: GameState, fishing: PlatinumFishingState, presentBook: FishingBook?,
    ): FishingTransition? {
        if (presentBook == null || presentBook in fishing.claimedBooks) return null
        if (presentBook == FishingBook.BRIDGE && state.equipped[EquipmentSlot.HEAD] != itemIds.getValue(40)) return null
        val claimed = bag.add(state, presentBook.itemId) ?: return null
        return FishingTransition(claimed, fishing.copy(claimedBooks = fishing.claimedBooks + presentBook),
            granted = listOf(presentBook.itemId))
    }

    private companion object {
        const val HEALTH_COST = 40
        const val DURATION = 4
    }
}
