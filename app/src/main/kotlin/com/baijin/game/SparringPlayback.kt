package com.baijin.game

import com.baijin.game.core.SparringFighter
import com.baijin.game.core.SparringActionLog
import com.baijin.game.core.SparringRound
import com.baijin.game.core.SparringSide
import com.baijin.game.core.SparringStrike

internal data class SparringReadings(val player: SparringFighter, val opponent: SparringFighter)

internal data class SparringLogLine(val text: String, val moveName: String? = null)

internal fun SparringRound.logLines(): List<SparringLogLine> = buildList {
    for (turn in turns()) {
        turn.action?.let { add(SparringLogLine(it.text, it.moveName)) }
        turn.strikes.forEach { strike ->
            strike.openingLine()?.let(::add)
            add(SparringLogLine(strike.text))
        }
        turn.expired.forEach { add(SparringLogLine(it)) }
    }
    resultText?.let { add(SparringLogLine(it)) }
}

private fun SparringStrike.openingLine() = opening?.let { SparringLogLine(it.text, it.name) }

private data class LoggedTurn(
    val side: SparringSide,
    val action: SparringActionLog?,
    val strikes: List<SparringStrike>,
    val expired: List<String>,
)

private fun SparringRound.turns() = listOf(
    LoggedTurn(SparringSide.PLAYER, playerAction, strikes.filter { it.attacker == SparringSide.PLAYER }, afterPlayer),
    LoggedTurn(SparringSide.OPPONENT, opponentAction, strikes.filter { it.attacker == SparringSide.OPPONENT }, afterOpponent),
).filter { it.action != null || it.strikes.isNotEmpty() }

internal data class SparringCue(
    val lines: List<SparringLogLine>,
    val readings: SparringReadings,
    val delayAfterMillis: Long,
)

internal fun SparringRound.playback(before: SparringReadings): List<SparringCue> = buildList {
    var readings = before
    val turns = turns()
    turns.forEachIndexed { index, turn ->
        val playerActs = turn.side == SparringSide.PLAYER
        fun actor() = if (playerActs) readings.player else readings.opponent
        fun updateActor(next: SparringFighter) {
            readings = if (playerActs) readings.copy(player = next) else readings.copy(opponent = next)
        }
        val finalLines = if (index == turns.lastIndex) listOfNotNull(resultText?.let(::SparringLogLine)) else emptyList()
        val tail = turn.expired.map(::SparringLogLine) + finalLines
        val turnDelay = when {
            index < turns.lastIndex -> 1_000L
            resultText != null -> 750L
            else -> 0L
        }
        turn.action?.let { action ->
            updateActor(actor().copy(health = action.health, innerPower = action.innerPower))
            add(SparringCue(listOf(SparringLogLine(action.text, action.moveName)) + tail, readings, turnDelay))
        }
        turn.strikes.forEachIndexed { strikeIndex, strike ->
            strike.opening?.let { opening ->
                updateActor(actor().copy(innerPower = opening.innerPower))
                add(SparringCue(listOf(checkNotNull(strike.openingLine())), readings, 300))
            }
            strike.attackerInnerPower?.let { updateActor(actor().copy(innerPower = it)) }

            val defender = if (playerActs) readings.opponent else readings.player
            val after = defender.copy(
                health = strike.defenderHealth,
                effectiveMaxHealth = strike.defenderEffectiveMaxHealth ?: defender.effectiveMaxHealth,
            )
            readings = if (playerActs) readings.copy(opponent = after) else readings.copy(player = after)
            val last = strikeIndex == turn.strikes.lastIndex
            val lines = listOf(SparringLogLine(strike.text)) + if (last) tail else emptyList()
            add(SparringCue(lines, readings, if (last) turnDelay else 300L))
        }
    }
}
