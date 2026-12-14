package com.baijin.game.core

import com.baijin.game.core.content.loadBundledSample
import org.junit.Assert.*
import org.junit.Test

class SectDrillTest {
    private val content = loadBundledSample()
    private val engine = GameEngine(content) { 44 }
    private val master = "sample_master"
    private val partner = "town_sparring_partner"
    private val drill = "sect_drill"
    private val accept = GameAction.AcceptQuest(drill, "win_sparring", 0)
    private val report = GameAction.TurnInQuest(drill, 1)
    private val initial = (engine.restoreLegacyLocation(content.contentVersion, "town_training_shed")
        as ActionResult.Display).state.copy(potential = 26, experience = 5000)

    @Test
    fun bothSectsCanStartWithJustTheTwoOpeningArts() {
        blocked(initial, accept, ActionRequirement.SectRequired)
        for (sect in content.openingTraining!!.sects) {
            val joined = change(initial, GameAction.JoinSect(master, sect.id)).state
            val basic = change(joined, GameAction.LearnMartialArt(master, "basic_unarmed", 1)).state
            val trained = change(basic, GameAction.LearnMartialArt(master, sect.unarmedArtId, 1)).state
            for ((state, art) in listOf(joined to "basic_unarmed", basic to sect.unarmedArtId)) {
                val missing = ActionRequirement.MartialLevelRequired(content.martialArts.single { it.id == art }.name, 1)
                assertEquals(missing, inspect(state).acceptanceBlock)
                blocked(state, accept, missing)
            }
            assertNull(inspect(trained).acceptanceBlock)
            blocked(atPartner(trained), accept, ActionRequirement.QuestLocation)
            val accepted = change(trained, accept)
            val round = QuestRound(1, accept.objectiveId, QuestStage.IN_PROGRESS)
            assertEquals(trained.copy(questRounds = mapOf(drill to round)), accepted.state)
            assertFalse(accepted.exploration.sectPreparation!!.unlocked)
            assertEquals("opening_sparring", inspect(accepted.state).objective?.encounterId)
            assertFalse(inspect(atPartner(accepted.state)).canCompleteHere)
            blocked(accepted.state, accept, ActionRequirement.QuestRoundChanged)
            blocked(accepted.state, accept.copy(previousRound = 1), ActionRequirement.QuestAlreadyActive)
            blocked(accepted.state, report, ActionRequirement.QuestRoundChanged)
            blocked(atPartner(accepted.state), GameAction.CompleteQuestObjective(drill, accept.objectiveId, 1),
                ActionRequirement.QuestUnavailable)
            blocked(initial.copy(questRounds = mapOf(drill to round)), report, ActionRequirement.InvalidQuestState)
        }
    }

    @Test
    fun priorWinAndWrongBoutCannotBeUsedEvenWhenTheLootIsEmpty() {
        val trained = trained()
        val historical = win(atPartner(trained), emptyLoot = true)
        val previous = claim(historical)
        assertFalse(drill in previous.state.questRounds)
        val accepted = change(previous.state.copy(position = initial.position), accept)
        val partnerState = atPartner(accepted.state)
        val old = historical.sparring!!
        assertEquals(ActionResult.Blocked(ActionRequirement.InvalidQuestState),
            engine.dispatch(partnerState, GameAction.ClaimSparringLoot(old.boutId), old))
        val won = win(partnerState.copy(character = trained.character), emptyLoot = true)
        val battle = won.sparring!!
        assertEquals(battle.boutId, won.state.questRounds.getValue(drill).pendingBoutId)
        val view = won.exploration.quests.single { it.quest.id == drill }
        assertTrue(view.awaitsConfirmation)
        assertFalse(view.awaitsTurnIn)
        assertEquals(accepted.state.experience, won.state.experience)
        assertEquals(accepted.state.coins, won.state.coins)
        assertEquals(accepted.state.potential, won.state.potential)
        assertEquals(ActionResult.Blocked(ActionRequirement.SparringChanged),
            engine.dispatch(won.state, GameAction.ClaimSparringLoot(old.boutId), battle))
        assertEquals(ActionResult.Blocked(ActionRequirement.SparringChanged),
            engine.dispatch(won.state, report, battle))
        for (invalid in listOf(null, old, battle.copy(boutId = "another_bout"))) {
            assertEquals(ActionResult.Blocked(ActionRequirement.InvalidQuestState), engine.restoreSavedGame(won.state, invalid))
        }
        val ready = claim(won).state
        assertEquals(QuestRound(1, accept.objectiveId, QuestStage.READY), ready.questRounds.getValue(drill))
        blocked(ready, report, ActionRequirement.QuestLocation)
        val another = claim(win(ready.copy(character = trained.character))).state
        assertEquals(ready.questRounds, another.questRounds)
        val back = another.copy(position = initial.position)
        for (full in listOf(back.copy(coins = Int.MAX_VALUE), back.copy(potential = Int.MAX_VALUE),
            back.copy(experience = Int.MAX_VALUE))) {
            blocked(full, report, ActionRequirement.RewardLimit)
        }
        val paid = change(back, report).state
        assertEquals(back.copy(coins = back.coins + 8, potential = back.potential + 4, experience = back.experience + 3,
            questRounds = mapOf(drill to QuestRound(1, accept.objectiveId, QuestStage.TURNED_IN))), paid)
        blocked(paid, report, ActionRequirement.QuestRoundChanged)
        val next = change(paid, accept.copy(previousRound = 1)).state
        blocked(next, report, ActionRequirement.QuestRoundChanged)
        assertEquals(QuestRound(2, accept.objectiveId, QuestStage.IN_PROGRESS), next.questRounds.getValue(drill))
    }

    @Test
    fun defeatAndDeathKeepTheSameRoundForARetry() {
        val state = atPartner(change(trained(), accept).state)
        for (affinity in listOf(0, -50)) {
            val weak = state.copy(character = state.character.copy(health = 1), affinities = mapOf(partner to affinity))
            val lost = (0L..99L).asSequence().map { finish(weak, GameAction.BeginSparring(partner, it)) }
                .first { it.state.lastSparring?.sparedNotice != null || it.sparring?.result == SparringResult.Death }
            assertEquals(weak.questRounds, lost.state.questRounds)
            val recovered = if (affinity == 0) {
                assertNotNull(lost.state.lastSparring?.sparedNotice)
                assertNull(lost.sparring)
                lost.state
            } else {
                assertEquals(SparringResult.Death, lost.sparring!!.result)
                change(lost.state, GameAction.ReadBeforeSparring(lost.sparring.boutId), lost.sparring).state
                    .also { assertEquals(weak, it) }
            }
            val retry = claim(win(recovered.copy(character = state.character)))
            assertTrue(inspect(retry.state).awaitsTurnIn)
        }
    }

    @Test
    fun samePartnersFormalVictoryAndEscapeDoNotCount() {
        val intro = "sample_sect_introduction"
        val objective = "confirm_trial"
        val accepted = change(trained(), GameAction.AcceptQuest(intro, objective, 0)).state
        val ready = change(accepted, GameAction.CompleteQuestObjective(intro, objective, 1)).state
        val introduced = change(ready, GameAction.TurnInQuest(intro, 1)).state
        val prepared = change(introduced, GameAction.Equip("sample_light_wood_staff")).state
        val state = atPartner(change(prepared, accept).state)
        val challenge = content.formalBattles.single { it.npcId == partner && it.id == "formal_battle_sample" }.id
        val win = (0L..200L).asSequence().map { finish(state, GameAction.BeginFormalBattle(challenge, it)) }
            .first { it.sparring?.result is SparringResult.Victory }
        assertEquals(state.questRounds, claim(win).state.questRounds)
        val escaped = (0L..99L).asSequence().map {
            val start = change(state, GameAction.BeginFormalBattle(challenge, it))
            val battle = start.sparring!!
            change(state, GameAction.ActInBattle(battle.boutId, 1, CombatAction.Flee), battle)
        }.first { it.state.lastSparring?.escapeNotice != null }
        assertEquals(state.questRounds, escaped.state.questRounds)
    }

    private fun trained() = listOf(GameAction.JoinSect(master, "qingheng"),
        GameAction.LearnMartialArt(master, "basic_unarmed", 1),
        GameAction.LearnMartialArt(master, "shouxian_palm", 1),
    ).fold(initial) { state, action -> change(state, action).state }

    private fun atPartner(state: GameState) = content.locations.single { it.id == "town_training_east" }
        .let { state.copy(position = WorldPosition(it.sceneId, it.tile)) }

    private fun inspect(state: GameState) = (engine.dispatch(state, GameAction.InspectLocation) as ActionResult.Display)
        .exploration.quests.single { it.quest.id == drill }

    private fun win(state: GameState, emptyLoot: Boolean = false) = (0L..200L).asSequence()
        .map { finish(state, GameAction.BeginSparring(partner, it)) }.first {
            val result = it.sparring?.result as? SparringResult.Victory
            result != null && (!emptyLoot || result.loot.isEmpty())
        }

    private fun finish(state: GameState, start: GameAction): ActionResult.Changed {
        var current = change(state, start)
        repeat(50) {
            val battle = current.sparring ?: return current
            if (battle.result != null) return current
            current = change(current.state, GameAction.AttackSparring(battle.boutId, battle.fight.rounds.size + 1), battle)
        }
        error("No result after 50 rounds")
    }

    private fun claim(win: ActionResult.Changed) =
        change(win.state, GameAction.ClaimSparringLoot(win.sparring!!.boutId), win.sparring)

    private fun change(state: GameState, action: GameAction, battle: SavedSparring? = null): ActionResult.Changed =
        engine.dispatch(state, action, battle).let { check(it is ActionResult.Changed) { "$action: $it" }; it }

    private fun blocked(state: GameState, action: GameAction, requirement: ActionRequirement) =
        assertEquals(ActionResult.Blocked(requirement), engine.dispatch(state, action))
}
