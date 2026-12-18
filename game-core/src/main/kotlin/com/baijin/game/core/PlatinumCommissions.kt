package com.baijin.game.core

import kotlinx.serialization.Serializable
import kotlin.random.Random

@Serializable
enum class PlatinumCommissionKind(val issuer: Int) { VISIT(6), FIND(10), KILL(26) }

@Serializable
enum class PlatinumCommissionStage { EMPTY, ACTIVE, ACHIEVED, AWAITING_REWARD }

@Serializable
data class PlatinumCommissionSlot(
    val stage: PlatinumCommissionStage = PlatinumCommissionStage.EMPTY,
    val target: Int = 0,
    val rank: Int = 0,
    val tableSize: Int = 0,
    val storedSecond: Long = 0,
    val base: Int = 0,
) {
    init {
        require(target in 0..124 && (stage == PlatinumCommissionStage.EMPTY || target != 0))
        require(rank in 0..tableSize && tableSize <= 118)
        require(storedSecond >= 0 && base in 0..0xffff)
    }
}

@Serializable
data class PlatinumCommissionState(
    val visit: PlatinumCommissionSlot = PlatinumCommissionSlot(),
    val find: PlatinumCommissionSlot = PlatinumCommissionSlot(),
    val kill: PlatinumCommissionSlot = PlatinumCommissionSlot(),
) {
    operator fun get(kind: PlatinumCommissionKind) = when (kind) {
        PlatinumCommissionKind.VISIT -> visit
        PlatinumCommissionKind.FIND -> find
        PlatinumCommissionKind.KILL -> kill
    }

    internal fun replace(kind: PlatinumCommissionKind, slot: PlatinumCommissionSlot) = when (kind) {
        PlatinumCommissionKind.VISIT -> copy(visit = slot)
        PlatinumCommissionKind.FIND -> copy(find = slot)
        PlatinumCommissionKind.KILL -> copy(kill = slot)
    }

    internal fun hasAwaitingReward() = PlatinumCommissionKind.entries.any {
        this[it].stage == PlatinumCommissionStage.AWAITING_REWARD
    }
}

internal enum class CommissionReply {
    NO_SERVICE, WRONG_MORALITY, COLLECT_REWARD_FIRST, NO_TARGET, ASSIGNED, REMINDER, OFFER_ITEM, REPORTED,
}

internal data class CommissionTalk(
    val progress: PlatinumCommissionState,
    val reply: CommissionReply,
    val slot: PlatinumCommissionSlot? = null,
) {
    val consumed get() = reply != CommissionReply.NO_SERVICE
}

internal data class CommissionChange(
    val state: GameState,
    val progress: PlatinumCommissionState,
    val experienceGranted: Int = 0,
    val potentialGranted: Int = 0,
    // Keep the draw even when the award has expired or is capped at zero.
    val reward: CommissionReward? = null,
)

internal enum class CommissionReward { EXPERIENCE, POTENTIAL }

internal class PlatinumCommissions(
    private val itemIds: Map<Int, String>,
    private val bag: PlatinumBag,
    peopleExperience: Map<Int, Int>,
    itemExperience: Map<Int, Int>,
) {
    private val people = sortedTargets(peopleExperience)
    private val goods = sortedTargets(itemExperience)

    private fun sortedTargets(experience: Map<Int, Int>): List<Pair<Int, Int>> =
        experience.toList().sortedWith(compareBy<Pair<Int, Int>> { it.second }.thenBy { it.first })

    // The caller supplies the original dispatch scratch time independently of the game clock.
    fun issuerTalk(
        state: GameState, progress: PlatinumCommissionState, speaker: Int?, morality: Int, currentSecond: Long,
        dispatchSecond: Long, presentPeople: Set<Int>, insight: Int, random: Random,
    ): CommissionTalk {
        val kind = PlatinumCommissionKind.entries.firstOrNull { it.issuer == speaker }
            ?: return CommissionTalk(progress, CommissionReply.NO_SERVICE)
        if (kind == PlatinumCommissionKind.KILL && morality >= 128) {
            return CommissionTalk(progress, CommissionReply.WRONG_MORALITY)
        }
        if (progress.hasAwaitingReward()) return CommissionTalk(progress, CommissionReply.COLLECT_REWARD_FIRST)
        val slot = progress[kind]
        return when (slot.stage) {
            PlatinumCommissionStage.EMPTY -> {
                val table = if (kind == PlatinumCommissionKind.FIND) goods
                    else people.filter { (number, _) -> number in presentPeople }
                val selected = dispatch(table, state.experience, state.character.luck, insight, dispatchSecond, random)
                    ?: return CommissionTalk(progress, CommissionReply.NO_TARGET)
                CommissionTalk(progress.replace(kind, selected), CommissionReply.ASSIGNED, selected)
            }
            PlatinumCommissionStage.ACHIEVED -> {
                val waiting = slot.awaitReward(currentSecond)
                CommissionTalk(progress.replace(kind, waiting), CommissionReply.REPORTED, waiting)
            }
            PlatinumCommissionStage.ACTIVE -> {
                val id = itemIds[slot.target]
                val offer = kind == PlatinumCommissionKind.FIND && id != null && bag.available(state, id) > 0
                CommissionTalk(progress, if (offer) CommissionReply.OFFER_ITEM else CommissionReply.REMINDER, slot)
            }
            PlatinumCommissionStage.AWAITING_REWARD -> error("Handled by the common pending-reward check")
        }
    }

    private fun dispatch(
        table: List<Pair<Int, Int>>, experience: Int, luck: Int, insight: Int, dispatchSecond: Long, random: Random,
    ): PlatinumCommissionSlot? {
        if (table.isEmpty()) return null
        val eligible = table.count { (_, threshold) -> threshold <= experience }
        val upper = minOf(eligible, table.lastIndex)
        val index = if (upper == 0) 0 else random.nextInt(upper)
        val (target, threshold) = table[index]
        val base = commissionBase(index + 1, table.size, experience, threshold, luck, insight, random)
        return PlatinumCommissionSlot(PlatinumCommissionStage.ACTIVE, target, index + 1, table.size, dispatchSecond, base)
    }

    fun visitTalk(progress: PlatinumCommissionState, speaker: Int?): PlatinumCommissionState? =
        progress.visit.takeIf { it.stage == PlatinumCommissionStage.ACTIVE && it.target == speaker }
            ?.let { progress.copy(visit = it.copy(stage = PlatinumCommissionStage.ACHIEVED)) }


    fun confirmItem(
        state: GameState, progress: PlatinumCommissionState, speaker: Int?, expected: PlatinumCommissionSlot,
        currentSecond: Long,
    ): CommissionChange? {
        val slot = progress.find
        if (speaker != PlatinumCommissionKind.FIND.issuer || progress.hasAwaitingReward() ||
            slot.stage != PlatinumCommissionStage.ACTIVE || slot != expected) return null
        val id = itemIds[slot.target] ?: return null
        if (bag.available(state, id) < 1) return null
        return CommissionChange(state.consumeOne(id), progress.copy(find = slot.awaitReward(currentSecond)))
    }

    fun collectReward(
        state: GameState, progress: PlatinumCommissionState, speaker: Int?, currentSecond: Long, random: Random,
    ): CommissionChange? {
        if (speaker != 31 || !progress.hasAwaitingReward()) return null
        val sum = PlatinumCommissionKind.entries.sumOf {
            val slot = progress[it]
            if (currentSecond - slot.storedSecond <= 1_200) slot.base else 0
        } and 0xffff
        val total = (3 * sum) and 0xffff
        val inExperience = random.nextInt(100) < 70
        val experience = if (inExperience) total.coerceAtMost(Int.MAX_VALUE - state.experience) else 0
        val potential = if (inExperience) 0 else (total / 2).coerceAtMost(Int.MAX_VALUE - state.potential)
        fun clear(slot: PlatinumCommissionSlot) = if (slot.stage == PlatinumCommissionStage.AWAITING_REWARD) {
            slot.copy(stage = PlatinumCommissionStage.EMPTY)
        } else slot

        val cleared = PlatinumCommissionState(clear(progress.visit), clear(progress.find), clear(progress.kill))
        return CommissionChange(state.copy(experience = state.experience + experience, potential = state.potential + potential),
            cleared, experience, potential, if (inExperience) CommissionReward.EXPERIENCE else CommissionReward.POTENTIAL)
    }

    fun searchMat(state: GameState, atHomeMat: Boolean): GameState? {
        val rope = itemIds[19] ?: return null
        if (!atHomeMat || bag.available(state, rope) > 0) return null
        return bag.add(state, rope)
    }
}

private fun PlatinumCommissionSlot.awaitReward(currentSecond: Long) =
    copy(stage = PlatinumCommissionStage.AWAITING_REWARD, storedSecond = currentSecond)

private fun commissionBase(
    rank: Int, size: Int, experience: Int, threshold: Int, luck: Int, insight: Int, random: Random,
): Int {
    val multiplier = when ((experience / 10_000) and 255) {
        in 0..9 -> 1
        in 10..99 -> 2
        else -> 3
    }
    val total = experience.toLong() + threshold
    val scaled = 200L * rank / size * multiplier * experience / total * threshold / total
    val lucky = random.nextInt(luck.coerceAtLeast(1))
    val bonus = (lucky + random.nextInt(insight.coerceAtLeast(1))) and 255
    return if (scaled + bonus >= 200) 200 + lucky else scaled.toInt() + bonus
}
