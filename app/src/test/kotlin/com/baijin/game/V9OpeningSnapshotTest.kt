package com.baijin.game

import com.baijin.game.core.ActionRequirement
import com.baijin.game.core.ActionResult
import com.baijin.game.core.AgeRules
import com.baijin.game.core.CombatAction
import com.baijin.game.core.Force
import com.baijin.game.core.GameAction
import com.baijin.game.core.GameEngine
import com.baijin.game.core.HistoricalSparringSource
import com.baijin.game.core.QuestRound
import com.baijin.game.core.QuestStage
import com.baijin.game.core.SparringResult
import com.baijin.game.core.WorldPosition
import com.baijin.game.core.content.AffinityBand
import com.baijin.game.core.content.ContentLoadResult
import com.baijin.game.core.content.ContentLoader
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class V9OpeningSnapshotTest {
    @get:Rule val folder = TemporaryFolder()

    private val content = (ContentLoader.load(resource("/content/sample.json")) as ContentLoadResult.Loaded).content
    private val engine = GameEngine(content) { error("Restoring or playing this bout uses its saved seed") }
    private val withoutDrop = content.copy(items = content.items.filterNot { it.id == "cloth_wristguard" })
    private val engineWithoutUnrolledDrop = GameEngine(withoutDrop)
    private val source = HistoricalSparringSource.V9_CONTENT_3_OPENING

    @Test
    fun archivedBoutReplaysWithItsOwnActionsAndKeepsItsSourceThroughColdReloads() {
        var restored = restore("active")
        val battle = checkNotNull(restored.sparring)
        assertEquals(source, battle.historicalSource)
        assertEquals(1, battle.fight.rounds.size)
        val options = engine.combatOptions(restored.state, battle, Force.STRONG)
        assertEquals(emptyList<Any>(), options.moves)
        assertEquals(emptyList<Any>(), options.medicines)
        assertFalse(options.innerPowerUnlocked)
        assertNull(options.fleePercent)
        for (command in listOf(CombatAction.Medicine("wound_balm"), CombatAction.Breath,
            CombatAction.Flee, CombatAction.Attack(Force.LIGHT), CombatAction.Move("synthetic"))) {
            assertEquals(ActionResult.Blocked(ActionRequirement.MoveUnavailable), engine.dispatch(
                restored.state, GameAction.ActInBattle(battle.boutId, 2, command), battle,
            ))
        }

        val expected = restore("pending")
        val rounds = checkNotNull(expected.sparring).fight.rounds
        for (index in 1 until rounds.size) {
            val old = checkNotNull(restored.sparring)
            val new = engine.dispatch(restored.state, GameAction.AttackSparring(old.boutId, index + 1), old)
                as ActionResult.Changed
            assertEquals(rounds[index], new.completedSparringRound)
            restored = SaveSnapshot.restore(SaveSnapshot.encode(new.state, new.sparring), engine) as ActionResult.Display
            assertEquals(source, restored.sparring?.historicalSource)
        }
        assertEquals(expected.state, restored.state)
        assertEquals(expected.sparring, restored.sparring)
    }

    @Test
    fun archivedVictoryKeepsItsMaterializedLootAndCompletedMessageWithoutPayingAgain() {
        val loaded = restore("pending")
        val battle = checkNotNull(loaded.sparring)
        val result = battle.result as SparringResult.Victory
        assertEquals(mapOf("sample_light_wood_staff" to 1, "cloth_cap" to 1), result.loot)
        assertEquals(26, loaded.state.potential)
        assertEquals(19, loaded.state.affinities["sample_master"])
        val claim = GameAction.ClaimSparringLoot(battle.boutId)
        val paid = engine.dispatch(loaded.state, claim, battle) as ActionResult.Changed
        assertNull(paid.sparring)
        assertEquals(loaded.state.inventory + result.loot, paid.state.inventory)
        assertEquals(loaded.state.potential, paid.state.potential)
        val master = content.npcs.single { it.id == "sample_master" }
        val place = content.locations.single { it.id == master.locationId }
        val atMaster = paid.state.copy(position = WorldPosition(place.sceneId, place.tile))
        val reopened = SaveSnapshot.restore(SaveSnapshot.encode(atMaster), engine) as ActionResult.Display
        assertEquals(QuestRound(1, "confirm_arrangement", QuestStage.TURNED_IN), reopened.state.questRounds["training_message"])
        assertEquals(AffinityBand.NORMAL, reopened.exploration.dialogue?.affinity)
        assertEquals(19, reopened.state.affinities["sample_master"])
        assertEquals(26, reopened.state.potential)
        assertEquals(ActionResult.Blocked(ActionRequirement.QuestRoundChanged),
            engine.dispatch(reopened.state, GameAction.TurnInQuest("training_message", 1)))
        assertEquals(ActionResult.Blocked(ActionRequirement.SparringChanged), engine.dispatch(reopened.state, claim))
    }

    @Test
    fun missingUnusedDropDefinitionBlocksTheActiveBoutButNotItsMaterializedVictory() {
        assertEquals(ActionResult.Blocked(ActionRequirement.InvalidSparring),
            SaveSnapshot.restore(resource("/saves/v9-content3-opening-active.json"), engineWithoutUnrolledDrop))
        val victory = SaveSnapshot.restore(resource("/saves/v9-content3-opening-pending.json"), engineWithoutUnrolledDrop)
            as ActionResult.Display
        assertEquals(SparringResult.Victory(mapOf("sample_light_wood_staff" to 1, "cloth_cap" to 1)), victory.sparring?.result)
    }

    @Test
    fun verifiedBlockedOpeningCanReturnToTheWholePreBattleStateAndReloadIt() {
        val archive = resource("/saves/v9-content3-opening-active.json")
        val loaded = restore("active")
        val battle = checkNotNull(loaded.sparring)
        val before = checkNotNull(battle.fight.explorationAtStart)
        val expected = engineWithoutUnrolledDrop.restoreSavedGame(before) as ActionResult.Display

        for (save in listOf(archive, SaveSnapshot.encode(loaded.state, battle))) {
            val inspection = SaveSnapshot.inspect(save, engineWithoutUnrolledDrop)
            assertEquals(ActionResult.Blocked(ActionRequirement.InvalidSparring), inspection.result)
            val recovery = checkNotNull(inspection.historicalRecovery)
            assertEquals(expected.state, recovery.state)
            assertEquals(before.gameTime, recovery.state.gameTime)
            assertEquals("town_sparring_partner", recovery.exploration.dialogue?.npc?.id)
            assertNull(recovery.sparring)
            assertEquals(expected, SaveSnapshot.restore(SaveSnapshot.encode(recovery.state), engineWithoutUnrolledDrop))
        }
        assertNull(SaveSnapshot.inspect(archive, engine).historicalRecovery)
    }

    @Test
    fun terminalOrUnprovenOpeningDoesNotOfferTheRecovery() {
        for (name in listOf("pending", "death")) {
            val inspection = SaveSnapshot.inspect(resource("/saves/v9-content3-opening-$name.json"), engineWithoutUnrolledDrop)
            assertEquals(restore(name).sparring?.result, (inspection.result as ActionResult.Display).sparring?.result)
            assertNull(inspection.historicalRecovery)
        }
        val active = restore("active")
        val battle = checkNotNull(active.sparring)
        val before = checkNotNull(battle.fight.explorationAtStart)
        val changed = before.copy(gameTime = before.gameTime + 1)
        val variants = listOf(
            battle.copy(historicalSource = null),
            battle.copy(fight = battle.fight.copy(explorationAtStart = null)),
            battle.copy(fight = battle.fight.copy(explorationAtStart = changed)),
            battle.copy(fight = battle.fight.copy(explorationAtStart = before.copy(
                character = before.character.copy(health = before.character.health - 1),
            ))),
            battle.copy(fight = battle.fight.copy(explorationAtStart = before.copy(
                character = before.character.copy(innerPower = before.character.innerPower - 1),
            ))),
            battle.copy(fight = battle.fight.copy(formal = true)),
        )
        for (variant in variants) {
            assertNull(SaveSnapshot.inspect(SaveSnapshot.encode(active.state, variant), engineWithoutUnrolledDrop).historicalRecovery)
        }
        val unknownItem = mapOf("item_outside_current_content" to 1)
        val invalidBefore = battle.copy(fight = battle.fight.copy(explorationAtStart = before.copy(inventory = unknownItem)))
        val invalidSave = SaveSnapshot.encode(active.state.copy(inventory = unknownItem), invalidBefore)
        assertNull(SaveSnapshot.inspect(invalidSave, engineWithoutUnrolledDrop).historicalRecovery)
    }

    @Test
    fun readingTheOfferLeavesTheOriginalBytesAndStillOffersRecoveryOnFreshRead() {
        val archive = resource("/saves/v9-content3-opening-active.json")
        val file = folder.newFile("save.json").apply { writeText(archive) }
        val offer = SaveSlot(file).read(engineWithoutUnrolledDrop) as SaveSlot.ReadResult.HistoricalRecovery
        assertEquals(archive, file.readText())
        val reopened = SaveSlot(file).read(engineWithoutUnrolledDrop) as SaveSlot.ReadResult.HistoricalRecovery
        assertEquals(offer.restored, reopened.restored)
    }

    @Test
    fun aStaleRecoveryOfferCannotReplaceALaterCompleteSave() {
        val file = folder.newFile("save.json").apply { writeText(resource("/saves/v9-content3-opening-active.json")) }
        val slot = SaveSlot(file)
        val offer = slot.read(engineWithoutUnrolledDrop) as SaveSlot.ReadResult.HistoricalRecovery
        val later = resource("/saves/v9-content3-opening-pending.json")
        file.writeText(later)
        assertFalse(slot.restoreHistorical(offer))
        assertEquals(later, file.readText())
    }

    @Test
    fun existingAgeRulesUseTheRestoredExplorationClockAndCreditOnlyOnce() {
        val year = 10L
        val agedEngine = GameEngine(withoutDrop.copy(time = withoutDrop.time.copy(unitsPerYear = year)))
        val archived = restore("active")
        val before = checkNotNull(archived.sparring?.fight?.explorationAtStart)
        val inspection = SaveSnapshot.inspect(resource("/saves/v9-content3-opening-active.json"), agedEngine)
        val healed = checkNotNull(inspection.historicalRecovery).state
        val credit = AgeRules(year).healthBonusAt(before.gameTime)
        assertEquals(40, credit)
        assertEquals(before.gameTime, healed.gameTime)
        assertEquals(credit, healed.ageHealthCredit)
        assertEquals(100 + before.character.maxInnerPower / 4 + credit, healed.character.maxHealth)
        val reopened = SaveSnapshot.restore(SaveSnapshot.encode(healed), agedEngine) as ActionResult.Display
        assertEquals(healed, reopened.state)
    }

    @Test
    fun archivedDeathCanStillRestoreTheWholePreBattleSave() {
        val loaded = restore("death")
        val battle = checkNotNull(loaded.sparring)
        assertEquals(source, battle.historicalSource)
        assertEquals(SparringResult.Death, battle.result)
        val before = checkNotNull(battle.fight.explorationAtStart)
        val expected = engine.restoreSavedGame(before) as ActionResult.Display
        val resumed = engine.dispatch(loaded.state, GameAction.ReadBeforeSparring(battle.boutId), battle) as ActionResult.Changed
        assertNull(resumed.sparring)
        assertEquals(expected.state, resumed.state)
        assertEquals(mapOf("ration" to 1), resumed.state.inventory)
        assertEquals(23L, resumed.state.gameTime)
        assertEquals(7, resumed.state.character.innerPower)
    }

    private fun restore(name: String): ActionResult.Display =
        SaveSnapshot.restore(resource("/saves/v9-content3-opening-$name.json"), engine) as ActionResult.Display

    private fun resource(name: String): String = checkNotNull(javaClass.getResource(name)).readText(Charsets.UTF_8)
}
