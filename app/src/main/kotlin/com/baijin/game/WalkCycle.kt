package com.baijin.game

/** One saved move can cross several visible tiles on a shared street. */
internal class WalkCycle {
    private var nextFoot = 1
    private var leadingFoot = 1
    private var steps = 1
    var frame = 0
        private set
    var phase = 0f
        private set

    val durationMs: Long get() = (steps - 1) * STEP_INTERVAL_MS + MOVING_MS

    fun begin(tiles: Int = 1) {
        require(tiles > 0)
        steps = tiles
        leadingFoot = nextFoot
        if (tiles % 2 == 1) nextFoot = 3 - nextFoot
        rest()
    }

    /** Return progress over the whole path, with the same stride and pause on every tile. */
    fun advance(fraction: Float): Float {
        val elapsed = fraction * durationMs
        val index = (elapsed / STEP_INTERVAL_MS).toInt()
        phase = ((elapsed - index * STEP_INTERVAL_MS) / MOVING_MS).coerceIn(0f, 1f)
        frame = when {
            phase < .18f || phase >= .82f -> 0
            index % 2 == 0 -> leadingFoot
            else -> 3 - leadingFoot
        }
        return (index + phase) / steps
    }

    fun rest() {
        frame = 0
        phase = 0f
    }

    companion object {
        const val STEP_INTERVAL_MS = 165L
        private const val MOVING_MS = 133L
    }
}
