package com.baijin.game

import com.baijin.game.core.FishingCatch
import kotlin.math.PI
import kotlin.math.sin

/** Presentation of a cast whose result has already been saved. Fractions are independent of game time. */
internal object FishingMotion {
    const val DURATION_MILLIS = 4_200L
    private const val THROW_END = .19f
    private const val BITE_START = .60f
    private const val REEL_START = .73f
    private const val REEL_END = .91f
    private val landedCatches = setOf(FishingCatch.CARP, FishingCatch.SHRIMP, FishingCatch.MUSSEL,
        FishingCatch.PARCEL, FishingCatch.BOTTLE, FishingCatch.BOX)

    enum class Phase { CAST, WAIT, BITE, REEL, FINISHED }

    data class Frame(
        val phase: Phase,
        val bodyFrame: Int,
        val lean: Float,
        val rodReach: Float,
        val rodRaise: Float,
        val rodSide: Float,
        val lineTravel: Float,
        val bobLift: Float,
        val tension: Float,
        val splash: Float,
        val caughtVisible: Boolean,
        val catchSwing: Float = 0f,
    )

    fun frame(progress: Float, catch: FishingCatch): Frame {
        val p = progress.coerceIn(0f, 1f)
        val tug = catch != FishingCatch.EMPTY
        val landed = catch in landedCatches
        if (p < THROW_END) {
            val wind = (p / .065f).coerceIn(0f, 1f)
            val throwProgress = smooth(((p - .065f) / (THROW_END - .065f)).coerceIn(0f, 1f))
            return Frame(Phase.CAST, if (p < .065f) 1 else 2, mix(-5f * wind, 6f, throwProgress),
                mix(-.14f * wind, .93f, throwProgress), mix(.48f + .36f * wind, .12f, throwProgress),
                mix(.20f, .24f, throwProgress), throwProgress, .33f * sin(PI.toFloat() * throwProgress),
                0f, if (throwProgress > .87f) (throwProgress - .87f) / .13f else 0f, false)
        }
        if (p < BITE_START || (!tug && p < REEL_START)) {
            val bob = .016f * sin((p - THROW_END) * 36f)
            return Frame(Phase.WAIT, 0, 0f, .93f, .12f + bob, .24f, 1f,
                bob, 0f, (1f - (p - THROW_END) * 8f).coerceAtLeast(0f), false)
        }
        if (p < REEL_START) {
            val bite = (p - BITE_START) / (REEL_START - BITE_START)
            val pulse = sin(PI.toFloat() * bite)
            val tremble = sin(bite * 19f)
            return Frame(Phase.BITE, 1, -7f * pulse, .94f, .08f - .09f * pulse,
                .24f + .035f * tremble, 1f, -.065f * pulse, .55f + .40f * pulse,
                .7f * pulse + .3f, false)
        }
        val reel = smooth(((p - REEL_START) / (REEL_END - REEL_START)).coerceIn(0f, 1f))
        val lifted = landed && reel > .18f
        return Frame(if (p >= REEL_END) Phase.FINISHED else Phase.REEL,
            if (reel < .82f) 1 else 0, -6f * reel, mix(.93f, .08f, reel),
            mix(.12f, .67f, reel), mix(.24f, .30f, reel), 1f - reel,
            0f, if (tug) (1f - reel) * .75f else 0f,
            if (tug) (1f - reel * 2f).coerceAtLeast(0f) else 0f, lifted,
            if (landed) sin(reel * 25f) * 22f * (1f - reel) else 0f)
    }

    private fun mix(a: Float, b: Float, t: Float) = a + (b - a) * t
    private fun smooth(t: Float) = t * t * (3f - 2f * t)
}
