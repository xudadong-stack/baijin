package com.baijin.game.core.content

import com.baijin.game.core.Direction
import com.baijin.game.core.Tile

internal fun PursuitSpawnArea.spots(content: GameContent, legacyLocations: Set<String>): List<PursuitSpot> {
    val clue = content.locations.firstOrNull { it.id == locationId } ?: return emptyList()
    val scene = content.scenes.firstOrNull { it.id == clue.sceneId } ?: return emptyList()
    if (!scene.contains(min) || !scene.contains(max) || min.x > max.x || min.y > max.y) return emptyList()

    val localLocations = content.locations.filter { it.sceneId == scene.id && it.id !in legacyLocations }
    val reservedObjects = localLocations.mapNotNullTo(mutableSetOf()) { it.objectTile }
    scene.scenery.flatMapTo(reservedObjects) { it.footprint }
    scene.exits.filter { it.onEntry }.mapTo(reservedObjects) { it.tile }
    val walkable = scene.tiles.flatMapIndexed { y, row ->
        row.mapIndexedNotNull { x, tile -> Tile(x, y).takeIf { tile == '.' && it !in reservedObjects } }
    }.toSet()
    val reachable = reachableTiles(clue.tile, walkable)
    if (scene.exits.none { it.returnTile in reachable }) return emptyList()

    val reserved = localLocations.mapTo(mutableSetOf()) { it.tile }
    scene.exits.forEach { exit ->
        reserved.add(exit.tile)
        reserved.add(exit.returnTile)
    }
    val choices = reachable.filter { it.x in min.x..max.x && it.y in min.y..max.y && it !in reserved }.toSet()
    // Leave the original footpaths connected when the generated person blocks a tile.
    return choices.flatMap { occupied ->
        val surface = scene.terrain.getOrNull(occupied.y)?.getOrNull(occupied.x)
        if (occupied == clue.tile || surface == 'h' || surface == 'v' ||
            reachableTiles(clue.tile, reachable - occupied).size != reachable.size - 1) return@flatMap emptyList()
        Direction.entries.mapNotNull { direction ->
            val approach = occupied.step(direction)
            if (approach in choices) PursuitSpot(occupied, approach) else null
        }
    }
}

private fun reachableTiles(origin: Tile, walkable: Set<Tile>): Set<Tile> {
    if (origin !in walkable) return emptySet()
    val visited = mutableSetOf(origin)
    val pending = ArrayDeque(listOf(origin))
    while (pending.isNotEmpty()) {
        val current = pending.removeFirst()
        for (direction in Direction.entries) {
            val next = current.step(direction)
            if (next in walkable && visited.add(next)) pending.addLast(next)
        }
    }
    return visited
}
