package com.baijin.game

import com.baijin.game.core.PlatinumContent

import android.graphics.Canvas
import android.graphics.Paint
import android.view.Gravity
import android.view.View
import android.view.ViewGroup.LayoutParams.WRAP_CONTENT
import android.widget.LinearLayout
import com.baijin.game.core.Attribute
import com.baijin.game.core.Direction
import com.baijin.game.core.ExplorationPosture
import com.baijin.game.core.GameAction
import com.baijin.game.core.InnerHealingView

internal fun JadeMenu.character(game: SaveSlot.ReadResult.Available, posture: ExplorationPosture, locked: Boolean): View {
    val state = game.state
    val player = state.character
    val view = game.exploration
    val rules = view.timeRules
    val member = view.martialTraining
    val school = member.formalSectName ?: member.sect?.name
    val portrait = column().apply {
        put(hero(game, posture), height = u(422))
        put(row(66).apply {
            gravity = Gravity.CENTER
            val title = school?.let { str(R.string.jade_disciple, it) } ?: str(R.string.no_sect)
            put(label(title, 49), WRAP_CONTENT)
            put(stamp(str(player.gender.label())), WRAP_CONTENT, start = 18)
        })
        view.appearanceDescription?.let { put(label(it, 34, MUTED, Gravity.CENTER), top = 8) }
        if ((view.age ?: 0) >= 60) put(label(str(R.string.character_senior_appearance), 31, GOLD, Gravity.CENTER))
    }

    val stats = column().apply {
        val seated = posture == ExplorationPosture.CROSS_LEGGED
        val recovery = when {
            !state.hasSupplies -> str(R.string.jade_recovery_paused)
            seated && player.health >= player.maxHealth -> str(R.string.jade_seated_supply_interval)
            seated && player.health == player.effectiveMaxHealth -> str(R.string.jade_seated_recovery_wound, rules.recoverySeconds)
            seated -> str(R.string.jade_seated_idle_recovery, rules.recoverySeconds,
                view.healthPerTick * posture.recoveryMultiplier)
            player.health >= player.maxHealth -> str(R.string.jade_supply_interval, rules.recoverySeconds)
            player.health == player.effectiveMaxHealth -> str(R.string.jade_recovery_wound, rules.recoverySeconds)
            else -> str(R.string.jade_idle_recovery, rules.recoverySeconds, view.healthPerTick)
        }
        put(section(R.string.jade_status, recovery))
        put(row(100).apply {
            share(vital(R.string.health, R.drawable.jade_heart, 0xFFE5856C.toInt(), player.health, player.effectiveMaxHealth))
            share(vital(R.string.inner_power, R.drawable.jade_lotus, 0xFF70C6AD.toInt(), player.innerPower, player.maxInnerPower), start = 58)
        })
        put(row(100).apply {
            share(vital(R.string.food, R.drawable.jade_bowl, 0xFFD7AC61.toInt(), state.food, state.maxFood))
            share(vital(R.string.water, R.drawable.jade_drop, 0xFF7EBBD6.toInt(), state.water, state.maxWater), start = 58)
        })
        put(section(R.string.jade_attributes))
        put(row(115).apply {
            val growth = view.permanentAttributes
            for (attribute in Attribute.entries) {
                if (childCount > 0) put(View(context).apply { setBackgroundColor(0xFF586E64.toInt()) }, u(2), u(84))
                val innate = growth?.innate?.get(attribute)
                val value = (growth?.current ?: player.attributes)[attribute]
                share(column().apply {
                    put(row().apply {
                        gravity = Gravity.CENTER
                        put(label(str(attribute.label()), 35), WRAP_CONTENT)
                        put(label(value.toString(), 40, JADE), WRAP_CONTENT, start = 10)
                        if (innate != null) put(label("/" + 2 * innate, 30, MUTED), WRAP_CONTENT)
                    })
                    if (innate != null) put(label(str(R.string.jade_innate, innate), 31, MUTED, Gravity.CENTER), top = 6)
                })
            }
        })
        rule(top = 8)
        put(row(74).apply {
            share(label(str(R.string.jade_experience, state.experience), 31, MUTED))
            view.age?.let { put(label(str(R.string.character_age, it), 31, MUTED), WRAP_CONTENT) }
            share(label(str(R.string.jade_time, state.gameTime), 31, MUTED, Gravity.END))
        })
        view.meditation?.let { m ->
            if (m.canCultivate && m.requirement == null) {
                put(label(str(R.string.cultivation_preview, m.duration, m.recovery, m.progress, m.limit, m.gain, m.newCapacity), 32, JADE))
            }
            m.requirement?.let { put(label(context.requirementText(it), 33, CORAL)) }
        }
    }
    return column().apply {
        put(split(portrait, stats, person = true), height = 0, weight = 1f)
        rule()
        val m = view.meditation
        val platinum = game.state.contentVersion == PlatinumContent.VERSION
        val running = session.meditatingContinuously
        val canAct = !locked && !running
        val canStart = canAct && m?.requirement == null
        val healing = view.innerHealing
        put(row().apply {
            setPadding(u(42), u(20), u(42), u(6))
            val sit = if (posture == ExplorationPosture.CROSS_LEGGED) R.string.stand_up else R.string.sit_cross_legged
            share(action(str(sit), canAct) { dismiss(); session.toggleSitting() })
            share(action(str(R.string.inner_healing), canAct && healing != null) {
                if (healing != null) heal(healing)
            }, start = 12)
            share(column().apply {
                if (platinum) {
                    put(label("打坐调息", 31, MUTED, Gravity.CENTER))
                } else if (player.maxInnerPower == 0) {
                    put(label(str(R.string.jade_inner_first_lesson), 31, MUTED, Gravity.CENTER))
                } else {
                    put(label(str(R.string.jade_duration, m?.duration ?: rules.meditationDuration), 31, MUTED, Gravity.CENTER))
                    if (m != null && m.requirement == null) {
                        put(label(str(R.string.jade_restore, m.recovery), 34, JADE, Gravity.CENTER), top = 5)
                    }
                }
            }, 1.26f)
            if (platinum) {
                share(action(str(R.string.meditate), canAct, primary = true) { dismiss(); panels.lessons.meditate() }, 1f, 12)
            } else if (running) {
                share(action(str(R.string.study_stop_series), true) { session.stopStudySeries(redraw = true) }, 1.3f)
            } else {
                if (m != null && player.innerPower < player.maxInnerPower) {
                    share(action(str(R.string.meditation_recover_series), canStart) {
                        session.startMeditationSeries(false) { active(MenuPage.CHARACTER) }
                    }, 1.36f)
                }
                if (m?.canCultivate == true && !m.limitReached) {
                    share(action(str(R.string.meditation_cultivate_series), canStart) {
                        session.startMeditationSeries(true) { active(MenuPage.CHARACTER) }
                    }, start = 12)
                }
            }
            if (!platinum) share(action(str(R.string.meditate), canStart, primary = true) { dismiss(); session.meditate() }, .92f, 12)
        })
    }
}

internal fun JadeMenu.hero(game: SaveSlot.ReadResult.Available, posture: ExplorationPosture): View =
    object : View(context) {
        private val paint = Paint(Paint.FILTER_BITMAP_FLAG)
        override fun onDraw(canvas: Canvas) {
            map.traveler.draw(canvas, game.state.character.gender, Direction.SOUTH, 0, width * .53f, height * .88f,
                height * .74f, 1f, paint, game.state.equipped, posture)
        }
    }.apply { setBackgroundResource(R.drawable.jade_mountains) }

private fun JadeMenu.section(title: Int, hint: String? = null) = row(80).apply {
    put(label("◇", 32, GOLD), WRAP_CONTENT)
    put(label(str(title), 39), WRAP_CONTENT, start = 12)
    put(View(context).apply { setBackgroundColor(0xFF927E52.toInt()) }, 0, u(2), 1f, 17)
    put(label("◆", 13, GOLD), WRAP_CONTENT)
    if (hint != null) put(label(hint, 31, MUTED), WRAP_CONTENT, start = 18)
}

private fun JadeMenu.heal(view: InnerHealingView) {
    val prompt = JadePrompt(context)
    val block = view.requirement
    val title = str(R.string.inner_healing)
    if (block != null) {
        prompt.show(title, context.requirementText(block), mark = R.drawable.jade_lotus)
        return
    }
    with(prompt) {
        show(title, positive = str(R.string.jade_heal), mark = R.drawable.jade_lotus, content = {
            put(row(97).apply {
                symbol(R.drawable.jade_heart, 0xFFE5856C.toInt(), 45)
                share(label(str(R.string.inventory_effective_health), 38), 1.85f, start = 14)
                share(label(view.effectiveMaxHealthBefore.toString(), 50, MUTED, Gravity.CENTER))
                put(label("→", 45, MUTED), WRAP_CONTENT)
                share(label((view.effectiveMaxHealthBefore + view.repair).toString(), 52, JADE, Gravity.CENTER))
                put(label("+${view.repair}", 43, JADE), WRAP_CONTENT)
            })
            rule(top = 18)
            put(row(102).apply {
                symbol(R.drawable.jade_lotus, JADE, 43)
                share(label(str(R.string.jade_heal_cost, view.innerPowerCost), 36), start = 15)
                symbol(R.drawable.jade_clock, GOLD, 43)
                share(label(str(R.string.jade_heal_time, view.duration), 36), 1.18f, start = 15)
            }, top = 10)
            put(label(str(R.string.jade_heal_notice), 33, MUTED, Gravity.CENTER, false), top = 8)
        }) {
            if (active(MenuPage.CHARACTER)) {
                session.play(GameAction.HealWounds)
                dismiss()
            }
        }
    }
}
