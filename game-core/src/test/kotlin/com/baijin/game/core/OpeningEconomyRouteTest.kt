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
    fun aNewUnaffiliatedCharacterCanFundAndFinishThePublicTrial() {
        assertEquals(12, state.coins)
        checkpoint("start")
        walkTo(locationOf(granny))
        assertEquals(19, steps)
        val objective = doHousework(seed = 0)
        assertEquals(62, state.coins)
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
        assertEquals(104, state.coins)
        assertEquals(20, state.potential)
        assertEquals(40, state.experience)
        checkpoint("second housework $second")

        walkTo(location("market_well"))
        val atWell = engine.dispatch(state, GameAction.InspectLocation) as ActionResult.Display
        assertTrue(atWell.exploration.wellHere)
        assertTrue(state.thirst > 0)
        perform(GameAction.Drink)
        assertEquals(0, state.thirst)
        checkpoint("replenished at the North Market well")
        walkTo(teacherLocation)
        repeat(2) {
            eatIfNeeded()
            perform(tryLesson)
        }
        assertEquals(1, state.martialTraining.levelOf(publicTrial.basicArtId))
        assertEquals(12, state.potential)
        assertEquals(100, state.coins)
        assertNull(state.martialTraining.sectId)
        checkpoint("two paid public lessons")

        perform(GameAction.EnrollPublicTrial)
        assertTrue(state.publicTrialPrepared)
        assertFalse(state.trialTurnedIn)
        val protectionAndRemedies = listOf("thick_wood_saber", "padded_coat", "thick_cloth_wristguard",
            "cloth_cap", "cloth_shoes", "wound_balm", "wound_balm")
        var shopNpc: String? = null
        for (itemId in protectionAndRemedies) {
            val store = content.shops.single { shop -> shop.stock.any { it.itemId == itemId && it.buyPrice != null } }
            if (shopNpc != store.npcId) {
                walkTo(locationOf(store.npcId))
                shopNpc = store.npcId
            }
            perform(GameAction.BuyItem(store.npcId, itemId))
            if (itemId != "wound_balm") perform(GameAction.Equip(itemId))
        }
        assertEquals(32, state.coins)
        checkpoint("five pieces equipped and two remedies bought")

        val encounter = content.formalBattles.single { it.id == publicTrial.encounterId }
        walkTo(locationOf(encounter.npcId))
        val started = changed(state, GameAction.BeginFormalBattle(encounter.id, 4))
        var result = started
        var rounds = 0
        while (checkNotNull(result.sparring).result == null && rounds < 30) {
            val saved = checkNotNull(result.sparring)
            val last = result.state
            val action = if (last.character.health <= 20 && "wound_balm" in last.inventory) {
                CombatAction.Medicine("wound_balm")
            } else CombatAction.Attack()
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
        perform(GameAction.CompleteQuestObjective(housework.id, objective.id, round.number))
        return objective.name
    }

    private fun buyFood(count: Int) = repeat(count) { perform(GameAction.BuyFood(granny)) }

    private fun eatIfNeeded() {
        if (state.hunger >= 6) perform(GameAction.Eat(ration))
    }

    private fun checkpoint(label: String) {
        println("$label: steps=$steps time=${state.gameTime} coins=${state.coins} " +
            "potential=${state.potential} exp=${state.experience} hunger=${state.hunger} " +
            "thirst=${state.thirst} ration=${state.inventory[ration] ?: 0} hp=${state.character.health}")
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
