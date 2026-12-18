package com.baijin.game.core

import com.baijin.game.core.content.loadBundledSample
import org.junit.Assert.*
import org.junit.Test

class StoneDeliveryTest {
    private val content = loadBundledSample()
    private val engine = GameEngine(content) { 44 }
    private val quest = "haul_stone"
    private val stone = "roadwork_stone"
    private val issue = GameAction.AcceptQuest(quest, "deliver_stone", 0)
    private val handIn = GameAction.TurnInQuest(quest, 1)
    private val opening = (engine.restoreLegacyLocation(content.contentVersion, "town_training_shed")
        as ActionResult.Display).state

    @Test fun roadsArePublicAndWorksitesCheckIntroductionBeforeCrossing() {
        val east = walk(opening.at("town_east", 19, 9), "E")
        assertEquals(WorldPosition("east_fields", Tile(1, 4)), east.position)
        assertEquals(opening.gameTime + 1, east.gameTime)
        val eastGate = walk(east, "EN")
        blocked(eastGate, GameAction.Move(Direction.NORTH), ActionRequirement.RoadIntroductionRequired)
        val south = walk(opening.at("town", 10, 11), "S")
        assertEquals(WorldPosition("south_road", Tile(1, 1)), south.position)
        val workGate = opening.at("south_road", 18, 3)
        blocked(workGate, GameAction.Move(Direction.NORTH), ActionRequirement.RoadIntroductionRequired)
        assertEquals(WorldPosition("south_road", Tile(18, 4)),
            walk(opening.at("roadwork", 4, 7), "S").position)
        assertEquals(WorldPosition("quarry", Tile(4, 6)),
            walk(introduced().at("east_fields", 2, 3), "N").position)
    }

    @Test fun carriedLoadBecomesReadyOnTheActualRouteAndSettlesOnlyOnce() {
        val issuing = introduced().at("quarry", 3, 5)
        blocked(issuing, GameAction.Move(Direction.NORTH), ActionRequirement.PathBlocked)
        val loaded = change(issuing, issue)
        assertEquals(1, loaded.inventory[stone])
        assertEquals(QuestStage.IN_PROGRESS, loaded.questRounds.getValue(quest).stage)
        blocked(loaded, issue.copy(previousRound = 1), ActionRequirement.QuestAlreadyActive)
        val inTown = walk(loaded, "SESSWWW")
        assertEquals(WorldPosition("town_east", Tile(18, 9)), inTown.position)
        val restored = (engine.restoreSavedGame(inTown) as ActionResult.Display).state
        assertEquals(inTown, restored)
        val south = walk(restored, "S" + "W".repeat(9) + "SS")
        assertEquals(WorldPosition("south_road", Tile(20, 1)), south.position)
        assertEquals(QuestStage.IN_PROGRESS, south.questRounds.getValue(quest).stage)
        val arrival = walk(south, "SSSWWNN")
        assertEquals(WorldPosition("roadwork", Tile(4, 6)), arrival.position)
        assertEquals(QuestStage.READY, arrival.questRounds.getValue(quest).stage)
        blocked(arrival, handIn, ActionRequirement.QuestLocation)
        val recipient = walk(arrival, "NE")
        assertEquals(issuing.gameTime + 28, recipient.gameTime)
        blocked(recipient, GameAction.Move(Direction.NORTH), ActionRequirement.PathBlocked)
        val paid = change(recipient, handIn)
        assertEquals(issuing.coins + 100, paid.coins)
        assertEquals(issuing.potential + 20, paid.potential)
        assertEquals(issuing.experience + 40, paid.experience)
        assertFalse(stone in paid.inventory)
        assertEquals(QuestStage.TURNED_IN, paid.questRounds.getValue(quest).stage)
        blocked(paid, handIn, ActionRequirement.QuestRoundChanged)
        val back = walk(paid, "SWSSEE" + "N".repeat(6) + "E".repeat(12) + "NNNW")
        assertEquals(issuing.position, back.position)
        assertEquals(issuing.gameTime + 56, back.gameTime)
        val next = change(back, issue.copy(previousRound = 1))
        assertEquals(2, next.questRounds.getValue(quest).number)
        assertEquals(1, next.inventory[stone])
    }

    @Test fun emptyArrivalAndFailedPaymentsKeepTheOldState() {
        val initial = introduced()
        val empty = walk(initial.at("south_road", 18, 3), "N")
        assertFalse(quest in empty.questRounds)
        val loaded = change(initial.at("quarry", 3, 5), issue)
        val missing = loaded.copy(inventory = loaded.inventory - stone)
        val missingArrival = walk(missing.at("south_road", 18, 3), "N")
        assertEquals(QuestStage.IN_PROGRESS, missingArrival.questRounds.getValue(quest).stage)
        val ready = walk(loaded.at("south_road", 18, 3), "NEN")
        blocked(ready.copy(inventory = ready.inventory - stone), handIn,
            ActionRequirement.DeliveryLoadMismatch("工地石料"))
        blocked(ready.copy(inventory = ready.inventory + (stone to 2)), handIn,
            ActionRequirement.DeliveryLoadMismatch("工地石料"))
        blocked(ready.copy(coins = Int.MAX_VALUE), handIn, ActionRequirement.RewardLimit)
    }

    private fun introduced(): GameState {
        val withMessage = opening.copy(potential = 26, experience = 5000, questRounds = mapOf(
            "training_message" to QuestRound(1, "confirm_arrangement", QuestStage.TURNED_IN),
        ))
        val master = "sample_master"
        val intro = "sample_sect_introduction"
        return listOf(
            GameAction.JoinSect(master, "qingheng"),
            GameAction.LearnMartialArt(master, "basic_unarmed", 1),
            GameAction.LearnMartialArt(master, "shouxian_palm", 1),
            GameAction.AcceptQuest(intro, "confirm_trial", 0),
            GameAction.CompleteQuestObjective(intro, "confirm_trial", 1),
            GameAction.TurnInQuest(intro, 1),
        ).fold(withMessage, ::change)
    }

    private fun GameState.at(scene: String, x: Int, y: Int) = copy(position = WorldPosition(scene, Tile(x, y)))

    private fun walk(state: GameState, steps: String): GameState = steps.fold(state) { current, step ->
        val direction = Direction.entries.single { it.name.first() == step }
        change(current, GameAction.Move(direction))
    }

    private fun change(state: GameState, action: GameAction) = (engine.dispatch(state, action) as ActionResult.Changed).state

    private fun blocked(state: GameState, action: GameAction, reason: ActionRequirement) {
        assertEquals(ActionResult.Blocked(reason), engine.dispatch(state, action))
    }
}
