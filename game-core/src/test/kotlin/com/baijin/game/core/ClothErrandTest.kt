package com.baijin.game.core

import com.baijin.game.core.content.loadBundledSample
import org.junit.Assert.*
import org.junit.Test

class ClothErrandTest {
    private val content = loadBundledSample()
    private val engine = GameEngine(content) { 44 }
    private val quest = "mending_cloth"
    private val cloth = "ordinary_cloth"
    private val seamstress = "town_seamstress"
    private val steward = "roadwork_steward"
    private val talk = GameAction.TalkToNpc(seamstress, 0)
    private val submit = GameAction.TurnInQuest(quest, 1)
    private val starting = (engine.restoreLegacyLocation(content.contentVersion, "town_training_shed")
        as ActionResult.Display).state

    @Test fun aSecondConversationEnablesOnePaymentAndUsesClothAlreadyOwned() {
        val opening = atNpc(starting, seamstress)
        val locked = engine.dispatch(opening, talk) as ActionResult.Display
        assertEquals(opening, locked.state)
        val prepared = introduced()
        val visit = QuestRound(1, "visit_physician", QuestStage.IN_PROGRESS)
        val withCloth = atNpc(prepared, seamstress).copy(
            inventory = prepared.inventory + (cloth to 2),
            questRounds = prepared.questRounds + ("town_visit" to visit),
        )
        val accepted = change(withCloth, talk)
        assertEquals(QuestStage.IN_PROGRESS, accepted.questRounds.getValue(quest).stage)
        assertEquals(2, accepted.inventory[cloth])
        blocked(accepted, submit, ActionRequirement.QuestRoundChanged)
        val ready = change(accepted, talk)
        assertEquals(QuestStage.READY, ready.questRounds.getValue(quest).stage)
        val restored = (engine.restoreSavedGame(ready) as ActionResult.Display).state
        assertEquals(ready, restored)
        val paid = change(restored, submit)
        assertEquals(1, paid.inventory[cloth])
        assertEquals(visit, paid.questRounds["town_visit"])
        assertEquals(QuestStage.TURNED_IN, paid.questRounds.getValue(quest).stage)
        val payment = checkNotNull(accepted.questRounds.getValue(quest).commission)
        assertEquals(ready.coins, paid.coins)
        assertEquals(ready.potential + payment.potential, paid.potential)
        assertEquals(ready.experience + payment.experience, paid.experience)
        assertEquals(paid, (engine.dispatch(paid, talk) as ActionResult.Display).state)
        blocked(paid, submit, ActionRequirement.QuestRoundChanged)
    }

    @Test fun worksiteSellsAtFortyCoinsAndPaymentRechecksTheCurrentInventory() {
        val buy = GameAction.BuyItem(steward, cloth)
        blocked(atNpc(starting, steward), buy,
            ActionRequirement.ShopProgressRequired(com.baijin.game.core.content.ShopUnlock.INTRODUCTION))
        val prepared = introduced()
        val accepted = change(atNpc(prepared, seamstress), talk)
        val ready = change(accepted, talk)
        blocked(ready, submit, ActionRequirement.QuestMaterialMissing("普通布"))
        val bought = change(atNpc(ready, steward), buy)
        assertEquals(ready.coins - 40, bought.coins)
        assertEquals(1, bought.inventory[cloth])
        blocked(bought, submit, ActionRequirement.QuestLocation)
        val returned = atNpc(bought, seamstress)
        val sold = change(returned, GameAction.SellItem(seamstress, cloth))
        blocked(sold, submit, ActionRequirement.QuestMaterialMissing("普通布"))
        assertEquals(QuestStage.READY, sold.questRounds.getValue(quest).stage)
        val replaced = change(atNpc(sold, steward), buy)
        val paid = change(atNpc(replaced, seamstress), submit)
        assertFalse(cloth in paid.inventory)
        assertEquals(replaced.coins, paid.coins)
    }

    private fun introduced(): GameState {
        val master = "sample_master"
        val intro = "sample_sect_introduction"
        val withMessage = starting.copy(potential = 26, questRounds = mapOf(
            "training_message" to QuestRound(1, "confirm_arrangement", QuestStage.TURNED_IN),
        ))
        return listOf(
            GameAction.JoinSect(master, "qingheng"),
            GameAction.LearnMartialArt(master, "basic_unarmed", 1),
            GameAction.LearnMartialArt(master, "shouxian_palm", 1),
            GameAction.AcceptQuest(intro, "confirm_trial", 0),
            GameAction.CompleteQuestObjective(intro, "confirm_trial", 1),
            GameAction.TurnInQuest(intro, 1),
        ).fold(withMessage, ::change)
    }

    private fun atNpc(state: GameState, id: String): GameState {
        val npc = content.npcs.single { it.id == id }
        val place = content.locations.single { it.id == npc.locationId }
        return state.copy(position = WorldPosition(place.sceneId, place.tile))
    }

    private fun change(state: GameState, action: GameAction): GameState =
        (engine.dispatch(state, action) as ActionResult.Changed).state

    private fun blocked(state: GameState, action: GameAction, expected: ActionRequirement) =
        assertEquals(ActionResult.Blocked(expected), engine.dispatch(state, action))
}
