package com.baijin.game

import com.baijin.game.core.ExplorationPosture

import android.animation.Animator
import android.animation.AnimatorListenerAdapter
import android.animation.ValueAnimator
import android.content.Context
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Matrix
import android.graphics.Paint
import android.graphics.Path
import android.graphics.PointF
import android.graphics.Rect
import android.graphics.RectF
import android.view.GestureDetector
import android.view.MotionEvent
import android.view.View
import android.view.animation.LinearInterpolator
import com.baijin.game.core.Direction
import com.baijin.game.core.EquipmentSlot
import com.baijin.game.core.FishingCatch
import com.baijin.game.core.Exploration
import com.baijin.game.core.GameState
import com.baijin.game.core.Gender
import com.baijin.game.core.NpcMarker
import com.baijin.game.core.QuestStage
import com.baijin.game.core.Tile
import com.baijin.game.core.content.SceneDefinition
import com.baijin.game.core.content.SceneryKind
import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.sin

internal class TownMapView(context: Context) : View(context) {
    var onNpcTap: (String) -> Unit = {}
    private val art by lazy { TownArtwork(context) }
    private val home by lazy { HomeArtwork(context) }
    private val life = TownLifeArtwork()
    private val ecology by lazy { OutdoorEcology(context) }
    private val fishingArtwork by lazy { FishingCastArtwork(context) }
    val traveler by lazy { TravellerArtwork(context) }
    private val landscape by lazy { checkNotNull(context.getDrawable(R.drawable.jade_landscape)) }
    private val npcArtwork by lazy { TownNpcArtwork(context) }
    private val walk = WalkCycle()
    private val bitmapPaint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
    private val ink = Paint(Paint.ANTI_ALIAS_FLAG)
    private val destination = RectF()
    private val camera = Matrix()
    var stickRight = 0
    private val closedExit = Path().apply {
        addRoundRect(-.25f, -.06f, .25f, .039f, .025f, .025f, Path.Direction.CW)
        addRoundRect(-.224f, -.145f, -.148f, .122f, .021f, .021f, Path.Direction.CW)
        addRoundRect(.148f, -.145f, .224f, .122f, .021f, .021f, Path.Direction.CW)
    }
    private var board: PaintedMap? = null
    private var player: Tile? = null
    private var npcMarkers = emptyList<NpcMarker>()
    private var npcSprites = emptyMap<String, TownArtwork.Sprite>()
    private var nearbyNpcIds = emptyList<String>()
    private var pressedNpcId: String? = null
    var topControlsBottom: Int = 0
        set(value) {
            if (field == value) return
            field = value
            invalidate()
        }
    private val npcTap = GestureDetector(context, object : GestureDetector.SimpleOnGestureListener() {
        override fun onDown(event: MotionEvent): Boolean {
            pressedNpcId = npcAt(event)
            return pressedNpcId != null
        }

        override fun onSingleTapUp(event: MotionEvent): Boolean =
            pressedNpcId != null && npcAt(event) == pressedNpcId
    })
    private var choreMarker: Pair<Tile, String>? = null
    private var litterTile: Tile? = null
    private var markProp = false
    private val litter by lazy { BitmapFactory.decodeResource(resources, R.drawable.town_sweep_litter) }
    private var facing = Direction.SOUTH
    private var gender = Gender.MALE
    private var posture = ExplorationPosture.STANDING
    private var equipped = emptyMap<EquipmentSlot, String>()
    private var playerX = 0f
    private var playerY = 0f
    private var lift = 0f
    private var animator: ValueAnimator? = null
    val isWalking: Boolean get() = animator?.isRunning == true
    private data class FishingView(val target: Tile, val direction: Direction, val catch: FishingCatch,
                                   val frame: FishingMotion.Frame)
    private var fishingView: FishingView? = null
    private var fishingAnimator: ValueAnimator? = null
    private var ambience: ValueAnimator? = null
    private var ambientPhase = 0f
    private var ambientMillis = 0L
    private var visibleToUser = false

    init { importantForAccessibility = IMPORTANT_FOR_ACCESSIBILITY_YES }

    override fun onTouchEvent(event: MotionEvent): Boolean {
        if (fishingView != null) return true
        val handled = npcTap.onTouchEvent(event)
        if (event.actionMasked == MotionEvent.ACTION_UP || event.actionMasked == MotionEvent.ACTION_CANCEL) {
            if (handled && event.actionMasked == MotionEvent.ACTION_UP) performClick()
            pressedNpcId = null
        }
        return handled
    }

    override fun performClick(): Boolean {
        if (fishingView != null) return false
        val npcId = pressedNpcId ?: nearbyNpcIds.firstOrNull() ?: return super.performClick()
        super.performClick()
        onNpcTap(npcId)
        return true
    }

    private fun npcAt(event: MotionEvent): String? = nearbyNpcIds.firstOrNull { id ->
        val bounds = npcAnchor(id)?.bounds ?: return@firstOrNull false
        // Include the foot marker just below the portrait.
        bounds.bottom += context.dp(4)
        bounds.contains(event.rawX.toInt(), event.rawY.toInt())
    }

    data class NpcAnchor(val bounds: Rect, val playerX: Float)

    fun finishStep() {
        if (isWalking) player?.let { positionPlayer(it) }
    }

    fun startFishing(target: Tile, catch: FishingCatch, stage: (FishingMotion.Phase) -> Unit,
                     finished: () -> Unit): Boolean {
        if (board?.blender == null || !isAttachedToWindow || !ValueAnimator.areAnimatorsEnabled()) return false
        val from = player ?: return false
        val direction = Direction.entries.firstOrNull { from.step(it) == target } ?: return false
        cancelFishing()
        finishStep()
        val first = FishingMotion.frame(0f, catch)
        fishingView = FishingView(target, direction, catch, first)
        stage(first.phase)
        val animation = ValueAnimator.ofFloat(0f, 1f).apply {
            duration = FishingMotion.DURATION_MILLIS
            interpolator = LinearInterpolator()
            addUpdateListener { timer ->
                val current = fishingView ?: return@addUpdateListener
                val next = FishingMotion.frame(timer.animatedValue as Float, catch)
                fishingView = current.copy(frame = next)
                if (current.frame.phase != next.phase) stage(next.phase)
                invalidate()
            }
            addListener(object : AnimatorListenerAdapter() {
                override fun onAnimationEnd(animation: Animator) {
                    if (fishingAnimator !== animation) return
                    fishingAnimator = null
                    fishingView = null
                    invalidate()
                    finished()
                }
            })
        }
        fishingAnimator = animation
        animation.start()
        return true
    }

    fun pauseFishing() { fishingAnimator?.pause() }

    fun resumeFishing() { if (visibleToUser) fishingAnimator?.resume() }

    fun cancelFishing() {
        val active = fishingAnimator
        fishingAnimator = null
        fishingView = null
        active?.cancel()
        invalidate()
    }

    fun npcAnchor(npcId: String): NpcAnchor? {
        val map = board ?: return null
        val marker = npcMarkers.firstOrNull { it.id == npcId } ?: return null
        if (width == 0 || height == 0) return null
        val figure = npcSprites[npcId]
        val centerX = figure?.centerX ?: marker.tile.x + .5f
        val feetY = figure?.feetY ?: marker.tile.y + .6f
        val spriteWidth = figure?.width ?: .6f
        val spriteHeight = figure?.height ?: .8f
        val scale = configureCamera(map)
        val artwork = map.blender
        val bounds = if (artwork == null) {
            RectF(centerX - spriteWidth / 2, feetY - spriteHeight, centerX + spriteWidth / 2, feetY)
        } else {
            val foot = artwork.feet(centerX, feetY)
            val cell = artwork.tilePixels * blenderCharacterScale(artwork, map.scene.indoors, scale)
            val halfWidth = spriteWidth * cell / 2
            RectF(foot.x - halfWidth, foot.y - spriteHeight * cell * DEPTH, foot.x + halfWidth, foot.y)
        }
        camera.mapRect(bounds)
        val playerPosition = floatArrayOf(artwork?.feet(playerX, playerY - .19f)?.x ?: playerX, 0f)
        camera.mapPoints(playerPosition)
        val origin = IntArray(2).also(::getLocationOnScreen)
        bounds.offset(origin[0].toFloat(), origin[1].toFloat())
        return NpcAnchor(Rect().also(bounds::roundOut), playerPosition[0] + origin[0])
    }

    fun show(state: GameState, exploration: Exploration, nextPosture: ExplorationPosture, working: Direction? = null) {
        val direction = working ?: state.facing
        val next = state.position.tile
        val previous = player
        val previousArtwork = board?.blender
        val changedScene = board?.scene !== exploration.scene
        nearbyNpcIds = exploration.npcMarkers.filter { next.isAdjacentTo(it.tile) }
            .map { it.id }.sortedByDescending { it == exploration.dialogue?.npc?.id }
        isClickable = nearbyNpcIds.isNotEmpty()
        if (changedScene || npcMarkers != exploration.npcMarkers) {
            npcMarkers = exploration.npcMarkers
            npcSprites = npcArtwork.residents(npcMarkers, DEPTH)
            board = paintMap(exploration.scene, npcSprites.values.toList())
            invalidate()
        }
        val chore = exploration.quests.firstNotNullOfOrNull { quest ->
            val objective = quest.objective
            if (quest.round?.stage != QuestStage.IN_PROGRESS || objective?.locationId == null) return@firstNotNullOfOrNull null
            val site = exploration.locations.firstOrNull { it.id == objective.locationId } ?: return@firstNotNullOfOrNull null
            when {
                objective.housework != null -> site.objectTile?.let { it to objective.actionLabel }
                !quest.canCompleteHere -> site.tile to objective.actionLabel
                else -> null
            }
        }
        litterTile = chore?.first?.takeIf { tile ->
            exploration.scene.scenery.any { it.kind == SceneryKind.SWEEPING && tile in it.footprint }
        }
        markProp = chore != null && exploration.locations.any { it.objectTile == chore.first }
        val marker = chore.takeIf { working == null }
        if (choreMarker != marker) {
            choreMarker = marker
            invalidate()
        }
        updateAmbience()
        if (equipped != state.equipped) {
            equipped = state.equipped
            invalidate()
        }
        if (!changedScene && previous == next && facing == direction &&
            gender == state.character.gender && posture == nextPosture
        ) return

        facing = direction
        gender = state.character.gender
        posture = nextPosture
        player = next
        val location = context.getString(
            R.string.map_position, exploration.scene.name, exploration.locationName, next.x, next.y,
        )
        contentDescription = if (posture == ExplorationPosture.CROSS_LEGGED) {
            context.getString(R.string.map_cross_legged, location)
        } else location
        val distance = when {
            previous == null -> 0
            !changedScene -> if (previous.isAdjacentTo(next)) 1 else 0
            previousArtwork == null -> 0
            else -> {
                val offset = board?.blender?.crossingOffset(previousArtwork, previous, next)
                if (offset != null) {
                    playerX += offset.x
                    playerY += offset.y
                    abs(next.x - previous.x - offset.x) + abs(next.y - previous.y - offset.y)
                } else 0
            }
        }
        val animate = isAttachedToWindow && ValueAnimator.areAnimatorsEnabled()
        positionPlayer(next, if (animate) distance else 0)
    }

    override fun onDetachedFromWindow() {
        cancelFishing()
        ambience?.cancel()
        ambience = null
        animator?.cancel()
        animator = null
        player?.let { positionPlayer(it) }
        super.onDetachedFromWindow()
    }

    override fun onVisibilityAggregated(isVisible: Boolean) {
        super.onVisibilityAggregated(isVisible)
        visibleToUser = isVisible
        if (!isVisible) {
            animator?.cancel()
            animator = null
            player?.let { positionPlayer(it) }
            pauseFishing()
        } else {
            resumeFishing()
        }
        updateAmbience()
    }

    private fun updateAmbience() {
        val animate = visibleToUser && isAttachedToWindow && board?.scene?.indoors == false &&
            ValueAnimator.areAnimatorsEnabled()
        if (!animate) {
            ambience?.cancel()
            ambience = null
            return
        }
        if (ambience != null) return
        ambience = ValueAnimator.ofFloat(0f, 1f).apply {
            var previousFrame = -50L
            duration = 6_000
            repeatCount = ValueAnimator.INFINITE
            interpolator = LinearInterpolator()
            addUpdateListener {
                if (it.currentPlayTime - previousFrame >= 50L) {
                    ambientPhase = it.animatedValue as Float
                    ambientMillis += (it.currentPlayTime - previousFrame).coerceAtMost(150L)
                    previousFrame = it.currentPlayTime
                    invalidate()
                }
            }
            start()
        }
    }

    private fun configureCamera(map: PaintedMap): Float {
        val scene = map.scene
        val indoors = scene.indoors
        val topInset = if (indoors) maxOf(context.dp(48), topControlsBottom).coerceAtMost(height / 4) else 0
        map.blender?.let { artwork ->
            if (indoors) return artwork.setRoomCamera(camera, width, height, topInset, stickRight)
            val controlsInset = (topControlsBottom + context.dp(20)).coerceAtMost(height / 2)
            // Track the ground plane. Only the sprite follows the elevation of a bridge.
            return artwork.setStreetCamera(camera, artwork.project(playerX, playerY - .19f, .045f),
                width, height, streetCell(), controlsInset)
        }
        val mapHeight = height - topInset
        val cell = if (indoors) {
            minOf(width / (scene.width + 3f), mapHeight / ((scene.height + 1.10f) * DEPTH))
        } else {
            maxOf(context.dp(56).toFloat(), width / (scene.width + 2f), height / (scene.height * DEPTH + 2f))
        }
        val row = cell * DEPTH
        val left = cameraOrigin(playerX, width / cell, scene.width)
        val top = cameraOrigin(playerY, mapHeight / row, scene.height) - topInset / row
        camera.setScale(cell, row)
        camera.preTranslate(-left, -top)
        return cell
    }

    override fun onDraw(canvas: Canvas) {
        val map = board ?: return
        val scale = configureCamera(map)
        map.blender?.let {
            drawBlender(canvas, map, it, scale)
            return
        }
        val scene = map.scene
        val indoors = scene.indoors
        val playerScale = if (scene.id == HomeArtwork.SCENE_ID) 1.45f else 1f
        val cell = scale
        val row = cell * DEPTH
        canvas.save()
        canvas.concat(camera)

        if (indoors) {
            home.drawRoom(canvas, scene)
        } else {
            canvas.drawPaint(art.yard)
            map.groundCover.forEach { drawSprite(canvas, it) }
            canvas.drawPath(map.paved, art.stone)
            drawWater(canvas, scene, map.water)
            life.water(canvas, scene, ambientPhase)
        }
        scene.exits.forEach { exit ->
            if (indoors || exit.destinationExitId != null) return@forEach
            canvas.save()
            canvas.translate(exit.tile.x + 0.5f, exit.tile.y + 0.5f)
            canvas.rotate(when (exit.direction) {
                Direction.NORTH -> 0f
                Direction.EAST -> 90f
                Direction.SOUTH -> 180f
                Direction.WEST -> 270f
            })
            canvas.translate(0f, -.23f)
            ink.color = CLOSED_EXIT_INK
            canvas.drawPath(closedExit, ink)
            canvas.restore()
        }

        var playerDrawn = false
        map.scenery.forEach { sprite ->
            if (!playerDrawn && playerY <= sprite.depth) {
                drawPlayer(canvas, indoors, playerScale)
                playerDrawn = true
            }
            if (sprite.shadow) {
                ink.color = if (indoors) 0x444A472F else SCENERY_SHADOW
                canvas.drawOval(
                    sprite.centerX - .32f * sprite.width, sprite.feetY - .08f,
                    sprite.centerX + .38f * sprite.width, sprite.feetY + .07f, ink,
                )
            }
            drawSprite(canvas, sprite)
        }
        if (!playerDrawn) drawPlayer(canvas, indoors, playerScale)
        choreMarker?.let { (tile, label) ->
            drawLabel(canvas, tile.x + .5f, tile.y + .9f, label, cell, row)
        }
        canvas.restore()
    }

    private fun drawBlender(canvas: Canvas, map: PaintedMap, artwork: BlenderTownArtwork, screenScale: Float) {
        val indoors = map.scene.indoors
        val feetY = playerY - .19f
        val player = artwork.feet(playerX, feetY)
        val cell = artwork.tilePixels
        canvas.save()
        if (indoors) {
            val backdrop = landscape
            backdrop.setBounds(0, 0, width, height)
            backdrop.draw(canvas)
        }
        canvas.concat(camera)
        // Indoor maps fit the room. Characters keep their street height at the same screen size.
        val characterScale = blenderCharacterScale(artwork, indoors, screenScale)
        artwork.draw(canvas, bitmapPaint)
        litterTile?.let { tile ->
            val at = artwork.project(tile.x + .5f, tile.y + .5f)
            val radius = artwork.tilePixels * .625f
            destination.set(at.x - radius, at.y - radius, at.x + radius, at.y + radius)
            canvas.drawBitmap(litter, null, destination, bitmapPaint)
        }
        if (!indoors) {
            canvas.save()
            canvas.concat(artwork.waterMatrix)
            life.water(canvas, map.scene, ambientPhase, artwork::waterRippleVisible)
            canvas.restore()
        }

        val wildlife = if (indoors) emptyList() else
            ecology.poses(map.scene.id, ambientMillis, playerX, feetY, npcMarkers)
        var nextWildlife = 0
        fun drawWildlifeBefore(y: Float) {
            while (nextWildlife < wildlife.size && wildlife[nextWildlife].y < y) {
                ecology.draw(canvas, artwork, wildlife[nextWildlife++])
            }
        }
        map.scenery.forEach { sprite ->
            if (sprite.feetY < feetY) {
                drawWildlifeBefore(sprite.feetY)
                drawBlenderDetail(canvas, artwork, sprite, characterScale)
            }
        }
        drawWildlifeBefore(feetY)

        map.scene.exits.forEach { exit ->
            if (exit.destinationExitId != null) return@forEach
            val step = exit.direction
            val tile = exit.tile
            val doorway = !indoors && exit.onEntry && tile.x in 1 until map.scene.width - 1 &&
                tile.y in 1 until map.scene.height - 1
            val setback = if (doorway) .52f else 0f
            val x = tile.x + .5f - step.dx * setback
            val y = tile.y + .5f - step.dy * setback
            val at = artwork.feet(x, y)
            val toward = artwork.project(x + step.dx, y + step.dy)
            val angle = Math.toDegrees(atan2(
                (toward.y - at.y).toDouble(), (toward.x - at.x).toDouble(),
            )).toFloat() + 90f
            canvas.save()
            canvas.translate(at.x, at.y)
            canvas.scale(cell, cell)
            canvas.rotate(angle)
            ink.color = CLOSED_EXIT_INK
            canvas.drawPath(closedExit, ink)
            canvas.restore()
        }

        val playerScale = characterScale * BLENDER_PLAYER_SCALE
        val cast = fishingView
        if (cast != null) {
            val offset = traveler.fishingGrip(gender, cast.direction, cast.frame.bodyFrame,
                PLAYER_HEIGHT * playerScale * cell)
            val lean = Math.toRadians(cast.frame.lean.toDouble()).toFloat()
            val grip = PointF(player.x + offset.x * cos(lean) - offset.y * sin(lean),
                player.y + offset.x * sin(lean) + offset.y * cos(lean))
            val water = artwork.waterPoint(cast.target.x + .5f + .18f * cast.direction.dy + .16f * cast.direction.dx,
                cast.target.y + .5f - .18f * cast.direction.dx + .16f * cast.direction.dy)
            fishingArtwork.draw(canvas, artwork, player, grip, water, cast.frame, cast.catch)
        }
        artwork.drawTraveller(canvas, player, playerScale) {
            canvas.save()
            canvas.translate(player.x, player.y)
            if (cast != null) canvas.rotate(cast.frame.lean)
            canvas.scale(cell, cell * DEPTH)
            drawPlayer(canvas, indoors, playerScale, x = 0f, y = 0f, cast = cast)
            canvas.restore()
        }
        map.scenery.forEach { sprite ->
            if (sprite.feetY >= feetY) {
                drawWildlifeBefore(sprite.feetY)
                drawBlenderDetail(canvas, artwork, sprite, characterScale)
            }
        }
        drawWildlifeBefore(Float.POSITIVE_INFINITY)

        choreMarker?.let { (tile, label) ->
            val offset = when {
                !markProp -> .63f
                this.player?.let { it.x == tile.x && it.y == tile.y - 1 } == true -> 1.27f
                else -> -.23f
            }
            val at = artwork.feet(tile.x + .5f, tile.y + offset)
            drawLabel(canvas, at.x, at.y, label, screenScale, screenScale)
        }
        canvas.restore()
    }

    private fun streetCell(): Float = BlenderTownArtwork.streetCellSize(width, height, context.dp(56).toFloat())

    private fun blenderCharacterScale(artwork: BlenderTownArtwork, indoors: Boolean, screenScale: Float): Float =
        if (indoors) streetCell() / (artwork.tilePixels * screenScale) else 1f

    private fun drawBlenderDetail(
        canvas: Canvas, artwork: BlenderTownArtwork, sprite: TownArtwork.Sprite, characterScale: Float,
    ) {
        if (sprite.character) {
            val foot = artwork.feet(sprite.centerX, sprite.feetY)
            val cell = artwork.tilePixels * characterScale
            artwork.drawTraveller(canvas, foot, characterScale) {
                ink.color = SCENERY_SHADOW
                canvas.drawOval(
                    foot.x - sprite.width * cell * .36f, foot.y - cell * .045f,
                    foot.x + sprite.width * cell * .36f, foot.y + cell * .045f, ink,
                )
                canvas.save()
                canvas.translate(foot.x, foot.y)
                canvas.scale(cell, cell * DEPTH)
                canvas.translate(-sprite.centerX, -sprite.feetY)
                drawSprite(canvas, sprite)
                canvas.restore()
            }
            return
        }
        val position = artwork.project(sprite.centerX, sprite.feetY, .03f)
        val cell = artwork.tilePixels
        canvas.save()
        canvas.translate(position.x, position.y)
        canvas.scale(cell, cell * DEPTH)
        canvas.translate(-sprite.centerX, -sprite.feetY)
        drawSprite(canvas, sprite)
        canvas.restore()
    }

    private fun positionPlayer(tile: Tile, steps: Int = 0) {
        animator?.cancel()
        val endX = tile.x + 0.5f
        val endY = tile.y + 0.69f
        if (steps == 0) {
            walk.rest()
            playerX = endX
            playerY = endY
            lift = 0f
            invalidate()
            return
        }
        val startX = playerX
        val startY = playerY
        walk.begin(steps)
        animator = ValueAnimator.ofFloat(0f, 1f).apply {
            duration = walk.durationMs
            interpolator = LinearInterpolator()
            addUpdateListener { value ->
                val fraction = walk.advance(value.animatedValue as Float)
                playerX = startX + (endX - startX) * fraction
                playerY = startY + (endY - startY) * fraction
                lift = (sin(walk.phase * Math.PI) * 0.018).toFloat()
                invalidate()
            }
            start()
        }
    }

    private fun paintMap(scene: SceneDefinition, residents: List<TownArtwork.Sprite>): PaintedMap {
        fun withResidents(scenery: List<TownArtwork.Sprite>) = (
            scenery.filterNot { it.detail == SceneryKind.GRANNY && "sample_granny" in npcSprites } + residents
        ).sortedBy(TownArtwork.Sprite::depth)
        BlenderTownArtwork.load(context, scene, board?.blender)?.let { artwork ->
            return PaintedMap(scene, Path(), Path(), emptyList(), withResidents(art.ambientScenery(scene)), artwork)
        }
        val paved = Path()
        if (!scene.indoors) scene.terrain.forEachIndexed { y, row -> row.forEachIndexed { x, tile ->
            if (tile == 'r') {
                if (scene.id == "town_east" || (scene.id == "town" && x == 5 && y == 8)) {
                    addStreetPaving(paved, scene, x, y)
                } else {
                    paved.addRect(x - .01f, y - .01f, x + 1.01f, y + 1.01f, Path.Direction.CW)
                }
            }
        } }
        return PaintedMap(scene, paved, waterPath(scene), art.groundCover(scene), withResidents(art.scenery(scene)))
    }

    private fun addStreetPaving(paved: Path, scene: SceneDefinition, x: Int, y: Int) {
        fun roadAt(column: Int, row: Int) = (scene.terrain.getOrNull(row)?.getOrNull(column) ?: '.') in "rhv"

        val centerX = x + .5f
        val centerY = y + .5f
        val left = x + .10f
        val right = x + .90f
        val top = y + .14f
        val bottom = y + .86f
        val clockwise = Path.Direction.CW
        paved.addOval(left, top, right, bottom, clockwise)
        if (x == 0 || roadAt(x - 1, y)) paved.addRect(x - .01f, top, centerX, bottom, clockwise)
        val east = roadAt(x + 1, y)
        val south = roadAt(x, y + 1)
        if (east) paved.addRect(centerX, top, x + 1.01f, bottom, clockwise)
        if (roadAt(x, y - 1)) paved.addRect(left, y - .01f, right, centerY, clockwise)
        if (south) paved.addRect(left, centerY, right, y + 1.01f, clockwise)
        if (east && south && roadAt(x + 1, y + 1)) {
            paved.addRect(centerX, centerY, centerX + 1f, centerY + 1f, clockwise)
        }
    }

    private fun waterPath(scene: SceneDefinition): Path {
        fun wet(x: Int, y: Int) = scene.terrain.getOrNull(y)?.getOrNull(x) in listOf('w', 'h', 'v')
        val channel = Path()
        val offsets = listOf(-1 to 0, 1 to 0, 0 to -1, 0 to 1)
        scene.terrain.forEachIndexed { y, row -> row.forEachIndexed cells@ { x, tile ->
            if (!wet(x, y)) return@cells
            val neighbours = offsets.filter { (dx, dy) ->
                wet(x + dx, y + dy) || !scene.contains(Tile(x + dx, y + dy))
            }
            fun reach(offset: Pair<Int, Int>) =
                if (scene.contains(Tile(x + offset.first, y + offset.second))) .51f else 3f
            val cx = x + .5f; val cy = y + .5f
            if (neighbours.size == 2) {
                val (a, b) = neighbours
                channel.moveTo(cx + a.first * reach(a), cy + a.second * reach(a))
                channel.quadTo(cx, cy, cx + b.first * reach(b), cy + b.second * reach(b))
            } else if (neighbours.isEmpty()) {
                channel.addCircle(cx, cy, .16f, Path.Direction.CW)
            } else neighbours.forEach { (dx, dy) ->
                val distance = reach(dx to dy)
                channel.moveTo(cx, cy); channel.lineTo(cx + dx * distance, cy + dy * distance)
            }
        } }
        return channel
    }

    private fun drawWater(canvas: Canvas, scene: SceneDefinition, channel: Path) {
        ink.style = Paint.Style.STROKE
        ink.strokeJoin = Paint.Join.ROUND
        ink.strokeCap = Paint.Cap.ROUND
        ink.color = 0xFF9B9B78.toInt(); ink.strokeWidth = .66f
        canvas.drawPath(channel, ink)
        ink.color = 0xFF6C8580.toInt(); ink.strokeWidth = .48f
        canvas.drawPath(channel, ink)
        ink.color = 0xFFA6C1B7.toInt(); ink.strokeWidth = .39f
        canvas.drawPath(channel, ink)
        ink.style = Paint.Style.FILL
        scene.terrain.forEachIndexed { y, row -> row.forEachIndexed bridge@ { x, tile ->
            if (tile == 'h' || tile == 'v') {
                if (scene.id == "town" && x == 7 && y == 6) {
                    drawHomeBridge(canvas, x, y)
                    return@bridge
                }
                val horizontal = tile == 'h'
                val left = x + if (horizontal) -.08f else .14f
                val top = y + if (horizontal) .14f else -.08f
                val right = x + if (horizontal) 1.08f else .86f
                val bottom = y + if (horizontal) .86f else 1.08f
                canvas.drawRect(left, top, right, bottom, art.stone)
                ink.style = Paint.Style.STROKE; ink.strokeWidth = .055f; ink.color = 0xFF776F5C.toInt()
                if (horizontal) {
                    canvas.drawLine(left, top, right, top, ink); canvas.drawLine(left, bottom, right, bottom, ink)
                } else {
                    canvas.drawLine(left, top, left, bottom, ink); canvas.drawLine(right, top, right, bottom, ink)
                }
                ink.style = Paint.Style.FILL
            }
        } }
    }

    private fun drawHomeBridge(canvas: Canvas, x: Int, y: Int) {
        val left = x + .11f
        val right = x + .89f
        val top = y - .17f
        val bottom = y + 1.17f
        ink.color = 0x40574C39
        canvas.drawRect(left - .035f, top, right + .035f, bottom + .08f, ink)
        canvas.drawRect(left, top, right, bottom, art.stone)
        ink.color = 0xFF867760.toInt()
        canvas.drawRect(left, top, right, top + .065f, ink)
        canvas.drawRect(left, bottom - .065f, right, bottom, ink)
        ink.color = 0xFF67513B.toInt()
        canvas.drawRoundRect(left - .029f, top + .07f, left + .029f, bottom - .07f, .022f, .022f, ink)
        canvas.drawRoundRect(right - .029f, top + .07f, right + .029f, bottom - .07f, .022f, .022f, ink)
        for (bank in listOf(top + .11f, bottom - .11f)) {
            for (rail in listOf(left, right)) {
                ink.color = 0xFF5B4A37.toInt()
                canvas.drawRoundRect(rail - .06f, bank - .08f, rail + .06f, bank + .048f, .02f, .02f, ink)
                ink.color = 0xFFC1A77F.toInt()
                canvas.drawRoundRect(rail - .055f, bank - .08f, rail + .055f, bank - .034f, .016f, .016f, ink)
            }
        }
    }

    private fun drawPlayer(canvas: Canvas, indoors: Boolean, scale: Float, x: Float = playerX, y: Float = playerY,
                           cast: FishingView? = null) {
        val footprint = if (posture == ExplorationPosture.CROSS_LEGGED) 1.55f * scale else scale
        ink.color = PLAYER_SHADOW
        canvas.drawOval(x - 0.18f * footprint, y - 0.058f * footprint,
            x + 0.18f * footprint, y + 0.065f * footprint, ink)
        ink.color = if (indoors) HOME_PLAYER_OUTLINE else PLAYER_OUTLINE
        ink.style = Paint.Style.STROKE
        ink.strokeWidth = (if (indoors) 0.014f else 0.027f) * scale
        canvas.drawOval(x - 0.19f * footprint, y - 0.063f * footprint,
            x + 0.19f * footprint, y + 0.071f * footprint, ink)
        ink.style = Paint.Style.FILL
        traveler.draw(canvas, gender, cast?.direction ?: facing, cast?.frame?.bodyFrame ?: walk.frame,
            x, y - lift, PLAYER_HEIGHT * scale, DEPTH, bitmapPaint, equipped, posture)
    }

    private fun drawSprite(canvas: Canvas, sprite: TownArtwork.Sprite) {
        if (sprite.character) {
            ink.color = 0xFF43695C.toInt()
            canvas.drawOval(sprite.centerX - .15f, sprite.feetY - .05f / DEPTH,
                sprite.centerX + .15f, sprite.feetY + .05f / DEPTH, ink)
        }
        val width = sprite.width
        val height = sprite.height ?: sprite.image?.let { width * it.height / it.width / DEPTH } ?: 1f
        destination.set(sprite.centerX - width / 2f, sprite.feetY - height, sprite.centerX + width / 2f, sprite.feetY)
        val posed = life.pose(canvas, sprite, ambientPhase)
        sprite.image?.let { canvas.drawBitmap(it, null, destination, bitmapPaint) }
        life.draw(canvas, sprite, height, ambientPhase)
        if (posed) canvas.restore()
    }

    private fun drawLabel(canvas: Canvas, x: Float, y: Float, label: String, cell: Float, row: Float) {
        canvas.save()
        canvas.translate(x, y)
        canvas.scale(1f / cell, 1f / row)
        ink.textAlign = Paint.Align.CENTER
        ink.textSize = context.dp(12).toFloat()
        val pad = context.dp(4).toFloat()
        val half = ink.measureText(label) / 2 + 1.6f * pad
        val top = ink.ascent() - pad
        val bottom = ink.descent() + pad
        ink.color = 0xE5132C2A.toInt()
        canvas.drawRoundRect(-half, top, half, bottom, pad, pad, ink)
        ink.style = Paint.Style.STROKE
        ink.strokeWidth = maxOf(1f, pad / 5)
        ink.color = GOLD
        canvas.drawRoundRect(-half, top, half, bottom, pad, pad, ink)
        ink.style = Paint.Style.FILL
        ink.color = IVORY
        canvas.drawText(label, 0f, 0f, ink)
        canvas.restore()
    }

    private fun cameraOrigin(center: Float, visible: Float, mapSize: Int): Float =
        if (visible >= mapSize) (mapSize - visible) / 2f else (center - visible / 2f).coerceIn(0f, mapSize - visible)

    private data class PaintedMap(
        val scene: SceneDefinition,
        val paved: Path,
        val water: Path,
        val groundCover: List<TownArtwork.Sprite>,
        val scenery: List<TownArtwork.Sprite>,
        val blender: BlenderTownArtwork? = null,
    )

    private companion object {
        const val DEPTH = 0.77f
        // Match the height of ordinary town doors in screen space.
        const val PLAYER_HEIGHT = 0.70f
        const val BLENDER_PLAYER_SCALE = 1.08f
        val CLOSED_EXIT_INK = 0xFF725C46.toInt()
        val SCENERY_SHADOW = 0x183E4636
        val PLAYER_SHADOW = 0x80605B49.toInt()
        val PLAYER_OUTLINE = 0xFAE9F2D5.toInt()
        val HOME_PLAYER_OUTLINE = 0xC4F5E4BA.toInt()
    }
}
