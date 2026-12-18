package com.baijin.game.core

import com.baijin.game.core.content.ChallengeReply
import com.baijin.game.core.content.SparringDefenseDefinition
import com.baijin.game.core.content.CombatEffect
import com.baijin.game.core.content.CombatMoveDefinition
import com.baijin.game.core.content.FormalDefenseLevels
import kotlin.random.Random
import kotlin.random.nextInt
import kotlinx.serialization.Serializable

sealed interface SparringStart {
    data class Started(val state: SparringState) : SparringStart
    data class InvalidExploration(val requirement: ActionRequirement) : SparringStart
    data object Unavailable : SparringStart
    data object WrongLocation : SparringStart
    data object NoHealth : SparringStart
}

@Serializable
data class SparringFighter(
    val strength: Int,
    val agility: Int,
    val luck: Int,
    val health: Int,
    val maxHealth: Int,
    val effectiveMaxHealth: Int,
    val innerPower: Int,
    val maxInnerPower: Int,
    val attack: UnarmedAttack,
    val defense: SparringDefenseDefinition,
    val attackLines: List<String> = emptyList(),
    val weaponType: WeaponType? = null,
    val lightnessBonus: Int = 0,
    val effects: Map<String, ActiveCombatEffect> = emptyMap(),
    val platinumAttackLevel: Int? = null,
    val bloodDrainLevel: Int = 0,
    val platinumInnerLevel: Int = 0,
) {
    internal val breathCost: Int get() = if (platinumAttackLevel == null) BREATH_COST else 30
    internal val breathHealing: Int get() = if (platinumAttackLevel == null) BREATH_RECOVERY else 30 + platinumInnerLevel / 10
}

@Serializable
data class ActiveCombatEffect(val name: String, val effect: CombatEffect, val remainingActions: Int = 2)

enum class SparringOutcome { IN_PROGRESS, VICTORY, DEFEAT, ESCAPED }

@Serializable
enum class SparringSide { PLAYER, OPPONENT }

@Serializable
enum class StrikeOutcome { DODGED, PARRIED, BLOCKED_BY_PROTECTION, HIT, CRITICAL }

/** An optional opening shown before the saved result. */
@Serializable
data class SparringOpening(val name: String, val text: String, val innerPower: Int)

@Serializable
data class SparringStrike(
    val attacker: SparringSide,
    val outcome: StrikeOutcome,
    val damage: Int,
    val defenderHealth: Int,
    val text: String,
    val opening: SparringOpening? = null,
    val defenderEffectiveMaxHealth: Int? = null,
    val moveId: String? = null,
    val attackerInnerPower: Int? = null,
    val hitIndex: Int? = null,
) {
    val basicAttack: Boolean get() = opening == null && (moveId == null ||
        (attacker == SparringSide.OPPONENT && PlatinumNpcActions.byMoveId(moveId) != null))
}

@Serializable
data class SparringActionLog(
    val text: String,
    val health: Int,
    val innerPower: Int,
    val moveId: String? = null,
    val moveName: String? = null,
    val opening: SparringOpening? = null,
    val targetInnerPower: Int? = null,
)

@Serializable
data class SparringRound(
    val number: Int,
    val strikes: List<SparringStrike>,
    val resultText: String? = null,
    val playerAction: SparringActionLog? = null,
    val opponentAction: SparringActionLog? = null,
    val afterPlayer: List<String> = emptyList(),
    val afterOpponent: List<String> = emptyList(),
    val medicineId: String? = null,
) {
    /** Replay and history consume the same saved events. Only the final paragraph carries the turn's tail. */
    fun paragraphs(): List<SparringParagraph> = buildList {
        fun turn(side: SparringSide, action: SparringActionLog?, expired: List<String>) {
            val hits = strikes.filter { it.attacker == side }
            if (action == null && hits.isEmpty()) return
            val opening = action?.opening ?: hits.firstOrNull()?.opening
            if (opening != null) {
                add(SparringParagraph(side, opening.text, opening.name, actorInnerPower = opening.innerPower))
            }
            if (action != null) {
                add(SparringParagraph(
                    side, action.text, action.moveName.takeIf { opening == null },
                    actorHealth = action.health, actorInnerPower = action.innerPower,
                    targetInnerPower = action.targetInnerPower,
                ))
            }
            hits.forEachIndexed { index, hit ->
                val number = hit.hitIndex ?: (index + 1).takeIf { hits.size > 1 }
                val line = if (number == null) hit.text else "第 ${number} 击　${hit.text}"
                add(SparringParagraph(
                    side, line, actorInnerPower = hit.attackerInnerPower,
                    targetHealth = hit.defenderHealth, targetEffectiveMaxHealth = hit.defenderEffectiveMaxHealth,
                ))
            }
            if (expired.isNotEmpty()) this[lastIndex] = last().copy(following = expired)
        }

        turn(SparringSide.PLAYER, playerAction, afterPlayer)
        turn(SparringSide.OPPONENT, opponentAction, afterOpponent)
        if (resultText != null && isNotEmpty()) this[lastIndex] = last().copy(following = last().following + resultText)
    }
}

/** Absolute readings at the time of display. A missing value keeps the previous reading. */
data class SparringParagraph(
    val side: SparringSide,
    val text: String,
    val moveName: String? = null,
    val actorHealth: Int? = null,
    val actorInnerPower: Int? = null,
    val targetHealth: Int? = null,
    val targetEffectiveMaxHealth: Int? = null,
    val targetInnerPower: Int? = null,
    val following: List<String> = emptyList(),
)

/** Keep the actual selected lines once per group, including weapon fallbacks shared by several arts. */
@Serializable
data class SparringAttackRotation(
    val side: SparringSide,
    val weaponType: WeaponType?,
    val lines: List<String>,
    val nextIndex: Int,
)

internal data class FormalMultiHitAttack(
    val plannedHits: Int,
    val attackPower: Long,
    val effectiveAttack: Int,
    val strength: Int,
    val agility: Int,
    val hitBonus: Int,
    val defenseLevels: FormalDefenseLevels,
)

@Serializable
data class SparringState(
    val encounterId: String,
    val opponentId: String,
    val opponentName: String,
    val explorationAtStart: GameState? = null,
    val player: SparringFighter,
    val opponent: SparringFighter,
    val damageVariance: Int,
    val nextRoundSeed: Long,
    val rounds: List<SparringRound> = emptyList(),
    val formal: Boolean = false,
    val escaped: Boolean = false,
    val attackRotations: List<SparringAttackRotation> = emptyList(),
    val escapeForbidden: Boolean = false,
    val platinumFleeBonus: Int? = null,
) {
    val canFlee: Boolean get() = formal && !escapeForbidden

    val outcome: SparringOutcome
        get() = when {
            escaped -> SparringOutcome.ESCAPED
            opponent.health == 0 -> SparringOutcome.VICTORY
            player.health == 0 -> SparringOutcome.DEFEAT
            else -> SparringOutcome.IN_PROGRESS
        }

    /** A stale round number or finished bout cannot consume another action. */
    fun attack(roundNumber: Int): SparringState? = advance(roundNumber, CombatAction.Attack())

    internal fun advance(
        roundNumber: Int,
        action: CombatAction,
        move: CombatMoveDefinition? = null,
        recovery: Int = 0,
        opponentMove: CombatMoveDefinition? = null,
        medicineName: String? = null,
        challengeReply: ChallengeReply? = null,
        formalAttack: FormalMultiHitAttack? = null,
    ): SparringState? {
        if (outcome != SparringOutcome.IN_PROGRESS || roundNumber != rounds.size + 1 ||
            (action == CombatAction.Flee && escapeForbidden)) return null
        val random = Random(nextRoundSeed)
        // The next seed is part of the same state update as the completed round.
        return settleRound(random.nextLong(), action, move, recovery, opponentMove, medicineName,
            challengeReply, formalAttack) { random.nextInt(it) }
    }

    fun fleePercent(): Int {
        val bonus = platinumFleeBonus ?: return (50 + 3L * (player.agility.toLong() - opponent.agility) +
            player.lightnessBonus - opponent.lightnessBonus).coerceIn(10, 90).toInt()
        val range = (player.agility + bonus) and 0xff
        return if (range == 0) 0 else (range - 1 - (opponent.agility and 0xff)).coerceAtLeast(0) * 100 / range
    }

    private fun fleeSucceeds(draw: (IntRange) -> Int): Boolean {
        val bonus = platinumFleeBonus ?: return draw(0..99) < fleePercent()
        val range = (player.agility + bonus) and 0xff
        val roll = if (range == 0) 0 else draw(0 until range)
        return roll > (opponent.agility and 0xff)
    }

    internal fun settleRound(
        nextSeed: Long,
        action: CombatAction = CombatAction.Attack(),
        move: CombatMoveDefinition? = null,
        recovery: Int = 0,
        opponentMove: CombatMoveDefinition? = null,
        medicineName: String? = null,
        challengeReply: ChallengeReply? = null,
        formalAttack: FormalMultiHitAttack? = null,
        draw: (IntRange) -> Int,
    ): SparringState {
        val roundNumber = rounds.size + 1
        val tryingToFlee = action == CombatAction.Flee && !escapeForbidden
        val escaped = tryingToFlee && fleeSucceeds(draw)
        val fleeBonus = platinumFleeBonus?.let { if (tryingToFlee && !escaped) (it + 10) and 0xff else it }
        val rotations = attackRotations.toMutableList()
        val first = when (action) {
            is CombatAction.Attack -> perform(SparringSide.PLAYER, player, opponent, null, action.force, rotations, draw)
            is CombatAction.Move -> perform(SparringSide.PLAYER, player, opponent, checkNotNull(move), action.force,
                rotations, draw, formalAttack = formalAttack)
            CombatAction.Breath -> {
                val next = player.recover(player.breathHealing).copy(innerPower = player.innerPower - player.breathCost)
                Turn(next, opponent, log = next.log("你凝神吸气，恢复 ${next.health - player.health} 点气血。"))
            }
            is CombatAction.Medicine -> {
                val next = player.recover(recovery)
                Turn(next, opponent, log = next.log("你使用一份${checkNotNull(medicineName)}，恢复 ${next.health - player.health} 点气血。"))
            }
            CombatAction.Flee -> Turn(player, opponent, log = player.log(
                if (escaped) "你抽身撤离，回到交战入口。" else "你试图抽身，对方截住了退路。",
            ))
        }.let { it.afterAction(opponentName) }
        val reply = if (first.defender.health > 0 && !escaped) {
            val response = opponentMove?.takeIf {
                first.defender.innerPower >= it.innerPowerCost && it.id !in first.defender.effects
            }
            perform(SparringSide.OPPONENT, first.defender, first.attacker, response, Force.NONE, rotations, draw, challengeReply)
                .afterAction("你")
        } else null
        val battleName = if (formal) "交战" else "切磋"
        val resultText = when {
            first.defender.health == 0 -> "${opponentName}气血耗尽，你赢下这场${battleName}。"
            reply?.defender?.health == 0 -> "你气血耗尽，${opponentName}赢下这场${battleName}。"
            else -> null
        }
        return copy(
            player = reply?.defender ?: first.attacker,
            opponent = reply?.attacker ?: first.defender,
            nextRoundSeed = nextSeed,
            escaped = escaped,
            attackRotations = rotations,
            platinumFleeBonus = fleeBonus,
            rounds = rounds + SparringRound(
                roundNumber, first.strikes + reply?.strikes.orEmpty(), resultText,
                first.log, reply?.log, first.expired, reply?.expired.orEmpty(),
                (action as? CombatAction.Medicine)?.itemId,
            ),
        )
    }

    private data class Turn(
        val attacker: SparringFighter,
        val defender: SparringFighter,
        val strikes: List<SparringStrike> = emptyList(),
        val log: SparringActionLog? = null,
        val expired: List<String> = emptyList(),
    ) {
        fun afterAction(owner: String) = copy(
            defender = defender.copy(effects = defender.effects.filterValues { it.remainingActions > 1 }
                .mapValues { (_, active) -> active.copy(remainingActions = active.remainingActions - 1) }),
            expired = defender.effects.values.filter { it.remainingActions == 1 }.map { "${owner}的${it.name}结束。" },
        )
    }

    private fun attackLine(
        side: SparringSide,
        attacker: SparringFighter,
        rotations: MutableList<SparringAttackRotation>,
    ): String {
        val lines = attacker.attackLines.ifEmpty { plainUnarmedLines }
        val group = rotations.indexOfFirst {
            it.side == side && it.weaponType == attacker.weaponType && it.lines == lines
        }
        val index = when {
            group >= 0 -> rotations[group].nextIndex.mod(lines.size)
            rotations.any { it.side == side } -> 0
            // Older saves had one fixed attack group per side and no rotation records.
            else -> rounds.count { round ->
                round.strikes.any { it.attacker == side && it.moveId == null }
            } % lines.size
        }
        val next = SparringAttackRotation(side, attacker.weaponType, lines, (index + 1) % lines.size)
        if (group >= 0) rotations[group] = next else rotations.add(next)
        return lines[index]
    }

    private fun perform(
        side: SparringSide,
        attacker: SparringFighter,
        defender: SparringFighter,
        move: CombatMoveDefinition?,
        force: Force,
        rotations: MutableList<SparringAttackRotation>,
        draw: (IntRange) -> Int,
        challenge: ChallengeReply? = null,
        formalAttack: FormalMultiHitAttack? = null,
    ): Turn {
        val playerActs = side == SparringSide.PLAYER
        val who = if (playerActs) "你" else opponentName
        val npcStrike = if (!playerActs && move == null) PlatinumNpcActions.draw(attacker, who, draw) else null
        val narration = if (npcStrike != null) "${npcStrike.text}。" else {
            val line = if (move == null) attackLine(side, attacker, rotations) else {
                val uses = rounds.count { round ->
                    val action = if (playerActs) round.playerAction else round.opponentAction
                    action?.moveId == move.id || round.strikes.any { it.attacker == side && it.moveId == move.id }
                }
                move.lines[uses % move.lines.size]
            }
            "$who${line.trimEnd('。')}。"
        }
        val cost = challenge?.innerPowerCost ?: ((move?.innerPowerCost ?: 0) + force.cost)
        val paid = attacker.copy(innerPower = attacker.innerPower - cost)
        move?.effect?.let { effect ->
            val ready = paid.copy(effects = paid.effects + (move.id to ActiveCombatEffect(move.name, effect)))
            val benefit = listOfNotNull(
                effect.parry.takeIf { it != 0 }?.let { "招架修正提高 $it 个百分点" },
                effect.evasion.takeIf { it != 0 }?.let { "闪避修正提高 $it 个百分点" },
            ).joinToString("、")
            return Turn(ready, defender, log = ready.log(
                "$narration${move.name}生效，接下来两次对手行动中$benefit。", move,
            ))
        }
        check((move?.sectMoveStyle != null) == (formalAttack != null))
        val planned = formalAttack?.plannedHits ?: 1
        val defendingAction = if (playerActs && defender.platinumAttackLevel != null) {
            val reply = rounds.lastOrNull()?.strikes?.lastOrNull { it.attacker == SparringSide.OPPONENT }
            PlatinumNpcActions.byMoveId(reply?.moveId)
        } else null
        var opponent = defender
        val hits = buildList {
            for (index in 0 until planned) {
                val forceShare = force.power / planned + if (index < force.power % planned) 1 else 0
                // The previous NPC action adjusts its next defense once, including on a miss.
                val defense = defendingAction.takeIf { index == 0 }
                val plan = formalAttack?.strikePlan(paid, opponent, forceShare, defense)
                    ?: platinumStrikePlan(paid, opponent, move, forceShare, npcStrike, defense)
                    ?: legacyStrikePlan(paid, opponent, move, forceShare, challenge)
                val hit = strike(side, paid, opponent, move, narration, plan, draw,
                    hitIndex = (index + 1).takeIf { formalAttack != null },
                    spendsPower = move != null || force != Force.NONE || cost > 0)
                add(if (npcStrike == null) hit else hit.copy(moveId = npcStrike.id))
                opponent = opponent.copy(
                    health = hit.defenderHealth,
                    effectiveMaxHealth = hit.defenderEffectiveMaxHealth ?: opponent.effectiveMaxHealth,
                )
                if (opponent.health == 0) break
            }
        }
        val healed = if (move == null) BloodDrain.restored(
            paid.bloodDrainLevel, hits.single().damage, paid.health, paid.effectiveMaxHealth,
        ) else 0
        if (healed == 0) return Turn(paid, opponent, strikes = hits)
        val strike = hits.single()
        return Turn(paid.recover(healed), opponent,
            strikes = listOf(strike.copy(text = strike.text + "${who}吸回 $healed 点气血。")))
    }

    private data class StrikePlan(
        val hitPercent: Int,
        val parryPercent: Int,
        val power: Long,
        val variance: Int,
        val criticalThreshold: Int,
    )

    private fun platinumStrikePlan(
        attacker: SparringFighter, defender: SparringFighter, move: CombatMoveDefinition?, force: Int,
        npcStrike: PlatinumNpcStrike?, defense: PlatinumNpcAction?,
    ): StrikePlan? {
        val attack = attacker.platinumAttackLevel ?: return null
        val base = checkNotNull(defender.defense.formalLevels)
        val levels = defense?.defense(base) ?: base
        val power = (attacker.attack.power.toLong() + (move?.power ?: 0) + force + (npcStrike?.extraPower ?: 0L))
            .coerceAtLeast(0)
        val accuracy = (attack + (npcStrike?.action?.ap ?: 0)).coerceAtLeast(0)
        val hit = 750L + accuracy - levels.effectiveLightness + 5L * (attacker.agility.toLong() - defender.agility) +
            10L * (attacker.attack.hitBonus.toLong() + (move?.hit ?: 0) - defender.defense.evasionBonus -
                defender.effects.values.sumOf { it.effect.evasion })
        val parry = (defender.defense.baseParryPercent + levels.effectiveParry / 15 +
            defender.effects.values.sumOf { it.effect.parry }).coerceIn(0, 50)
        val critical = 300L + 5L * attacker.strength + attack +
            attacker.attack.criticalBonusBasisPoints + (move?.criticalBasisPoints ?: 0)
        return StrikePlan(Math.floorDiv(hit, 10L).coerceIn(10, 95).toInt(), parry, power,
            (power / 20).toInt(), (critical * attacker.luck / 50).coerceIn(0, 2000).toInt())
    }

    private fun legacyStrikePlan(
        attacker: SparringFighter,
        defender: SparringFighter,
        move: CombatMoveDefinition?,
        forceShare: Int,
        challenge: ChallengeReply?,
    ): StrikePlan {
        val hit = (75 + 3L * (attacker.agility.toLong() - defender.agility) +
            attacker.attack.hitBonus + (move?.hit ?: 0) - defender.defense.evasionBonus -
            defender.effects.values.sumOf { it.effect.evasion }).coerceIn(25, 95).toInt()
        val parry = (defender.defense.baseParryPercent + defender.effects.values.sumOf { it.effect.parry }).coerceIn(0, 50)
        val power = challenge?.power?.toLong() ?: (attacker.attack.power.toLong() + (move?.power ?: 0) + forceShare)
        val variance = challenge?.variance ?: move?.variance ?: damageVariance
        val nominalCritical = challenge?.nominalCriticalBasisPoints?.toLong() ?: (500 + 50L * (attacker.strength.toLong() - 7) +
            attacker.attack.criticalBonusBasisPoints + (move?.criticalBasisPoints ?: 0))
        return StrikePlan(hit, parry, power, variance, (nominalCritical * attacker.luck / 50).coerceIn(0, 1500).toInt())
    }

    private fun FormalMultiHitAttack.strikePlan(
        attacker: SparringFighter, defender: SparringFighter, forceShare: Int,
        defense: PlatinumNpcAction?,
    ): StrikePlan {
        val levels = defense?.defense(defenseLevels) ?: defenseLevels
        val evasion = defender.defense.evasionBonus + defender.effects.values.sumOf { it.effect.evasion }
        val hitTenths = 750L + effectiveAttack - levels.effectiveLightness +
            5L * (agility.toLong() - defender.agility) + 10L * (hitBonus.toLong() - evasion)
        val hit = Math.floorDiv(hitTenths, 10L).coerceIn(10, 95).toInt()
        val parry = (defender.defense.baseParryPercent + levels.effectiveParry / 15 +
            defender.effects.values.sumOf { it.effect.parry }).coerceIn(0, 50)
        val power = attackPower + forceShare
        val nominalCritical = 300 + 5L * strength + effectiveAttack
        val critical = (nominalCritical * attacker.luck / 50).coerceIn(0, 2000).toInt()
        return StrikePlan(hit, parry, power, (power / 20).toInt(), critical)
    }

    private fun strike(
        side: SparringSide,
        attacker: SparringFighter,
        defender: SparringFighter,
        move: CombatMoveDefinition?,
        narration: String,
        plan: StrikePlan,
        draw: (IntRange) -> Int,
        hitIndex: Int?,
        spendsPower: Boolean,
    ): SparringStrike {
        val target = if (side == SparringSide.PLAYER) opponentName else "你"
        fun result(outcome: StrikeOutcome, damage: Int, text: String): SparringStrike {
            val wound = if (damage > 0) minOf(move?.wound ?: 0, defender.effectiveMaxHealth - 1) else 0
            val effective = defender.effectiveMaxHealth - wound
            val staged = move?.showOpening == true
            val opening = move?.takeIf { staged && (hitIndex == null || hitIndex == 1) }
                ?.let { SparringOpening(it.name, narration, attacker.innerPower) }
            val result = if (staged) text else "${move?.let { "【${it.name}】" }.orEmpty()}$narration$text"
            return SparringStrike(
                attacker = side,
                outcome = outcome,
                damage = damage,
                defenderHealth = (minOf(defender.health, effective) - damage).coerceAtLeast(0),
                text = result + if (wound > 0) "${target}的有效气血上限下降 $wound 点。" else "",
                opening = opening,
                defenderEffectiveMaxHealth = effective.takeIf { wound > 0 },
                moveId = move?.id,
                attackerInnerPower = attacker.innerPower.takeIf { spendsPower && !staged },
                hitIndex = hitIndex,
            )
        }

        if (draw(0..99) >= plan.hitPercent) {
            return result(StrikeOutcome.DODGED, 0, "${target}侧身避过，未受伤（0 点伤害）。")
        }
        if (draw(0..99) < plan.parryPercent) {
            return result(StrikeOutcome.PARRIED, 0, "${target}抬手招架，挡住来招（0 点伤害）。")
        }
        val variance = if (plan.variance == 0) 0 else draw(-plan.variance..plan.variance)
        val ordinary = (plan.power + variance - defender.defense.protection).coerceAtLeast(0)
        if (ordinary == 0L) {
            return result(StrikeOutcome.BLOCKED_BY_PROTECTION, 0, "${target}的防护挡尽来招（0 点伤害）。")
        }
        val critical = draw(0..9999) < plan.criticalThreshold
        val scaledDamage = if (critical) (ordinary * 3 + 1) / 2 else ordinary
        val damage = scaledDamage.coerceAtMost(Int.MAX_VALUE.toLong()).toInt()
        return if (critical) {
            result(StrikeOutcome.CRITICAL, damage, "${target}中招，受到 $damage 点暴击伤害。")
        } else {
            result(StrikeOutcome.HIT, damage, "${target}中招，受到 $damage 点伤害。")
        }
    }
}

internal fun SparringFighter.recover(amount: Int) =
    copy(health = health + minOf(amount, effectiveMaxHealth - health))

private fun SparringFighter.log(text: String, move: CombatMoveDefinition? = null) =
    SparringActionLog(text, health, innerPower, move?.id, move?.name)

private val plainUnarmedLines = listOf(
    "踏前半步，递出一拳",
    "收肘护身，挥拳打出",
    "脚下站稳，转身出拳",
)
