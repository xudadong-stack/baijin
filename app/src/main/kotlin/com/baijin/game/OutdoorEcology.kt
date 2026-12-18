package com.baijin.game

import android.content.Context
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Rect
import android.graphics.RectF
import com.baijin.game.core.NpcMarker
import org.json.JSONObject
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.sin

/** Outdoor life rendered from the same Blender camera and scale as the surrounding map. */
internal class OutdoorEcology(context: Context) {
    private enum class Kind(
        val plant: Boolean = false, val aquatic: Boolean = false, val flight: Float = 0f,
        val wary: Boolean = false,
    ) {
        RABBIT(wary = true), SNOW_HARE(wary = true), SQUIRREL(wary = true),
        SPARROW(flight = .30f), GULL(flight = .60f), BUTTERFLY(flight = .24f),
        DRAGONFLY(flight = .20f), FROG(wary = true), FISH(aquatic = true), CRAB,
        FERN(plant = true), MUSHROOMS(plant = true), FLOWERS(plant = true),
        REEDS(plant = true), LILIES(plant = true, aquatic = true), SNOW_SCRUB(plant = true),
    }

    private data class Species(val kind: Kind, val row: Int, val frames: Int, val bounds: Rect)
    private data class Site(
        val species: Species, val x: Float, val y: Float, val z: Float,
        val endX: Float, val endY: Float, val endZ: Float, val seed: Int,
    ) {
        val length = hypot(endX - x, endY - y)
        val phase = seed * .189f
        val route = WildlifeRoute((seed % 5) / 4f)
    }

    // Ground y orders the sprite amongst the other characters even when its wings lift it off the ground.
    internal data class Pose(
        val x: Float, val y: Float, val ground: Float, val elevation: Float,
        val species: String, val frame: Int, val mirrored: Boolean,
    )

    private val path = "town-art/ecology"
    private val metadata = context.assets.open("$path/habitats.json").bufferedReader().use { JSONObject(it.readText()) }
    private val sheet = context.assets.open("$path/sprites.webp").use {
        checkNotNull(BitmapFactory.decodeStream(it))
    }
    private val size = metadata.getInt("frameSize")
    private val pixels = metadata.getInt("pixelsPerTile").toFloat()
    private val anchorX = metadata.getJSONArray("anchor").getInt(0)
    private val anchorY = metadata.getJSONArray("anchor").getInt(1)
    private val species = metadata.getJSONObject("species").let { definitions ->
        definitions.keys().asSequence().associateWith { name ->
            val data = definitions.getJSONObject(name)
            val bounds = data.getJSONArray("bounds")
            val kind = name.removeSuffix("_north").removeSuffix("_south")
            Species(Kind.valueOf(kind.uppercase()), data.getInt("row"), data.getInt("frames"),
                Rect(bounds.getInt(0), bounds.getInt(1), bounds.getInt(2), bounds.getInt(3)))
        }
    }
    private val scenes = metadata.getJSONObject("scenes")
    private var sceneId: String? = null
    private var sites = emptyList<Site>()
    private var lastMillis = 0L
    private var sceneSeconds = 0f

    private val paint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
    private val shade = Paint(Paint.ANTI_ALIAS_FLAG)
    private val source = Rect()
    private val destination = RectF()

    fun poses(scene: String, elapsed: Long, playerX: Float, playerY: Float, residents: List<NpcMarker>): List<Pose> {
        if (sceneId != scene) {
            sceneId = scene
            lastMillis = elapsed
            sceneSeconds = 0f
            val records = scenes.optJSONArray(scene)
            sites = List(records?.length() ?: 0) { index ->
                val item = checkNotNull(records).getJSONObject(index)
                fun coordinate(key: String) = item.getDouble(key).toFloat()
                Site(species.getValue(item.getString("species")), coordinate("x"), coordinate("y"), coordinate("z"),
                    coordinate("endX"), coordinate("endY"), coordinate("endZ"), item.getInt("seed"))
            }
        }
        val delta = (elapsed - lastMillis).coerceIn(0L, 150L) / 1000f
        lastMillis = elapsed
        sceneSeconds += delta
        return sites.mapNotNull { site ->
            val pose = pose(site, sceneSeconds, delta, playerX, playerY)
            // Temporary pursuit targets and other active residents can also occupy the wilderness.
            val occupied = residents.any {
                hypot(pose.x - it.tile.x - .5f, pose.y - it.tile.y - .5f) < .65f ||
                    hypot(pose.x - it.serviceTile.x - .5f, pose.y - it.serviceTile.y - .5f) < .65f
            }
            pose.takeUnless { occupied }
        }.sortedBy(Pose::y)
    }

    private fun pose(site: Site, seconds: Float, delta: Float, playerX: Float, playerY: Float): Pose {
        val kind = site.species.kind
        val cycle = seconds * 1.4f + site.phase
        var x = site.x
        var y = site.y
        var ground = site.z
        var lift = 0f
        var mirrored = site.seed % 2 == 0
        var frame = 0
        var spriteName = kind.name.lowercase()
        when {
            kind.plant -> {
                if (site.species.frames > 1) frame = if (sin(cycle * .65f) > 0f) 1 else 0
            }
            kind.flight > 0f -> {
                if (kind == Kind.SPARROW) {
                    val takeoff = sin(cycle * .48f).coerceAtLeast(0f)
                    lift = takeoff * kind.flight
                    x += .21f * takeoff * sin(cycle)
                    y += .14f * takeoff * cos(cycle)
                    frame = if (takeoff > .12f) (seconds * 7 + site.seed).toInt() % 3 else 0
                } else {
                    lift = kind.flight + .07f * sin(cycle * 1.3f)
                    x += .25f * cos(cycle)
                    y += .18f * sin(cycle)
                    frame = (seconds * 8 + site.seed).toInt() % 3
                }
                mirrored = sin(cycle) > 0f
            }
            else -> {
                if (site.length > 0f) {
                    site.route.advance(seconds, delta, site.phase,
                        hypot(playerX - site.x, playerY - site.y),
                        hypot(playerX - site.endX, playerY - site.endY), kind.wary, site.length)
                    val t = site.route.progress
                    x += (site.endX - site.x) * t
                    y += (site.endY - site.y) * t
                    ground += (site.endZ - site.z) * t
                    if (abs(site.endY - site.y) > abs(site.endX - site.x)) {
                        val south = (site.endY > site.y) == site.route.forward
                        spriteName += if (south) "_south" else "_north"
                        mirrored = false
                    } else if (abs(site.endX - site.x) > .01f) {
                        mirrored = (site.endX < site.x) == site.route.forward
                    }
                }
                if (site.route.moving || kind.aquatic)
                    frame = (seconds * (if (kind.wary) 5 else 4) + site.seed).toInt() % site.species.frames
            }
        }
        return Pose(x, y, ground, lift, spriteName, frame, mirrored)
    }

    @Suppress("DEPRECATION")
    fun draw(canvas: Canvas, artwork: BlenderTownArtwork, pose: Pose) {
        val sprite = species.getValue(pose.species)
        val ground = artwork.project(pose.x, pose.y, pose.ground + .012f)
        val at = artwork.project(pose.x, pose.y, pose.ground + pose.elevation + .012f)
        val ratio = artwork.tilePixels / pixels
        val bounds = sprite.bounds
        val left = if (pose.mirrored) anchorX - bounds.right else bounds.left - anchorX
        val right = if (pose.mirrored) anchorX - bounds.left else bounds.right - anchorX
        destination.set(at.x + left * ratio, at.y + (bounds.top - anchorY) * ratio,
            at.x + right * ratio, at.y + (bounds.bottom - anchorY) * ratio)
        if (canvas.quickReject(destination, Canvas.EdgeType.AA)) return

        val cell = artwork.tilePixels
        if (!sprite.kind.aquatic && !sprite.kind.plant) {
            // The small soft shadow remains on the surface as the animal hops or flies.
            val radius = cell * (if (sprite.kind.flight > 0f) .10f else .17f)
            val halfHeight = radius * .36f
            shade.color = if (sprite.kind.flight > 0f) 0x25414331 else 0x42414331
            artwork.drawOccluded(canvas, ground, ground.x - radius, ground.y - halfHeight,
                ground.x + radius, ground.y + halfHeight) {
                canvas.drawOval(ground.x - radius, ground.y - halfHeight,
                    ground.x + radius, ground.y + halfHeight, shade)
            }
        }
        val offsetX = pose.frame * size
        val offsetY = sprite.row * size
        source.set(bounds.left + offsetX, bounds.top + offsetY, bounds.right + offsetX, bounds.bottom + offsetY)
        paint.alpha = if (sprite.kind == Kind.FISH) 178 else 255
        artwork.drawOccluded(canvas, at, destination.left, destination.top, destination.right, destination.bottom) {
            if (pose.mirrored) {
                canvas.save()
                canvas.scale(-1f, 1f, destination.centerX(), destination.centerY())
                canvas.drawBitmap(sheet, source, destination, paint)
                canvas.restore()
            } else {
                canvas.drawBitmap(sheet, source, destination, paint)
            }
        }
    }
}
