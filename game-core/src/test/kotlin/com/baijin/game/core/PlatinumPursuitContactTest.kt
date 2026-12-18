package com.baijin.game.core

import com.baijin.game.core.content.PursuitSpot
import com.baijin.game.core.content.loadBundledSample
import kotlin.random.Random
import kotlinx.serialization.json.Json
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class PlatinumPursuitContactTest {
    private val legacy = loadBundledSample()
    private val content = PlatinumContent.create(legacy)
    private val engine = GameEngine(content, legacy)
    private val town = PlatinumTown(content)
    private val places = content.locations.associateBy { it.id }
    private val scenes = content.scenes.associateBy { it.id }
    private val player = (engine.dispatch(null, GameAction.Start(Gender.MALE, content.creation.balancedAttributes))
        as ActionResult.Changed).state
    private val issuer = places.getValue(content.npcs.single { it.id == "town_constable" }.locationId)
    private val here = player.copy(position = WorldPosition(issuer.sceneId, issuer.tile))

    private fun issued(seed: Int) = checkNotNull(town.talk(here, 3, Random(seed)).proposed)

    @Test
    fun newRoundsReachConnectedInteriorsAndOpenGroundWithoutBlockingAnyRoute() {
        val seen = mutableSetOf<String>()
        repeat(500) { seed ->
            val state = issued(seed)
            val round = checkNotNull(state.platinum.pursuit)
            val scene = scenes.getValue(round.locationId)
            val (target, approach) = round.spot
            assertEquals(scene.id, round.sceneId(places))
            assertTrue(target.isAdjacentTo(approach))
            assertTrue(scene.exits.none { it.tile == target || it.returnTile == target || it.tile.isAdjacentTo(target) })
            val sites = content.locations.filter { it.sceneId == scene.id }
            assertTrue(sites.none { it.tile == target || it.tile == approach })
            val blocked = sites.mapNotNull { it.objectTile }.toSet() +
                scene.scenery.flatMap { it.footprint } + scene.exits.filter { it.onEntry }.map { it.tile }
            fun reachable(withTarget: Boolean): Set<Tile> {
                val start = scene.exits.first().returnTile
                val queue = ArrayDeque(listOf(start))
                val reached = mutableSetOf(start)
                while (queue.isNotEmpty()) {
                    val at = queue.removeFirst()
                    for (direction in Direction.entries) {
                        val next = at.step(direction)
                        if (withTarget && next == target) continue
                        if (scene.isWalkable(next) && next !in blocked && reached.add(next)) queue.addLast(next)
                    }
                }
                return reached
            }
            val path = reachable(true)
            assertTrue(approach in path)
            assertEquals(reachable(false), path + target)
            if (seen.add(scene.id)) {
                val saved = state.copy(position = WorldPosition(scene.id, approach))
                val loaded = engine.restoreSavedGame(Json.decodeFromString<GameState>(Json.encodeToString(saved)))
                    as ActionResult.Display
                assertEquals(ACTIVE_TARGET_ID, loaded.exploration.dialogue?.npc?.id)
                assertEquals(round, loaded.state.platinum.pursuit)
            }
        }
        assertTrue(seen.size > 20 && "market_inn" in seen && "world_wudang" in seen)
        assertFalse("world_langhuan" in seen)
    }

    @Test
    fun contactRerollsSixSectsButInspectionFightAndRestoreShareTheSameOpponent() {
        val state = issued(1)
        val round = checkNotNull(state.platinum.pursuit)
        val at = state.copy(position = WorldPosition(round.locationId, round.spot.approach))
        val seen = mutableSetOf<PursuitSect>()
        for (seed in 0L..49L) {
            val focus = (engine.dispatch(at, GameAction.InspectNpc(ACTIVE_TARGET_ID, seed)) as ActionResult.Display).state
            assertEquals(round, focus.platinum.pursuit)
            val sect = PursuitSect.entries.random(Random(seed))
            seen.add(sect)
            val weapon = checkNotNull(PlatinumGoods.byOriginalNumber(sect.weaponNumber))
            val inspection = engine.platinumInspection(focus, 125)
            assertTrue(inspection.contains(weapon.name))
            assertEquals(inspection, engine.platinumInspection(focus, 125))
            val start = engine.platinumChallenge(focus, 125, 999L) as ActionResult.Changed
            val battle = checkNotNull(start.sparring)
            assertNull(start.state.pursuitContactSeed)
            assertEquals(seed, battle.platinum?.npcActionSeed)
            assertEquals(round.name, battle.fight.opponentName)
            val opponent = PlatinumBattleRules(content, Inventory(content), MartialTraining(content)).opponentAt(focus, 125)!!
            assertEquals(sect, opponent.pursuit?.sect)
            assertEquals(opponent.fighter, battle.fight.opponent)
            val saved = Json.decodeFromString<SavedSparring>(Json.encodeToString(battle))
            assertTrue(engine.validPlatinumBattle(start.state, saved))
        }
        assertEquals(PursuitSect.entries.toSet(), seen)
    }

    @Test
    fun legacyLocationAndPreActionTableBattleResumeWithoutRollingAgain() {
        val round = PlatinumPursuitRound(1, "郑兰", 1, "spot_field",
            PursuitSpot(Tile(5, 8), Tile(4, 8)), acceptedSecond = 0, experience = 90)
        val at = here.copy(position = WorldPosition("east_fields", round.spot.approach),
            platinum = PlatinumProgress(pursuit = round))
        val previous = PlatinumBattleRules(content, Inventory(content), MartialTraining(content)).opponentAt(at, 125, null)!!
        val fresh = (engine.platinumChallenge(at, 125, 99L) as ActionResult.Changed).sparring!!
        val old = fresh.copy(platinum = SavedPlatinumBattle(125, 99L), fight = fresh.fight.copy(opponent = previous.fighter))
        val json = Json.encodeToString(old)
        assertFalse("npcActionSeed" in json)
        val restored = engine.restoreSavedGame(at, Json.decodeFromString<SavedSparring>(json)) as ActionResult.Display
        assertEquals(previous.fighter, restored.sparring?.fight?.opponent)
        assertEquals(round, restored.state.platinum.pursuit)
        assertTrue(engine.dispatch(at, GameAction.AttackSparring(old.boutId, 1), restored.sparring) is ActionResult.Changed)
    }

    @Test
    fun firstTwoLastWordSlotsUseGenderAndTheRemainingThreeAreShared() {
        val men = (0..4).map { platinumLastWords(0, it) }
        val women = (0..4).map { platinumLastWords(1, it) }
        assertEquals(List(2) { "二十年后又是一条好汉！" }, men.take(2))
        assertEquals(List(2) { "啊-----！" }, women.take(2))
        assertEquals(men.drop(2), women.drop(2))
        assertEquals(5, (men + women).distinct().size)
    }
}
