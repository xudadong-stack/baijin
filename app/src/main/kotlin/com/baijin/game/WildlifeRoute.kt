package com.baijin.game

import kotlin.math.abs
import kotlin.math.sin

/** A route interpolates only between two surface-checked positions. */
internal class WildlifeRoute(initial: Float = 0f) {
    var progress = initial
        private set
    var moving = false
        private set
    var forward = true
        private set

    fun advance(seconds: Float, delta: Float, phase: Float, startDistance: Float,
                endDistance: Float, wary: Boolean, routeLength: Float) {
        val close = wary && minOf(startDistance, endDistance) < 1.4f
        val target = if (close) {
            if (endDistance > startDistance) 1f else 0f
        } else {
            .5f + .5f * sin(seconds * .68f + phase)
        }
        val speed = if (close) 1.6f else .47f
        val step = delta * speed / routeLength.coerceAtLeast(.25f)
        val change = (target - progress).coerceIn(-step, step)
        progress = (progress + change).coerceIn(0f, 1f)
        moving = abs(change) > .0005f
        if (moving) forward = change > 0f
    }
}
