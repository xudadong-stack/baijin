package com.baijin.game.core

import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json

@Serializable
enum class PlatinumGoodKind { FOOD, MEDICINE, WEAPON, ARMOR, BOOK, OTHER }

@Serializable
enum class PlatinumGoodEffectKind { FOOD_AND_WATER, WOUND_REPAIR, INNER_POWER_CAPACITY }

@Serializable
data class PlatinumGoodEffect(
    val kind: PlatinumGoodEffectKind,
    val amount: Int = 0,
    val water: Int = 0,
    val woundDivisor: Int = 0,
)

@Serializable
enum class PlatinumGoodSourceKind { PURCHASE, EXCHANGE, VICTORY, SCENE, FISHING, FINALE_PROFILE }

@Serializable
data class PlatinumGoodSource(
    val kind: PlatinumGoodSourceKind,
    val npcNumber: Int? = null,
    val location: String? = null,
)

@Serializable
data class PlatinumGood(
    val originalNumber: Int,
    val id: String,
    val name: String,
    val symbol: String,
    val kind: PlatinumGoodKind,
    val originalSubtype: String,
    val paperValue: Int,
    val equipmentModifiers: List<Int> = emptyList(),
    val equipmentSlot: EquipmentSlot? = null,
    val weaponClass: PlatinumWeaponClass? = null,
    val effect: PlatinumGoodEffect? = null,
    val originalBookTable: String? = null,
    val commissionExperience: Int? = null,
    val sources: List<PlatinumGoodSource>,
) {
    val faceValue: Int get() = paperValue and 0xffff
    val pawnValue: Int? get() = if (originalNumber == 77) null else faceValue * 7 / 10
    val occupiesSlotPerUnit: Boolean get() = kind == PlatinumGoodKind.WEAPON || kind == PlatinumGoodKind.ARMOR
    // The first weapon or armor modifier is the amount added by original NPC loading.
    val damageOrArmor: Int? get() = equipmentModifiers.firstOrNull()
}

object PlatinumGoods {
    val all: List<PlatinumGood> by lazy {
        val source = checkNotNull(javaClass.getResourceAsStream("/content/platinum-goods.json"))
        source.bufferedReader(Charsets.UTF_8).use { Json.decodeFromString(it.readText()) }
    }

    /** Stable sort preserves original commission order even when experience ties. */
    val commissionsInOriginalOrder: List<PlatinumGood> by lazy {
        all.filter { it.commissionExperience != null }.sortedWith(
            compareBy<PlatinumGood> { it.commissionExperience }.thenBy { it.originalNumber },
        )
    }

    private val byNumber by lazy { all.associateBy { it.originalNumber } }
    private val byId by lazy { all.associateBy { it.id } }

    fun byOriginalNumber(number: Int): PlatinumGood? = byNumber[number]
    fun byStableId(id: String): PlatinumGood? = byId[id]

    val version5ReplacementItemIds: Map<String, String> = mapOf(
        "bamboo_rod" to "fishing_rod",
        "woven_creel" to "fish_creel",
        "crucian_carp" to "common_carp",
        "reading_glasses" to "presbyopia_glasses",
    )
}
