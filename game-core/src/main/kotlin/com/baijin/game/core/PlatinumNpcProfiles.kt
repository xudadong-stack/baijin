package com.baijin.game.core

import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json

@Serializable
data class PlatinumNpcPosition(val mapNumber: Int, val x: Int, val y: Int)

@Serializable
data class PlatinumNpcAttributes(
    val strength: Int,
    val dexterity: Int,
    val comprehension: Int,
    val constitution: Int,
    val appearance: Int,
    val luck: Int,
)

@Serializable
data class PlatinumNpcCombat(
    val attack: Int,
    val defense: Int,
    val damage: Int,
    val armor: Int,
    val experience: Int,
    val force: Int,
    val health: Int,
    val maxHealth: Int,
    val innerPower: Int,
    val maxInnerPower: Int,
    val effectiveMaxHealth: Int,
)

@Serializable
data class PlatinumNpcItem(val originalNumber: Int, val equipped: Boolean)

@Serializable
data class PlatinumNpcSkill(val originalNumber: Int, val symbol: String, val level: Int)

@Serializable
data class PlatinumNpcProfile(
    val originalNumber: Int,
    val id: String,
    val name: String,
    val originalName: String,
    val originalRegion: String,
    val originalLocation: String,
    val originalPosition: PlatinumNpcPosition? = null,
    val oldName: String? = null,
    val version5LocationId: String? = null,
    val version5EncounterId: String? = null,
    val version5Morality: Int? = null,
    val sourceLines: String,
    val genderValue: Int,
    val age: Int,
    val morality: Int,
    val factionSymbol: String,
    val attributes: PlatinumNpcAttributes,
    val combat: PlatinumNpcCombat,
    val goods: List<PlatinumNpcItem?>,
    val coins: Int,
    val appliedSkillBytes: List<Int>,
    val skills: List<PlatinumNpcSkill>,
    val shopGoodsNumbers: List<Int> = emptyList(),
    val visitRequiredExperience: Int? = null,
    val downstreamTasks: List<String>,
) {
    val isFinale: Boolean get() = originalNumber >= 126
    val ageDecade: Int get() = age / 10 * 10
    val visibleEquipment: List<PlatinumNpcItem> get() = goods.take(3).filterNotNull().filter { it.equipped }
    val firstFourGoods: List<PlatinumNpcItem> get() = goods.take(4).filterNotNull()
}

object PlatinumNpcProfiles {
    const val DYNAMIC_PURSUIT_NUMBER = 125
    const val VERSION_5_FINALE_ENCOUNTER_ID = "seal_gate_trial"
    const val TOWN_MONK_ID = "town_monk"

    val retiredVersion5Ids: Set<String> = setOf(
        "sample_master", "town_sparring_partner", "town_trial_opponent", "herb_carrier_fang",
    )

    val all: List<PlatinumNpcProfile> by lazy {
        val source = checkNotNull(javaClass.getResourceAsStream("/content/platinum-npc-profiles.json"))
        source.bufferedReader(Charsets.UTF_8).use { Json.decodeFromString(it.readText()) }
    }

    private val byNumber by lazy { all.associateBy { it.originalNumber } }
    private val byId by lazy { all.associateBy { it.id } }

    fun byOriginalNumber(number: Int): PlatinumNpcProfile? = byNumber[number]
    fun byStableId(id: String): PlatinumNpcProfile? = byId[id]
}
