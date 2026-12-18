package com.baijin.game

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Rect
import android.graphics.RectF
import com.baijin.game.core.EquipmentSlot
import com.baijin.game.core.Gender

/** A folded-leg layer beneath the original traveller and the original upper-body equipment. */
internal class SeatedTravellerArtwork(context: Context) {
    private val assets = context.assets
    private val male by lazy { read("male") }
    private val female by lazy { read("female") }
    private val maleShoes by lazy { read("male-shoes") }
    private val femaleShoes by lazy { read("female-shoes") }
    private val source = Rect()
    private val destination = RectF()

    fun drawLegs(canvas: Canvas, gender: Gender, row: Int, frame: RectF, paint: Paint,
                 equipped: Map<EquipmentSlot, String>) {
        val wearingShoes = equipped[EquipmentSlot.FEET] == "cloth_shoes"
        val atlas = when (gender) {
            Gender.MALE -> if (wearingShoes) maleShoes else male
            Gender.FEMALE -> if (wearingShoes) femaleShoes else female
        }
        val cell = atlas.width / 4
        source.set(row * cell, 0, (row + 1) * cell, atlas.height)
        destination.set(frame.left, frame.top + frame.height() * 208f / 320f, frame.right, frame.bottom)
        canvas.drawBitmap(atlas, source, destination, paint)
    }

    private fun read(name: String): Bitmap =
        assets.open("seated-travellers/$name.webp").use { checkNotNull(BitmapFactory.decodeStream(it)) }
}
