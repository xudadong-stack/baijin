package com.baijin.game

import android.content.Context
import android.graphics.Canvas
import android.graphics.LinearGradient
import android.graphics.Shader
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF
import android.os.Bundle
import android.view.KeyEvent
import android.view.MotionEvent
import android.view.View
import android.view.accessibility.AccessibilityNodeInfo
import com.baijin.game.core.Direction
import kotlin.math.abs
import kotlin.math.hypot

internal class VirtualJoystickView(context: Context) : View(context) {
    var onDirectionChanged: (Direction?) -> Unit = {}
    var onStep: (Direction) -> Unit = {}
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val arrow = Path()
    private val circle = RectF()
    private var pointerId = MotionEvent.INVALID_POINTER_ID
    private var direction: Direction? = null
    private var thumbX = 0f
    private var thumbY = 0f
    private val radius get() = minOf(width, height) * 0.48f

    init {
        id = R.id.movement_joystick
        contentDescription = context.getString(R.string.movement_joystick)
        importantForAccessibility = IMPORTANT_FOR_ACCESSIBILITY_YES
        isFocusable = true
    }

    private var thumb: LinearGradient? = null

    override fun onSizeChanged(w: Int, h: Int, oldw: Int, oldh: Int) {
        val r = radius
        thumb = LinearGradient(0f, -.32f * r, 0f, .32f * r,
            intArrayOf(0xFF638A73.toInt(), 0xFF244D45.toInt(), 0xFF193731.toInt()), null, Shader.TileMode.CLAMP)
        arrow.rewind()
        arrow.moveTo(0f, -.88f * r)
        arrow.lineTo(.14f * r, -.68f * r)
        arrow.lineTo(0f, -.72f * r)
        arrow.lineTo(-.14f * r, -.68f * r)
        arrow.close()
    }

    private fun ring(canvas: Canvas, size: Float, color: Int, stroke: Float = 0f) {
        paint.style = if (stroke > 0f) Paint.Style.STROKE else Paint.Style.FILL
        paint.strokeWidth = radius * stroke
        paint.color = color
        canvas.drawCircle(0f, 0f, radius * size, paint)
    }

    override fun onDraw(canvas: Canvas) {
        val r = radius
        if (r <= 0f) return
        canvas.save()
        canvas.translate(width / 2f, height / 2f)
        ring(canvas, 1f, 0xB80A2221.toInt())
        ring(canvas, 1f, if (isFocused) IVORY else 0xD4D3BB82.toInt(), .018f)
        ring(canvas, .95f, 0x4DBCAB71, .012f)
        ring(canvas, .56f, 0xA90F2524.toInt())
        ring(canvas, .56f, 0x6F90AF94, .012f)
        circle.set(-r, -r, r, r)
        direction?.let {
            paint.style = Paint.Style.FILL
            paint.color = 0x44EDCC7E
            canvas.drawArc(circle, rotation(it) - 135f, 90f, true, paint)
            paint.style = Paint.Style.STROKE
            paint.strokeWidth = .04f * r
            paint.color = GOLD
            canvas.drawArc(circle, rotation(it) - 135f, 90f, false, paint)
        }
        paint.style = Paint.Style.FILL
        Direction.entries.forEach {
            canvas.save()
            canvas.rotate(rotation(it))
            paint.color = if (it == direction) GOLD else IVORY
            canvas.drawPath(arrow, paint)
            canvas.translate(.61f * r, .61f * r)
            canvas.rotate(45f)
            paint.color = GOLD
            canvas.drawRect(-.02f * r, -.02f * r, .02f * r, .02f * r, paint)
            canvas.restore()
        }
        canvas.translate(thumbX, thumbY)
        ring(canvas, .37f, 0x940A211F.toInt())
        paint.shader = thumb
        ring(canvas, .327f, IVORY)
        paint.shader = null
        ring(canvas, .327f, GOLD, .022f)
        ring(canvas, .277f, 0x6AD4D6A4, .012f)
        canvas.rotate(45f)
        canvas.drawRect(-.05f * r, -.05f * r, .05f * r, .05f * r, paint)
        canvas.restore()
    }

    override fun onTouchEvent(event: MotionEvent): Boolean {
        if (!isEnabled) return false
        when (event.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                val centerX = event.x - width / 2f
                val centerY = event.y - height / 2f
                if (hypot(centerX, centerY) > radius) return false
                pointerId = event.getPointerId(0)
                parent.requestDisallowInterceptTouchEvent(true)
                updateThumb(event.x, event.y)
            }
            MotionEvent.ACTION_MOVE -> {
                val index = event.findPointerIndex(pointerId)
                if (index >= 0) updateThumb(event.getX(index), event.getY(index))
            }
            MotionEvent.ACTION_POINTER_UP -> {
                if (event.getPointerId(event.actionIndex) == pointerId) release()
            }
            MotionEvent.ACTION_UP -> {
                release()
                performClick()
            }
            MotionEvent.ACTION_CANCEL -> release()
        }
        return true
    }

    override fun performClick(): Boolean {
        super.performClick()
        return true
    }

    override fun onKeyDown(keyCode: Int, event: KeyEvent): Boolean {
        val pressed = when (keyCode) {
            KeyEvent.KEYCODE_DPAD_UP -> Direction.NORTH
            KeyEvent.KEYCODE_DPAD_DOWN -> Direction.SOUTH
            KeyEvent.KEYCODE_DPAD_LEFT -> Direction.WEST
            KeyEvent.KEYCODE_DPAD_RIGHT -> Direction.EAST
            else -> return super.onKeyDown(keyCode, event)
        }
        if (isEnabled) onStep(pressed)
        return true
    }

    override fun onInitializeAccessibilityNodeInfo(info: AccessibilityNodeInfo) {
        super.onInitializeAccessibilityNodeInfo(info)
        if (isEnabled) {
            actions.forEach { (id, entry) ->
                info.addAction(AccessibilityNodeInfo.AccessibilityAction(id, context.getString(entry.second)))
            }
        }
    }

    override fun performAccessibilityAction(action: Int, arguments: Bundle?): Boolean {
        val step = actions[action]
        if (isEnabled && step != null) {
            onStep(step.first)
            return true
        }
        return super.performAccessibilityAction(action, arguments)
    }

    fun release() {
        pointerId = MotionEvent.INVALID_POINTER_ID
        thumbX = 0f
        thumbY = 0f
        setDirection(null)
        invalidate()
    }

    private fun updateThumb(x: Float, y: Float) {
        val dx = x - width / 2f
        val dy = y - height / 2f
        val r = radius
        val distance = hypot(dx, dy)
        if (distance < 0.23f * r) {
            thumbX = 0f
            thumbY = 0f
            setDirection(null)
        } else {
            val scale = minOf(distance, r * 0.43f) / distance
            thumbX = dx * scale
            thumbY = dy * scale
            val towardX = if (dx < 0f) Direction.WEST else Direction.EAST
            val towardY = if (dy < 0f) Direction.NORTH else Direction.SOUTH
            val step = when {
                abs(abs(dx) - abs(dy)) < r * 0.10f && direction in listOf(towardX, towardY) -> direction
                abs(dx) > abs(dy) -> towardX
                else -> towardY
            }
            setDirection(step)
        }
        invalidate()
    }

    private fun setDirection(next: Direction?) {
        if (direction == next) return
        direction = next
        onDirectionChanged(next)
    }

    private fun rotation(direction: Direction) = when (direction) {
        Direction.NORTH -> 0f
        Direction.EAST -> 90f
        Direction.SOUTH -> 180f
        Direction.WEST -> 270f
    }

    private companion object {
        val actions = mapOf(
            R.id.move_north to (Direction.NORTH to R.string.move_north),
            R.id.move_south to (Direction.SOUTH to R.string.move_south),
            R.id.move_west to (Direction.WEST to R.string.move_west),
            R.id.move_east to (Direction.EAST to R.string.move_east),
        )
    }
}
