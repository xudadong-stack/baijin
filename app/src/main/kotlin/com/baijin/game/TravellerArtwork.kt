package com.baijin.game

import android.content.Context
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.PointF
import android.graphics.Rect
import android.graphics.RectF
import com.baijin.game.core.Direction
import com.baijin.game.core.EquipmentSlot
import com.baijin.game.core.ExplorationPosture
import com.baijin.game.core.Gender

internal class TravellerArtwork(context: Context) {
    private val male = BitmapFactory.decodeResource(context.resources, R.drawable.hero_walk_male)
    private val female = BitmapFactory.decodeResource(context.resources, R.drawable.hero_walk_female)
    private val source = Rect()
    private val destination = RectF()
    private val weapons = TravellerWeaponArtwork(context)
    private val armour = TravellerArmourArtwork(context)
    private val seated by lazy { SeatedTravellerArtwork(context) }

    fun draw(canvas: Canvas, gender: Gender, facing: Direction, frame: Int,
             x: Float, feet: Float, height: Float, depth: Float, paint: Paint, equipped: Map<EquipmentSlot, String>,
             posture: ExplorationPosture = ExplorationPosture.STANDING) {
        val image = if (gender == Gender.MALE) male else female
        val sitting = posture == ExplorationPosture.CROSS_LEGGED
        val poseFrame = if (sitting) 0 else frame
        val row = row(facing)
        val w = image.width / 3
        val h = image.height / 4
        source.set(poseFrame * w, row * h, (poseFrame + 1) * w, (row + 1) * h)
        // Atlas cells are 256 x 320, with a 280 px body and the feet at y=300.
        val width = height * 256f / 280f
        val fullHeight = height * 320f / 280f / depth
        val bottom = feet + height * 20f / 280f / depth
        destination.set(x - width / 2, bottom - fullHeight, x + width / 2, bottom)
        val weapon = equipped[EquipmentSlot.WEAPON]

        fun drawOutfit() {
            canvas.drawBitmap(image, source, destination, paint)
            armour.draw(canvas, gender, row, poseFrame, destination, paint, equipped)
        }

        if (sitting) {
            seated.drawLegs(canvas, gender, row, destination, paint, equipped)
            val scaleY = destination.height() / h
            val drop = 42f * scaleY
            destination.offset(0f, drop)
            val checkpoint = canvas.save()
            canvas.clipRect(destination.left, destination.top, destination.right, destination.top + 242f * scaleY)
            drawOutfit()
            canvas.restoreToCount(checkpoint)
            destination.offset(0f, -drop)
            if (weapon != null) {
                weapons.drawAcrossLap(canvas, destination, facing, weapon, paint)
            }
            return
        }

        val hold = if (weapon != null) weapons.hold(gender, row, frame) else null
        // The right hand is behind the torso in the west view and when it swings forward in the north view.
        val weaponBehindBody = facing == Direction.WEST || (facing == Direction.NORTH && frame == 1)
        if (weapon != null && hold != null && weaponBehindBody) {
            weapons.draw(canvas, destination, hold, weapon, paint)
        }
        drawOutfit()
        if (weapon != null && hold != null && !weaponBehindBody) {
            weapons.draw(canvas, destination, hold, weapon, paint)
            val scaleX = destination.width() / w
            val scaleY = destination.height() / h
            val gripX = destination.left + hold.x * scaleX
            val gripY = destination.top + hold.y * scaleY
            val checkpoint = canvas.save()
            canvas.clipRect(gripX - 11 * scaleX, gripY - 7 * scaleY, gripX + 11 * scaleX, gripY + 8 * scaleY)
            drawOutfit()
            canvas.restoreToCount(checkpoint)
        }
    }

    /** Casting hand anchor in coordinates relative to the feet. */
    fun fishingGrip(gender: Gender, facing: Direction, frame: Int, height: Float): PointF {
        val hold = weapons.rodHold(gender, row(facing), frame)
        return PointF((hold.x - 128f) * height / 280f, (hold.y - 300f) * height / 280f)
    }

    private fun row(facing: Direction) = when (facing) {
        Direction.SOUTH -> 0
        Direction.WEST -> 1
        Direction.EAST -> 2
        Direction.NORTH -> 3
    }
}
