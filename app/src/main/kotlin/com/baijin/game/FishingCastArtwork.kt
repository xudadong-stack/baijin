package com.baijin.game

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Path
import android.graphics.PointF
import android.graphics.RectF
import com.baijin.game.core.FishingCatch
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.sin

/** Draw the equipped bamboo rod, line and a landed catch in the map's projection. */
internal class FishingCastArtwork(private val context: Context) {
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG).apply {
        strokeCap = Paint.Cap.ROUND
        strokeJoin = Paint.Join.ROUND
    }
    private val line = Path()
    private val destination = RectF()
    private val mesh = FloatArray((ROD_SEGMENTS + 1) * 4)
    private val bamboo by lazy {
        val original = EquipmentArtwork.bitmap(context, EquipmentArtwork.heldPath("fishing_rod"))
        // Extract the shaft from the existing 192 × 248 drawing; the live line is projected separately.
        Bitmap.createBitmap(original, 90, 28, 14, 207)
    }
    private val catches = mutableMapOf<FishingCatch, CatchArt>()

    private data class CatchArt(val bitmap: Bitmap, val anchorX: Float, val anchorY: Float)

    fun draw(
        canvas: Canvas, artwork: BlenderTownArtwork, player: BlenderTownArtwork.Point, grip: PointF,
        water: BlenderTownArtwork.Point, motion: FishingMotion.Frame, caught: FishingCatch,
    ) {
        val cell = artwork.tilePixels
        val forwardLength = hypot(water.x - player.x, water.y - player.y).coerceAtLeast(1f)
        val forward = PointF((water.x - player.x) / forwardLength, (water.y - player.y) / forwardLength)
        val side = PointF(forward.y, -forward.x)
        val tip = PointF(
            grip.x + cell * (forward.x * motion.rodReach + side.x * motion.rodSide),
            grip.y + cell * (forward.y * motion.rodReach + side.y * motion.rodSide - motion.rodRaise),
        )
        val bend = PointF(
            (grip.x + tip.x) / 2f + forward.x * cell * .19f * motion.tension,
            (grip.y + tip.y) / 2f + forward.y * cell * .19f * motion.tension,
        )
        val tucked = PointF(tip.x, tip.y + cell * .13f)
        val hook = PointF(
            mix(tucked.x, water.x, motion.lineTravel),
            mix(tucked.y, water.y, motion.lineTravel) - cell * motion.bobLift,
        )
        drawWater(canvas, water, cell, motion)
        drawRod(canvas, grip, bend, tip)
        drawLine(canvas, tip, hook, side, cell, motion)
        if (motion.caughtVisible) {
            drawCatch(canvas, hook, caught, cell, motion.catchSwing)
        } else {
            drawBobber(canvas, hook, cell, motion.lineTravel)
        }
    }

    /** Bend the original rod image along the shaft curve, keeping its bamboo texture and grip. */
    private fun drawRod(canvas: Canvas, grip: PointF, control: PointF, tip: PointF) {
        val dx = tip.x - grip.x
        val dy = tip.y - grip.y
        val length = hypot(dx, dy).coerceAtLeast(1f)
        // A casting grip is near the butt; keep the handle clear of the face as it sweeps forward.
        val butt = PointF(grip.x - dx * .14f, grip.y - dy * .14f)
        val halfWidth = length * 1.14f * bamboo.width / bamboo.height / 2f
        for (row in 0..ROD_SEGMENTS) {
            val t = row.toFloat() / ROD_SEGMENTS
            val point: PointF
            val tangent: PointF
            if (t <= GRIP_FRACTION) {
                val u = 1f - t / GRIP_FRACTION
                val v = 1f - u
                point = PointF(v * v * grip.x + 2f * v * u * control.x + u * u * tip.x,
                    v * v * grip.y + 2f * v * u * control.y + u * u * tip.y)
                tangent = PointF(v * (grip.x - control.x) + u * (control.x - tip.x),
                    v * (grip.y - control.y) + u * (control.y - tip.y))
            } else {
                val u = (t - GRIP_FRACTION) / (1f - GRIP_FRACTION)
                point = PointF(mix(grip.x, butt.x, u), mix(grip.y, butt.y, u))
                tangent = PointF(butt.x - grip.x, butt.y - grip.y)
            }
            val norm = hypot(tangent.x, tangent.y).coerceAtLeast(1f)
            val nx = tangent.y / norm * halfWidth
            val ny = -tangent.x / norm * halfWidth
            val offset = row * 4
            mesh[offset] = point.x - nx
            mesh[offset + 1] = point.y - ny
            mesh[offset + 2] = point.x + nx
            mesh[offset + 3] = point.y + ny
        }
        paint.style = Paint.Style.FILL
        paint.color = 0xFFFFFFFF.toInt()
        canvas.drawBitmapMesh(bamboo, 1, ROD_SEGMENTS, mesh, 0, null, 0, paint)
    }

    private fun drawLine(canvas: Canvas, tip: PointF, hook: PointF, side: PointF, cell: Float, motion: FishingMotion.Frame) {
        val slack = .13f * cell * motion.lineTravel * (1f - motion.tension)
        line.rewind()
        line.moveTo(tip.x, tip.y)
        line.quadTo((tip.x + hook.x) / 2f + side.x * slack,
            (tip.y + hook.y) / 2f + side.y * slack + slack * .27f, hook.x, hook.y)
        paint.style = Paint.Style.STROKE
        paint.strokeWidth = cell * .012f
        paint.color = 0x994B543F.toInt()
        canvas.drawPath(line, paint)
        paint.strokeWidth = cell * .006f
        paint.color = 0xFFD8D6B6.toInt()
        canvas.drawPath(line, paint)
        paint.style = Paint.Style.FILL
    }

    private fun drawBobber(canvas: Canvas, hook: PointF, cell: Float, travel: Float) {
        val r = cell * .034f
        paint.style = Paint.Style.FILL
        paint.color = 0xFF5F4933.toInt()
        canvas.drawOval(hook.x - r, hook.y - r * 1.5f, hook.x + r, hook.y + r * 1.3f, paint)
        paint.color = 0xFFF4E2B0.toInt()
        canvas.drawOval(hook.x - r * .77f, hook.y - r * 1.18f, hook.x + r * .77f, hook.y + r, paint)
        paint.color = 0xFFB85B41.toInt()
        canvas.drawOval(hook.x - r * .77f, hook.y - r * 1.18f, hook.x + r * .77f, hook.y + r * .1f, paint)
        if (travel < .8f) {
            paint.style = Paint.Style.STROKE
            paint.color = 0xFF6B6555.toInt()
            paint.strokeWidth = cell * .009f
            line.rewind()
            line.moveTo(hook.x, hook.y + r)
            line.lineTo(hook.x, hook.y + r * 2.2f)
            line.quadTo(hook.x + r, hook.y + r * 3.2f, hook.x + r * 1.5f, hook.y + r * 1.8f)
            canvas.drawPath(line, paint)
            paint.style = Paint.Style.FILL
        }
    }

    private fun drawWater(canvas: Canvas, water: BlenderTownArtwork.Point, cell: Float, motion: FishingMotion.Frame) {
        if (motion.lineTravel < .9f && motion.splash <= 0f) return
        val splash = motion.splash.coerceIn(0f, 1f)
        val ripple = cell * (.085f + .24f * splash)
        paint.style = Paint.Style.STROKE
        paint.strokeWidth = cell * (.009f + splash * .008f)
        paint.color = (40 + 150 * splash).toInt() shl 24 or 0x00E4F2E8
        canvas.drawOval(water.x - ripple, water.y - ripple * .38f,
            water.x + ripple, water.y + ripple * .38f, paint)
        if (splash > .15f) {
            val outer = ripple * 1.48f
            paint.color = (28 + 90 * splash).toInt() shl 24 or 0x00E4F2E8
            canvas.drawOval(water.x - outer, water.y - outer * .38f,
                water.x + outer, water.y + outer * .38f, paint)
            paint.style = Paint.Style.FILL
            paint.color = (75 + 150 * splash).toInt() shl 24 or 0x00EAF3DD
            for (i in 0 until 6) {
                val angle = i * PI.toFloat() / 3f
                val x = water.x + cos(angle) * ripple * .9f
                val y = water.y + sin(angle) * ripple * .39f - cell * .09f * splash
                canvas.drawOval(x - cell * .012f, y - cell * .022f,
                    x + cell * .012f, y + cell * .022f, paint)
            }
        }
        paint.style = Paint.Style.FILL
    }

    private fun drawCatch(canvas: Canvas, hook: PointF, caught: FishingCatch, cell: Float, swing: Float) {
        val art = catches.getOrPut(caught) {
            val name = caught.name.lowercase()
            val image = context.assets.open("fishing-art/$name.png").use { checkNotNull(BitmapFactory.decodeStream(it)) }
            val anchor = when (caught) {
                FishingCatch.CARP -> PointF(65f, 36f)
                FishingCatch.SHRIMP -> PointF(74f, 33f)
                FishingCatch.MUSSEL -> PointF(56f, 44f)
                FishingCatch.PARCEL -> PointF(56f, 38f)
                FishingCatch.BOTTLE -> PointF(56f, 30f)
                FishingCatch.BOX -> PointF(56f, 30f)
                else -> error("No rendered catch for $caught")
            }
            CatchArt(image, anchor.x, anchor.y)
        }
        val ratio = cell / 144f * 1.25f
        val y = hook.y + cell * .045f
        paint.color = 0xFF594B39.toInt()
        paint.strokeWidth = cell * .009f
        canvas.drawLine(hook.x, hook.y, hook.x, y, paint)
        destination.set(hook.x - art.anchorX * ratio, y - art.anchorY * ratio,
            hook.x + (art.bitmap.width - art.anchorX) * ratio, y + (art.bitmap.height - art.anchorY) * ratio)
        paint.color = 0xFFFFFFFF.toInt()
        canvas.save()
        canvas.rotate(swing, hook.x, y)
        canvas.drawBitmap(art.bitmap, null, destination, paint)
        canvas.restore()
    }

    private fun mix(a: Float, b: Float, t: Float) = a + (b - a) * t

    private companion object {
        const val ROD_SEGMENTS = 12
        const val GRIP_FRACTION = .88f
    }
}
