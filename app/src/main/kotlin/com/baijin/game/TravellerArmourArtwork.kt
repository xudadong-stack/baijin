package com.baijin.game

import android.content.Context
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Rect
import android.graphics.RectF
import com.baijin.game.core.EquipmentSlot
import com.baijin.game.core.Gender

internal class TravellerArmourArtwork(private val context: Context) {
    private val source = Rect()
    private val destination = RectF()

    fun draw(canvas: Canvas, gender: Gender, row: Int, frame: Int, body: RectF, paint: Paint,
             equipped: Map<EquipmentSlot, String>) {
        val scaleY = body.height() / 320f
        val atlasX = frame * 256
        for (layer in Layer.entries) {
            val itemId = equipped[layer.slot] ?: continue
            if (itemId == "fishing_rod") continue // FishingCastArtwork draws the rod during fishing.
            val atlasY = row * (layer.bottom - layer.top)
            source.set(atlasX, atlasY, atlasX + 256, atlasY + layer.bottom - layer.top)
            destination.set(body.left, body.top + layer.top * scaleY, body.right, body.top + layer.bottom * scaleY)
            val atlas = EquipmentArtwork.bitmap(context, EquipmentArtwork.posePath(itemId, gender))
            canvas.drawBitmap(atlas, source, destination, paint)
        }
    }

    // Four directions, three frames per direction, with the original 256 x 320 body coordinates.
    internal enum class Layer(val slot: EquipmentSlot, val top: Int, val bottom: Int) {
        COAT(EquipmentSlot.BODY, 128, 280),
        WRISTGUARDS(EquipmentSlot.HANDS, 162, 242),
        SHOES(EquipmentSlot.FEET, 240, 310),
        CAP(EquipmentSlot.HEAD, 0, 156),
    }
}
