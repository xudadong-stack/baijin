package com.baijin.game

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Matrix
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF
import com.baijin.game.core.content.SceneDefinition
import org.json.JSONArray
import org.json.JSONObject
import java.util.zip.GZIPInputStream
import kotlin.math.abs
import kotlin.math.ceil
import kotlin.math.floor

/** Color, projection and opaque foreground depths baked from the same orthographic camera. */
internal class BlenderTownArtwork private constructor(
    scene: SceneDefinition,
    private val image: Bitmap,
    private val depth: ByteArray,
    meta: JSONObject,
) {
    data class Point(val x: Float, val y: Float, val distance: Float)

    val tilePixels = meta.getInt("pixelsPerTile").toFloat()
    private val origin = meta.getJSONArray("origin").point()
    private val east = meta.getJSONArray("east").point()
    private val south = meta.getJSONArray("south").point()
    private val up = meta.getJSONArray("up").point()
    private val stride = meta.getInt("depthStride")
    private val depthScale = meta.getInt("depthScale")
    private val depthWidth = (image.width + stride - 1) / stride
    private val depthHeight = (image.height + stride - 1) / stride
    private val imageRect = RectF(0f, 0f, image.width.toFloat(), image.height.toFloat())
    private val corners = listOf(
        project(0f, 0f),
        project(scene.width.toFloat(), 0f),
        project(0f, scene.height.toFloat()),
        project(scene.width.toFloat(), scene.height.toFloat()),
    )
    private val left = corners.minOf(Point::x) - tilePixels
    private val right = corners.maxOf(Point::x) + tilePixels
    private val top = corners.minOf(Point::y) - 1.6f * tilePixels
    private val bottom = corners.maxOf(Point::y) + tilePixels
    private val bridges = scene.terrain.flatMapIndexed { y, line ->
        line.mapIndexedNotNull { x, kind ->
            if (kind in "hv") Bridge(x + .5f, y + .5f, kind == 'h') else null
        }
    }
    val waterMatrix = Matrix().apply {
        val water = project(0f, 0f, WATER_LEVEL)
        setValues(floatArrayOf(east.x, south.x, water.x, east.y, south.y, water.y, 0f, 0f, 1f))
    }

    private val foregroundClip = Path()

    init {
        check(image.width == meta.getInt("imageWidth") && image.height == meta.getInt("imageHeight"))
        check(depth.size == depthWidth * depthHeight * 2)
    }

    fun project(x: Float, y: Float, z: Float = 0f) = Point(
        origin.x + x * east.x + y * south.x + z * up.x,
        origin.y + x * east.y + y * south.y + z * up.y,
        origin.distance + x * east.distance + y * south.distance + z * up.distance,
    )

    fun feet(x: Float, y: Float): Point {
        val z = bridges.firstNotNullOfOrNull { bridge -> bridge.heightAt(x, y) } ?: .045f
        return project(x, y, z)
    }

    fun setStreetCamera(matrix: Matrix, point: Point, width: Int, height: Int, streetCell: Float): Float {
        val scale = streetCell / tilePixels
        val spanX = width / scale
        val spanY = height / scale
        matrix.setScale(scale, scale)
        matrix.preTranslate(
            -frameStart(point.x, spanX, left, right),
            -frameStart(point.y + .42f * tilePixels, spanY, top, bottom),
        )
        return scale
    }

    fun setRoomCamera(matrix: Matrix, width: Int, height: Int, topInset: Int): Float {
        val roomLeft = corners.minOf(Point::x) - .22f * tilePixels
        val roomRight = corners.maxOf(Point::x) + .22f * tilePixels
        val roomTop = corners.minOf(Point::y) - .76f * tilePixels
        val roomBottom = corners.maxOf(Point::y) + .27f * tilePixels
        val roomWidth = roomRight - roomLeft
        val roomHeight = roomBottom - roomTop
        val availableHeight = height - topInset
        val scale = minOf(width / roomWidth, availableHeight / roomHeight)
        matrix.setScale(scale, scale)
        matrix.preTranslate(-roomLeft, -roomTop)
        matrix.postTranslate((width - roomWidth * scale) * .5f,
            topInset + (availableHeight - roomHeight * scale) * .5f)
        return scale
    }

    fun draw(canvas: Canvas, paint: Paint) {
        canvas.drawBitmap(image, null, imageRect, paint)
    }

    fun waterRippleVisible(x: Float, y: Float): Boolean {
        val start = project(x - .13f, y - .13f, WATER_LEVEL)
        val end = project(x + .13f, y + .13f, WATER_LEVEL)
        val firstX = floor(start.x / stride).toInt().coerceIn(0, depthWidth)
        val endX = ceil(end.x / stride).toInt().coerceIn(firstX, depthWidth)
        val firstY = floor(start.y / stride).toInt().coerceIn(0, depthHeight)
        val endY = ceil(end.y / stride).toInt().coerceIn(firstY, depthHeight)
        val limit = ((end.distance - .024f) * depthScale).toInt()
        for (row in firstY until endY) {
            for (column in firstX until endX) {
                if (depthAt((row * depthWidth + column) * 2) in 1 until limit) return false
            }
        }
        return true
    }

    fun drawTraveller(canvas: Canvas, point: Point, spriteScale: Float, draw: () -> Unit) {
        // Size the mask in baked image coordinates, including the sprite's equipment and foot shadow.
        val reach = tilePixels * spriteScale
        val halfWidth = .52f * reach
        val firstX = floor((point.x - halfWidth) / stride).toInt().coerceIn(0, depthWidth)
        val firstY = floor((point.y - reach) / stride).toInt().coerceIn(0, depthHeight)
        val endX = ceil((point.x + halfWidth) / stride).toInt().coerceIn(firstX, depthWidth)
        val endY = ceil((point.y + .13f * reach) / stride).toInt().coerceIn(firstY, depthHeight)
        val closer = 1 until ((point.distance - .024f) * depthScale).toInt()
        foregroundClip.rewind()
        for (y in firstY until endY) {
            val top = (y * stride).toFloat()
            val offset = y * depthWidth * 2
            var x = firstX
            while (x < endX) {
                if (depthAt(offset + x * 2) !in closer) {
                    x++
                    continue
                }
                val start = x
                do {
                    x++
                } while (x < endX && depthAt(offset + x * 2) in closer)
                foregroundClip.addRect(
                    (start * stride).toFloat(), top, (x * stride).toFloat(), top + stride, Path.Direction.CW,
                )
            }
        }
        if (foregroundClip.isEmpty) {
            draw()
            return
        }
        val layer = canvas.save()
        canvas.clipOutPath(foregroundClip)
        draw()
        canvas.restoreToCount(layer)
    }

    private fun frameStart(focus: Float, span: Float, min: Float, max: Float): Float =
        if (span >= max - min) (max + min - span) / 2f else (focus - span / 2f).coerceIn(min, max - span)

    private fun depthAt(offset: Int): Int =
        (depth[offset].toInt() and 255) or ((depth[offset + 1].toInt() and 255) shl 8)

    private fun JSONArray.point() = Point(getDouble(0).toFloat(), getDouble(1).toFloat(), getDouble(2).toFloat())

    private data class Bridge(val x: Float, val y: Float, val horizontal: Boolean) {
        fun heightAt(px: Float, py: Float): Float? {
            val along = abs(if (horizontal) px - x else py - y)
            val across = abs(if (horizontal) py - y else px - x)
            if (along > .67f || across > .47f) return null
            val grade = along / .62f
            return .045f + .155f * (1f - grade * grade).coerceAtLeast(0f)
        }
    }

    companion object {
        private const val WATER_LEVEL = -.267f
        private val BAKED_SCENES = setOf(
            "town", "town_east", "player_home", "granny_home", "tofu_shop", "tailor_shop",
            "training_yard", "town_hall", "chief_home",
            "east_fields", "south_road", "quarry", "roadwork",
            "north_market", "west_orchard",
            "river_wharf", "bridge_pavilion", "old_kiln", "pine_slope", "herb_slope", "old_pass", "seal_gate",
            "wudang_sanqing",
        )

        fun streetCellSize(width: Int, height: Int, minCell: Float): Float =
            maxOf(minCell, width / 12.8f, height / 8.1f)

        fun load(context: Context, scene: SceneDefinition): BlenderTownArtwork? {
            if (scene.id !in BAKED_SCENES) return null
            val root = "town-art/" + scene.id
            val assets = context.assets
            val meta = assets.open("$root/projection.json").bufferedReader().use { JSONObject(it.readText()) }
            val color = assets.open("$root/color.webp").use { checkNotNull(BitmapFactory.decodeStream(it)) }
            val occlusion = assets.open("$root/occlusion.bin").use { GZIPInputStream(it).readBytes() }
            return BlenderTownArtwork(scene, color, occlusion, meta)
        }
    }
}
