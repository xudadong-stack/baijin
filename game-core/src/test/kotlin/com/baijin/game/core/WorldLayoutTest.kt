package com.baijin.game.core

import com.baijin.game.core.content.loadBundledSample
import org.junit.Assert.*
import org.junit.Test

class WorldLayoutTest {
    private val content = loadBundledSample()
    private val engine = GameEngine(content) { 44 }
    private val initial = (engine.dispatch(null, GameAction.Start(Gender.MALE, Attributes(20, 20, 20, 20))) as ActionResult.Changed).state

    @Test fun townStreamsAreConnectedAndOnlyEndAtTheSceneBoundary() {
        for (id in listOf("town", "town_east")) {
            val scene = content.scenes.single { it.id == id }
            val water = scene.terrain.flatMapIndexed { y, row -> row.mapIndexedNotNull { x, cell ->
                if (cell in "whv") Tile(x, y) else null
            } }.toSet()
            val reached = mutableSetOf(water.first())
            val pending = ArrayDeque(reached)
            while (pending.isNotEmpty()) {
                val here = pending.removeFirst()
                Direction.entries.map(here::step).filter { it in water && reached.add(it) }.forEach(pending::addLast)
            }
            assertEquals("$id has disconnected stream sections", water, reached)
            water.forEach { tile ->
                val neighbours = Direction.entries.count { tile.step(it) in water }
                assertTrue("$id stream stops inside town at $tile", neighbours >= 2 ||
                    tile.x == 0 || tile.x == scene.width - 1 || tile.y == 0 || tile.y == scene.height - 1)
            }
        }
        val west = content.scenes.single { it.id == "town" }
        val east = content.scenes.single { it.id == "town_east" }
        assertEquals('w', west.terrain[8].last())
        assertEquals('w', east.terrain[8].first())
    }

    @Test fun westKeepsBuildingLayoutAndMarksAllRoadCrossingsAsBridges() {
        val town = content.scenes.single { it.id == "town" }
        assertEquals(20, town.width)
        assertEquals(12, town.height)
        val bridges = town.terrain.flatMapIndexed { y, row -> row.mapIndexedNotNull { x, tile ->
            if (tile == 'h' || tile == 'v') Tile(x, y) else null
        } }.toSet()
        assertEquals(setOf(Tile(7, 1), Tile(14, 4), Tile(7, 6), Tile(4, 9)), bridges)
        assertEquals(setOf(Tile(6, 5), Tile(2, 7), Tile(16, 3), Tile(11, 6)),
            town.exits.filter { it.destinationExitId?.endsWith("home_door") == true ||
                it.id == "town_tofu_door" || it.id == "town_tailor_door" }.map { it.tile }.toSet())
        town.terrain.forEachIndexed { y, row -> row.forEachIndexed { x, tile ->
            if (tile == 'w') assertFalse(town.isWalkable(Tile(x, y)))
        } }
    }

    @Test fun pavedRoutesLeadToTheWaterPointAndEastTownEntrances() {
        val west = content.scenes.single { it.id == "town" }
        val southWellApproach = listOf(Tile(7, 5), Tile(7, 6), Tile(7, 7), Tile(6, 7), Tile(6, 8), Tile(5, 8))
        assertTrue(southWellApproach.all { west.isWalkable(it) && west.terrain[it.y][it.x] in "rhv" })

        val east = content.scenes.single { it.id == "town_east" }
        val paved = east.terrain.flatMapIndexed { y, row -> row.mapIndexedNotNull { x, surface ->
            Tile(x, y).takeIf { surface in "rhv" }
        } }.toSet()
        assertTrue(paved.all(east::isWalkable))
        val reached = mutableSetOf(east.exits.single { it.id == "town_east_west_exit" }.tile)
        val pending = ArrayDeque(reached)
        while (pending.isNotEmpty()) {
            val here = pending.removeFirst()
            Direction.entries.map(here::step).filter { it in paved && reached.add(it) }.forEach(pending::addLast)
        }
        assertEquals(paved, reached)
        assertTrue(east.exits.filter { it.onEntry }.all { it.tile in reached && it.returnTile in reached })
        assertTrue(content.locations.single { it.id == "town_medicine_stall" }.tile in reached)
    }

    @Test fun everyDoorCommitsTheCorrectSceneAndReturnSquareInOneStep() {
        val exits = content.scenes.flatMap { scene -> scene.exits.map { it.id to (scene to it) } }.toMap()
        content.scenes.forEach { scene -> scene.exits.filter { it.onEntry }.forEach { exit ->
            val before = initial.copy(position = WorldPosition(scene.id, exit.returnTile), gameTime = 20)
            val (targetScene, targetExit) = exits.getValue(checkNotNull(exit.destinationExitId))
            val entered = engine.dispatch(before, GameAction.Move(exit.direction)) as ActionResult.Changed
            assertEquals(WorldPosition(targetScene.id, targetExit.returnTile), entered.state.position)
            assertEquals(21L, entered.state.gameTime)
            val returned = engine.dispatch(entered.state, GameAction.Move(targetExit.direction)) as ActionResult.Changed
            assertEquals(before.position, returned.state.position)
            assertEquals(22L, returned.state.gameTime)
        } }
    }

    @Test fun aBridgeCrossesTheStreamButSteppingIntoWaterIsBlocked() {
        val westBank = initial.copy(position = WorldPosition("town", Tile(13, 4)))
        val bridge = engine.dispatch(westBank, GameAction.Move(Direction.EAST)) as ActionResult.Changed
        assertEquals(Tile(14, 4), bridge.state.position.tile)
        assertEquals(ActionResult.Blocked(ActionRequirement.PathBlocked), engine.dispatch(bridge.state, GameAction.Move(Direction.SOUTH)))
        val eastBank = engine.dispatch(bridge.state, GameAction.Move(Direction.EAST)) as ActionResult.Changed
        assertEquals(Tile(15, 4), eastBank.state.position.tile)
        assertEquals(2L, eastBank.state.gameTime)
        val southOfNorthBridge = initial.copy(position = WorldPosition("town", Tile(7, 2)))
        val northBridge = engine.dispatch(southOfNorthBridge, GameAction.Move(Direction.NORTH)) as ActionResult.Changed
        assertEquals(Tile(7, 1), northBridge.state.position.tile)
        assertEquals(ActionResult.Blocked(ActionRequirement.PathBlocked), engine.dispatch(northBridge.state, GameAction.Move(Direction.WEST)))
        val northBank = engine.dispatch(northBridge.state, GameAction.Move(Direction.NORTH)) as ActionResult.Changed
        assertEquals(Tile(7, 0), northBank.state.position.tile)
        assertEquals(2L, northBank.state.gameTime)
    }

    @Test fun shopAndKitchenResidentsUseTheReservedTilesAndStayReachable() {
        val rooms = mapOf(
            "market_inn" to listOf(Tile(2, 2) to Tile(3, 2), Tile(4, 7) to Tile(5, 7),
                Tile(10, 2) to Tile(9, 2), Tile(9, 6) to Tile(8, 6)),
            "market_general_store" to listOf(Tile(4, 3) to Tile(5, 3), Tile(8, 3) to Tile(7, 3)),
            "market_weapon_shop" to listOf(Tile(7, 2) to Tile(6, 2)),
            "market_pawnshop" to listOf(Tile(5, 2) to Tile(6, 2)),
            "sanqing_kitchen" to listOf(Tile(3, 3) to Tile(4, 3)),
        )
        for ((id, places) in rooms) {
            val room = content.scenes.single { it.id == id }
            val door = room.exits.single()
            val reserved = places.map { it.first }.toSet()
            assertTrue(room.indoors)
            assertTrue(reserved.all(room::isWalkable))
            val locations = content.locations.filter { it.sceneId == id }
            assertEquals(places.toSet(), locations.map { checkNotNull(it.objectTile) to it.tile }.toSet())
            val visited = mutableSetOf(door.returnTile)
            val pending = ArrayDeque(visited)
            while (pending.isNotEmpty()) {
                val here = pending.removeFirst()
                for (direction in Direction.entries) {
                    val next = here.step(direction)
                    if (next != door.tile && next !in reserved && room.isWalkable(next) && visited.add(next)) {
                        pending.addLast(next)
                    }
                }
            }
            for ((stand, approach) in places) {
                assertTrue("No safe approach in $id at $approach", approach in visited)
                assertTrue(Direction.entries.any { stand.step(it) == approach })
            }
        }
    }

    @Test fun shangJianmingIsReachableUpstairsAndEachGuestRoomReturnsToItsOwnDoor() {
        val hall = content.scenes.single { it.id == "shang_main_hall" }
        val upper = content.scenes.single { it.id == "shang_upper_hall" }
        val exterior = initial.copy(position = WorldPosition("world_shang", Tile(27, 3)))
        val downstairs = openDoor(exterior, Direction.NORTH)
        assertEquals(WorldPosition(hall.id, Tile(7, 9)), downstairs.position)

        val stairs = hall.exits.filter { it.id.startsWith("shang_stairs_") }
        assertEquals(setOf("shang_stairs_west_up", "shang_stairs_east_up"), stairs.map { it.id }.toSet())
        for (stairsUp in stairs) {
            val upstairs = openDoor(walkInside(downstairs, stairsUp.returnTile), Direction.NORTH)
            val stairsDown = upper.exits.single { it.id == stairsUp.destinationExitId }
            assertEquals(WorldPosition(upper.id, stairsDown.returnTile), upstairs.position)
            assertEquals(WorldPosition(hall.id, stairsUp.returnTile), openDoor(upstairs, Direction.SOUTH).position)

            val guestEntrances = upper.exits.filter { it.id.startsWith("shang_guest_room_") }
            assertEquals(4, guestEntrances.size)
            for ((index, door) in guestEntrances.withIndex()) {
                val byDoor = walkInside(upstairs, door.returnTile)
                val guest = openDoor(byDoor, door.direction)
                assertEquals("shang_guest_room_${index + 1}", guest.position.sceneId)
                assertEquals(byDoor.position, openDoor(guest, door.direction.opposite).position)
            }

            val byJianming = walkInside(upstairs, Tile(7, 3))
            val viewed = engine.dispatch(byJianming, GameAction.InspectLocation) as ActionResult.Display
            assertEquals("shang_shang_jianming", viewed.exploration.dialogue?.npc?.id)
            assertEquals("刀谱与师承", viewed.exploration.dialogue?.npc?.localTopic?.label)
            assertEquals(ActionResult.Blocked(ActionRequirement.PathBlocked), engine.dispatch(byJianming, GameAction.Move(Direction.NORTH)))
            val oldPosition = initial.copy(position = WorldPosition("world_shang", Tile(27, 20)))
            val oldView = engine.restoreSavedGame(oldPosition) as ActionResult.Display
            assertEquals(oldPosition.position, oldView.state.position)
            assertFalse(oldView.exploration.npcMarkers.any { it.id == "shang_shang_jianming" })
        }
    }

    private fun openDoor(from: GameState, direction: Direction): GameState =
        (engine.dispatch(from, GameAction.Move(direction)) as ActionResult.Changed).state

    private fun walkInside(from: GameState, target: Tile): GameState {
        val pending = ArrayDeque(listOf(from))
        val visited = mutableSetOf(from.position.tile)
        while (pending.isNotEmpty()) {
            val here = pending.removeFirst()
            if (here.position.tile == target) return here
            for (direction in Direction.entries) {
                val step = engine.dispatch(here, GameAction.Move(direction)) as? ActionResult.Changed ?: continue
                val next = step.state
                if (next.position.sceneId == from.position.sceneId && visited.add(next.position.tile)) pending.addLast(next)
            }
        }
        error("Cannot reach $target in ${from.position.sceneId}")
    }

    @Test fun theNorthMarketAndWestOrchardArePublicInBothDirections() {
        val links = listOf(
            Triple("town", "town_north_exit", "north_market"),
            Triple("town_east", "town_east_north_exit", "north_market"),
            Triple("town", "town_west_exit", "west_orchard"),
        )
        for ((townId, gateId, outsideId) in links) {
            val townGate = content.scenes.single { it.id == townId }.exits.single { it.id == gateId }
            val outsideGate = content.scenes.single { it.id == outsideId }.exits.single {
                it.id == townGate.destinationExitId
            }
            val before = initial.copy(position = WorldPosition(townId, townGate.tile))
            val outside = engine.dispatch(before, GameAction.Move(townGate.direction)) as ActionResult.Changed
            assertEquals(WorldPosition(outsideId, outsideGate.returnTile), outside.state.position)
            assertEquals(before.gameTime + 1, outside.state.gameTime)
            val roundTrip = engine.dispatch(
                outside.state.copy(position = WorldPosition(outsideId, outsideGate.tile)),
                GameAction.Move(outsideGate.direction),
            ) as ActionResult.Changed
            assertEquals(WorldPosition(townId, townGate.returnTile), roundTrip.state.position)
            assertEquals(before.gameTime + 2, roundTrip.state.gameTime)
        }
        val orchard = content.scenes.single { it.id == "west_orchard" }
        assertEquals('h', orchard.terrain[2][4])
        assertEquals('v', orchard.terrain[3][7])
        for ((bridge, towardWater) in listOf(Tile(4, 2) to Direction.NORTH, Tile(7, 3) to Direction.EAST)) {
            val atBridge = initial.copy(position = WorldPosition(orchard.id, bridge))
            assertEquals(ActionResult.Blocked(ActionRequirement.PathBlocked),
                engine.dispatch(atBridge, GameAction.Move(towardWater)))
        }
    }

    @Test fun openingServicesAreReachableThroughDoorsAndHomeFurnitureStillBlocks() {
        val visited = mutableMapOf(initial.position to initial)
        val queue = ArrayDeque(listOf(initial))
        while (queue.isNotEmpty()) {
            val state = queue.removeFirst()
            Direction.entries.forEach { direction ->
                val result = engine.dispatch(state, GameAction.Move(direction))
                if (result is ActionResult.Changed && visited.putIfAbsent(result.state.position, result.state) == null) queue.addLast(result.state)
            }
        }
        val blockedServices = content.locations.filter { WorldPosition(it.sceneId, it.tile) !in visited }
        // The wharf is open for fishing. Both onward exits still require the trial.
        val islandServices = content.locations.filter { it.sceneId == "world_island" }.map { it.id }
        assertEquals(setOf("quarry_issue", "roadwork_check",
            "herbs_rack", "herbs_marker", "pavilion_text", "kiln_chest", "kiln_stone", "pines_steps", "pass_tower", "pass_verify",
            "pass_choice", "seal_event", "pine_pavilion_niche", "pass_tower_north") + islandServices,
            blockedServices.map { it.id }.toSet())
        val granny = content.locations.single { it.id == "granny_service" }
        assertEquals(19L, visited.getValue(WorldPosition(granny.sceneId, granny.tile)).gameTime)
        val home = content.scenes.single { it.id == "player_home" }
        val door = home.exits.single()
        for (y in 0 until home.height) for (x in 0 until home.width) {
            val tile = Tile(x, y)
            if (home.isWalkable(tile) && tile != door.tile) {
                assertTrue("Home square $tile is sealed off", WorldPosition(home.id, tile) in visited)
            }
        }
        assertEquals(5L, visited.getValue(WorldPosition("town", Tile(7, 5))).gameTime)
        assertEquals(ActionResult.Blocked(ActionRequirement.PathBlocked), engine.dispatch(initial, GameAction.Move(Direction.EAST)))
        val hallway = initial.copy(position = WorldPosition(home.id, Tile(5, 4)))
        assertEquals(ActionResult.Blocked(ActionRequirement.PathBlocked), engine.dispatch(hallway, GameAction.Move(Direction.NORTH)))
        val facade = initial.copy(position = WorldPosition("town", Tile(7, 4)))
        assertEquals(ActionResult.Blocked(ActionRequirement.PathBlocked), engine.dispatch(facade, GameAction.Move(Direction.WEST)))
    }

    @Test fun npcTilesBlockEntryWhileOldSavesOnThoseTilesCanStepOff() {
        val conditional = content.pursuit?.candidateNpcIds.orEmpty() + listOfNotNull(content.herbDispute?.carrierId)
        for (npc in content.npcs.filterNot { it.id in conditional }) {
            val place = content.locations.single { it.id == npc.locationId }
            val occupied = place.objectTile ?: continue
            val direction = Direction.entries.single { place.tile.step(it) == occupied }
            val atService = initial.copy(position = WorldPosition(place.sceneId, place.tile))
            assertEquals(npc.name, ActionResult.Blocked(ActionRequirement.PathBlocked),
                engine.dispatch(atService, GameAction.Move(direction)))

            val scene = content.scenes.single { it.id == place.sceneId }
            if (scene.isWalkable(occupied)) {
                val oldSave = atService.copy(position = WorldPosition(place.sceneId, occupied))
                assertTrue(engine.restoreSavedGame(oldSave) is ActionResult.Display)
                val exited = engine.dispatch(oldSave, GameAction.Move(direction.opposite)) as ActionResult.Changed
                assertEquals(atService.position, exited.state.position)
                assertEquals(npc.id, exited.exploration.dialogue?.npc?.id)
            }
        }
    }
}
