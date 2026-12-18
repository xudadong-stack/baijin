package com.baijin.game

import com.baijin.game.core.*
import com.baijin.game.core.content.*
import java.io.File
import org.junit.Assert.*
import org.junit.Test

class TrainingYardTrialTest {
    private val content = (ContentLoader.load(javaClass.getResource("/content/sample.json")!!.readText())
        as ContentLoadResult.Loaded).content
    private val engine = GameEngine(content) { 44 }
    private val trial = "training_yard_trial"
    private val master = "town_training_shed"
    private val platform = "town_trial_platform"
    private val accept = GameAction.AcceptQuest(trial, "win_trial", 0)
    private val turnIn = GameAction.TurnInQuest(trial, 1)

    @Test fun bothSectsReachTrialDeliveryFromCharacterCreationAndUnlockTheirShops() {
        for (sect in content.openingTraining!!.sects) {
            val prepared = prepare(sect)
            assertEquals(4, prepared.exploration.inventory.stats.protection)
            assertEquals(8, prepared.exploration.inventory.stats.evasion)
            val started = change(prepared.state, GameAction.BeginFormalBattle(trial, 0)).sparring!!.fight
            assertEquals(14, started.opponent.attack.power)
            assertEquals(6, started.opponent.defense.protection)
            assertEquals(10, started.opponent.defense.baseParryPercent)
            val won = winning(prepared.state, tokenOnly = true)
            val victory = won.sparring!!.result as SparringResult.Victory
            assertEquals(mapOf("trial_token" to 1), victory.loot)
            assertEquals(5, victory.experienceGranted)
            assertEquals(prepared.state.experience + 5, won.state.experience)
            assertEquals(setOf(trial), won.state.wonEncounters)
            assertEquals(QuestStage.IN_PROGRESS, won.state.questRounds[trial]?.stage)
            assertFalse("trial_token" in won.state.inventory)
            assertNull(won.sparring!!.fight.explorationAtStart)
            val pending = restore(won)
            assertEquals(won.state, pending.state)
            assertEquals(won.sparring, pending.sparring)
            assertEquals(ActionResult.Blocked(ActionRequirement.SparringChanged),
                engine.dispatch(pending.state, turnIn, pending.sparring))
            val claim = GameAction.ClaimSparringLoot(pending.sparring!!.boutId)
            val claimed = restore(change(pending.state, claim, pending.sparring))
            assertNull(claimed.sparring)
            assertEquals(QuestStage.READY, claimed.state.questRounds[trial]?.stage)
            assertEquals(1, claimed.state.inventory["trial_token"])
            assertEquals(ActionResult.Blocked(ActionRequirement.SparringChanged), engine.dispatch(claimed.state, claim))
            val atMaster = walk(claimed.state, master)
            val paid = restore(change(atMaster, turnIn))
            assertEquals(atMaster.coins + 8, paid.state.coins)
            assertEquals(atMaster.potential + 8, paid.state.potential)
            assertEquals(prepared.state.experience + 8, paid.state.experience)
            assertFalse("trial_token" in paid.state.inventory)
            assertTrue(paid.state.trialTurnedIn)
            assertEquals(QuestStage.TURNED_IN, paid.state.questRounds[trial]?.stage)
            assertTrue(paid.exploration.shop!!.buy.any { it.item.id == "short_edge_sword" })
            assertEquals(ActionResult.Blocked(ActionRequirement.QuestRoundChanged), engine.dispatch(paid.state, turnIn))
            assertEquals(ActionResult.Blocked(ActionRequirement.QuestAlreadyTurnedIn),
                engine.dispatch(paid.state, accept.copy(previousRound = 1)))
            evidence("${sect.id}-prepared", prepared)
            evidence("${sect.id}-pending", won)
            evidence("${sect.id}-claimed", claimed)
            evidence("${sect.id}-delivered", paid)
        }
    }

    @Test fun trialCannotBeCompletedByTalkingOrByWinningAgainstTheSparringPartner() {
        val initial = change(null, GameAction.Start(Gender.MALE, engine.creation.balancedAttributes)).state
        assertEquals(ActionResult.Blocked(ActionRequirement.TrialIntroductionRequired), engine.dispatch(walk(initial, master), accept))
        val prepared = prepare(content.openingTraining!!.sects.first())
        val noQuest = prepared.state.copy(questRounds = prepared.state.questRounds - trial)
        assertEquals(ActionResult.Blocked(ActionRequirement.SparringUnavailable),
            engine.dispatch(noQuest, GameAction.BeginFormalBattle(trial)))
        assertEquals(ActionResult.Blocked(ActionRequirement.QuestUnavailable),
            engine.dispatch(prepared.state, GameAction.CompleteQuestObjective(trial, "win_trial", 1)))
        assertFalse(prepared.exploration.quests.single { it.quest.id == trial }.canCompleteHere)
        assertEquals(ActionResult.Blocked(ActionRequirement.QuestRoundChanged),
            engine.dispatch(walk(prepared.state, master), turnIn))
        val partner = walk(prepared.state, "town_training_east")
        val spar = terminal(change(partner, GameAction.BeginSparring("town_sparring_partner", 853)))
        assertFalse((spar.sparring?.result as? SparringResult.Victory)?.loot.orEmpty().containsKey("trial_token"))
        assertEquals(partner.experience, spar.state.experience)
        assertEquals(QuestStage.IN_PROGRESS, spar.state.questRounds[trial]?.stage)
    }

    @Test fun wristguardDeliveryRestartsFromTheLastCommittedStateWithoutAdvancingTrial() {
        val quest = "spare_wristguard"
        val cloth = "cloth_wristguard"
        val thick = "thick_cloth_wristguard"
        val deliver = GameAction.TurnInQuest(quest, 1)
        for (sect in content.openingTraining!!.sects) {
            val previous = walk(prepare(sect).state, master)
            val start = SaveSnapshot.restore(SaveSnapshot.encode(previous), engine) as ActionResult.Display
            assertEquals(previous, start.state)
            assertNull(start.state.questRounds[quest])
            val accepted = restore(change(start.state, GameAction.AcceptQuest(quest, "deliver_wristguard", 0)))
            assertEquals(ActionResult.Blocked(ActionRequirement.QuestItemMissing("布护腕", true)),
                engine.dispatch(accepted.state, deliver))
            val ready = change(accepted.state, GameAction.Unequip(EquipmentSlot.HANDS, cloth))
            val original = SaveSnapshot.encode(ready.state)
            val pending = change(ready.state, deliver)
            val interrupted = SaveSnapshot.restore(original, engine) as ActionResult.Display
            assertEquals(ready.state, interrupted.state)
            val paid = restore(change(interrupted.state, deliver))
            assertEquals(pending.state, paid.state)
            assertEquals(ready.state.inventory - cloth + (thick to 1), paid.state.inventory)
            assertEquals(QuestStage.TURNED_IN, paid.state.questRounds[quest]?.stage)
            assertEquals(previous.questRounds[trial], paid.state.questRounds[trial])
            assertFalse(paid.state.trialTurnedIn)
            assertEquals(ActionResult.Blocked(ActionRequirement.QuestRoundChanged), engine.dispatch(paid.state, deliver))
        }
    }

    @Test fun rematchesNeverRepeatTheFirstVictoryOrTheClaimedToken() {
        val prepared = prepare(content.openingTraining!!.sects.first()).state
        val win = winning(prepared)
        val claimed = change(win.state, GameAction.ClaimSparringLoot(win.sparring!!.boutId), win.sparring)
        val healthy = claimed.state.copy(character = prepared.character)
        val again = winning(healthy)
        val result = again.sparring!!.result as SparringResult.Victory
        assertEquals(0, result.experienceGranted)
        assertEquals(healthy.experience, again.state.experience)
        assertFalse("trial_token" in result.loot)
        assertEquals(1, again.state.inventory["trial_token"])
        assertEquals(ActionResult.Blocked(ActionRequirement.ItemQuestBound),
            engine.dispatch(walk(claimed.state, master), GameAction.SellItem("sample_master", "trial_token")))
        val missing = walk(claimed.state, master).copy(inventory = claimed.state.inventory - "trial_token")
        assertEquals(ActionResult.Blocked(ActionRequirement.ItemMissing), engine.dispatch(missing, turnIn))
        val full = walk(claimed.state, master).copy(coins = Int.MAX_VALUE)
        assertEquals(ActionResult.Blocked(ActionRequirement.RewardLimit), engine.dispatch(full, turnIn))
        assertEquals(1, full.inventory["trial_token"])
    }

    @Test fun forceBreathAndEscapeUseTheRealTrialAndKeepItsQuestProgress() {
        val prepared = prepare(content.openingTraining!!.sects.first()).state
        val start = change(prepared, GameAction.BeginFormalBattle(trial, 853))
        val force = act(start, CombatAction.Attack(Force.STRONG))
        assertEquals(prepared.character.innerPower - 6, force.state.character.innerPower)
        assertEquals(force.copy(completedSparringRound = null), restore(force))
        val hurt = prepared.copy(character = prepared.character.copy(health = 20))
        val breath = act(change(hurt, GameAction.BeginFormalBattle(trial, 853)), CombatAction.Breath)
        assertEquals(hurt.character.innerPower - 4, breath.completedSparringRound!!.playerAction!!.innerPower)
        assertEquals(28, breath.completedSparringRound!!.playerAction!!.health)
        val escaped = (0L..100L).asSequence().map {
            act(change(prepared, GameAction.BeginFormalBattle(trial, it)), CombatAction.Flee)
        }.first { it.sparring == null }
        assertEquals(prepared.questRounds, escaped.state.questRounds)
        assertEquals(prepared.experience, escaped.state.experience)
        assertTrue(escaped.state.wonEncounters.isEmpty())
        assertNotNull(restore(escaped).state.lastSparring?.escapeNotice)
        assertNotNull(change(escaped.state, GameAction.BeginFormalBattle(trial)).sparring)
        evidence("force-round", force)
        evidence("escaped", escaped)
    }

    @Test fun mercyAndDeathLeaveTheTaskRetryableAndDeathRestoresBeforeBattle() {
        val prepared = prepare(content.openingTraining!!.sects.first()).state
        for (affinity in listOf(0, -36)) {
            val weak = prepared.copy(character = prepared.character.copy(health = 1),
                affinities = mapOf("town_trial_opponent" to affinity))
            val lost = (0L..100L).asSequence().map { terminal(change(weak, GameAction.BeginFormalBattle(trial, it))) }
                .first { it.state.character.health <= 1 }
            assertEquals(prepared.questRounds, lost.state.questRounds)
            assertEquals(prepared.experience, lost.state.experience)
            assertTrue(lost.state.wonEncounters.isEmpty())
            val resumed = restore(lost)
            if (affinity == 0) {
                assertNull(resumed.sparring)
                assertEquals(1, resumed.state.character.health)
            } else {
                assertEquals(SparringResult.Death, resumed.sparring!!.result)
                val recovered = restore(change(resumed.state,
                    GameAction.ReadBeforeSparring(resumed.sparring!!.boutId), resumed.sparring))
                assertEquals(weak, recovered.state)
            }
        }
    }

    @Test fun versionElevenContentFourKeepsTheEntirePreviousBattleAndDefaultsFirstVictoryRecords() {
        val prepared = prepare(content.openingTraining!!.sects.first()).state
        val partner = walk(prepared.copy(questRounds = prepared.questRounds - trial), "town_training_east")
        val old = act(change(partner, GameAction.BeginFormalBattle("formal_battle_sample", 853)),
            CombatAction.Attack(Force.LIGHT))
        val battle = old.sparring!!
        val json = SaveSnapshot.encode(old.state.copy(contentVersion = 4), battle.copy(fight = battle.fight.copy(
            explorationAtStart = partner.copy(contentVersion = 4))))
            .replace("\"schemaVersion\":12", "\"schemaVersion\":11")
        val restored = SaveSnapshot.restore(json, engine) as ActionResult.Display
        assertEquals(old.state, restored.state)
        assertEquals(old.sparring, restored.sparring)
        assertTrue(restored.state.wonEncounters.isEmpty())
    }

    private fun prepare(sect: OpeningSectDefinition): ActionResult.Changed {
        var state = change(null, GameAction.Start(Gender.FEMALE, engine.creation.balancedAttributes)).state
        state = change(walk(state, master), GameAction.AcceptQuest("training_message", "confirm_arrangement", 0)).state
        state = change(walk(state, "town_training_east"),
            GameAction.CompleteQuestObjective("training_message", "confirm_arrangement", 1)).state
        state = change(walk(state, master), GameAction.TurnInQuest("training_message", 1)).state
        state = change(state, GameAction.JoinSect("sample_master", sect.id)).state
        for (art in listOf("basic_unarmed", sect.unarmedArtId)) {
            state = change(state, GameAction.LearnMartialArt("sample_master", art, 1)).state
        }
        state = change(state, GameAction.AcceptQuest("sample_sect_introduction", "confirm_trial", 0)).state
        state = change(state, GameAction.CompleteQuestObjective("sample_sect_introduction", "confirm_trial", 1)).state
        state = change(state, GameAction.TurnInQuest("sample_sect_introduction", 1)).state
        state = change(state, accept).state
        state = walk(state, "town_mending_stall")
        val coins = state.coins
        for (item in listOf("traveler_coat", "cloth_wristguard", "cloth_shoes")) {
            state = change(state, GameAction.BuyItem("town_seamstress", item)).state
            state = change(state, GameAction.Equip(item)).state
        }
        assertEquals(coins - 16, state.coins)
        state = change(state, GameAction.Equip("sample_light_wood_staff")).state
        val atPlatform = walk(state, platform)
        val inspected = engine.dispatch(atPlatform, GameAction.InspectLocation) as ActionResult.Display
        return ActionResult.Changed(inspected.state, inspected.exploration)
    }

    private fun walk(state: GameState, locationId: String): GameState {
        val target = content.locations.single { it.id == locationId }.let { WorldPosition(it.sceneId, it.tile) }
        val queue = ArrayDeque<GameState>().apply { add(state) }
        val seen = mutableSetOf(state.position)
        while (queue.isNotEmpty()) {
            val next = queue.removeFirst()
            if (next.position == target) return next
            for (direction in Direction.entries) {
                val moved = engine.dispatch(next, GameAction.Move(direction)) as? ActionResult.Changed ?: continue
                if (seen.add(moved.state.position)) queue.add(moved.state)
            }
        }
        error("No route to $locationId")
    }

    private fun change(state: GameState?, action: GameAction, battle: SavedSparring? = null): ActionResult.Changed =
        engine.dispatch(state, action, battle).let { check(it is ActionResult.Changed) { "$action: $it" }; it }
    private fun act(saved: ActionResult.Changed, action: CombatAction): ActionResult.Changed {
        val battle = saved.sparring!!
        return change(saved.state, GameAction.ActInBattle(battle.boutId, battle.fight.rounds.size + 1, action), battle)
    }
    private fun terminal(start: ActionResult.Changed): ActionResult.Changed {
        var current = start
        repeat(50) {
            if (current.sparring == null || current.sparring?.result != null) return current
            current = act(current, CombatAction.Attack())
        }
        error("Trial exceeded 50 rounds")
    }
    private fun winning(state: GameState, tokenOnly: Boolean = false): ActionResult.Changed = (0L..500L).asSequence()
        .map { seed ->
            val start = change(state, GameAction.BeginFormalBattle(trial, seed))
            terminal(start).also { result ->
                if (tokenOnly && (result.sparring?.result as? SparringResult.Victory)?.loot == mapOf("trial_token" to 1)) {
                    evidence("winning-start", start)
                }
            }
        }
        .first { val result = it.sparring?.result as? SparringResult.Victory
            result != null && (!tokenOnly || result.loot == mapOf("trial_token" to 1)) }
    private fun restore(result: ActionResult.Changed): ActionResult.Changed {
        val read = SaveSnapshot.restore(SaveSnapshot.encode(result.state, result.sparring), engine) as ActionResult.Display
        return ActionResult.Changed(read.state, read.exploration, read.sparring)
    }
    private fun evidence(name: String, result: ActionResult.Changed) {
        System.getenv("BAIJIN_T11_EVIDENCE")?.let { directory ->
            File(directory, "$name.json").writeText(SaveSnapshot.encode(result.state, result.sparring))
        }
    }
}
