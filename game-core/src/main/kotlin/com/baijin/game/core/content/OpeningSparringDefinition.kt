package com.baijin.game.core.content

import com.baijin.game.core.QuestStage
import com.baijin.game.core.WeaponType
import kotlinx.serialization.Serializable

@Serializable
data class OpeningSparringDefinition(
    val id: String,
    val npcId: String,
    val playerDefense: SparringDefenseDefinition,
    val opponent: SparringOpponentDefinition,
    val damageVariance: Int,
    val lootGroups: List<SparringLootGroup> = listOf(SparringLootGroup(1)),
    val requiredLoot: List<SparringQuestLoot> = emptyList(),
    val requiresIntroduction: Boolean = false,
    val requiresQuestId: String? = null,
    val firstVictoryExperience: Int = 0,
    val defeatDisposition: DefeatDisposition? = null,
)

@Serializable
data class DefeatDisposition(val deathEventId: String, val reputationLoss: Int)

@Serializable
data class SparringLootGroup(val weight: Int, val items: Map<String, Int> = emptyMap())

@Serializable
data class SparringQuestLoot(
    val questId: String,
    val stage: QuestStage,
    val items: Map<String, Int>,
    val objectiveId: String? = null,
)

@Serializable
data class SparringOpponentDefinition(
    val strength: Int,
    val agility: Int,
    val maxHealth: Int,
    val maxInnerPower: Int,
    val defense: SparringDefenseDefinition,
    val lightnessBonus: Int = 0,
    val powerBonus: Int = 0,
    val weaponType: WeaponType? = null,
    val move: CombatMoveDefinition? = null,
    val attackArtId: String? = null,
    val hitBonus: Int = 0,
)

@Serializable
data class SparringDefenseDefinition(
    val baseParryPercent: Int,
    val protection: Int = 0,
    val evasionBonus: Int = 0,
)
