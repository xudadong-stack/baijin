package com.baijin.game

import com.baijin.game.core.ActionRequirement
import com.baijin.game.core.ActionResult
import com.baijin.game.core.CombatAction
import com.baijin.game.core.Force
import com.baijin.game.core.MartialTrainingState
import com.baijin.game.core.GameAction
import com.baijin.game.core.GameEngine
import com.baijin.game.core.GameState
import com.baijin.game.core.Gender
import com.baijin.game.core.QuestRound
import com.baijin.game.core.QuestStage
import com.baijin.game.core.SparringOpening
import com.baijin.game.core.SparringResult
import com.baijin.game.core.WorldPosition
import com.baijin.game.core.content.ContentLoadResult
import com.baijin.game.core.content.ContentLoader
import com.baijin.game.core.content.SparringQuestLoot
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class SparringPersistenceTest {
    private val content = (ContentLoader.load(
        javaClass.getResource("/content/sample.json")!!.readText(),
    ) as ContentLoadResult.Loaded).content
    private val definition = checkNotNull(content.openingSparring)
    private val engine = GameEngine(content) { 50 }
    private val opponent = content.npcs.single { it.id == definition.npcId }
    private val location = content.locations.single { it.id == opponent.locationId }
    private val before = (engine.dispatch(null, GameAction.Start(Gender.FEMALE, engine.creation.balancedAttributes))
        as ActionResult.Changed).state.let { start ->
        start.copy(
            position = WorldPosition(location.sceneId, location.tile),
            gameTime = 23,
            hunger = 10,
            thirst = 10,
            inventory = mapOf("ration" to 2),
            potential = 17,
            experience = 8,
            questRounds = mapOf("training_message" to QuestRound(1, "confirm_arrangement", QuestStage.READY)),
            character = start.character.copy(effectiveMaxHealth = start.character.maxHealth - 4,
                health = start.character.maxHealth - 4, innerPower = 7),
        )
    }

    @Test
    fun resumedRunMatchesContinuousRunAndRejectsStaleOrExplorationActions() {
        val saved = restored(begin(before, 853))
        val firstRound = attack(saved)
        val resumed = restored(firstRound)
        val battle = checkNotNull(resumed.sparring)
        assertEquals(1, battle.fight.rounds.size)
        assertEquals(before, battle.fight.explorationAtStart)
        assertEquals(firstRound.copy(completedSparringRound = null), resumed)
        assertEquals(attack(firstRound), attack(resumed))
        assertEquals(terminal(firstRound), terminal(resumed))
        assertEquals(before.gameTime, resumed.state.gameTime)
        assertEquals(before.hunger, resumed.state.hunger)
        assertEquals(before.thirst, resumed.state.thirst)
        assertEquals(ActionResult.Blocked(ActionRequirement.SparringChanged),
            engine.dispatch(resumed.state, GameAction.AttackSparring(battle.boutId, 1), battle))
        assertEquals(ActionResult.Blocked(ActionRequirement.SparringChanged),
            engine.dispatch(resumed.state, GameAction.Meditate, battle))
    }

    @Test
    fun legacyLogWithoutRotationFieldsKeepsTheOldTextAndContinuesBothSidesOnce() {
        val first = attack(begin(before, 853))
        val battle = checkNotNull(first.sparring)
        val round = battle.fight.rounds.single()
        val preserved = round.copy(strikes = round.strikes.map { it.copy(text = "旧场已保存的文字。") })
        val legacy = battle.copy(fight = battle.fight.copy(rounds = listOf(preserved), attackRotations = emptyList()))
        val raw = SaveSnapshot.encode(first.state, legacy)
        assertTrue("attackRotations" !in raw)
        val saved = SaveSnapshot.restore(raw, engine) as ActionResult.Display
        val resumed = ActionResult.Changed(saved.state, saved.exploration, saved.sparring)
        val next = attack(resumed)
        val continued = checkNotNull(next.sparring).fight
        assertEquals(preserved, continued.rounds.first())
        assertEquals(attack(first).completedSparringRound, next.completedSparringRound)
        assertEquals(next, attack(resumed))
        val hits = continued.rounds.last().strikes
        assertTrue(hits.first().text.startsWith("你收肘护身，挥拳打出。"))
        assertTrue(hits.last().text.startsWith("校场陪练收肘护身，挥拳打出。"))
        assertEquals(attack(next), attack(restored(next)))
    }

    @Test
    fun olderContentBattleKeepsItsRoundAndPreBattleSave() {
        val round = attack(begin(before, 853))
        val battle = checkNotNull(round.sparring)
        for ((version, schema) in listOf(2 to 9, 3 to 9, 4 to 10)) {
            val original = SaveSnapshot.encode(round.state.copy(contentVersion = version),
                battle.copy(fight = battle.fight.copy(explorationAtStart = before.copy(contentVersion = version))))
                .replace("\"schemaVersion\":12", "\"schemaVersion\":$schema")

            val resumed = SaveSnapshot.restore(original, engine) as ActionResult.Display
            assertEquals(round.state, resumed.state)
            val source = com.baijin.game.core.HistoricalSparringSource.V9_CONTENT_3_OPENING
            val expected = if (version == 3 && schema == 9) battle.copy(historicalSource = source) else battle
            assertEquals(expected, resumed.sparring)
        }
    }

    @Test
    fun medicineAndGuardAreSavedWithTheirFullRoundAndContinueDeterministically() {
        val state = before.copy(
            inventory = before.inventory + ("wound_balm" to 1),
            character = before.character.copy(health = 31, effectiveMaxHealth = 35, innerPower = 22),
            questRounds = before.questRounds +
                ("sample_sect_introduction" to QuestRound(1, "confirm_trial", QuestStage.TURNED_IN)),
            martialTraining = MartialTrainingState(
                sectId = "qingheng",
                levels = mapOf("basic_unarmed" to 1, "shouxian_palm" to 1, "sample_basic_staff" to 1,
                    "sample_training_staff" to 1, "shouxi_inner" to 2, "basic_parry" to 2),
                appliedUnarmedArtId = "shouxian_palm",
                appliedStaffArtId = "sample_training_staff",
                appliedInnerArtId = "shouxi_inner",
            ),
        )
        val started = engine.dispatch(state, GameAction.BeginFormalBattle("formal_battle_sample", 853))
            as ActionResult.Changed
        fun play(source: ActionResult.Changed, action: CombatAction): ActionResult {
            val battle = checkNotNull(source.sparring)
            return engine.dispatch(source.state, GameAction.ActInBattle(battle.boutId, battle.fight.rounds.size + 1, action), battle)
        }
        val healed = play(started, CombatAction.Medicine("wound_balm")) as ActionResult.Changed
        val healedBattle = checkNotNull(healed.sparring)
        assertEquals(state.inventory - "wound_balm", healed.state.inventory)
        assertEquals(state, healedBattle.fight.explorationAtStart)
        assertEquals(healedBattle, checkNotNull(restored(healed).sparring))
        assertEquals(ActionResult.Blocked(ActionRequirement.InvalidSparring),
            SaveSnapshot.restore(SaveSnapshot.encode(healed.state.copy(inventory = state.inventory), healedBattle), engine))
        val startFight = checkNotNull(started.sparring).fight
        val healingRound = checkNotNull(healed.completedSparringRound)
        val cues = healingRound.playback(SparringReadings(startFight.player, startFight.opponent))
        assertEquals(35, cues.first().readings.player.health)
        assertEquals(healed.state.character.effectiveMaxHealth, cues.last().readings.player.effectiveMaxHealth)
        assertEquals(healingRound.logLines(), cues.flatMap { it.lines })

        val guard = CombatAction.Move("guard_stance")
        val guarded = play(healed, guard) as ActionResult.Changed
        val resumed = restored(guarded)
        val battle = checkNotNull(resumed.sparring)
        assertEquals(1, battle.fight.player.effects.getValue("guard_stance").remainingActions)
        assertEquals(17, battle.fight.player.innerPower)
        assertEquals(ActionResult.Blocked(ActionRequirement.CombatEffectActive("守势", 1)), play(resumed, guard))
        val next = play(guarded, CombatAction.Attack(Force.LIGHT)) as ActionResult.Changed
        assertEquals(next, play(resumed, CombatAction.Attack(Force.LIGHT)))
        assertEquals(listOf("你的守势结束。"), next.completedSparringRound?.afterOpponent)
    }

    @Test
    fun leavingAFormalBattleKeepsTheCommittedMedicineAndReturnsToTheEntry() {
        val formal = content.formalBattles.single { it.id == "formal_battle_sample" }.copy(requiresIntroduction = false)
        val rules = GameEngine(content.copy(formalBattles = listOf(formal))) { 50 }
        val injury = before.copy(character = before.character.copy(health = 25),
            inventory = before.inventory + ("wound_balm" to 1))
        fun play(source: ActionResult.Changed, action: CombatAction): ActionResult.Changed {
            val battle = checkNotNull(source.sparring)
            return rules.dispatch(source.state, GameAction.ActInBattle(battle.boutId, battle.fight.rounds.size + 1, action), battle)
                as ActionResult.Changed
        }
        val escaped = (0L..100L).asSequence().map { seed ->
            val opened = rules.dispatch(injury, GameAction.BeginFormalBattle(formal.id, seed)) as ActionResult.Changed
            play(play(opened, CombatAction.Medicine("wound_balm")), CombatAction.Flee)
        }.first { it.state.lastSparring?.escapeNotice != null }
        val loaded = restored(escaped, rules)
        assertEquals(injury.position, loaded.state.position)
        assertEquals(injury.questRounds, loaded.state.questRounds)
        assertEquals(injury.gameTime, loaded.state.gameTime)
        assertEquals(injury.inventory - "wound_balm", loaded.state.inventory)
        assertNull(loaded.sparring)
        assertTrue(loaded.state.lastSparring?.notice.orEmpty().contains("撤离"))
    }

    @Test
    fun specialOpeningUpdatesOnlyInnerPowerUntilTheResultAndFullLogSurvivesResume() {
        val started = begin(before, 853)
        val initial = checkNotNull(started.sparring).fight
        val completed = attack(started)
        val battle = checkNotNull(completed.sparring)
        val originalRound = checkNotNull(completed.completedSparringRound)
        val innerPower = initial.player.innerPower - 4
        val effectiveLimit = initial.opponent.maxHealth - 3
        val firstHit = originalRound.strikes.first().copy(
            opening = SparringOpening("压锋斩", "你沉肩压刃，刀锋直落。", innerPower),
            defenderEffectiveMaxHealth = effectiveLimit,
        )
        val sampleRound = originalRound.copy(strikes = listOf(firstHit) + originalRound.strikes.drop(1))
        val readingsBefore = SparringReadings(initial.player, initial.opponent)
        val cues = sampleRound.playback(readingsBefore)
        assertEquals(listOf(300L, 1_000L, 0L), cues.map { it.delayAfterMillis })
        assertEquals(listOf(SparringLogLine("你沉肩压刃，刀锋直落。", "压锋斩")), cues[0].lines)
        assertEquals(readingsBefore.copy(player = initial.player.copy(innerPower = innerPower)), cues[0].readings)
        assertEquals(firstHit.defenderHealth, cues[1].readings.opponent.health)
        assertEquals(effectiveLimit, cues[1].readings.opponent.effectiveMaxHealth)
        assertEquals(initial.player.health, cues[1].readings.player.health)
        assertEquals(originalRound.strikes.last().defenderHealth, cues.last().readings.player.health)

        val finalReadings = cues.last().readings
        val snapshot = completed.copy(
            state = completed.state.copy(character = completed.state.character.copy(innerPower = innerPower)),
            sparring = battle.copy(fight = battle.fight.copy(
                player = finalReadings.player, opponent = finalReadings.opponent, rounds = listOf(sampleRound),
            )),
        )
        val resumed = checkNotNull(restored(snapshot).sparring).fight
        assertEquals(cues.flatMap { it.lines }, resumed.rounds.single().logLines())
        assertEquals(finalReadings, SparringReadings(resumed.player, resumed.opponent))
    }

    @Test
    fun emptyAndMultiItemVictoriesRemainFixedAndConfirmOncePerBout() {
        for (expected in listOf(emptyMap(), mapOf("sample_light_wood_staff" to 1, "cloth_cap" to 1))) {
            val win = findWin(expected)
            val pending = restored(win)
            val battle = checkNotNull(pending.sparring)
            assertNull(battle.fight.explorationAtStart)
            assertEquals(SparringResult.Victory(expected), battle.result)
            assertEquals(before.inventory, pending.state.inventory)
            val confirm = GameAction.ClaimSparringLoot(battle.boutId)
            val confirmed = restored(engine.dispatch(pending.state, confirm, battle) as ActionResult.Changed)
            assertEquals(before.inventory + expected, confirmed.state.inventory)
            assertEquals(before.potential, confirmed.state.potential)
            assertEquals(before.experience, confirmed.state.experience)
            assertNull(confirmed.sparring)
            assertEquals(battle.boutId, confirmed.state.lastSparring?.boutId)
            assertEquals(ActionResult.Blocked(ActionRequirement.SparringChanged), engine.dispatch(confirmed.state, confirm))

            val again = findWin(expected, source = confirmed.state.copy(character = before.character))
            val secondBattle = checkNotNull(again.sparring)
            assertNotEquals(battle.boutId, secondBattle.boutId)
            assertEquals(ActionResult.Blocked(ActionRequirement.SparringChanged),
                engine.dispatch(again.state, confirm, secondBattle))
            val twice = engine.dispatch(again.state, GameAction.ClaimSparringLoot(secondBattle.boutId), secondBattle)
                as ActionResult.Changed
            assertEquals(before.inventory + expected.mapValues { (_, quantity) -> 2 * quantity }, twice.state.inventory)
        }
    }

    @Test
    fun requiredDropsJoinEmptyOrOrdinaryLootAndUseTheSameConfirmation() {
        val staff = "sample_light_wood_staff"
        val questDrop = SparringQuestLoot("training_message", QuestStage.READY,
            mapOf("ration" to 3, staff to 1), "confirm_arrangement")
        val fixtureEngine = GameEngine(content.copy(openingSparring = definition.copy(requiredLoot = listOf(questDrop)))) { 50 }
        for (ordinary in listOf(emptyMap(), mapOf(staff to 1, "cloth_cap" to 1))) {
            val expected = ordinary + ("ration" to 3) + (staff to (ordinary.getOrDefault(staff, 0) + 1))
            val result = restored(findWin(expected, fixtureEngine), fixtureEngine)
            val battle = checkNotNull(result.sparring)
            assertEquals(SparringResult.Victory(expected), battle.result)
            val changed = fixtureEngine.dispatch(result.state, GameAction.ClaimSparringLoot(battle.boutId), battle)
                as ActionResult.Changed
            assertEquals(expected + ("ration" to 5), changed.state.inventory)
            assertEquals(before.questRounds, changed.state.questRounds)
        }
        val source = before.copy(questRounds = emptyMap())
        val withoutQuest = findWin(emptyMap(), fixtureEngine, source)
        assertEquals(SparringResult.Victory(emptyMap()), withoutQuest.sparring!!.result)
    }

    @Test
    fun deathAndMercyRespectBothInputsAtTheBoundary() {
        for ((morality, affinity) in listOf(-60 to 59, -60 to 60, 59 to -60, 60 to -60, 0 to 0, 30 to 0)) {
            val fixtureEngine = GameEngine(content.copy(npcs = content.npcs.map {
                if (it.id == opponent.id) it.copy(morality = morality) else it
            })) { 50 }
            val start = before.copy(character = before.character.copy(health = 1),
                affinities = mapOf(opponent.id to affinity), hunger = 0, thirst = 0)
            val result = terminal(begin(start, 853, fixtureEngine), fixtureEngine)
            assertTrue(checkNotNull(result.completedSparringRound).resultText!!.contains("气血耗尽"))
            val recovered = restored(result, fixtureEngine)
            if (morality + affinity < 0) {
                val battle = checkNotNull(recovered.sparring)
                assertEquals(SparringResult.Death, battle.result)
                assertEquals(0, recovered.state.character.health)
                val action = GameAction.ReadBeforeSparring(battle.boutId)
                val readBefore = restored(
                    fixtureEngine.dispatch(recovered.state, action, battle) as ActionResult.Changed, fixtureEngine,
                )
                assertEquals(start, readBefore.state)
                assertNull(readBefore.sparring)
                assertTrue(fixtureEngine.dispatch(readBefore.state, GameAction.Meditate) is ActionResult.Changed)
            } else {
                assertNull(recovered.sparring)
                assertEquals(start, recovered.state.copy(lastSparring = null))
                assertTrue(recovered.state.lastSparring!!.sparedNotice!!.contains("放过"))
                assertTrue(fixtureEngine.dispatch(recovered.state, GameAction.Meditate) is ActionResult.Changed)
            }
        }
    }

    @Test
    fun currentSaveRejectsAnInconsistentBattleAndVersionSevenRemainsPlayable() {
        val initial = begin(before, 853)
        val battle = checkNotNull(initial.sparring)
        val encoded = SaveSnapshot.encode(initial.state, battle.copy(result = SparringResult.Death))
        assertEquals(ActionResult.Blocked(ActionRequirement.InvalidSparring), SaveSnapshot.restore(encoded, engine))
        val legacy = SaveSnapshot.encode(before).replace("\"schemaVersion\":12", "\"schemaVersion\":7")
        val loaded = SaveSnapshot.restore(legacy, engine) as ActionResult.Display
        assertEquals(before, loaded.state)
        assertNull(loaded.sparring)
        assertTrue(engine.dispatch(loaded.state, GameAction.BeginSparring(opponent.id, 853)) is ActionResult.Changed)
    }

    private fun begin(state: GameState, seed: Long, rules: GameEngine = engine): ActionResult.Changed =
        rules.dispatch(state, GameAction.BeginSparring(opponent.id, seed)) as ActionResult.Changed

    private fun attack(saved: ActionResult.Changed, rules: GameEngine = engine): ActionResult.Changed {
        val battle = checkNotNull(saved.sparring)
        val action = GameAction.AttackSparring(battle.boutId, battle.fight.rounds.size + 1)
        return rules.dispatch(saved.state, action, battle) as ActionResult.Changed
    }

    private fun terminal(start: ActionResult.Changed, rules: GameEngine = engine): ActionResult.Changed {
        var saved = start
        repeat(50) {
            if (saved.sparring == null || saved.sparring?.result != null) return saved
            saved = attack(saved, rules)
        }
        error("Expected the sparring bout to finish within 50 rounds")
    }

    private fun findWin(
        loot: Map<String, Int>,
        rules: GameEngine = engine,
        source: GameState = before,
    ): ActionResult.Changed = (0L..199L).asSequence().map { terminal(begin(source, it, rules), rules) }
        .first { it.sparring?.result == SparringResult.Victory(loot) }

    private fun restored(source: ActionResult.Changed, rules: GameEngine = engine): ActionResult.Changed {
        val read = SaveSnapshot.restore(SaveSnapshot.encode(source.state, source.sparring), rules) as ActionResult.Display
        return ActionResult.Changed(read.state, read.exploration, read.sparring)
    }
}
