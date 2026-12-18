package com.baijin.game

import android.content.Context
import android.view.Gravity
import android.view.View
import android.view.ViewGroup.LayoutParams.WRAP_CONTENT
import android.widget.ScrollView

internal class JadeWell(context: Context, unit: Float, drinkWater: () -> Unit) : JadeLayout(context) {
    init { scale = unit }

    val width = u(if (target(114) > u(132)) 563 else 545)
    private val location = label("", 46).apply {
        id = R.id.location_name
        mark(R.drawable.jade_drop, 49, gap = 22)
    }
    private val readings = column()
    private val scroll = ScrollView(context).apply { addView(readings) }
    private val drink = action(str(R.string.drink_water), true, true, drinkWater).apply { id = R.id.drink_water }
    private val quenched = label(str(R.string.jade_quenched), 37, MUTED, Gravity.CENTER).apply {
        mark(R.drawable.jade_tick, 42, JADE)
        minimumHeight = target(114)
    }
    val view = column().apply {
        border(R.drawable.jade_well)
        isClickable = true
        setPadding(u(42), u(8), u(42), u(30))
        put(location, height = u(106))
        put(scroll, height = 0, weight = 1f)
        put(drink, top = 12)
        put(quenched, top = 12)
    }

    fun render(game: SaveSlot.ReadResult.Available, locked: Boolean) {
        val place = game.exploration
        if (!place.wellHere) {
            view.visibility = View.GONE
            if (scroll.scrollY != 0) scroll.scrollTo(0, 0)
            return
        }
        view.visibility = View.VISIBLE
        location.text = place.locationName
        val state = game.state
        val player = state.character
        val largeText = context.resources.configuration.fontScale > 1.12f
        val spacing = if (largeText) 9 else 22
        with(readings) {
            removeAllViews()
            put(vital(R.string.health, R.drawable.jade_heart, 0xFFE5856C.toInt(), player.health, player.effectiveMaxHealth), top = if (largeText) 12 else 24)
            if (player.effectiveMaxHealth < player.maxHealth) {
                put(label(str(R.string.injured_health, player.health, player.effectiveMaxHealth, player.maxHealth), 32, CORAL, Gravity.END))
            }
            put(vital(R.string.inner_power, R.drawable.jade_lotus, 0xFF70C6AD.toInt(), player.innerPower, player.maxInnerPower), top = spacing)
            put(vital(R.string.food, R.drawable.jade_bowl, 0xFFD7AC61.toInt(), state.food, state.maxFood), top = spacing)
            put(vital(R.string.water, R.drawable.jade_drop, 0xFF7EBBD6.toInt(), state.water, state.maxWater), top = spacing)
            rule(top = if (largeText) 12 else 30)
            put(row(90).apply {
                share(label(str(R.string.jade_well_time, state.gameTime), 34).apply {
                    id = R.id.game_time
                    contentDescription = str(R.string.game_time, state.gameTime)
                    mark(R.drawable.jade_clock, 40)
                })
                put(View(context).apply { setBackgroundColor(0xFF688278.toInt()) }, u(2), u(38))
                share(label(str(R.string.coins, state.coins), 34, align = Gravity.END).apply {
                    mark(R.drawable.jade_coin, 40)
                }, start = 16)
            })
        }
        val gain = minOf(place.supplies.waterGain, state.maxWater - state.water)
        val canDrink = gain > 0
        if (canDrink) drink.text = str(R.string.drink_gain, gain)
        val ink = 0xFF213B35.toInt()
        val extraText = (context.resources.configuration.fontScale - 1f).coerceAtLeast(0f)
        val inset = u(maxOf(12, 93 - (52 * extraText).toInt()))
        drink.available(!locked)
        drink.visibility = if (canDrink) View.VISIBLE else View.GONE
        drink.mark(R.drawable.jade_cup, 43, ink)
        drink.setPadding(inset, u(8), inset, u(8))
        quenched.visibility = if (!canDrink) View.VISIBLE else View.GONE
    }
}
