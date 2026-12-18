package com.baijin.game.core

import com.baijin.game.core.content.LocationDefinition
import com.baijin.game.core.content.loadBundledSample
import kotlinx.serialization.json.Json
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class OpeningEconomyRouteTest {
    private val content = loadBundledSample()
    private val engine = GameEngine(content) { 44 }
    private val study = checkNotNull(content.study)
    private val publicTrial = checkNotNull(content.publicTrial)
    private val housework = content.quests.single { it.id == "granny_housework" }
    private val granny = content.supplies.sellerNpcId
    private val ration = content.supplies.foodItemId
    private val teacher = study.basicTeacher.npcId
    private var state = changed(null, GameAction.Start(Gender.MALE, engine.creation.balancedAttributes)).state
    private var steps = 0

    @Test
    fun allThreeContactSitesRemainReachableFromHomeAndLeadBackViaTheWell() {
        val initial = state
        for ((id, distance) in mapOf("sweep" to 22, "fetch_water" to 18, "chop_wood" to 20)) {
            state = initial
            steps = 0
            walkTo(locationOf(granny))
            assertEquals(19, steps)
            val seed = generateSequence(0L) { it + 1 }.first {
                changed(state, GameAction.TalkToNpc(granny, it)).state.questRounds[housework.id]?.objectiveId == id
            }
            doHousework(seed)
            assertEquals(100 to 100, state.food to state.water)
            walkTo(location(content.supplies.wellLocationId))
            assertEquals(100 to 100, state.food to state.water)
            perform(GameAction.Drink)
            walkTo(locationOf(granny))
            assertEquals(id, 19 + distance, steps)
            buyFood(1)
            perform(GameAction.Eat(ration))
            assertEquals(130, state.coins)
            assertEquals(120, state.water)
            assertEquals(220, state.food)
        }
    }

    @Test
    fun aNewUnaffiliatedCharacterCanFundAndFinishThePublicTrial() {
        assertEquals(100, state.coins)
        checkpoint("start")
        walkTo(locationOf(granny))
        assertEquals(19, steps)
        val objective = doHousework(seed = 0)
        assertEquals(150, state.coins)
        assertEquals(10, state.potential)
        assertEquals(20, state.experience)
        checkpoint("first housework $objective")

        walkTo(locationOf(granny))
        buyFood(2)
        walkTo(location(content.supplies.wellLocationId))
        perform(GameAction.Drink)
        checkpoint("South Well, first provisions bought")

        val teacherLocation = locationOf(teacher)
        val tryLesson = GameAction.StudyArt(publicTrial.basicArtId, StudyMethod.LESSON)
        // Earn the cost of the trial gear through another actual housework round.
        walkTo(locationOf(granny))
        val second = doHousework(seed = 1)
        assertEquals(160, state.coins)
        assertEquals(20, state.potential)
        assertEquals(40, state.experience)
        checkpoint("second housework $second")

        walkTo(location("market_well"))
        val atWell = engine.dispatch(state, GameAction.InspectLocation) as ActionResult.Display
        assertTrue(atWell.exploration.wellHere)
        assertEquals(120, state.water)
        perform(GameAction.Drink)
        assertEquals(140, state.water)
        checkpoint("replenished at the North Market well")
        walkTo(teacherLocation)
        repeat(2) {
            eatIfNeeded()
            perform(tryLesson)
        }
        assertEquals(1, state.martialTraining.levelOf(publicTrial.basicArtId))
        assertEquals(18, state.potential)
        assertEquals(160, state.coins)
        assertNull(state.martialTraining.sectId)
        checkpoint("two public martial arts lessons")

        perform(GameAction.EnrollPublicTrial)
        assertTrue(state.publicTrialPrepared)
        assertFalse(state.trialTurnedIn)
        val equipment = listOf("thick_wood_saber", "padded_coat", "thick_cloth_wristguard",
            "cloth_cap", "cloth_shoes")
        var shopNpc: String? = null
        for (itemId in equipment) {
            val store = content.shops.first { shop -> shop.stock.any { it.itemId == itemId && it.forSale } }
            if (shopNpc != store.npcId) {
                walkTo(locationOf(store.npcId))
                shopNpc = store.npcId
            }
            perform(GameAction.BuyItem(store.npcId, itemId))
            perform(GameAction.Equip(itemId))
        }
        assertEquals(38, state.coins)
        checkpoint("five pieces equipped without remedies")

        val encounter = content.formalBattles.single { it.id == publicTrial.encounterId }
        walkTo(locationOf(encounter.npcId))
        val started = changed(state, GameAction.BeginFormalBattle(encounter.id, 4))
        var result = started
        var rounds = 0
        while (checkNotNull(result.sparring).result == null && rounds < 30) {
            val saved = checkNotNull(result.sparring)
            val last = result.state
            val action = CombatAction.Attack()
            result = changed(last, GameAction.ActInBattle(saved.boutId, saved.fight.rounds.size + 1, action), saved)
            rounds++
        }
        val pending = checkNotNull(result.sparring)
        check(pending.result is SparringResult.Victory) {
            "Expected a repeatable win from the lawful build, got ${pending.result} at $rounds rounds, hp=${result.state.character.health}"
        }
        assertFalse(result.state.trialTurnedIn)
        state = result.state
        checkpoint("public trial won in $rounds rounds, pending claim")
        val restored = engine.restoreSavedGame(
            Json.decodeFromString<GameState>(Json.encodeToString(GameState.serializer(), state)),
            Json.decodeFromString<SavedSparring>(Json.encodeToString(SavedSparring.serializer(), pending)),
        ) as ActionResult.Display
        state = changed(restored.state, GameAction.ClaimSparringLoot(pending.boutId), restored.sparring).state
        assertTrue(state.publicTrialConfirmed)
        assertTrue(state.trialTurnedIn)
        assertNull(state.martialTraining.sectId)
        check("sample_sect_introduction" !in state.questRounds)
        walkTo(locationOf(checkNotNull(content.sealTrials).hostNpcId))
        perform(GameAction.OpenSealTrials)
        assertTrue(state.sealTrials.opened)
        checkpoint("six seal trials opened")
    }

    @Test
    fun aNewAnglerCanBuyBothToolsAndSellThreeFishBeforeTheTrial() {
        repeat(6) {
            walkTo(locationOf(granny))
            doHousework(it.toLong())
            state = engine.elapse(state, 75_000)
        }
        assertEquals(400, state.coins)
        val merchant = "pingan_general_merchant"
        walkTo(locationOf(merchant))
        perform(GameAction.BuyItem(merchant, "bamboo_rod"))
        assertEquals(100, state.coins)
        perform(GameAction.BuyItem(merchant, "woven_creel"))
        assertEquals(0, state.coins)
        walkTo(location("wharf_fishing"))
        val successfulSeed = (0L..100L).first { kotlin.random.Random(it).nextInt(100) < 50 }
        repeat(3) {
            perform(GameAction.Gather(successfulSeed))
            state = engine.elapse(state, 60_000)
        }
        assertEquals(3, state.inventory["crucian_carp"])
        val pawn = "pingan_ge_langtai"
        walkTo(locationOf(pawn))
        repeat(3) { perform(GameAction.SellItem(pawn, "crucian_carp")) }
        assertEquals(525, state.coins)
        assertEquals(mapOf("bamboo_rod" to 1, "woven_creel" to 1), state.inventory)
        assertFalse(state.trialTurnedIn)
        checkpoint("sold three fish without a sect or the trial")
    }

    private data class Route(val state: GameState, val directions: List<Direction>)

    // Search the normal Move action, then replay the chosen path on the actual state.
    private fun route(from: GameState, destination: WorldPosition): Route? {
        val pending = ArrayDeque<Route>()
        pending.addLast(Route(from, emptyList()))
        val visited = mutableSetOf(from.position)
        while (pending.isNotEmpty()) {
            val current = pending.removeFirst()
            if (current.state.position == destination) return current
            for (direction in Direction.entries) {
                val move = engine.dispatch(current.state, GameAction.Move(direction))
                val next = (move as? ActionResult.Changed)?.state ?: continue
                if (visited.add(next.position)) pending.addLast(Route(next, current.directions + direction))
            }
        }
        return null
    }

    private fun walkTo(target: LocationDefinition) {
        val path = requireNotNull(route(state, target.position())) { "No legal route from ${state.position} to ${target.id}" }
        for (direction in path.directions) perform(GameAction.Move(direction))
        steps += path.directions.size
        assertEquals(path.state, state)
    }

    private fun doHousework(seed: Long): String {
        perform(GameAction.TalkToNpc(granny, seed))
        val round = state.questRounds.getValue(housework.id)
        val objective = housework.objectives.single { it.id == round.objectiveId }
        walkTo(location(checkNotNull(objective.locationId)))
        state = engine.doChoreAt(state, location(checkNotNull(objective.locationId)))
        return objective.name
    }

    private fun buyFood(count: Int) = repeat(count) { perform(GameAction.BuyFood(granny)) }

    private fun eatIfNeeded() {
        if (state.food <= state.maxFood - content.supplies.foodGain) perform(GameAction.Eat(ration))
    }

    private fun checkpoint(label: String) {
        println("$label: steps=$steps time=${state.gameTime} coins=${state.coins} " +
            "potential=${state.potential} exp=${state.experience} food=${state.food} " +
            "water=${state.water} ration=${state.inventory[ration] ?: 0} hp=${state.character.health}")
    }

    private fun location(id: String) = content.locations.single { it.id == id }
    private fun locationOf(npc: String) = location(content.npcs.single { it.id == npc }.locationId)
    private fun LocationDefinition.position() = WorldPosition(sceneId, tile)

    private fun perform(action: GameAction) {
        state = changed(state, action).state
    }

    private fun changed(state: GameState?, action: GameAction, saved: SavedSparring? = null): ActionResult.Changed {
        val result = engine.dispatch(state, action, saved)
        check(result is ActionResult.Changed) { "$action at ${state?.position}: $result" }
        return result
    }
}
