package com.baijin.game.core

import com.baijin.game.core.content.loadBundledSample
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class OutdoorWalkabilityTest {
    private val legacy = loadBundledSample()
    private val production = PlatinumContent.create(legacy)
    private val engine = GameEngine(production, legacy)
    private val player = start(engine)
    private val archivedEngine = GameEngine(legacy)
    private val archivedPlayer = start(archivedEngine).copy(
        trialTurnedIn = true,
        inventory = legacy.sectTokenItems.values.associateWith { 1 },
        sealTrials = SealTrialProgress(opened = true, verified = true),
        finale = FinaleProgress(choice = GateChoice.SEAL_NAMES),
    )

    private data class Probe(
        val scene: String,
        val road: Tile,
        val toGround: Direction,
        val ground: Tile,
        val toObstacle: Direction,
    )

    // Each pair was checked against the corresponding packaged Blender image and its ground geometry.
    private val probes = listOf(
        Probe("town", Tile(13, 9), Direction.EAST, Tile(14, 9), Direction.NORTH),
        Probe("town_east", Tile(11, 7), Direction.EAST, Tile(7, 5), Direction.EAST),
        Probe("east_fields", Tile(6, 4), Direction.SOUTH, Tile(7, 0), Direction.EAST),
        Probe("south_road", Tile(2, 3), Direction.NORTH, Tile(3, 2), Direction.EAST),
        Probe("quarry", Tile(4, 2), Direction.SOUTH, Tile(4, 3), Direction.SOUTH),
        Probe("roadwork", Tile(5, 2), Direction.SOUTH, Tile(5, 3), Direction.WEST),
        Probe("north_market", Tile(13, 8), Direction.NORTH, Tile(12, 9), Direction.WEST),
        Probe("west_orchard", Tile(7, 6), Direction.WEST, Tile(5, 6), Direction.WEST),
        Probe("old_kiln", Tile(3, 5), Direction.NORTH, Tile(3, 4), Direction.NORTH),
        Probe("pine_slope", Tile(4, 3), Direction.SOUTH, Tile(2, 4), Direction.EAST),
        Probe("river_wharf", Tile(5, 2), Direction.NORTH, Tile(3, 1), Direction.EAST),
        Probe("bridge_pavilion", Tile(4, 5), Direction.EAST, Tile(3, 1), Direction.EAST),
        Probe("herb_slope", Tile(4, 6), Direction.SOUTH, Tile(1, 2), Direction.EAST),
        Probe("old_pass", Tile(5, 5), Direction.SOUTH, Tile(5, 6), Direction.WEST),
        Probe("seal_gate", Tile(5, 6), Direction.EAST, Tile(6, 7), Direction.WEST),
        Probe("wudang_sanqing", Tile(7, 10), Direction.EAST, Tile(7, 0), Direction.SOUTH),
        Probe("world_wudang", Tile(17, 13), Direction.SOUTH, Tile(17, 8), Direction.SOUTH),
        Probe("world_north_road", Tile(15, 10), Direction.NORTH, Tile(13, 7), Direction.EAST),
        Probe("world_shang", Tile(18, 9), Direction.NORTH, Tile(17, 18), Direction.EAST),
        Probe("world_snow", Tile(17, 16), Direction.SOUTH, Tile(14, 9), Direction.EAST),
        Probe("world_harbor", Tile(13, 9), Direction.NORTH, Tile(13, 5), Direction.EAST),
        Probe("world_island", Tile(18, 11), Direction.NORTH, Tile(18, 10), Direction.WEST),
        Probe("world_wuzhi", Tile(17, 13), Direction.NORTH, Tile(17, 10), Direction.EAST),
        Probe("world_yunv", Tile(16, 9), Direction.EAST, Tile(16, 15), Direction.NORTH),
        Probe("world_time_end", Tile(11, 11), Direction.EAST, Tile(14, 14), Direction.NORTH),
        Probe("world_north_bridge", Tile(12, 10), Direction.EAST, Tile(13, 10), Direction.NORTH),
        Probe("world_south_crossing", Tile(15, 9), Direction.EAST, Tile(16, 9), Direction.NORTH),
        Probe("world_langhuan", Tile(15, 11), Direction.EAST, Tile(16, 11), Direction.NORTH),
    )

    @Test
    fun everyOutdoorMapAllowsMovementOffThePavedRouteAndKeepsSolidObstacles() {
        assertEquals(
            production.scenes.filterNot { it.indoors }.map { it.id }.toSet() + "seal_gate",
            probes.map { it.scene }.toSet(),
        )
        for (probe in probes) {
            val archived = probe.scene == "seal_gate"
            val content = if (archived) legacy else production
            val currentEngine = if (archived) archivedEngine else engine
            val initial = if (archived) archivedPlayer else player
            val map = content.scenes.single { it.id == probe.scene }
            val target = probe.road.step(probe.toGround)
            assertEquals(probe.scene, '.', map.terrain[target.y][target.x])
            val state = initial.copy(position = WorldPosition(probe.scene, probe.road))
            val moved = currentEngine.dispatch(state, GameAction.Move(probe.toGround))
            assertTrue("${probe.scene} cannot enter open ground: $moved", moved is ActionResult.Changed)
            val onGround = (moved as ActionResult.Changed).state
            assertEquals(WorldPosition(probe.scene, target), onGround.position)
            assertEquals(state.gameTime + 1, onGround.gameTime)
            val restored = currentEngine.restoreSavedGame(onGround) as ActionResult.Display
            assertEquals(onGround.position, restored.state.position)
            val back = currentEngine.dispatch(restored.state, GameAction.Move(probe.toGround.opposite)) as ActionResult.Changed
            assertEquals(state.position, back.state.position)

            val besideObstacle = initial.copy(position = WorldPosition(probe.scene, probe.ground))
            assertEquals(probe.scene, ActionResult.Blocked(ActionRequirement.PathBlocked),
                currentEngine.dispatch(besideObstacle, GameAction.Move(probe.toObstacle)))
        }
    }

    @Test
    fun southPondKeepsBothRoutesAndRestoresFormerGrassSavesAtTheBank() {
        val scene = production.scenes.single { it.id == "south_road" }
        val pond = production.locations.single { it.id == PlatinumContent.SOUTH_POND }
        assertEquals(14, scene.width)
        assertEquals(Tile(7, 3), pond.tile)
        assertEquals(Tile(7, 4), pond.objectTile)
        assertEquals(33, scene.terrain.sumOf { row -> row.count { it == 'w' } })
        for (y in 4..6) {
            assertTrue(scene.isWalkable(Tile(5, y)))
            assertTrue(scene.isWalkable(Tile(12, y)))
        }
        val atBank = player.copy(position = WorldPosition(scene.id, pond.tile))
        assertEquals(ActionResult.Blocked(ActionRequirement.PathBlocked),
            engine.dispatch(atBank, GameAction.Move(Direction.SOUTH)))
        for ((old, bank) in listOf(Tile(10, 4) to Tile(6, 3), Tile(14, 6) to Tile(9, 3),
                Tile(8, 6) to Tile(5, 6), Tile(20, 1) to Tile(12, 1))) {
            val prior = player.copy(position = WorldPosition(scene.id, old))
            val restored = engine.restoreSavedGame(prior) as ActionResult.Display
            assertEquals(bank, restored.state.position.tile)
            assertEquals(prior.gameTime, restored.state.gameTime)
            assertEquals(prior.character, restored.state.character)
        }
    }

    private fun start(currentEngine: GameEngine): GameState =
        (currentEngine.dispatch(null, GameAction.Start(Gender.MALE, currentEngine.creation.balancedAttributes))
            as ActionResult.Changed).state
}
