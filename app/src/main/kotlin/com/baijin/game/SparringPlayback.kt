package com.baijin.game

import com.baijin.game.core.SparringFighter
import com.baijin.game.core.SparringParagraph
import com.baijin.game.core.SparringRound
import com.baijin.game.core.SparringSide

internal data class SparringReadings(val player: SparringFighter, val opponent: SparringFighter)

internal data class SparringLogLine(val text: String, val moveName: String? = null) {
    val displayText: String get() = if (moveName == null) text else "$moveName　$text"
    val boldLength: Int get() = moveName?.length ?: 0
}

private fun SparringParagraph.logLines() =
    listOf(SparringLogLine(text, moveName)) + following.map(::SparringLogLine)

internal fun SparringRound.logLines(): List<SparringLogLine> = paragraphs().flatMap { it.logLines() }

internal data class SparringCue(
    val lines: List<SparringLogLine>,
    val readings: SparringReadings,
    val delayAfterMillis: Long,
)

private fun SparringParagraph.applyTo(before: SparringReadings): SparringReadings {
    val playerActs = side == SparringSide.PLAYER
    val actor = if (playerActs) before.player else before.opponent
    val target = if (playerActs) before.opponent else before.player
    val acting = actor.copy(
        health = actorHealth ?: actor.health,
        innerPower = actorInnerPower ?: actor.innerPower,
    )
    val receiving = target.copy(
        health = targetHealth ?: target.health,
        effectiveMaxHealth = targetEffectiveMaxHealth ?: target.effectiveMaxHealth,
        innerPower = targetInnerPower ?: target.innerPower,
    )
    return if (playerActs) SparringReadings(acting, receiving) else SparringReadings(receiving, acting)
}

internal fun SparringRound.playback(before: SparringReadings): List<SparringCue> {
    var readings = before
    val paragraphs = paragraphs()
    return paragraphs.mapIndexed { index, paragraph ->
        readings = paragraph.applyTo(readings)
        val delay = when (paragraphs.getOrNull(index + 1)?.side) {
            null -> if (resultText == null) 0L else 750L
            paragraph.side -> 300L
            else -> 1_000L
        }
        SparringCue(paragraph.logLines(), readings, delay)
    }
}

/** Skip only the unread part. The last cue can already be visible during the result delay. */
internal fun List<SparringCue>.remainingCue(next: Int): SparringCue? {
    if (next == size) return null
    return SparringCue(subList(next, size).flatMap { it.lines }, last().readings, 0L)
}

internal data class ReportRow(val paragraph: SparringParagraph, val damage: Int?, val basicAttack: Boolean)

/** Only a strike paragraph has a target health reading. Openings and effects never consume a hit. */
internal fun SparringRound.reportRows(): List<ReportRow> {
    val hits = strikes.iterator()
    return paragraphs().map { paragraph ->
        val hit = paragraph.targetHealth?.let { hits.next() }
        ReportRow(paragraph, hit?.damage, hit != null && hit.moveId == null && hit.opening == null)
    }
}
