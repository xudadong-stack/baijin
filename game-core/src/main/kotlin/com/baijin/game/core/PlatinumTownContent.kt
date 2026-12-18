package com.baijin.game.core

import com.baijin.game.core.content.ItemDefinition
import com.baijin.game.core.content.ItemKind

/** Extra fishing goods to append when building version 6 content. */
object PlatinumTownContent {
    val fishingItems = listOf(
        ItemDefinition(PlatinumFishingItems.SHRIMP, "河虾", kind = ItemKind.MATERIAL, foodGain = 60),
        ItemDefinition(PlatinumFishingItems.MUSSEL, "河蚌", kind = ItemKind.MATERIAL),
        ItemDefinition(PlatinumFishingItems.MUSSEL_MEAT, "蚌肉", kind = ItemKind.MATERIAL, foodGain = 80),
        ItemDefinition(PlatinumFishingItems.PARCEL, "油纸包", kind = ItemKind.MATERIAL),
        ItemDefinition(PlatinumFishingItems.BOTTLE, "漂流瓶", kind = ItemKind.MATERIAL),
        ItemDefinition(PlatinumFishingItems.BOX, "沉底木匣", kind = ItemKind.MATERIAL),
        ItemDefinition(PlatinumFishingItems.PEARL, "珍珠", kind = ItemKind.MATERIAL, faceValue = 286),
    )
}
