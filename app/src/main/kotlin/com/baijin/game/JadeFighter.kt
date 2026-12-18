package com.baijin.game

import android.content.Context
import android.graphics.Canvas
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Shader
import android.text.TextUtils
import android.util.TypedValue
import android.view.Gravity
import android.view.View
import android.view.ViewGroup.LayoutParams.WRAP_CONTENT
import com.baijin.game.core.SparringFighter

internal fun JadeLayout.sideMark(player: Boolean) = stamp(str(if (player) R.string.jade_you else R.string.jade_enemy)).apply {
    if (player) background.mutate().setTint(0xFF377665.toInt())
}

internal class JadeFighter(layout: JadeLayout, private val player: Boolean) : JadeLayout(layout.context) {
    init { scale = layout.scale }

    private val alignment = if (player) Gravity.START else Gravity.END
    val portrait = BattlePortraitView(context)
    val name = label("", 48, IVORY, alignment).apply {
        maxLines = 1
        ellipsize = TextUtils.TruncateAt.END
        setAutoSizeTextTypeUniformWithConfiguration(context.dp(12), maxOf(context.dp(13), u(48)), 1, TypedValue.COMPLEX_UNIT_PX)
    }

    private val health = label("", 38, CORAL, if (player) Gravity.END else Gravity.START)
    private val inner = label("", 38, JADE, if (player) Gravity.END else Gravity.START)
    private val original = label("", 30, MUTED, alignment)
    private val blood = Meter(context, 0xFFBA5B4D.toInt(), CORAL)
    private val energy = Meter(context, 0xFF428E87.toInt(), JADE)
    private val stats = column().apply {
        put(row(68).apply {
            val mark = sideMark(player)
            if (player) {
                put(name, u(66), u(65))
                put(mark, WRAP_CONTENT, start = 10)
            } else {
                put(mark, WRAP_CONTENT)
                put(name, 0, u(65), 1f, start = 10)
            }
        })
        for (hp in listOf(true, false)) {
            val values = if (hp) health else inner
            val symbol = if (hp) R.drawable.jade_heart else R.drawable.jade_lotus
            val title = label(str(if (hp) R.string.health else R.string.inner_power), 33)
            put(row(62).apply {
                if (player) {
                    symbol(symbol, if (hp) CORAL else JADE, 37)
                    put(title, WRAP_CONTENT, start = 10)
                    share(values, start = 6)
                } else {
                    share(values)
                    put(title, WRAP_CONTENT, start = 6)
                    symbol(symbol, if (hp) CORAL else JADE, 37, 10)
                }
            }, top = if (hp) 0 else 10)
            val bar = if (hp) blood else energy
            if (!player) bar.scaleX = -1f
            put(bar, height = u(19))
        }
        put(original, top = 3)
    }

    val view = row().apply {
        if (player) {
            put(portrait, u(253), u(253))
            share(stats, start = 30)
        } else {
            share(stats)
            put(portrait, u(253), u(253), start = 30)
        }
    }

    fun render(fighter: SparringFighter) {
        health.text = str(R.string.inventory_effect_before, fighter.health, fighter.effectiveMaxHealth)
        inner.text = str(R.string.inventory_effect_before, fighter.innerPower, fighter.maxInnerPower)
        original.text = str(R.string.sparring_original_health_limit, fighter.maxHealth)
        original.visibility = if (fighter.effectiveMaxHealth < fighter.maxHealth) View.VISIBLE else View.GONE
        blood.update(fighter.health, fighter.maxHealth, fighter.effectiveMaxHealth)
        energy.update(fighter.innerPower, fighter.maxInnerPower)
    }

    private class Meter(context: Context, private val dark: Int, private val light: Int) : View(context) {
        private val paint = Paint(Paint.ANTI_ALIAS_FLAG)
        private var current = 0f
        private var limit = 1f
        private var gradient: LinearGradient? = null

        fun update(value: Int, max: Int, effective: Int = max) {
            current = value.toFloat() / max.coerceAtLeast(1)
            limit = effective.toFloat() / max.coerceAtLeast(1)
            invalidate()
        }

        override fun onSizeChanged(w: Int, h: Int, oldw: Int, oldh: Int) {
            gradient = LinearGradient(0f, 0f, w.toFloat(), 0f, dark, light, Shader.TileMode.CLAMP)
        }

        override fun onDraw(canvas: Canvas) {
            val h = height.toFloat()
            val r = h * .4f
            fun fill(level: Float, color: Int, shader: Shader? = null) {
                paint.color = color
                paint.shader = shader
                canvas.drawRoundRect(0f, 0f, level * width, h, r, r, paint)
            }
            if (limit < 1f) fill(1f, 0xFF8C6857.toInt())
            fill(limit, 0xFF081D20.toInt())
            fill(current, light, gradient)
        }
    }
}
