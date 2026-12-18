package com.baijin.game

import android.content.Context
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Typeface
import android.graphics.drawable.InsetDrawable
import android.view.Gravity
import android.view.View
import android.view.ViewGroup.LayoutParams.MATCH_PARENT
import android.view.ViewGroup.LayoutParams.WRAP_CONTENT
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.LinearLayout.LayoutParams
import android.widget.TextView
import android.util.TypedValue.COMPLEX_UNIT_PX
import kotlin.math.roundToInt

internal const val IVORY = 0xFFF8EBCE.toInt()
internal const val JADE = 0xFF8CD3BE.toInt()
internal const val GOLD = 0xFFEDCF93.toInt()
internal const val MUTED = 0xFFC5C6B6.toInt()
internal const val CORAL = 0xFFFF9E78.toInt()
private const val RULE = 0xFF59726B.toInt()

internal data class JadeTab(val label: Int, val normal: Int, val active: Int)

/** The frame is drawn on a 1662 × 932 grid. Only art and spacing scale directly with it. */
internal open class JadeLayout(val context: Context) {
    var scale = 1f
    fun u(n: Int) = (n * scale).roundToInt()
    fun target(n: Int) = maxOf(context.dp(48), u(n))
    fun str(id: Int, vararg args: Any) = context.getString(id, *args)

    /** Root padding contains the current system bars and cutout. */
    fun fitScreen(root: View): Pair<Int, Int> {
        val w = root.width - root.paddingLeft - root.paddingRight
        val h = root.height - root.paddingTop - root.paddingBottom
        scale = minOf(w / 1794f, h / 1017f)
        return w to h
    }

    fun View.available(enabled: Boolean) {
        isEnabled = enabled
        alpha = if (enabled) 1f else .52f
    }

    fun TextView.mark(icon: Int, size: Int, tint: Int = GOLD, gap: Int = 12) {
        val image = context.getDrawable(icon)?.mutate()?.apply {
            setBounds(0, 0, u(size), u(size))
            setTint(tint)
        }
        compoundDrawablePadding = u(gap)
        setCompoundDrawablesRelative(image, null, null, null)
    }

    fun TextView.centerMark(icon: Int, size: Int, tint: Int = GOLD, gap: Int = 15) {
        mark(icon, size, tint, gap)
        val minimum = paddingStart
        addOnLayoutChangeListener { _, left, _, right, _, oldLeft, _, oldRight, _ ->
            if (right - left != oldRight - oldLeft) {
                val textWidth = kotlin.math.ceil(paint.measureText(text.toString())).toInt()
                val inset = maxOf(minimum, (right - left - textWidth - u(size + gap) - 4) / 2)
                setPaddingRelative(inset, paddingTop, inset, paddingBottom)
            }
        }
    }

    fun menuSize(view: View): Pair<Int, Int> {
        val height = minOf(view.height * .916f, view.width * .926f * 932 / 1662, context.dp(400).toFloat())
        scale = height / 932
        return minOf((view.width * .926f).roundToInt(), u(1932)) to height.roundToInt()
    }

    fun menuHeader(game: SaveSlot.ReadResult.Available, tabs: List<JadeTab>, page: JadeTab,
                   close: () -> Unit, choose: (JadeTab) -> Unit) = row().apply {
        for (tab in tabs) {
            val selected = page == tab
            put(icon(if (selected) tab.active else tab.normal).apply {
                contentDescription = str(tab.label)
                isSelected = selected
                interactive { if (!selected) choose(tab) }
            }, u(250), MATCH_PARENT)
        }
        put(View(context), 0, 1, 1f)
        fun balance(image: Int, name: Int, amount: Int) {
            val item = row().apply {
                symbol(image, GOLD, 50)
                share(label(str(name, amount), 34, IVORY), start = 12)
            }
            share(item, 1.65f, start = 10)
        }
        balance(R.drawable.jade_lotus, R.string.jade_potential, game.state.potential)
        put(View(context).apply { setBackgroundColor(0x77D3BB80) }, u(2), u(42))
        balance(R.drawable.jade_coin, R.string.jade_coins, game.state.coins)
        put(icon(R.drawable.jade_close).apply {
            contentDescription = str(R.string.close)
            setPadding(u(12), u(20), u(12), u(20))
            interactive(onClick = close)
        }, target(128), MATCH_PARENT)
    }

    fun LinearLayout.sectionTitle(title: String, gap: Int = 20) {
        put(row(64).apply {
            put(label("◇", 32, GOLD), WRAP_CONTENT)
            put(label(title, 37), WRAP_CONTENT, start = 14)
            put(View(context).apply { setBackgroundColor(RULE) }, 0, maxOf(1, u(2)), 1f, start = 22)
        }, top = gap)
    }

    fun closeButton(close: () -> Unit) = icon(R.drawable.jade_close).apply {
        contentDescription = str(R.string.close)
        val pad = (target(126) - u(65)) / 2
        setPadding(pad, pad, pad, pad)
        interactive(onClick = close)
    }

    fun npcImage(id: String) = ImageView(context).apply {
        val standing = TownNpcArtwork.standingDrawable(id)
        if (standing != null) setImageResource(standing)
        else setImageBitmap(TownNpcArtwork.dossierBitmap(context, id))
    }

    fun row(height: Int = 0) = LinearLayout(context).apply {
        gravity = Gravity.CENTER_VERTICAL
        minimumHeight = u(height)
    }

    fun column() = LinearLayout(context).apply { orientation = LinearLayout.VERTICAL }

    fun <T : View> LinearLayout.put(child: T, width: Int = MATCH_PARENT, height: Int = WRAP_CONTENT,
                                   weight: Float = 0f, start: Int = 0, top: Int = 0): T {
        addView(child, LayoutParams(width, height, weight).apply {
            marginStart = u(start)
            topMargin = u(top)
        })
        return child
    }

    fun LinearLayout.share(child: View, weight: Float = 1f, start: Int = 0) =
        put(child, 0, WRAP_CONTENT, weight, start)

    fun LinearLayout.rule(color: Int = RULE, top: Int = 0) =
        put(View(context).apply { setBackgroundColor(color) }, height = maxOf(1, u(2)), top = top)

    fun icon(id: Int, tint: Int? = null) = ImageView(context).apply {
        setImageResource(id)
        scaleType = ImageView.ScaleType.FIT_XY
        if (tint != null) setColorFilter(tint)
    }

    fun LinearLayout.symbol(id: Int, color: Int, size: Int, start: Int = 0) =
        put(icon(id, color), u(size), u(size), start = start)

    fun label(value: String, size: Int = 35, color: Int = IVORY, align: Int = Gravity.START,
              display: Boolean = true) = TextView(context).apply {
        text = value
        includeFontPadding = false
        gravity = Gravity.CENTER_VERTICAL or align
        setTextColor(color)
        val fontSize = maxOf(u(size), context.dp(12)) * resources.configuration.fontScale
        setTextSize(COMPLEX_UNIT_PX, fontSize)
        if (display) typeface = if (size >= 35) Typeface.create(Typeface.SERIF, Typeface.BOLD) else Typeface.SERIF
    }

    // A nodpi border should stretch to the control, even below its source bitmap size.
    fun View.border(id: Int, horizontal: Int = 0, vertical: Int = 0) {
        background = object : InsetDrawable(context.getDrawable(id), horizontal, vertical, horizontal, vertical) {
            override fun getMinimumWidth() = 0
            override fun getMinimumHeight() = 0
        }
    }

    fun stamp(value: String) = label(value, 31, IVORY, Gravity.CENTER).apply {
        border(R.drawable.jade_stamp)
        typeface = Typeface.create(Typeface.SERIF, Typeface.BOLD)
        setPadding(u(if (value.length == 1) 9 else 16), u(6), u(if (value.length == 1) 9 else 16), u(6))
    }

    fun View.interactive(enabled: Boolean = true, onClick: () -> Unit) {
        available(enabled)
        isFocusable = true
        val attrs = context.obtainStyledAttributes(intArrayOf(android.R.attr.selectableItemBackground))
        foreground = attrs.getDrawable(0)
        attrs.recycle()
        setOnClickListener { onClick() }
    }

    fun action(title: String, enabled: Boolean, primary: Boolean = false, click: () -> Unit) =
        label(title, 38, if (primary) 0xFF213B35.toInt() else IVORY, Gravity.CENTER).apply {
            border(if (primary) R.drawable.jade_primary else R.drawable.jade_button)
            minimumHeight = target(114)
            setPadding(u(14), u(12), u(14), u(12))
            interactive(enabled, click)
        }

    fun LinearLayout.heading(title: String, count: String) {
        put(row(76).apply {
            setPadding(u(18), 0, u(12), 0)
            share(label(title, 40))
            put(label(count, 31, MUTED), WRAP_CONTENT)
        })
        rule()
    }

    fun LinearLayout.entry(selected: Boolean, badge: View, title: String, detail: String, click: () -> Unit) {
        val item = row().apply {
            minimumHeight = target(116)
            isSelected = selected
            if (selected) border(R.drawable.jade_selection)
            setPadding(u(28), u(10), u(if (selected) 78 else 28), u(10))
            put(badge, u(55), u(55))
            share(label(title, 37), start = 17)
            put(label(detail, 31, if (selected) GOLD else MUTED, Gravity.END, false), WRAP_CONTENT, start = 5)
            interactive(onClick = click)
        }
        put(item)
        if (!selected) rule(0xFF39554F.toInt())
    }

    fun banner(title: String, state: String?, backdrop: Int, portrait: String? = null,
               artWidth: Int = 524, details: LinearLayout.() -> Unit): View {
        val frame = FrameLayout(context)
        frame.addView(icon(backdrop), FrameLayout.LayoutParams(u(artWidth), u(276), Gravity.END))
        if (portrait != null) {
            val figure = npcImage(portrait)
            frame.addView(figure, FrameLayout.LayoutParams(u(202), u(233), Gravity.END).apply {
                marginEnd = u(68)
                topMargin = u(15)
            })
        }
        frame.addView(column().apply {
            setPadding(0, 0, u(300), u(12))
            put(row(132).apply {
                val name = label(title, if (title.length > 6) 51 else 66)
                name.maxWidth = u(if (state == null) 585 else 440)
                put(name, WRAP_CONTENT)
                if (state != null) put(stamp(state), WRAP_CONTENT, start = 30)
            })
            details()
        }, FrameLayout.LayoutParams(MATCH_PARENT, WRAP_CONTENT))
        return frame
    }
}

internal fun JadeLayout.gauge(color: Int, current: Int, limit: Int, gain: Int = 0): View = object : View(context) {
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG)

    override fun onDraw(canvas: Canvas) {
        val h = height.toFloat()
        val w = width.toFloat()
        val r = h * .35f
        fun fill(end: Float, tint: Int) {
            paint.color = tint
            canvas.drawRoundRect(0f, 0f, end, h, r, r, paint)
        }
        fill(w, 0xFF0D2222.toInt())
        if (limit <= 0) return
        val level = w * (current.toFloat() / limit).coerceIn(0f, 1f)
        val after = w * ((current.toFloat() + gain) / limit).coerceIn(0f, 1f)
        if (gain > 0) fill(after, 0xFFDFBA74.toInt())
        fill(level, color)
        if (gain > 0) {
            paint.color = IVORY
            paint.strokeWidth = h * .1f
            canvas.drawLine(level, 0f, level, h, paint)
            canvas.save()
            canvas.rotate(45f, after, h / 2)
            val side = h * .28f
            canvas.drawRect(after - side, h / 2 - side, after + side, h / 2 + side, paint)
            canvas.restore()
        }
    }
}

internal fun JadeLayout.vital(title: Int, symbol: Int, color: Int, value: Int, limit: Int): LinearLayout =
    column().apply {
        put(row().apply {
            contentDescription = str(title) + " " + str(R.string.meter_value, value, limit)
            symbol(symbol, color, 44)
            share(label(str(title), 36), start = 14)
            put(label(value.toString(), 43, color), WRAP_CONTENT)
            put(label("/  " + limit, 34, MUTED), WRAP_CONTENT, start = 15)
        })
        put(gauge(color, value, limit), height = u(14), top = 9)
    }
