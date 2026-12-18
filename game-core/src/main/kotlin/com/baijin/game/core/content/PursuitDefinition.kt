package com.baijin.game.core.content

import com.baijin.game.core.EquipmentSlot
import com.baijin.game.core.Tile
import kotlinx.serialization.Serializable

@Serializable
data class PursuitDefinition(
    val issuerNpcId: String,
    val candidateNpcIds: List<String>,
    val tiers: List<PursuitTier>,
    val lootTables: Map<String, List<SparringLootGroup>>,
    val spawnAreas: List<PursuitSpawnArea> = emptyList(),
) {
    internal fun encounters(content: GameContent): List<OpeningSparringDefinition> {
        val items = content.items.associateBy { it.id }
        val moves = content.combatMoves.associateBy { it.id }
        return tiers.flatMapIndexed { index, tier ->
            val equipment = tier.equipmentIds.mapNotNull { items[it]?.equipment }
            val weapon = equipment.firstOrNull { it.slot == EquipmentSlot.WEAPON }
            val opponent = tier.opponent
            val appliedGear = opponent.copy(
                weaponType = weapon?.weaponType,
                powerBonus = opponent.powerBonus + equipment.sumOf { it.stats.power },
                hitBonus = equipment.sumOf { it.stats.hit },
                defense = opponent.defense.copy(
                    baseParryPercent = opponent.defense.baseParryPercent + equipment.sumOf { it.stats.parry },
                    protection = opponent.defense.protection + equipment.sumOf { it.stats.protection },
                    evasionBonus = opponent.defense.evasionBonus + equipment.sumOf { it.stats.evasion },
                ),
                move = tier.moveId?.let(moves::get)?.copy(requirements = emptyList()),
                attackArtId = tier.attackArtId,
            )
            candidateNpcIds.map { npcId ->
                OpeningSparringDefinition(pursuitEncounterId(npcId, index + 1), npcId, SparringDefenseDefinition(0),
                    appliedGear, damageVariance = 1, lootGroups = lootTables[tier.lootTable].orEmpty())
            }
        }
    }
}

@Serializable
data class PursuitSpawnArea(val locationId: String, val min: Tile, val max: Tile)

@Serializable
data class PursuitSpot(val occupied: Tile, val approach: Tile)

@Serializable
data class PursuitTier(
    val opponent: SparringOpponentDefinition,
    val attackArtId: String,
    val equipmentIds: List<String>,
    val lootTable: String,
    val moveId: String? = null,
)

internal fun pursuitEncounterId(npcId: String, tier: Int) = "${npcId}_pursuit_$tier"
