package com.baijin.game

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.util.LruCache
import com.baijin.game.core.Gender

/** Shared by exploration, portraits and item lists. The stable item ID identifies its artwork. */
internal object EquipmentArtwork {
    fun iconPath(itemId: String) = "equipment-art/$itemId/icon.webp"
    fun heldPath(itemId: String) = "equipment-art/$itemId/held.webp"
    fun posePath(itemId: String, gender: Gender) = "equipment-art/$itemId/${gender.assetName()}.webp"
    fun seatedPath(itemId: String, gender: Gender) = "equipment-art/$itemId/seated-${gender.assetName()}.webp"

    // Decode only the requested art, sharing it between the map and the various portraits.
    private val bitmaps by lazy {
        object : LruCache<String, Bitmap>(36 * 1024 * 1024) {
            override fun sizeOf(key: String, value: Bitmap): Int = value.allocationByteCount
        }
    }

    fun bitmap(context: Context, path: String): Bitmap = bitmaps.get(path) ?: run {
        val bitmap = context.assets.open(path).use { checkNotNull(BitmapFactory.decodeStream(it)) }
        bitmaps.put(path, bitmap)
        bitmap
    }

    private fun Gender.assetName() = when (this) {
        Gender.MALE -> "male"
        Gender.FEMALE -> "female"
    }
}
