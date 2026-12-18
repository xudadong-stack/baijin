package com.baijin.game

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.LinearGradient
import android.graphics.Shader
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF
import android.view.View
import com.baijin.game.core.Direction
import com.baijin.game.core.EquipmentSlot
import com.baijin.game.core.Gender

/** Reuses the player's actual appearance and keeps NPC portraits tied to stable content IDs. */
internal class BattlePortraitView(context: Context) : View(context) {
    private val traveller by lazy { TravellerArtwork(context) }
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
    private val clip = Path()
    private val frame = RectF()
    private val portrait = RectF()
    private var gender: Gender? = null
    private var equipped = emptyMap<EquipmentSlot, String>()
    private var opponentId: String? = null
    private var image: Bitmap? = null

    fun showPlayer(gender: Gender, equipped: Map<EquipmentSlot, String>) {
        if (this.gender == gender && this.equipped == equipped) return
        this.gender = gender
        this.equipped = equipped
        image = null
        contentDescription = context.getString(R.string.sparring_player_portrait)
        invalidate()
    }

    fun showOpponent(id: String, name: String) {
        if (opponentId == id) return
        opponentId = id
        gender = null
        val resource = when (id) {
            "town_sparring_partner" -> R.drawable.combat_portrait_sparring_partner
            "town_trial_opponent" -> R.drawable.combat_portrait_trial_opponent
            else -> TownNpcArtwork.standingDrawable(id)
        }
        image = resource?.let { BitmapFactory.decodeResource(resources, it) } ?: TownNpcArtwork.dossierBitmap(context, id)
        contentDescription = context.getString(R.string.sparring_opponent_portrait, name)
        invalidate()
    }

    override fun onSizeChanged(w: Int, h: Int, oldw: Int, oldh: Int) {
        frame.set(0f, 0f, w.toFloat(), h.toFloat())
        frame.inset(w * .032f, h * .032f)
        clip.reset()
        clip.addOval(frame, Path.Direction.CW)
        backgroundPaint.shader = LinearGradient(0f, 0f, 0f, h.toFloat(),
            intArrayOf(0xFFF4DEAB.toInt(), 0xFFDBC496.toInt(), 0xFF789488.toInt()), null, Shader.TileMode.CLAMP)
    }

    private val backgroundPaint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val rim = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        val checkpoint = canvas.save()
        canvas.clipPath(clip)
        canvas.drawOval(frame, backgroundPaint)
        val playerGender = gender
        if (playerGender != null) {
            val bodyHeight = height * 1.65f
            // The atlas has 20 px of empty space above the 280 px character.
            val feet = height * .04f + bodyHeight
            traveller.draw(canvas, playerGender, Direction.SOUTH, 0, width / 2f, feet,
                bodyHeight, 1f, paint, equipped)
        } else {
            image?.let {
                val scale = minOf(frame.width() / it.width, frame.height() / it.height)
                val halfWidth = it.width * scale / 2f
                val halfHeight = it.height * scale / 2f
                val x = frame.centerX()
                val y = frame.centerY()
                portrait.set(x - halfWidth, y - halfHeight, x + halfWidth, y + halfHeight)
                canvas.drawBitmap(it, null, portrait, paint)
            }
        }
        canvas.restoreToCount(checkpoint)
        rim.strokeWidth = width * .043f
        rim.color = 0xFF102B2A.toInt()
        canvas.drawOval(frame, rim)
        rim.strokeWidth = width * .019f
        rim.color = GOLD
        canvas.drawOval(frame, rim)
    }
}
