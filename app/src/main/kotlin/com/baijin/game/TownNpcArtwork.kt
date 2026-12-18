package com.baijin.game

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import androidx.annotation.DrawableRes
import com.baijin.game.core.NpcMarker
import com.baijin.game.core.Tile

/** Visual standing positions sit beside counters and service tiles in the baked scenes. */
internal class TownNpcArtwork(private val context: Context) {
    private val bitmaps = mutableMapOf<Int, Bitmap>()
    private val dossierBitmaps = mutableMapOf<String, Bitmap>()
    private val dossierFiles by lazy { context.assets.list(DOSSIER_DIRECTORY).orEmpty().toSet() }

    fun residents(markers: List<NpcMarker>, rowDepth: Float): Map<String, TownArtwork.Sprite> =
        markers.mapNotNull { marker ->
            val appearance = appearances[marker.id]
            val bitmap = if (appearance != null) bitmaps.getOrPut(appearance.drawable) {
                checkNotNull(BitmapFactory.decodeResource(context.resources, appearance.drawable))
            } else {
                if ("${marker.id}.webp" !in dossierFiles) return@mapNotNull null
                dossierBitmaps.getOrPut(marker.id) { dossierBitmap(context, marker.id) ?: return@mapNotNull null }
            }
            val height = appearance?.height ?: when (marker.id) {
                "pingan_little_scribe", "wudang_kitchen_novice" -> .58f
                "snow_leopard" -> .51f
                else -> .70f
            }
            marker.id to sprite(bitmap, marker.tile, height, appearance?.offsetX ?: 0f,
                appearance?.feetY ?: .5f, rowDepth)
        }.toMap()

    private fun sprite(bitmap: Bitmap, tile: Tile, height: Float, offsetX: Float, feetY: Float, rowDepth: Float): TownArtwork.Sprite {
        val width = height * bitmap.width / bitmap.height
        return TownArtwork.Sprite(
            bitmap, tile.x + .5f + offsetX, tile.y + feetY,
            width, height = height / rowDepth, character = true,
        )
    }

    private data class Appearance(
        @param:DrawableRes val drawable: Int,
        val height: Float,
        val offsetX: Float = 0f,
        val feetY: Float = .5f,
    )

    companion object {
        private const val DOSSIER_DIRECTORY = "npc-portraits"

        fun dossierBitmap(context: Context, npcId: String): Bitmap? = try {
            context.assets.open("$DOSSIER_DIRECTORY/$npcId.webp").use { BitmapFactory.decodeStream(it) }
        } catch (_: java.io.FileNotFoundException) {
            null
        }

        @DrawableRes
        fun standingDrawable(npcId: String): Int? = appearances[npcId]?.drawable

        private val appearances = mapOf(
            "sample_granny" to Appearance(R.drawable.town_v2_granny, .65f, feetY = .72f),
            "sample_master" to Appearance(R.drawable.town_npc_master, .76f),
            "town_sparring_partner" to Appearance(R.drawable.town_npc_sparring_partner, .70f),
            "town_trial_opponent" to Appearance(R.drawable.town_npc_trial_opponent, .75f),
            "town_chief" to Appearance(R.drawable.town_npc_chief, .77f, offsetX = .48f, feetY = .64f),
            "town_seamstress" to Appearance(R.drawable.town_npc_seamstress, .73f, offsetX = -.39f, feetY = .06f),
            "town_physician" to Appearance(R.drawable.town_npc_physician, .73f, offsetX = -.13f),
            "quarry_steward" to Appearance(R.drawable.town_npc_quarry_steward, .75f),
            "roadwork_steward" to Appearance(R.drawable.town_npc_roadwork_steward, .75f),
            "town_monk" to Appearance(R.drawable.town_npc_monk, .74f),
            "town_child" to Appearance(R.drawable.town_npc_child, .51f),
            "town_tailor_apprentice" to Appearance(R.drawable.town_npc_tailor_apprentice, .64f),
            "town_tailor_elder" to Appearance(R.drawable.town_npc_tailor_elder, .72f),
            "town_tofu_keeper" to Appearance(R.drawable.town_npc_tofu_keeper, .71f),
            "town_scholar" to Appearance(R.drawable.town_npc_scholar, .76f, feetY = .18f),
            "town_constable" to Appearance(R.drawable.town_npc_constable, .75f),
            "wanted_han_yueqing" to Appearance(R.drawable.town_npc_wanted_han_yueqing, .72f),
            "wanted_tang_jianqiu" to Appearance(R.drawable.town_npc_wanted_tang_jianqiu, .69f),
            "wanted_xu_linchuan" to Appearance(R.drawable.town_npc_wanted_xu_linchuan, .76f),
            "herb_carrier_fang" to Appearance(R.drawable.town_npc_herb_carrier_fang, .73f),
            "town_public_teacher" to Appearance(R.drawable.town_npc_public_teacher, .75f),
            "qingxu_daozhang" to Appearance(R.drawable.town_npc_qingxu, .77f),
            "shang_baozhen" to Appearance(R.drawable.town_npc_shang_baozhen, .77f),
            "snow_drill_instructor" to Appearance(R.drawable.town_npc_snow_drill_instructor, .78f),
            "teng_wangwan" to Appearance(R.drawable.town_npc_teng_wangwan, .74f),
            "fang_elder" to Appearance(R.drawable.town_npc_fang_elder, .80f),
            "ping_granny" to Appearance(R.drawable.town_npc_ping_granny, .71f),
        )
    }
}
