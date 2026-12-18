package com.baijin.game.core

import com.baijin.game.core.content.loadBundledSample
import kotlinx.serialization.json.Json
import kotlin.random.Random
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class ExplorationActivitiesTest {
    private val content = loadBundledSample()
    private val engine = GameEngine(content) { 44 }
    private val introduction = "sample_sect_introduction"
    private val haul = "haul_stone"
    private val tokens = content.sectTokenItems.values.toList()

    @Test
    fun gatedRoutesLeadToTheirInnerTilesAndReturnWithoutAnotherCheck() {
        val opening = start()
        val trail = opening.copy(inventory = mapOf("trial_token" to 1))
        assertBlocked(ActionRequirement.ExplorationTrialRequired,
            at(trail, "river_wharf", 10, 5), GameAction.Move(Direction.EAST))
        assertBlocked(ActionRequirement.ExplorationTrialRequired,
            at(trail, "river_wharf", 6, 0), GameAction.Move(Direction.NORTH))
        val cleared = opening.copy(trialTurnedIn = true)
        val wharf = change(at(opening, "east_fields", 10, 4), GameAction.Move(Direction.EAST))
        assertEquals(WorldPosition("river_wharf", Tile(1, 5)), wharf.position)
        assertEquals(WorldPosition("bridge_pavilion", Tile(1, 4)),
            change(at(cleared, "river_wharf", 10, 5), GameAction.Move(Direction.EAST)).position)
        assertEquals(WorldPosition("east_fields", Tile(9, 4)),
            change(at(opening, "river_wharf", 0, 5), GameAction.Move(Direction.WEST)).position)

        val quarry = at(opening, "quarry", 0, 5)
        assertBlocked(ActionRequirement.ExplorationQuestRequired("搬运石料"), quarry, GameAction.Move(Direction.WEST))
        for ((number, stage) in listOf(1 to QuestStage.TURNED_IN, 2 to QuestStage.IN_PROGRESS)) {
            val completed = hauling(introduced(), number, stage)
            assertEquals(WorldPosition("old_kiln", Tile(7, 4)),
                change(at(completed, "quarry", 0, 5), GameAction.Move(Direction.WEST)).position)
        }

        val repeated = opening.copy(inventory = mapOf(tokens.first() to 5))
        assertBlocked(ActionRequirement.ExplorationTokensRequired(1, 2),
            at(repeated, "quarry", 6, 0), GameAction.Move(Direction.NORTH))
        val two = opening.copy(inventory = tokens.take(2).associateWith { 1 })
        assertEquals(WorldPosition("pine_slope", Tile(4, 6)),
            change(at(two, "quarry", 6, 0), GameAction.Move(Direction.NORTH)).position)
        assertEquals(WorldPosition("herb_slope", Tile(4, 1)),
            change(at(two, "south_road", 12, 6), GameAction.Move(Direction.SOUTH)).position)
        assertBlocked(ActionRequirement.ExplorationTokensRequired(2, 4),
            at(two, "north_market", 15, 1), GameAction.Move(Direction.NORTH))
        val four = opening.copy(inventory = tokens.take(4).associateWith { 1 })
        assertEquals(WorldPosition("old_pass", Tile(5, 8)),
            change(at(four, "north_market", 15, 1), GameAction.Move(Direction.NORTH)).position)
        assertEquals(WorldPosition("north_market", Tile(15, 2)),
            change(at(opening, "old_pass", 5, 9), GameAction.Move(Direction.SOUTH)).position)
    }

    @Test
    fun fishingNeedsBothToolsAndBothOutcomesUseFourUnits() {
        val equipment = mapOf("bamboo_rod" to 1, "woven_creel" to 1)
        val fishing = at(start(), "river_wharf", 5, 6)
        fun fixedDraw(draw: Int) = GameAction.Gather(generateSequence(0L) { it + 1 }.first { Random(it).nextInt(100) == draw })
        val success = fixedDraw(49)
        assertBlocked(ActionRequirement.GatheringUnavailable, at(fishing, "river_wharf", 6, 6), success)
        assertBlocked(ActionRequirement.GatheringToolsMissing(listOf("竹钓竿", "编鱼篓")), fishing, success)
        assertBlocked(ActionRequirement.GatheringToolsMissing(listOf("编鱼篓")),
            fishing.copy(inventory = equipment - "woven_creel"), success)
        assertBlocked(ActionRequirement.GatheringToolsMissing(listOf("竹钓竿")),
            fishing.copy(inventory = equipment - "bamboo_rod"), success)
        val miss = change(fishing.copy(inventory = equipment), fixedDraw(50))
        assertEquals(4L, miss.gameTime)
        assertEquals(equipment, miss.inventory)
        val caught = change(miss, success)
        assertEquals(8L, caught.gameTime)
        assertEquals(equipment + ("crucian_carp" to 1), caught.inventory)
        assertEquals(60, miss.character.health)
        assertEquals(20, caught.character.health)
        assertBlocked(ActionRequirement.GatheringHealth(40, 20), restart(caught), success)
        val rested = caught.copy(character = caught.character.copy(health = 40))
        val last = change(restart(rested), success)
        assertEquals(2, last.inventory["crucian_carp"])
        assertEquals(0, restart(last).character.health)
    }

    @Test
    fun herbCooldownStartsAtCompletionAndPersistsAcrossRestart() {
        val herbs = at(start(), "herb_slope", 2, 5)
        val first = change(herbs, GameAction.Gather())
        assertEquals(2L, first.gameTime)
        assertEquals(mapOf("herbs_rack" to 26L), first.gatheringReadyAt)
        assertEquals(1, first.inventory["dried_herbs"])
        val restored = restart(first)
        assertBlocked(ActionRequirement.GatheringRest(1), restored.copy(gameTime = 25), GameAction.Gather())
        val second = change(restored.copy(gameTime = 26), GameAction.Gather())
        assertEquals(28L, second.gameTime)
        assertEquals(2, second.inventory["dried_herbs"])
        assertEquals(52L, second.gatheringReadyAt["herbs_rack"])
    }

    @Test
    fun fiveExchangesRequireTheNpcProgressAndUnequippedMaterials() {
        val opening = start().copy(inventory = mapOf("crucian_carp" to 8, "ordinary_cloth" to 4,
            "thick_cloth_wristguard" to 1, "dried_herbs" to 3))
        val granny = "sample_granny"
        assertBlocked(ActionRequirement.QuestLocation, opening, GameAction.ExchangeItems(granny))
        assertBlocked(ActionRequirement.ExplorationTrialRequired, atNpc(opening, granny), GameAction.ExchangeItems(granny))
        val trial = introduced().copy(trialTurnedIn = true, inventory = opening.inventory)
        var state = exchange(trial, granny)
        assertEquals(1, state.inventory["reading_glasses"])
        assertEquals(6, state.inventory["crucian_carp"])

        val seamstress = "town_seamstress"
        val wearing = change(state, GameAction.Equip("reading_glasses"))
        assertBlocked(ActionRequirement.ExchangeItemsMissing("读书镜", 1, 0), atNpc(wearing, seamstress),
            GameAction.ExchangeItems(seamstress))
        state = exchange(change(wearing, GameAction.Unequip(EquipmentSlot.HEAD, "reading_glasses")), seamstress)
        assertNull(state.inventory["reading_glasses"])
        assertEquals(1, state.inventory["stitched_jacket"])
        assertEquals(2, state.inventory["ordinary_cloth"])
        state = exchange(restart(state), "town_trial_opponent")
        assertEquals(1, state.inventory["willow_sword"])
        assertEquals(2, state.inventory["crucian_carp"])

        val manager = "roadwork_steward"
        assertBlocked(ActionRequirement.ExplorationQuestRequired("搬运石料"), atNpc(state, manager), GameAction.ExchangeItems(manager))
        val afterHaul = hauling(state, 1, QuestStage.TURNED_IN)
        val hands = change(afterHaul, GameAction.Equip("thick_cloth_wristguard"))
        assertBlocked(ActionRequirement.ExchangeItemsMissing("厚布护腕", 1, 0), atNpc(hands, manager), GameAction.ExchangeItems(manager))
        state = exchange(change(hands, GameAction.Unequip(EquipmentSlot.HANDS, "thick_cloth_wristguard")), manager)
        assertEquals(1, state.inventory["tied_handguard"])
        assertNull(state.inventory["thick_cloth_wristguard"])
        assertNull(state.inventory["ordinary_cloth"])

        val doctor = "town_physician"
        assertBlocked(ActionRequirement.ExplorationQuestRequired("师门接引"), atNpc(opening, doctor), GameAction.ExchangeItems(doctor))
        state = exchange(restart(state), doctor)
        assertEquals(1, state.inventory["trauma_powder"])
        assertNull(state.inventory["dried_herbs"])
        assertEquals(1, exchange(restart(state), granny).inventory["reading_glasses"])
    }

    private fun start() = change(null, GameAction.Start(Gender.MALE, engine.creation.balancedAttributes))

    private fun introduced(): GameState {
        val master = "sample_master"
        val state = atNpc(start(), master).copy(potential = 26)
        return listOf(
            GameAction.JoinSect(master, "qingheng"),
            GameAction.LearnMartialArt(master, "basic_unarmed", 1),
            GameAction.LearnMartialArt(master, "shouxian_palm", 1),
            GameAction.AcceptQuest(introduction, "confirm_trial", 0),
            GameAction.CompleteQuestObjective(introduction, "confirm_trial", 1),
            GameAction.TurnInQuest(introduction, 1),
        ).fold(state, ::change)
    }

    private fun hauling(state: GameState, number: Int, stage: QuestStage): GameState {
        val objective = content.quests.single { it.id == haul }.objectives.single()
        val carrying = if (stage == QuestStage.IN_PROGRESS) state.inventory + ("roadwork_stone" to 1) else state.inventory
        return state.copy(questRounds = state.questRounds + (haul to QuestRound(number, objective.id, stage)), inventory = carrying)
    }

    private fun atNpc(state: GameState, npcId: String): GameState {
        val locationId = content.npcs.single { it.id == npcId }.locationId
        val place = content.locations.single { it.id == locationId }
        return state.copy(position = WorldPosition(place.sceneId, place.tile))
    }

    private fun at(state: GameState, scene: String, x: Int, y: Int) = state.copy(position = WorldPosition(scene, Tile(x, y)))

    private fun exchange(state: GameState, npcId: String) = change(atNpc(state, npcId), GameAction.ExchangeItems(npcId))

    private fun restart(state: GameState) =
        (engine.restoreSavedGame(Json.decodeFromString<GameState>(Json.encodeToString(GameState.serializer(), state))) as ActionResult.Display).state

    private fun change(state: GameState?, action: GameAction): GameState {
        val result = engine.dispatch(state, action)
        check(result is ActionResult.Changed) { "$action: $result" }
        return result.state
    }

    private fun assertBlocked(requirement: ActionRequirement, state: GameState, action: GameAction) =
        assertEquals(ActionResult.Blocked(requirement), engine.dispatch(state, action))
}
