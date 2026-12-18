package com.baijin.game.core

import com.baijin.game.core.content.OpeningSparringDefinition
import com.baijin.game.core.content.SparringDefenseDefinition
import com.baijin.game.core.content.SparringLootGroup
import com.baijin.game.core.content.SparringOpponentDefinition
import kotlin.random.Random
import kotlin.random.nextInt

/** Offline rules for the opening bout from 1d70f77, save schema 9 and bundled content 3. */
internal val v9OpeningSparring = OpeningSparringDefinition(
    id = "opening_sparring",
    npcId = "town_sparring_partner",
    playerDefense = SparringDefenseDefinition(baseParryPercent = 5),
    opponent = SparringOpponentDefinition(
        strength = 7, agility = 7, maxHealth = 45, maxInnerPower = 18,
        defense = SparringDefenseDefinition(baseParryPercent = 8),
    ),
    damageVariance = 1,
    lootGroups = listOf(
        SparringLootGroup(45),
        SparringLootGroup(30, mapOf("sample_light_wood_staff" to 1)),
        SparringLootGroup(20, mapOf("cloth_wristguard" to 1)),
        SparringLootGroup(5, mapOf("sample_light_wood_staff" to 1, "cloth_cap" to 1)),
    ),
)

internal fun SparringState.matchesV9Opening(): Boolean =
    !formal && encounterId == v9OpeningSparring.id && opponentId == v9OpeningSparring.npcId &&
        damageVariance == v9OpeningSparring.damageVariance &&
        opponent.strength == v9OpeningSparring.opponent.strength &&
        opponent.agility == v9OpeningSparring.opponent.agility &&
        opponent.maxHealth == v9OpeningSparring.opponent.maxHealth &&
        opponent.maxInnerPower == v9OpeningSparring.opponent.maxInnerPower &&
        opponent.defense == v9OpeningSparring.opponent.defense &&
        player.effects.isEmpty() && opponent.effects.isEmpty() &&
        rounds.all { round ->
            round.playerAction == null && round.opponentAction == null &&
                round.strikes.size in 1..2 && round.strikes.first().attacker == SparringSide.PLAYER &&
                (round.strikes.size == 1 || round.strikes.last().attacker == SparringSide.OPPONENT) &&
                round.strikes.all { it.moveId == null && it.opening == null && it.attackerInnerPower == null }
        }

/** A stale round number or finished bout cannot consume another action. */
internal fun SparringState.attackV9Opening(roundNumber: Int): SparringState? {
    if (outcome != SparringOutcome.IN_PROGRESS || roundNumber != rounds.size + 1) return null
    val random = Random(nextRoundSeed)
    // The next seed is part of the same state update as the completed round.
    return settleV9Round(random.nextLong()) { random.nextInt(it) }
}

private fun SparringState.settleV9Round(nextSeed: Long, draw: (IntRange) -> Int): SparringState {
    val roundNumber = rounds.size + 1
    val first = strikeV9(SparringSide.PLAYER, player, opponent, roundNumber, draw)
    val reply = if (first.defenderHealth > 0) {
        strikeV9(SparringSide.OPPONENT, opponent, player, roundNumber, draw)
    } else {
        null
    }
    val resultText = when {
        first.defenderHealth == 0 -> "${opponentName}气血耗尽，你赢下这场切磋。"
        reply?.defenderHealth == 0 -> "你气血耗尽，${opponentName}赢下这场切磋。"
        else -> null
    }
    return copy(
        player = player.copy(health = reply?.defenderHealth ?: player.health),
        opponent = opponent.copy(health = first.defenderHealth),
        nextRoundSeed = nextSeed,
        rounds = rounds + SparringRound(roundNumber, listOfNotNull(first, reply), resultText),
    )
}

private fun SparringState.strikeV9(
    side: SparringSide,
    attacker: SparringFighter,
    defender: SparringFighter,
    roundNumber: Int,
    draw: (IntRange) -> Int,
): SparringStrike {
    val (who, target) = if (side == SparringSide.PLAYER) "你" to opponentName else opponentName to "你"
    val lines = attacker.attackLines.ifEmpty { v9PlainUnarmedLines }
    val action = who + lines[(roundNumber - 1) % lines.size]
    fun result(outcome: StrikeOutcome, damage: Int, text: String) = SparringStrike(
        attacker = side,
        outcome = outcome,
        damage = damage,
        defenderHealth = (defender.health - damage).coerceAtLeast(0),
        text = "$action。$text",
    )

    val hitPercent = (75 + 3L * (attacker.agility.toLong() - defender.agility) +
        attacker.attack.hitBonus - defender.defense.evasionBonus).coerceIn(25, 95).toInt()
    if (draw(0..99) >= hitPercent) {
        return result(StrikeOutcome.DODGED, 0, "${target}侧身避过，未受伤（0 点伤害）。")
    }
    if (draw(0..99) < defender.defense.baseParryPercent.coerceIn(0, 50)) {
        return result(StrikeOutcome.PARRIED, 0, "${target}抬手招架，挡住来招（0 点伤害）。")
    }
    val variance = if (damageVariance == 0) 0 else draw(-damageVariance..damageVariance)
    val ordinary = (attacker.attack.power.toLong() + variance - defender.defense.protection).coerceAtLeast(0)
    if (ordinary == 0L) {
        return result(StrikeOutcome.BLOCKED_BY_PROTECTION, 0, "${target}的防护挡尽来招（0 点伤害）。")
    }
    val nominalCritical = 500 + 50L * (attacker.strength.toLong() - 7) + attacker.attack.criticalBonusBasisPoints
    val criticalThreshold = (nominalCritical * attacker.luck / 50).coerceIn(0, 1500).toInt()
    val critical = draw(0..9999) < criticalThreshold
    val scaledDamage = if (critical) (ordinary * 3 + 1) / 2 else ordinary
    val damage = scaledDamage.coerceAtMost(Int.MAX_VALUE.toLong()).toInt()
    return if (critical) {
        result(StrikeOutcome.CRITICAL, damage, "${target}中招，受到 $damage 点暴击伤害。")
    } else {
        result(StrikeOutcome.HIT, damage, "${target}中招，受到 $damage 点伤害。")
    }
}

private val v9PlainUnarmedLines = listOf(
    "踏前半步，递出一拳",
    "收肘护身，挥拳打出",
    "脚下站稳，转身出拳",
)
