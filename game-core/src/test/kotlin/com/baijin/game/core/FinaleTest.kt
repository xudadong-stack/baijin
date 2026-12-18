package com.baijin.game.core

import com.baijin.game.core.content.loadBundledSample
import kotlinx.serialization.json.Json
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class FinaleTest {
    private val content = loadBundledSample()
    private val config = checkNotNull(content.finale)
    private val seals = checkNotNull(content.sealTrials)
    private val engine = GameEngine(content) { 44 }
    private val ready = (engine.dispatch(null, GameAction.Start(Gender.FEMALE, engine.creation.balancedAttributes))
        as ActionResult.Changed).state.copy(
        trialTurnedIn = true,
        inventory = content.sectTokenItems.values.associateWith { 1 },
        sealTrials = SealTrialProgress(opened = true),
    )
    private val north = GameAction.Move(Direction.NORTH)
    private val begin = GameAction.BeginFormalBattle(config.encounterId, 4)
    private val front = WorldPosition("old_pass", Tile(5, 0))
    private val eventId = checkNotNull(content.formalBattles.single {
        it.id == content.herbDispute?.encounterId
    }.defeatDisposition).deathEventId

    @Test
    fun gateRequiresBothSavedStepsAndLocation() {
        assertEquals(ActionResult.Blocked(ActionRequirement.FinaleGateRequired(true, true)),
            engine.dispatch(ready.copy(position = front), north))
        val verified = changed(at(ready, seals.sealLocationId), GameAction.ActAtSealSite(SealActivity.VERIFY)).state
        assertEquals(ActionResult.Blocked(ActionRequirement.FinaleGateRequired(false, true)),
            engine.dispatch(verified.copy(position = front), north))
        assertEquals(ActionResult.Blocked(ActionRequirement.QuestLocation),
            engine.dispatch(verified, GameAction.ChooseAtGate(GateChoice.SEAL_NAMES)))
        val chosen = changed(at(ready, config.choiceLocationId), GameAction.ChooseAtGate(GateChoice.SEAL_NAMES)).state
        assertEquals(ActionResult.Blocked(ActionRequirement.FinaleGateRequired(true, false)),
            engine.dispatch(chosen.copy(position = front), north))
        assertEquals(ActionResult.Blocked(ActionRequirement.FinaleAlreadyChosen),
            engine.dispatch(chosen, GameAction.ChooseAtGate(GateChoice.PUBLISH_RECORD)))

        val complete = restored(chosen.copy(position = front, sealTrials = verified.sealTrials)).state
        val inside = changed(complete, north)
        assertEquals(WorldPosition("seal_gate", Tile(4, 6)), inside.state.position)
        val marker = inside.exploration.npcMarkers.single()
        assertEquals("道德和尚", marker.name)
        assertEquals(Tile(4, 2), marker.tile)
        assertEquals(ActionResult.Blocked(ActionRequirement.SparringUnavailable), engine.dispatch(inside.state, begin))
        for (tile in listOf(Tile(3, 2), Tile(5, 2), Tile(4, 3))) {
            val side = inside.state.copy(position = WorldPosition("seal_gate", tile))
            val contact = engine.dispatch(side, GameAction.InspectNpc(marker.id)) as ActionResult.Display
            assertEquals(FinaleSite.ARENA, contact.exploration.finale?.site)
            assertEquals(config.encounterId, changed(contact.state, begin).sparring?.fight?.encounterId)
        }
        assertEquals(WorldPosition("old_pass", Tile(5, 1)),
            changed(changed(inside.state, GameAction.Move(Direction.SOUTH)).state, GameAction.Move(Direction.SOUTH)).state.position)
        assertEquals(ActionResult.Blocked(ActionRequirement.InvalidQuestState),
            engine.dispatch(inside.state.copy(finale = FinaleProgress()), GameAction.InspectLocation))
        val monk = content.npcs.single { it.id == marker.id }
        val inTown = restored(at(complete, monk.locationId)).exploration
        assertEquals("town_monk_challenge", inTown.npcChallenge?.id)
        assertTrue(config.encounterId !in inTown.formalBattleIds)
    }

    @Test
    fun victoryAtomicallyRecordsOrderedEndingAndSurvivesColdStart() {
        val carrier = checkNotNull(content.herbDispute).carrierId
        val published = StoryState(reputation = 6, herbDispute = HerbDisputeStage.REPORTED, heardHerbCarrier = true)
        val cleared = StoryState(reputation = -3, herbDispute = HerbDisputeStage.HUNT_DONE, heardHerbCarrier = true,
            deaths = mapOf(carrier to eventId), clearedIncidents = setOf(eventId))
        val wanted = cleared.copy(clearedIncidents = emptySet())
        assertVictory(GateChoice.PUBLISH_RECORD, published, Ending.PUBLIC_RECORD)
        assertVictory(GateChoice.SEAL_NAMES, published, Ending.GATE_ARCHIVE)
        assertVictory(GateChoice.PUBLISH_RECORD, cleared, Ending.RESTITUTION)
        assertVictory(GateChoice.SEAL_NAMES, wanted, Ending.GATE_ARCHIVE)
        assertVictory(GateChoice.PUBLISH_RECORD,
            published.copy(deaths = cleared.deaths, clearedIncidents = cleared.clearedIncidents), Ending.PUBLIC_RECORD)
    }

    @Test
    fun bothSampleSchoolsCanWinUsingReachableShopEquipment() {
        val training = checkNotNull(content.openingTraining)
        val staff = checkNotNull(training.staff)
        val introduction = content.quests.single { it.id == staff.questId }
        val armour = listOf("padded_cap", "rattan_armour", "tied_handguard", "lined_boots")
        val schoolWeapons = mapOf("qingheng" to ("folded_ridge_sword" to "basic_sword"),
            "duchuan" to ("broad_chopping_saber" to "basic_saber"))
        for ((school, arms) in schoolWeapons) {
            val (weapon, basic) = arms
            val openingArt = training.sects.single { it.id == school }.unarmedArtId
            var state = ready.copy(coins = 9_550,
                sealTrials = ready.sealTrials.copy(verified = true),
                questRounds = mapOf(introduction.id to QuestRound(1, introduction.objectives.last().id, QuestStage.TURNED_IN)),
                martialTraining = MartialTrainingState(sectId = school, levels = mapOf(
                    "basic_unarmed" to 1, openingArt to 1, staff.basicArtId to 1, staff.appliedArtId to 1,
                    basic to 4, "basic_parry" to 3,
                ), appliedUnarmedArtId = openingArt, studiedArts = setOf(basic, "basic_parry")))
            for (item in armour + weapon) {
                val shop = content.shops.first { store -> store.stock.any { it.itemId == item && it.forSale } }
                state = changed(at(state, content.npcs.single { it.id == shop.npcId }.locationId),
                    GameAction.BuyItem(shop.npcId, item)).state
                state = changed(state, GameAction.Equip(item)).state
            }
            state = changed(at(state, config.choiceLocationId), GameAction.ChooseAtGate(GateChoice.SEAL_NAMES)).state
            state = changed(state.copy(position = front), north).state
            repeat(3) { state = changed(state, north).state }
            val victory = fightToResult(state, limit = 25)
            assertTrue("$school did not win with $weapon", victory.sparring?.result is SparringResult.Victory)
            assertEquals(Ending.GATE_ARCHIVE, victory.state.finale.ending)
        }
    }

    private fun assertVictory(choice: GateChoice, story: StoryState, expected: Ending) {
        val verified = ready.copy(story = story, sealTrials = ready.sealTrials.copy(verified = true))
        val chosen = changed(at(verified, config.choiceLocationId), GameAction.ChooseAtGate(choice)).state
        val fighter = at(chosen, config.arenaLocationId).copy(character = ready.character.copy(
            attributes = ready.character.attributes.copy(strength = 135),
        ), gameTime = 1240)
        val current = fightToResult(fighter, limit = 12)
        val won = checkNotNull(current.sparring)
        assertTrue(won.result is SparringResult.Victory)
        assertEquals(expected, current.state.finale.ending)
        val loaded = restored(current.state, won)
        assertEquals(expected, loaded.exploration.finale?.progress?.ending)
        assertEquals(1240L, checkNotNull(loaded.exploration.finale).progress.firstWinGameTime)
        assertNotNull(loaded.sparring?.result)
        val explored = changed(loaded.state, GameAction.ClaimSparringLoot(won.boutId), loaded.sparring)
        val later = restored(explored.state.copy(gameTime = 1260L)).state.finale
        assertEquals(expected, later.ending)
        assertEquals(1240L, later.firstWinGameTime)
        val olderCompletion = explored.state.copy(finale = explored.state.finale.copy(firstWinGameTime = null))
        assertEquals(olderCompletion, restored(olderCompletion).state)
        assertEquals(ActionResult.Blocked(ActionRequirement.SparringUnavailable), engine.dispatch(explored.state, begin))
    }

    private fun fightToResult(state: GameState, limit: Int): ActionResult.Changed {
        var current = changed(state, begin)
        assertNull(current.state.finale.ending)
        repeat(limit) {
            val battle = current.sparring ?: return current
            if (battle.result != null) return current
            current = changed(current.state, GameAction.ActInBattle(battle.boutId, battle.fight.rounds.size + 1,
                CombatAction.Attack()), battle)
        }
        return current
    }

    private fun at(state: GameState, id: String): GameState {
        val place = content.locations.single { it.id == id }
        return state.copy(position = WorldPosition(place.sceneId, place.tile))
    }

    private fun changed(state: GameState, action: GameAction, battle: SavedSparring? = null): ActionResult.Changed {
        val result = engine.dispatch(state, action, battle)
        check(result is ActionResult.Changed) { "$action: $result" }
        return result
    }

    private fun restored(state: GameState, battle: SavedSparring? = null): ActionResult.Display {
        val fromDisk = Json.decodeFromString<GameState>(Json.encodeToString(GameState.serializer(), state))
        val savedBattle = battle?.let { Json.decodeFromString<SavedSparring>(Json.encodeToString(SavedSparring.serializer(), it)) }
        val result = engine.restoreSavedGame(fromDisk, savedBattle)
        check(result is ActionResult.Display) { result }
        return result
    }
}
