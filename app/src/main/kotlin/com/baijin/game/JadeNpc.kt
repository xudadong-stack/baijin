package com.baijin.game

import android.content.Context
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Path
import android.graphics.Rect
import android.view.Gravity
import android.view.View
import android.view.ViewGroup.LayoutParams.MATCH_PARENT
import android.view.ViewGroup.LayoutParams.WRAP_CONTENT
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.ScrollView

/** The pointer stays at the map anchor while a long list scrolls past it. */
internal class NpcScroll(context: Context) : ScrollView(context) {
    private var side = 0
    private var tip = 0
    private val path = Path()
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG)

    fun pointAt(panel: Rect?, anchor: Rect?, inset: Int) {
        side = when {
            anchor == null || panel == null -> 0
            panel.left > anchor.right -> -1
            panel.right < anchor.left -> 1
            else -> 0
        }
        tip = if (side != 0 && anchor != null && panel != null) {
            (anchor.centerY() - panel.top).coerceIn(2 * inset, panel.height() - 2 * inset)
        } else 0
        setPadding(inset, 0, inset, 0)
        invalidate()
    }

    override fun dispatchDraw(canvas: Canvas) {
        super.dispatchDraw(canvas)
        if (side == 0) return
        val depth = paddingLeft.toFloat()
        val end = if (side == 1) width - 2f else 2f
        val base = end - depth * 1.4f * side
        val y = tip.toFloat() + scrollY
        path.rewind()
        path.moveTo(base, y - depth)
        path.lineTo(end, y)
        path.lineTo(base, y + depth)
        paint.color = 0xFF183332.toInt()
        paint.style = Paint.Style.FILL
        canvas.drawPath(path, paint)
        paint.style = Paint.Style.STROKE
        paint.color = GOLD
        paint.strokeWidth = depth / 10
        canvas.drawPath(path, paint)
    }
}

internal fun JadeLayout.floatingTitle(name: String, close: () -> Unit) = row().apply {
    border(R.drawable.jade_heading)
    put(label("◆", 20, GOLD), WRAP_CONTENT, start = 27)
    share(label(name, if (name.length > 5) 36 else 45), start = 16)
    put(closeButton(close), target(126), target(126))
}

internal fun JadeLayout.npcCard(id: String, name: String, detail: LinearLayout, conversation: Boolean,
                                close: () -> Unit): LinearLayout = row().apply {
    val size = if (conversation) 243 else 369
    val art = FrameLayout(context).apply {
        addView(icon(R.drawable.jade_mountains), MATCH_PARENT, MATCH_PARENT)
        val height = if (conversation) 242 else 461
        addView(npcImage(id), FrameLayout.LayoutParams(u(size - 22), u(height), Gravity.CENTER))
    }
    put(art, u(size), u(if (conversation) 259 else 590))
    val caption = row().apply {
        put(label(name, if (conversation) 44 else 60, if (conversation) GOLD else IVORY), WRAP_CONTENT)
        share(View(context).apply { setBackgroundColor(0x77C5A76B); minimumHeight = u(2) }, start = 28)
    }
    val text = column().apply {
        setPadding(u(26), 0, u(32), u(if (conversation) 9 else 21))
        caption.minimumHeight = if (conversation) u(74) else target(126)
        caption.setPadding(0, 0, target(126), 0)
        put(caption)
        if (conversation && detail.childCount > 0 && detail.getChildAt(0) is android.widget.TextView && !detail.getChildAt(0).isClickable) {
            detail.getChildAt(0).setPadding(0, 0, target(126), 0)
        }
        put(detail)
    }
    share(FrameLayout(context).apply {
        addView(text, MATCH_PARENT, WRAP_CONTENT)
        addView(closeButton(close), FrameLayout.LayoutParams(target(126), target(126), Gravity.END))
    })
}

internal fun JadeLayout.commonActions(locked: Boolean, talk: () -> Unit, look: () -> Unit, battle: () -> Unit) =
    row().apply {
        fun addChoice(title: Int, mark: Int, tint: Int, primary: Boolean, choose: () -> Unit) {
            val cell = column().apply {
                contentDescription = str(title)
                gravity = Gravity.CENTER
                border(if (primary) R.drawable.jade_primary else R.drawable.jade_button)
                minimumHeight = target(144)
                setPadding(0, u(17), 0, u(15))
                interactive(!locked, choose)
                symbol(mark, tint, 44)
                put(label(str(title), 35, tint, Gravity.CENTER).apply {
                    importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO
                }, top = 11)
            }
            share(cell, start = if (primary) 0 else 11)
        }
        addChoice(R.string.talk, R.drawable.jade_talk, 0xFF213B35.toInt(), true, talk)
        addChoice(R.string.npc_inspect, R.drawable.jade_look, IVORY, false, look)
        addChoice(R.string.npc_challenge, R.drawable.jade_challenge, CORAL, false, battle)
    }

internal fun JadeLayout.npcService(title: String, mark: Int, locked: Boolean, choose: () -> Unit) = row().apply {
    minimumHeight = target(126)
    setPadding(u(19), u(10), u(16), u(10))
    symbol(mark, GOLD, 41)
    share(label(title, 37), start = 32)
    symbol(R.drawable.jade_arrow, GOLD, 34)
    contentDescription = title
    interactive(!locked, choose)
}

/** A single NPC identity column for lessons and errands, independent of the scrolling text. */
internal fun JadeLayout.servicePortrait(exploration: com.baijin.game.core.Exploration, height: Int = 341) = column().apply {
    val npc = checkNotNull(exploration.dialogue).npc
    val place = exploration.locations.firstOrNull { it.id == npc.locationId }?.name ?: exploration.scene.name
    gravity = Gravity.CENTER
    put(FrameLayout(context).apply {
        addView(icon(R.drawable.jade_mountains), MATCH_PARENT, MATCH_PARENT)
        addView(npcImage(npc.id), FrameLayout.LayoutParams(u(327), u(height - 21), Gravity.CENTER))
    }, height = u(height))
    put(label(npc.name, if (npc.name.length > 5) 43 else 53, GOLD, Gravity.CENTER), top = 22)
    put(label(place, 34, MUTED, Gravity.CENTER), top = 11)
}
