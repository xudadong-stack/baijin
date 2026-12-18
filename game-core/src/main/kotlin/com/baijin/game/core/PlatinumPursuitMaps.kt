package com.baijin.game.core

import com.baijin.game.core.content.GameContent
import com.baijin.game.core.content.LocationDefinition
import com.baijin.game.core.content.PursuitSpot
import com.baijin.game.core.content.SceneDefinition
import kotlin.random.Random

// Early v14 rounds stored a location ID. New rounds identify the map directly, including maps
// without a landmark. Never change the stored ID of an issued round or its legacy battle hash.
internal fun PlatinumPursuitRound.sceneId(places: Map<String, LocationDefinition>): String =
    places[locationId]?.sceneId ?: locationId

/** NC2000 random_map, with additional checks for the walkable routes on the Android maps. */
internal class PlatinumPursuitMaps(content: GameContent) {
    private val places = content.locations.groupBy { it.sceneId }
    private val maps: List<Ground>

    init {
        val links = content.scenes.flatMap { scene -> scene.exits.map { it.id to scene } }.toMap()
        val start = content.locations.first { it.id == content.startLocationId }.sceneId
        val seen = mutableSetOf(start)
        val queue = ArrayDeque(listOf(content.scenes.first { it.id == start }))
        maps = buildList {
            while (queue.isNotEmpty()) {
                val scene = queue.removeFirst()
                for (exit in scene.exits) {
                    val next = links[exit.destinationExitId] ?: continue
                    if (seen.add(next.id)) queue.addLast(next)
                }
                // A disconnected book-only area has no public route from the constable.
                if (scene.width > 2 && scene.height > 2 && scene.exits.isNotEmpty()) {
                    add(Ground(scene, places[scene.id].orEmpty()))
                }
            }
        }
    }

    fun draw(player: WorldPosition, random: Random): Pair<String, PursuitSpot>? {
        if (maps.isEmpty()) return null
        // Eight failed inner cells mean drawing another map. Bound an unlucky run on sparse maps.
        repeat(maps.size * 2) {
            val ground = maps.random(random)
            val scene = ground.scene
            repeat(8) {
                val tile = Tile(random.nextInt(1, scene.width - 1), random.nextInt(1, scene.height - 1))
                ground.spot(tile, player)?.let { return scene.id to it }
            }
        }
        for (ground in maps.shuffled(random)) {
            val scene = ground.scene
            for (y in 1 until scene.height - 1) for (x in 1 until scene.width - 1) {
                ground.spot(Tile(x, y), player)?.let { return scene.id to it }
            }
        }
        return null
    }

    private class Ground(val scene: SceneDefinition, private val locations: List<LocationDefinition>) {
        private val blocked by lazy {
            buildSet {
                locations.mapNotNullTo(this) { it.objectTile }
                scene.scenery.flatMapTo(this) { it.footprint }
                scene.exits.filter { it.onEntry }.mapTo(this) { it.tile }
            }
        }
        private val reserved by lazy {
            buildSet {
                locations.mapTo(this) { it.tile }
                scene.exits.forEach { add(it.tile); add(it.returnTile) }
            }
        }
        private val origin = scene.exits.first().returnTile
        private val path by lazy { flood(null) }

        private fun flood(skip: Tile?): Set<Tile> {
            if (origin in blocked || !scene.isWalkable(origin)) return emptySet()
            val seen = mutableSetOf(origin)
            val queue = ArrayDeque(listOf(origin))
            while (queue.isNotEmpty()) {
                val here = queue.removeFirst()
                for (direction in Direction.entries) {
                    val next = here.step(direction)
                    if (next != skip && scene.isWalkable(next) && next !in blocked && seen.add(next)) {
                        queue.addLast(next)
                    }
                }
            }
            return seen
        }

        fun spot(tile: Tile, player: WorldPosition): PursuitSpot? {
            if (player.sceneId == scene.id && player.tile == tile) return null
            if (tile in reserved || tile !in path || scene.exits.any { it.tile.isAdjacentTo(tile) }) return null
            val terrain = scene.terrain.getOrNull(tile.y)?.getOrNull(tile.x)
            if (terrain == 'h' || terrain == 'v') return null
            val approach = Direction.entries.firstNotNullOfOrNull { direction ->
                tile.step(direction).takeIf { it in path && it !in reserved }
            } ?: return null
            // Occupying a bottleneck must not cut off a shop, another NPC, or the way back.
            if (flood(tile).size != path.size - 1) return null
            return PursuitSpot(tile, approach)
        }
    }
}
