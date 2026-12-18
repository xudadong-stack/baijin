package com.baijin.game

import android.content.Context
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.drawable.GradientDrawable
import android.view.Gravity
import android.view.View
import android.view.ViewGroup.LayoutParams.MATCH_PARENT
import android.view.ViewGroup.LayoutParams.WRAP_CONTENT
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import com.baijin.game.core.Attribute
import com.baijin.game.core.Gender

internal class CharacterCreationScreen(context: Context, private val session: GameSession, root: View) : JadeLayout(context) {
    val view = FrameLayout(context).apply { border(R.drawable.jade_landscape) }
    private val size = fitScreen(root)
    private val wide = size.first > size.second * 2
    private val split = if (wide) 690 else 582
    private val largeText = context.resources.configuration.fontScale > 1.12f
    private val portraits = Gender.entries.associateWith { gender ->
        icon(if (gender == Gender.MALE) R.drawable.town_male else R.drawable.town_female).apply {
            scaleType = ImageView.ScaleType.FIT_CENTER
            importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO
            setOnClickListener { session.chooseGender(gender) }
        }
    }
    private val choices = Gender.entries.associateWith { gender ->
        label(str(gender.label()), 44, align = Gravity.CENTER).apply {
            id = if (gender == Gender.MALE) R.id.gender_male else R.id.gender_female
            minimumHeight = target(114)
            interactive { session.chooseGender(gender) }
        }
    }
    private val remaining = label("", 35).apply { id = R.id.remaining_points }
    private val range = label("", 34, MUTED, Gravity.END)
    private val balance = action(str(R.string.balance_attributes), true) { session.balanceAttributes() }.apply {
        id = R.id.balance_attributes
        border(R.drawable.jade_button, vertical = (target(114) - u(96)) / 2)
        setPadding(u(12), 0, u(12), 0)
    }
    private val back = label(str(R.string.menu), 39).apply {
        id = R.id.return_to_menu
        mark(R.drawable.jade_back, 43, gap = 18)
        setPadding(u(50), 0, 0, 0)
        minimumHeight = target(114)
        interactive { session.returnToMenu() }
    }
    private val confirm = action(str(R.string.confirm_character), false, true) { session.confirmCharacter() }.apply {
        id = R.id.confirm_character
    }
    private val retry = action(str(R.string.retry_save), true, true) { session.retrySave() }.apply {
        id = R.id.retry_save
    }
    private val notice = label("", 34, MUTED, display = false).apply {
        id = R.id.action_notice
        accessibilityLiveRegion = View.ACCESSIBILITY_LIVE_REGION_POLITE
    }
    private val attributes = Attribute.entries.associateWith(::attributeRow)

    init {
        val form = column().apply {
            border(if (wide) R.drawable.jade_create_wide else R.drawable.jade_create)
            put(row(140).apply {
                // The brush title is part of the frame.
                put(View(context).apply { contentDescription = str(R.string.create_character) }, 0, u(95), 1f)
                put(balance, u(257))
                put(back, u(288), start = 24)
                setPadding(0, 0, u(32), 0)
            })
            put(row().apply {
                put(identity(), u(split), MATCH_PARENT)
                put(points(), 0, MATCH_PARENT, 1f)
            }, height = 0, weight = 1f)
        }
        view.addView(form, FrameLayout.LayoutParams(u(if (wide) 1932 else 1662), u(932), Gravity.CENTER))
    }

    private fun identity() = column().apply {
        setPadding(u(52), u(20), u(52), u(66))
        put(row().apply {
            gravity = Gravity.BOTTOM
            setPadding(0, 0, 0, u(42))
            portraits.values.forEach { put(it, 0, u(400), 1f) }
        }, height = 0, weight = 1f)
        put(row().apply {
            contentDescription = str(R.string.sex)
            put(choices.getValue(Gender.MALE), 0, WRAP_CONTENT, 1f)
            put(choices.getValue(Gender.FEMALE), 0, WRAP_CONTENT, 1f, start = 22)
        })
    }

    private fun points() = column().apply {
        setPadding(u(48), 0, u(55), u(if (largeText) 9 else 16))
        val rows = column().apply {
            val header = when {
                largeText -> 72
                target(114) > u(132) -> 79
                else -> 96
            }
            put(row(header).apply {
                put(label(str(R.string.jade_innate_title), if (largeText) 37 else 44), WRAP_CONTENT)
                if (!largeText) put(label("◆", 20, GOLD), WRAP_CONTENT, start = 18)
                share(remaining, start = 19)
                put(range, WRAP_CONTENT, start = 10)
            })
            rule(0xFF998C60.toInt())
            attributes.values.forEachIndexed { index, item ->
                put(item.layout)
                rule(if (index == attributes.size - 1) 0xFF998C60.toInt() else 0xFF48655C.toInt())
            }
        }
        put(ScrollView(context).apply { addView(rows) }, height = 0, weight = 1f)
        put(row(132).apply {
            share(notice)
            put(confirm, u(320), start = 20)
            put(retry, u(320), start = 20)
        })
    }

    fun render(creation: GameSession.Screen.Creating, locked: Boolean, message: String?, canRetry: Boolean) {
        val rule = creation.rules
        val left = rule.remainingPoints(creation.attributes)
        val ready = creation.gender != null && left == 0L
        choices.forEach { (gender, button) ->
            val selected = creation.gender == gender
            button.isSelected = selected
            button.border(if (selected) R.drawable.jade_cell_on else R.drawable.jade_cell)
            val padding = if (selected) u(if (wide) 64 else 42) else 0
            button.setPadding(padding, 0, padding, 0)
            button.setTextColor(if (selected) GOLD else IVORY)
            if (selected) button.mark(R.drawable.jade_tick, 42)
            else button.setCompoundDrawablesRelative(null, null, null, null)
            button.available(!locked)
            portraits.getValue(gender).apply {
                visibility = if (selected || creation.gender == null) View.VISIBLE else View.GONE
                isEnabled = !locked && !selected
                layoutParams = layoutParams.apply { height = u(if (!selected) 400 else if (wide) 537 else 507) }
            }
        }
        balance.available(!locked && creation.attributes != rule.balancedAttributes)
        remaining.text = str(R.string.remaining_points, left, rule.attributePoints + Attribute.entries.size * rule.minAttribute)
        remaining.setTextColor(if (left == 0L) JADE else GOLD)
        range.text = str(R.string.jade_point_range, rule.minAttribute, rule.maxAttribute)
        attributes.forEach { (attribute, row) ->
            val value = creation.attributes[attribute]
            row.value.text = str(R.string.integer_value, value)
            row.value.setTextColor(if (value > rule.minAttribute) JADE else IVORY)
            row.value.contentDescription = str(R.string.attribute_value, str(attribute.label()), value)
            row.pips.show(value - rule.minAttribute, rule.maxAttribute - rule.minAttribute)
            row.decrement.available(!locked && value > rule.minAttribute)
            row.increment.available(!locked && value < rule.maxAttribute && left > 0)
        }
        confirm.available(!locked && ready)
        confirm.visibility = if (canRetry) View.GONE else View.VISIBLE
        retry.visibility = if (canRetry) View.VISIBLE else View.GONE
        back.available(!locked)
        notice.text = message ?: str(when {
            ready -> R.string.jade_creation_ready
            left == 0L -> R.string.jade_choose_gender
            creation.gender != null -> R.string.jade_spend_points
            else -> R.string.character_requirements
        })
        notice.setTextColor(when {
            canRetry -> CORAL
            ready && !locked -> JADE
            else -> MUTED
        })
        if (ready && message == null) notice.mark(R.drawable.jade_tick, 40, JADE)
        else notice.setCompoundDrawablesRelative(null, null, null, null)
    }

    private fun attributeRow(attribute: Attribute): AttributeRow {
        val (iconId, effect) = when (attribute) {
            Attribute.STRENGTH -> R.drawable.jade_fist to R.string.strength_effect
            Attribute.AGILITY -> R.drawable.jade_wave to R.string.agility_effect
            Attribute.INSIGHT -> R.drawable.jade_lotus to R.string.insight_effect
            Attribute.CONSTITUTION -> R.drawable.jade_heart to R.string.constitution_effect
        }
        val title = str(attribute.label())
        fun step(delta: Int) = label(str(if (delta > 0) R.string.increment else R.string.decrement), 51, GOLD,
            Gravity.CENTER, display = false).apply {
            contentDescription = str(if (delta > 0) R.string.add_attribute else R.string.subtract_attribute, title)
            border(R.drawable.jade_step, (target(126) - u(110)) / 2, (target(114) - u(94)) / 2)
            setPadding(0, 0, 0, 0)
            interactive { session.adjustAttribute(attribute, delta) }
        }
        val minus = step(-1)
        val plus = step(1)
        val value = label("", 52, align = Gravity.CENTER)
        val pips = AttributePips(context)
        val line = row(134).apply {
            put(icon(iconId, GOLD).apply {
                setPadding(u(16), u(16), u(16), u(16))
                background = GradientDrawable().apply {
                    shape = GradientDrawable.OVAL
                    setColor(0xFF102C2B.toInt())
                    setStroke(maxOf(1, u(2)), 0xFFA69664.toInt())
                }
            }, u(76), u(76))
            put(column().apply {
                put(label(title, if (largeText) 36 else 41))
                put(label(str(effect), 32, MUTED, display = false), top = if (largeText) 0 else 4)
            }, if (largeText) 0 else u(325), WRAP_CONTENT, if (largeText) 1f else 0f, start = 24)
            if (!largeText) put(pips, 0, u(32), 1f)
            put(minus, target(126), target(114), start = 12)
            put(value, u(if (largeText) 145 else 124))
            put(plus, target(126), target(114))
        }
        return AttributeRow(line, value, pips, minus, plus)
    }

    private data class AttributeRow(
        val layout: LinearLayout, val value: TextView, val pips: AttributePips, val decrement: TextView, val increment: TextView,
    )

    private class AttributePips(context: Context) : View(context) {
        private val ink = Paint(Paint.ANTI_ALIAS_FLAG)
        private var filled = 0
        private var count = 0

        fun show(current: Int, total: Int) {
            filled = current
            count = total
            invalidate()
        }

        override fun onDraw(canvas: Canvas) {
            if (count <= 0 || width < count * height * .55f) return
            val gap = width.toFloat() / count
            val side = minOf(height * .23f, gap * .24f)
            ink.strokeWidth = maxOf(1f, side / 3)
            ink.color = 0xFF526956.toInt()
            canvas.translate(gap / 2f, height / 2f)
            canvas.drawLine(0f, 0f, gap * (count - 1), 0f, ink)
            repeat(count) { i ->
                ink.style = if (i < filled) Paint.Style.FILL else Paint.Style.STROKE
                ink.color = if (i < filled) JADE else 0xFF82947D.toInt()
                canvas.save()
                canvas.rotate(45f)
                canvas.drawRect(-side, -side, side, side, ink)
                canvas.restore()
                canvas.translate(gap, 0f)
            }
        }
    }
}
