package com.baijin.game.core.content

import com.baijin.game.core.EquipmentSlot
import com.baijin.game.core.EquipmentStats
import com.baijin.game.core.QuestStage
import com.baijin.game.core.SparringOutcome
import com.baijin.game.core.SparringSide
import com.baijin.game.core.SparringState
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
    val demonstration: String? = null,
) {
    /** The earlier, unarmed sample bouts share these IDs. Never give them the new reply policy. */
    fun challengeReply(fight: SparringState, items: List<ItemDefinition>): ChallengeReply? {
        if (opponent.challenge == null || !fight.formal || fight.encounterId != id || fight.opponentId != npcId ||
            fight.outcome != SparringOutcome.IN_PROGRESS) return null
        val actor = fight.opponent
        if (actor.maxHealth != opponent.maxHealth || actor.maxInnerPower != opponent.maxInnerPower ||
            actor.strength != opponent.strength || actor.agility != opponent.agility) return null
        val stats = opponent.challengeStats(items, actor.weaponType) ?: return null
        val responses = fight.rounds.count { round ->
            round.opponentAction != null || round.strikes.any { it.attacker == SparringSide.OPPONENT }
        }
        return stats.reply(responses, actor.innerPower)
    }
}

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
    val challenge: ChallengeProfile? = null,
    val equipmentIds: List<String> = emptyList(),
) {
    internal fun withEquipment(items: Map<String, ItemDefinition>): SparringOpponentDefinition {
        if (equipmentIds.isEmpty()) return this
        val gear = equipmentIds.map { checkNotNull(items.getValue(it).equipment) }
        val stats = gear.fold(EquipmentStats()) { total, piece -> total + piece.stats }
        return copy(
            weaponType = gear.firstOrNull { it.slot == EquipmentSlot.WEAPON }?.weaponType,
            powerBonus = powerBonus + stats.power,
            hitBonus = hitBonus + stats.hit,
            defense = defense.copy(
                baseParryPercent = defense.baseParryPercent + stats.parry,
                protection = defense.protection + stats.protection,
                evasionBonus = defense.evasionBonus + stats.evasion,
            ),
        )
    }

    fun challengeStats(items: List<ItemDefinition>, equippedWeapon: WeaponType? = weaponType): ChallengeStats? {
        val profile = challenge ?: return null
        val names = mutableListOf<String>()
        val slots = mutableSetOf<EquipmentSlot>()
        var stats = EquipmentStats()
        var sword = false
        for (id in profile.equipmentIds) {
            val item = items.firstOrNull { it.id == id } ?: return null
            val piece = item.equipment ?: return null
            if (!slots.add(piece.slot)) return null
            if (piece.slot == EquipmentSlot.WEAPON) {
                if (equippedWeapon == null) continue
                if (piece.weaponType != WeaponType.SWORD || equippedWeapon != piece.weaponType) return null
                sword = true
            }
            names += item.name
            stats += piece.stats
        }
        if (equippedWeapon != null && !sword) return null
        val attack = (if (sword) profile.sword else profile.unarmed) / 2
        val parry = profile.parry / 2
        return ChallengeStats(
            profile, names, sword, attack,
            power = 5 + strength + attack / 5 + stats.power,
            hitBonus = stats.hit,
            nominalCriticalBasisPoints = 300 + 5 * strength + attack,
            defense = SparringDefenseDefinition(
                (profile.baseParryPercent + parry / 15 + stats.parry).coerceIn(0, 50),
                stats.protection, stats.evasion,
            ),
        )
    }
}

@Serializable
enum class ChallengeTactic { EVERY_THIRD_REPLY, FIRST_SWORD_REPLY }

/** Learned basic levels. Neither challenger has a special application or an extra parry art. */
@Serializable
data class ChallengeProfile(
    val insight: Int,
    val constitution: Int,
    val unarmed: Int,
    val sword: Int = 0,
    val lightness: Int,
    val parry: Int,
    val inner: Int,
    val baseParryPercent: Int,
    val equipmentIds: List<String>,
    val tactic: ChallengeTactic,
)

data class ChallengeStats(
    val profile: ChallengeProfile,
    val equipmentNames: List<String>,
    val hasSword: Boolean,
    val effectiveAttack: Int,
    val power: Int,
    val hitBonus: Int,
    val nominalCriticalBasisPoints: Int,
    val defense: SparringDefenseDefinition,
) {
    val martialTier: Int get() = 1 + (effectiveAttack + (profile.lightness / 2 + profile.parry / 2) / 2) / 15
    val attackTier: Int get() = minOf(6, 1 + power / 20)

    // Only count actual replies, including misses and parries. Never count the player's finishing hit.
    fun reply(completedReplies: Int, innerPower: Int): ChallengeReply {
        val due = when (profile.tactic) {
            ChallengeTactic.EVERY_THIRD_REPLY -> completedReplies % 3 == 2
            ChallengeTactic.FIRST_SWORD_REPLY -> completedReplies == 0 && hasSword
        }
        val cost = if (due && profile.inner >= 30 && innerPower >= 20) 20 else 0
        return ChallengeReply(power + cost / 2, cost, nominalCriticalBasisPoints)
    }
}

data class ChallengeReply(val power: Int, val innerPowerCost: Int, val nominalCriticalBasisPoints: Int) {
    val variance: Int get() = power / 20
}

@Serializable
data class SparringDefenseDefinition(
    val baseParryPercent: Int,
    val protection: Int = 0,
    val evasionBonus: Int = 0,
    val formalLevels: FormalDefenseLevels? = null,
)

@Serializable
data class FormalDefenseLevels(val effectiveLightness: Int, val effectiveParry: Int)
