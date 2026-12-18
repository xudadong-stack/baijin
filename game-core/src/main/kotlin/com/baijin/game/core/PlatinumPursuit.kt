package com.baijin.game.core

import com.baijin.game.core.content.PursuitSpot
import kotlinx.serialization.Serializable
import kotlin.random.Random

@Serializable
data class PlatinumPursuitRound(
    val tier: Int,
    val name: String,
    val gender: Int,
    val locationId: String,
    val spot: PursuitSpot,
    val acceptedSecond: Long,
    val experience: Int,
    val completed: Boolean = false,
) {
    val potential get() = experience / 4

    init {
        require(tier in 1..10)
        require(gender in 0..1 && name.isNotBlank() && locationId.isNotBlank())
        require(acceptedSecond >= 0 && experience in 80 * tier..159 * tier && experience % tier == 0)
    }
}

internal enum class PlatinumPursuitReply { UNAVAILABLE, REFUSED, ASSIGNED, REPEAT_TARGET, COOLDOWN, NO_SPAWN }
internal data class PlatinumPursuitDispatch(val round: PlatinumPursuitRound?, val reply: PlatinumPursuitReply)

internal enum class NoticeSubject { PLAYER, PURSUIT_TARGET, NONE }
internal data class PlatinumNotice(val subject: NoticeSubject, val name: String? = null)

internal data class PursuitSourceStats(
    val attack: Int, val defense: Int, val damage: Int, val armor: Int,
    val strength: Int, val agility: Int, val insight: Int, val constitution: Int, val appearance: Int, val luck: Int,
    val experience: Int, val maxHealth: Int, val maxInnerPower: Int, val learnedLevels: Collection<Int>,
)

internal enum class PursuitSect(val skills: List<Int>, val weaponNumber: Int) {
    BAGUA(listOf(12, 11, 15, 14), 11),
    FLOWER(listOf(19, 17, 16, 20), 22),
    RED_LOTUS(listOf(24, 23, 21, 25), 21),
    IGA(listOf(27, 29, 28, 26), 11),
    TAIJI(listOf(31, 30, 33, 32), 35),
    SNOW(listOf(39, 38, 35, 36), 35),
}

internal data class PlatinumPursuitProfile(
    val round: PlatinumPursuitRound,
    val sect: PursuitSect,
    val stats: PursuitSourceStats,
    val skills: Map<Int, Int>,
    val applications: List<Int>,
    val addForce: Int,
) {
    val number get() = PlatinumPursuit.TARGET
    val age get() = 34
    val ageBand get() = 30
    val morality get() = 0
    val biography get() = ""
    val maxHealth get() = stats.maxHealth
    val health get() = maxHealth
    val effectiveMaxHealth get() = maxHealth
    val innerPower get() = stats.maxInnerPower
    val lootCoins get() = 10
    val weaponNumber get() = sect.weaponNumber
}

@Serializable
data class PlatinumKillCounts(val ordinary: Int = 0, val commissioned: Int = 0, val pursuit: Int = 0) {
    init {
        require(ordinary in 0..255 && commissioned in 0..255 && pursuit in 0..255)
    }
}

internal data class PlatinumKillEffects(
    val commissions: PlatinumCommissionState,
    val round: PlatinumPursuitRound?,
    val counts: PlatinumKillCounts,
    val experience: Int = 0,
    val potential: Int = 0,
)

internal object PlatinumPursuit {
    const val ISSUER = 3
    const val TARGET = 125
    private val surnames = "赵钱孙李周吴郑王"
    private val givenNames = "英雄豪杰梅兰竹菊"

    fun dispatch(
        round: PlatinumPursuitRound?, speaker: Int?, morality: Int, currentSecond: Long,
        spawnLocations: Map<String, List<PursuitSpot>>, random: Random,
    ): PlatinumPursuitDispatch {
        if (speaker != ISSUER) return PlatinumPursuitDispatch(round, PlatinumPursuitReply.UNAVAILABLE)
        if (morality < 128) return PlatinumPursuitDispatch(round, PlatinumPursuitReply.REFUSED)
        val elapsed = if (round == null) 0 else currentSecond - round.acceptedSecond
        val tier = when {
            round == null -> 1
            round.completed && elapsed <= 300 -> return PlatinumPursuitDispatch(round, PlatinumPursuitReply.COOLDOWN)
            round.completed -> if (round.tier == 10) 2 else round.tier + 1
            elapsed < 1_200 -> return PlatinumPursuitDispatch(round, PlatinumPursuitReply.REPEAT_TARGET)
            else -> (round.tier - 1).coerceAtLeast(1)
        }
        val available = spawnLocations.filterValues(List<PursuitSpot>::isNotEmpty)
        if (available.isEmpty()) return PlatinumPursuitDispatch(round, PlatinumPursuitReply.NO_SPAWN)

        val location = available.keys.sorted().random(random)
        val spot = available.getValue(location).random(random)
        val surname = surnames[random.nextInt(surnames.length)]
        val nameIndex = random.nextInt(givenNames.length)
        val name = "$surname${givenNames[nameIndex]}"
        return PlatinumPursuitDispatch(
            PlatinumPursuitRound(tier, name, nameIndex / 4, location, spot, currentSecond,
                (80 + random.nextInt(80)) * tier),
            PlatinumPursuitReply.ASSIGNED,
        )
    }

    fun activeTarget(round: PlatinumPursuitRound?) = round?.takeUnless(PlatinumPursuitRound::completed)

    fun notice(morality: Int, playerName: String, round: PlatinumPursuitRound?): PlatinumNotice {
        if (morality < 128) return PlatinumNotice(NoticeSubject.PLAYER, playerName)
        val target = activeTarget(round) ?: return PlatinumNotice(NoticeSubject.NONE)
        return PlatinumNotice(NoticeSubject.PURSUIT_TARGET, target.name)
    }

    // Generate once at contact. Keep the returned profile with a fight or its restored snapshot.
    fun profile(
        round: PlatinumPursuitRound?, source: PursuitSourceStats, weaponDamage: (Int) -> Int, random: Random,
    ): PlatinumPursuitProfile? {
        val target = activeTarget(round) ?: return null
        val sect = PursuitSect.entries.random(random)
        val coefficient = 75 + 5 * target.tier
        fun scale(value: Int) = (value.toLong() * coefficient / 100).coerceAtMost(Int.MAX_VALUE.toLong()).toInt()
        val bestByte = source.learnedLevels.maxOfOrNull { it and 255 } ?: 0
        val level = scale(bestByte) and 255
        val prepared = source.copy(
            damage = source.damage + weaponDamage(sect.weaponNumber),
            experience = scale(source.experience),
            maxHealth = scale(source.maxHealth),
            maxInnerPower = scale(source.maxInnerPower),
            learnedLevels = emptyList(),
        )
        return PlatinumPursuitProfile(target, sect, prepared,
            ((0..8) + sect.skills).associateWith { level }, sect.skills + sect.skills[1], prepared.maxInnerPower / 40)
    }

    // Called only for a verified kill, alongside the same fight's ordinary money and goods settlement.
    fun killEffects(
        commissions: PlatinumCommissionState, round: PlatinumPursuitRound?, counts: PlatinumKillCounts,
        opponent: Int, fightTarget: PlatinumPursuitRound?,
    ): PlatinumKillEffects {
        if (opponent == TARGET) {
            val target = activeTarget(round)
            if (target == null || target != fightTarget) return PlatinumKillEffects(commissions, round, counts)
            val counted = counts.copy(pursuit = (counts.pursuit + 1).coerceAtMost(255))
            return PlatinumKillEffects(commissions, target.copy(completed = true), counted, target.experience, target.potential)
        }
        if (opponent !in 1..124) return PlatinumKillEffects(commissions, round, counts)
        val hit = commissions.kill.stage == PlatinumCommissionStage.ACTIVE && commissions.kill.target == opponent
        val updated = if (hit) commissions.copy(kill = commissions.kill.copy(stage = PlatinumCommissionStage.ACHIEVED))
            else commissions
        val counted = counts.copy(ordinary = (counts.ordinary + 1) and 255,
            commissioned = (counts.commissioned + if (hit) 1 else 0) and 255)
        return PlatinumKillEffects(updated, round, counted)
    }
}
