package com.baijin.game

import android.content.Context
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.RectF
import com.baijin.game.core.Direction
import com.baijin.game.core.Gender

internal class TravellerWeaponArtwork(private val context: Context) {
    data class Hold(val x: Int, val y: Int, val angle: Int)

    private val bounds = RectF(-96f, -176f, 96f, 72f)

    fun hold(gender: Gender, row: Int, frame: Int): Hold =
        (if (gender == Gender.MALE) maleHolds else femaleHolds)[row][frame]

    fun rodHold(gender: Gender, row: Int, frame: Int): Hold =
        (if (gender == Gender.MALE) maleRodHolds else femaleRodHolds)[row][frame]

    fun draw(canvas: Canvas, frame: RectF, hold: Hold, itemId: String, paint: Paint) {
        val checkpoint = canvas.save()
        canvas.translate(frame.left, frame.top)
        canvas.scale(frame.width() / 256f, frame.height() / 320f)
        canvas.translate(hold.x.toFloat(), hold.y.toFloat())
        canvas.rotate(hold.angle.toFloat())
        drawItem(canvas, itemId, paint)
        canvas.restoreToCount(checkpoint)
    }

    fun drawAcrossLap(canvas: Canvas, frame: RectF, direction: Direction, itemId: String, paint: Paint) {
        val checkpoint = canvas.save()
        canvas.translate(frame.left, frame.top)
        canvas.scale(frame.width() / 256f, frame.height() / 320f)
        canvas.translate(128f, if (direction == Direction.NORTH) 300f else 286f)
        canvas.rotate(when (direction) {
            Direction.NORTH -> 90f
            Direction.SOUTH -> 86f
            Direction.WEST -> 98f
            Direction.EAST -> 82f
        })
        canvas.scale(.72f, .72f)
        drawItem(canvas, itemId, paint)
        canvas.restoreToCount(checkpoint)
    }

    private fun drawItem(canvas: Canvas, itemId: String, paint: Paint) {
        val bitmap = EquipmentArtwork.bitmap(context, EquipmentArtwork.heldPath(itemId))
        canvas.drawBitmap(bitmap, null, bounds, paint)
    }

    companion object {
        // Right-hand positions in 256 × 320 atlas cells, ordered south, west, east, north.
        private val maleHolds = listOf(
            listOf(Hold(92, 223, -14), Hold(99, 203, -20), Hold(87, 213, -15)),
            listOf(Hold(102, 221, -24), Hold(84, 190, -31), Hold(179, 205, -24)),
            listOf(Hold(129, 225, 33), Hold(187, 193, 28), Hold(79, 211, 38)),
            listOf(Hold(180, 216, 14), Hold(168, 184, 18), Hold(185, 208, 16)),
        )
        private val femaleHolds = listOf(
            listOf(Hold(94, 222, -14), Hold(107, 200, -18), Hold(94, 213, -15)),
            listOf(Hold(105, 219, -24), Hold(88, 188, -31), Hold(176, 195, -24)),
            listOf(Hold(145, 222, 30), Hold(194, 194, 27), Hold(96, 210, 35)),
            listOf(Hold(186, 216, 14), Hold(166, 181, 18), Hold(182, 205, 16)),
        )
        private val maleRodHolds = listOf(
            listOf(Hold(183, 223, 24), Hold(184, 212, 25), Hold(169, 197, 24)),
            listOf(Hold(139, 218, 27), Hold(174, 211, 24), Hold(82, 183, 23)),
            listOf(Hold(164, 216, 26), Hold(92, 214, 28), Hold(179, 183, 26)),
            listOf(Hold(88, 217, -24), Hold(85, 207, -25), Hold(88, 184, -24)),
        )
        private val femaleRodHolds = listOf(
            listOf(Hold(183, 223, 24), Hold(181, 209, 25), Hold(173, 199, 24)),
            listOf(Hold(139, 218, 27), Hold(172, 208, 24), Hold(89, 184, 23)),
            listOf(Hold(164, 216, 26), Hold(105, 208, 28), Hold(185, 181, 26)),
            listOf(Hold(88, 217, -24), Hold(96, 202, -25), Hold(90, 181, -24)),
        )
    }
}
