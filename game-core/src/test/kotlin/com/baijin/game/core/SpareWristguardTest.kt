package com.baijin.game.core

import com.baijin.game.core.content.NpcService
import com.baijin.game.core.content.loadBundledSample
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class SpareWristguardTest {
    private val content = loadBundledSample()
    private val engine = GameEngine(content) { 44 }
    private val master = "sample_master"
    private val introduction = "sample_sect_introduction"
    private val quest = "spare_wristguard"
    private val cloth = "cloth_wristguard"
    private val thick = "thick_cloth_wristguard"
    private val accept = GameAction.AcceptQuest(quest, "deliver_wristguard", 0)
    private val deliver = GameAction.TurnInQuest(quest, 1)

    private fun introductionStages(): List<GameState> {
        val initial = (engine.restoreLegacyLocation(content.contentVersion, "town_training_shed") as ActionResult.Display)
            .state.copy(potential = 26, questRounds = mapOf(
                "training_message" to QuestRound(1, "confirm_arrangement", QuestStage.TURNED_IN),
            ))
        val trained = listOf(
            GameAction.JoinSect(master, "qingheng"),
            GameAction.LearnMartialArt(master, "basic_unarmed", 1),
            GameAction.LearnMartialArt(master, "shouxian_palm", 1),
        ).fold(initial, ::change)
        val started = change(trained, GameAction.AcceptQuest(introduction, "confirm_trial", 0))
        val ready = change(started, GameAction.CompleteQuestObjective(introduction, "confirm_trial", 1))
        return listOf(initial, started, ready)
    }

    private fun prepared() = change(introductionStages().last(), GameAction.TurnInQuest(introduction, 1))

    @Test
    fun onlyTheMastersCommissionOffersTheQuestAfterIntroductionDelivery() {
        for (state in introductionStages()) {
            assertFalse(NpcService.COMMISSION in inspect(state).dialogue!!.npc.services)
            blocked(state, accept, ActionRequirement.CommissionIntroductionRequired)
        }
        val parallel = change(prepared(), GameAction.AcceptQuest("training_yard_trial", "win_trial", 0))
        assertEquals(listOf(master), content.npcs.filter { NpcService.COMMISSION in it.services }.map { it.id })
        blocked(parallel, deliver, ActionRequirement.QuestRoundChanged)
        blocked(parallel.copy(position = away()), accept, ActionRequirement.QuestLocation)
        for (affinity in listOf(-20, 0, 20)) {
            val state = parallel.copy(affinities = mapOf(master to affinity), inventory = mapOf(cloth to 1))
            val accepted = change(state, accept)
            for (before in listOf(state, accepted)) {
                val talk = engine.dispatch(before, GameAction.TalkToNpc(master, 0)) as ActionResult.Display
                assertEquals(before, talk.state)
                assertTrue(NpcService.COMMISSION in talk.exploration.dialogue!!.npc.services)
                assertFalse(talk.exploration.dialogue!!.topics.any { it.service == NpcService.COMMISSION })
            }
            assertFalse(view(accepted).canCompleteHere)
            assertTrue(view(accepted).awaitsTurnIn)
            blocked(accepted, accept, ActionRequirement.QuestRoundChanged)
            blocked(accepted, GameAction.CompleteQuestObjective(quest, accept.objectiveId, 1), ActionRequirement.QuestUnavailable)
            blocked(accepted.copy(position = away()), deliver, ActionRequirement.QuestLocation)
            blocked(accepted, deliver.copy(round = 2), ActionRequirement.QuestRoundChanged)
        }
    }

    @Test
    fun availabilityIsCheckedAgainAfterEquippingAndUnequipping() {
        val empty = change(prepared(), accept)
        val missing = ActionRequirement.QuestItemMissing("布护腕", worn = false)
        assertEquals(missing, view(empty).turnInBlock)
        blocked(empty, deliver, missing)
        val held = empty.copy(inventory = mapOf(cloth to 1))
        assertNull(view(held).turnInBlock)
        val worn = change(held, GameAction.Equip(cloth))
        val occupied = ActionRequirement.QuestItemMissing("布护腕", worn = true)
        assertEquals(occupied, view(worn).turnInBlock)
        blocked(worn, deliver, occupied)
        val removed = change(worn, GameAction.Unequip(EquipmentSlot.HANDS, cloth))
        assertNull(view(removed).turnInBlock)
        assertEquals(mapOf(thick to 1), change(removed, deliver).inventory)
    }

    @Test
    fun sparePaysExactlyOnceAndAnOverflowLeavesTheWholeDeliveryRetryable() {
        val wearing = change(prepared().copy(inventory = mapOf(cloth to 2, thick to 3)), GameAction.Equip(cloth))
        val accepted = change(wearing, accept)
        assertEquals(wearing.inventory, accepted.inventory)
        assertNull(view(accepted).turnInBlock)
        val full = accepted.copy(inventory = accepted.inventory + (thick to Int.MAX_VALUE))
        blocked(full, deliver, ActionRequirement.InventoryFull)
        assertEquals(2, full.inventory[cloth])
        assertEquals(QuestStage.IN_PROGRESS, full.questRounds[quest]?.stage)
        val paid = change(accepted, deliver)
        assertEquals(accepted.copy(
            inventory = mapOf(cloth to 1, thick to 4),
            questRounds = accepted.questRounds + (quest to QuestRound(1, accept.objectiveId, QuestStage.TURNED_IN)),
        ), paid)
        assertEquals(cloth, paid.equipped[EquipmentSlot.HANDS])
        blocked(paid, deliver, ActionRequirement.QuestRoundChanged)
        blocked(paid, accept.copy(previousRound = 1), ActionRequirement.QuestAlreadyTurnedIn)
    }

    private fun away() = content.locations.single { it.id == "town_training_east" }.let { WorldPosition(it.sceneId, it.tile) }
    private fun inspect(state: GameState) = (engine.dispatch(state, GameAction.InspectLocation) as ActionResult.Display).exploration
    private fun view(state: GameState) = inspect(state).quests.single { it.quest.id == quest }
    private fun change(state: GameState, action: GameAction) = (engine.dispatch(state, action) as ActionResult.Changed).state
    private fun blocked(state: GameState, action: GameAction, reason: ActionRequirement) =
        assertEquals(ActionResult.Blocked(reason), engine.dispatch(state, action))
}
