package com.baijin.game.core

import com.baijin.game.core.content.ChallengeReply
import com.baijin.game.core.content.SparringDefenseDefinition
import com.baijin.game.core.content.SparringOpponentDefinition
import com.baijin.game.core.content.loadBundledSample
import kotlinx.serialization.json.Json
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class DispositionTest {
    private val content = loadBundledSample()
    private val engine = GameEngine(content) { 44 }
    private val opening = (engine.dispatch(null, GameAction.Start(Gender.MALE, engine.creation.balancedAttributes)) as ActionResult.Changed).state

    @Test
    fun inspectingEitherChallengerUsesTheSameGearAndStatsAsStartingWithoutAnAssignment() {
        for (npc in listOf("sample_master", "town_constable")) {
            val place = atNpc(opening, npc)
            val view = engine.dispatch(place, GameAction.InspectLocation) as ActionResult.Display
            val challenge = checkNotNull(view.exploration.npcChallenge)
            val stats = checkNotNull(challenge.opponent.challengeStats(content.items))
            assertEquals(place, view.state)
            assertEquals("${npc}_challenge", challenge.id)
            assertTrue(challenge.id in view.exploration.formalBattleIds)
            val action = GameAction.BeginFormalBattle(challenge.id, 2)
            assertEquals(ActionResult.Blocked(ActionRequirement.SparringUnavailable), engine.dispatch(opening, action))
            assertEquals(ActionResult.Blocked(ActionRequirement.SparringUnavailable),
                engine.dispatch(place.copy(character = place.character.copy(health = 0)), action))
            val start = changed(place, action)
            assertEquals(place, start.state)
            val fighter = checkNotNull(start.sparring).fight.opponent
            val reply = checkNotNull(challenge.challengeReply(checkNotNull(start.sparring).fight, content.items))
            assertEquals(stats.reply(0, fighter.innerPower), reply)
            assertEquals(if (npc == "sample_master") 1 else 2, reply.variance)
            assertEquals(50, fighter.luck)
            assertEquals(stats.power, fighter.attack.power)
            assertEquals(stats.hitBonus, fighter.attack.hitBonus)
            assertEquals(stats.defense, fighter.defense)
            assertEquals(24, fighter.strength)
            assertEquals(50 + 5 * stats.profile.constitution, fighter.health)
            assertEquals(20 + 5 * stats.profile.constitution, fighter.innerPower)
            assertEquals(0, challenge.firstVictoryExperience)
            assertTrue(challenge.requiredLoot.isEmpty() && challenge.lootGroups.all { it.items.isEmpty() })
            assertNull(challenge.opponent.move)
            if (npc == "sample_master") {
                assertEquals(8 to 2, stats.martialTier to stats.attackTier)
                assertEquals(180 to 150, fighter.health to fighter.innerPower)
                assertEquals(22 to 22, fighter.agility to stats.profile.insight)
                assertEquals(39 to 470, stats.power to stats.nominalCriticalBasisPoints)
                assertEquals(SparringDefenseDefinition(18, 6, 3), fighter.defense)
                assertNull(fighter.weaponType)
                assertEquals(listOf(0, 0, 20, 0, 0, 20), (0..5).map { stats.reply(it, 150).innerPowerCost })
                assertEquals(ChallengeReply(49, 20, 470), stats.reply(2, 20))
                assertEquals(ChallengeReply(39, 0, 470), stats.reply(2, 19))
            } else {
                assertEquals(4 to 3, stats.martialTier to stats.attackTier)
                assertEquals(160 to 130, fighter.health to fighter.innerPower)
                assertEquals(25 to 20, fighter.agility to stats.profile.insight)
                assertEquals(41 to 455, stats.power to stats.nominalCriticalBasisPoints)
                assertEquals(WeaponType.SWORD, fighter.weaponType)
                assertEquals(4, fighter.attack.hitBonus)
                assertEquals(SparringDefenseDefinition(10, 4, 8), fighter.defense)
                assertEquals(ChallengeReply(51, 20, 455), stats.reply(0, 20))
                assertEquals(ChallengeReply(41, 0, 455), stats.reply(0, 19))
                assertEquals(ChallengeReply(41, 0, 455), stats.reply(1, 130))
                val unarmed = checkNotNull(challenge.opponent.challengeStats(content.items, equippedWeapon = null))
                assertEquals(3 to 2, unarmed.martialTier to unarmed.attackTier)
                assertEquals(33 to 440, unarmed.power to unarmed.nominalCriticalBasisPoints)
                assertEquals(0, unarmed.hitBonus)
                assertEquals(SparringDefenseDefinition(7, 4, 8), unarmed.defense)
                assertEquals(ChallengeReply(33, 0, 440), unarmed.reply(0, 130))
            }
        }
        assertEquals(2, content.formalBattles.count { it.opponent.challenge != null })
    }

    @Test
    fun opponentsChargeOnTheirScheduledRepliesAcrossReloads() {
        val durable = opening.copy(character = opening.character.copy(
            health = 720, maxHealth = 720, effectiveMaxHealth = 720,
        ))
        val schedules = mapOf(
            "sample_master" to listOf(150, 150, 130, 130, 130, 110),
            "town_constable" to listOf(110, 110, 110, 110, 110, 110),
        )
        for ((npc, expectedBalances) in schedules) {
            var active = begin(durable, npc, strength = 7)
            for ((index, balance) in expectedBalances.withIndex()) {
                val saved = checkNotNull(active.sparring)
                val restored = engine.restoreSavedGame(active.state, restart(saved)) as ActionResult.Display
                active = engine.dispatch(restored.state, GameAction.AttackSparring(saved.boutId, index + 1),
                    restored.sparring) as ActionResult.Changed
                val fight = checkNotNull(active.sparring).fight
                val reply = fight.rounds.last().strikes.last()
                assertEquals(balance, fight.opponent.innerPower)
                assertEquals(SparringSide.OPPONENT, reply.attacker)
                assertEquals(balance.takeIf { it != saved.fight.opponent.innerPower }, reply.attackerInnerPower)
                assertNull(reply.moveId)
                assertNull(reply.defenderEffectiveMaxHealth)
            }
        }
    }

    @Test
    fun chargedReplySpendsOnDodgeAndParryAndRespectsTheCriticalBoundary() {
        val active = begin(opening, "town_constable", strength = 7)
        val fight = checkNotNull(active.sparring).fight
        val profile = checkNotNull(active.exploration.npcChallenge)
        val charge = checkNotNull(profile.challengeReply(fight, content.items))
        fun play(hit: Int, parry: Int, critical: Int = 9999): SparringState {
            val chances = listOf(99, hit, parry).iterator()
            return fight.settleRound(3, challengeReply = charge) { range ->
                when (range) {
                    0..99 -> chances.next()
                    0..9999 -> critical
                    else -> { assertEquals(-2..2, range); 0 }
                }
            }
        }
        for ((state, outcome) in listOf(play(99, 50) to StrikeOutcome.DODGED, play(0, 0) to StrikeOutcome.PARRIED)) {
            assertEquals(outcome, state.rounds.last().strikes.last().outcome)
            assertEquals(110, state.opponent.innerPower)
        }
        assertEquals(51, play(20, 50, 455).rounds.last().strikes.last().damage)
        assertEquals(77, play(20, 50, 454).rounds.last().strikes.last().damage)
        val escaped = fight.settleRound(3, CombatAction.Flee, challengeReply = charge) { 0 }
        assertEquals(130, escaped.opponent.innerPower)
    }

    @Test
    fun aDecisiveHitAwaitsDispositionAndCannotBeRestoredAsASavedRound() {
        val started = begin(opening, "sample_master")
        val pending = win(started)
        assertEquals(SparringOutcome.VICTORY, pending.battle.fight.outcome)
        assertEquals(started.state.story, pending.state.story)
        assertNotNull(pending.exploration.disposition)
        assertTrue("师门接引" in checkNotNull(pending.exploration.disposition).closedQuestNames)
        assertEquals(ActionResult.Blocked(ActionRequirement.InvalidSparring),
            engine.restoreSavedGame(pending.state, pending.battle))
        assertTrue(engine.restoreSavedGame(started.state, started.sparring) is ActionResult.Display)

        val spared = resolve(pending, Disposition.SPARE)
        assertEquals(started.state.story, spared.state.story)
        assertNotNull(spared.exploration.dialogue)
        assertNull(spared.sparring)
        val wrongSelection = GameAction.ResolveDisposition(pending.battle.boutId, Disposition.KILL)
        assertEquals(ActionResult.Blocked(ActionRequirement.SparringChanged), engine.dispatch(spared.state, wrongSelection))
    }

    @Test
    fun theLastSavedRoundReplaysTheSameHitAndOnlyTheChosenOutcomeSurvivesRestart() {
        for (npc in listOf("sample_master", "town_constable")) {
            for (firstHit in listOf(true, false)) {
                val start = begin(opening, npc, if (firstHit) 220 else 100)
                val last = if (firstHit) start else attack(start) as ActionResult.Changed
                val saved = checkNotNull(last.sparring)
                val pending = attack(last) as ActionResult.PendingDisposition
                val challenge = checkNotNull(last.exploration.npcChallenge)
                assertNull(challenge.challengeReply(pending.battle.fight, content.items))
                if (!firstHit) assertEquals(0, challenge.challengeReply(saved.fight, content.items)?.innerPowerCost)
                assertEquals(if (firstHit) 1 else 2, pending.round.number)
                assertEquals(SparringSide.PLAYER, pending.round.strikes.single().attacker)
                assertEquals(last.state, pending.state)
                assertEquals(last.exploration.challengeImpact(), pending.exploration.challengeImpact())
                val resumed = engine.restoreSavedGame(last.state, restart(saved)) as ActionResult.Display
                val replay = engine.dispatch(resumed.state, GameAction.AttackSparring(saved.boutId, pending.round.number), resumed.sparring)
                assertEquals(pending, replay)
                assertEquals(ActionResult.Blocked(ActionRequirement.InvalidSparring),
                    engine.restoreSavedGame(pending.state, restart(pending.battle)))
                for (choice in Disposition.entries) {
                    val chosen = resolve(pending, choice)
                    val after = engine.restoreSavedGame(Json.decodeFromString<GameState>(Json.encodeToString(chosen.state))) as ActionResult.Display
                    assertEquals(chosen.state, after.state)
                    assertEquals(DispositionReceipt(challenge.id, choice, pending.round), after.state.lastSparring?.disposition)
                    assertNull(after.sparring)
                    assertEquals(saved.boutId, after.state.lastSparring?.boutId)
                    assertEquals(start.state.position, after.state.position)
                    assertEquals(start.state.inventory, after.state.inventory)
                    assertEquals(start.state.questRounds, after.state.questRounds)
                    assertEquals(start.state.experience, after.state.experience)
                    assertEquals(start.state.potential, after.state.potential)
                    assertEquals(choice == Disposition.KILL, npc in after.state.story.deaths)
                    assertEquals(choice == Disposition.SPARE, after.exploration.dialogue?.npc?.id == npc)
                    assertEquals(choice == Disposition.SPARE, after.exploration.npcMarkers.any { it.id == npc })
                    val stale = GameAction.ResolveDisposition(saved.boutId, choice)
                    assertEquals(ActionResult.Blocked(ActionRequirement.SparringChanged), engine.dispatch(after.state, stale))
                    val again = engine.dispatch(after.state, GameAction.BeginFormalBattle(saved.fight.encounterId, 2))
                    if (choice == Disposition.SPARE) {
                        assertEquals(saved.fight.opponent.maxHealth, (again as ActionResult.Changed).sparring?.fight?.opponent?.health)
                    } else assertEquals(ActionResult.Blocked(ActionRequirement.SparringUnavailable), again)
                }
            }
        }
    }

    @Test
    fun escapingAChallengeSkipsDispositionAndKeepsServicesOpen() {
        for (npc in listOf("sample_master", "town_constable")) {
            val start = begin(opening, npc)
            val saved = checkNotNull(start.sparring)
            val action = GameAction.ActInBattle(saved.boutId, 1, CombatAction.Flee)
            val result = engine.dispatch(start.state, action, saved) as ActionResult.Changed
            assertNull(result.sparring)
            assertNull(result.exploration.disposition)
            assertNotNull(result.state.lastSparring?.escapeNotice)
            assertEquals(start.state, result.state.copy(lastSparring = null))
            assertEquals(npc, result.exploration.dialogue?.npc?.id)
        }
    }

    @Test
    fun bothLossThresholdsUseCurrentAffinityAndDeathRestoresTheWholePreBattleState() {
        for ((npc, threshold) in mapOf("sample_master" to -45, "town_constable" to -40)) {
            for (affinity in listOf(0, threshold, threshold - 1)) {
                val place = atNpc(opening, npc).copy(
                    character = opening.character.copy(health = 1), affinities = mapOf(npc to affinity),
                    inventory = mapOf("ration" to 3), gameTime = 42,
                )
                val start = changed(place, GameAction.BeginFormalBattle("${npc}_challenge", 2))
                val lost = attack(start) as ActionResult.Changed
                assertEquals(place.story, lost.state.story)
                assertNull(lost.exploration.disposition)
                if (affinity == threshold - 1) {
                    val dead = restart(checkNotNull(lost.sparring))
                    assertEquals(SparringResult.Death, dead.result)
                    val restored = engine.restoreSavedGame(lost.state, dead) as ActionResult.Display
                    val read = engine.dispatch(restored.state, GameAction.ReadBeforeSparring(dead.boutId), restored.sparring)
                    assertEquals(place, (read as ActionResult.Changed).state)
                } else {
                    assertNull(lost.sparring)
                    assertEquals(1, lost.state.character.health)
                    assertEquals(place.position, lost.state.position)
                    assertEquals(npc, lost.exploration.dialogue?.npc?.id)
                    assertNotNull(lost.state.lastSparring?.sparedNotice)
                }
            }
        }
    }

    @Test
    fun legacyRoundsKeepTheirActualOpponentAndCannotResumeWithMismatchedIdentities() {
        val legacy = mapOf(
            "sample_master" to SparringOpponentDefinition(11, 9, 68, 28, SparringDefenseDefinition(18, 6)),
            "town_constable" to SparringOpponentDefinition(10, 9, 55, 16, SparringDefenseDefinition(10, 4)),
        )
        val oldEngine = GameEngine(content.copy(formalBattles = content.formalBattles.map { battle ->
            legacy[battle.npcId]?.let { battle.copy(opponent = it) } ?: battle
        }))
        for (npc in legacy.keys) {
            val start = oldEngine.dispatch(atNpc(opening, npc), GameAction.BeginFormalBattle("${npc}_challenge", 2)) as ActionResult.Changed
            val saved = restart(checkNotNull(start.sparring))
            val restored = engine.restoreSavedGame(start.state, saved) as ActionResult.Display
            assertEquals(saved, restored.sparring)
            assertNull(checkNotNull(restored.exploration.npcChallenge).challengeReply(saved.fight, content.items))
            val next = GameAction.AttackSparring(saved.boutId, 1)
            val expected = oldEngine.dispatch(start.state, next, saved) as ActionResult.Changed
            val continued = engine.dispatch(restored.state, next, restored.sparring) as ActionResult.Changed
            assertEquals(expected.sparring, continued.sparring)
            assertEquals(expected.state, continued.state)
            assertEquals(ActionResult.Blocked(ActionRequirement.InvalidSparring),
                engine.restoreSavedGame(start.state, saved.copy(fight = saved.fight.copy(opponentId = "town_chief"))))
            val stale = start.state.copy(lastSparring = SparringReceipt(saved.boutId))
            assertEquals(ActionResult.Blocked(ActionRequirement.InvalidSparring), engine.restoreSavedGame(stale, saved))
        }
    }

    @Test
    fun masterPreviewAndClosureRespectIntroductionAndTrialAlreadyTurnedIn() {
        val introduction = "sample_sect_introduction"
        val trial = "training_yard_trial"
        val introduced = introduced()
        val finished = introduced.copy(trialTurnedIn = true,
            questRounds = introduced.questRounds + (trial to QuestRound(1, "win_trial", QuestStage.TURNED_IN)))
        for (before in listOf(opening, introduced, finished)) {
            val pending = win(begin(before, "sample_master"))
            val impact = checkNotNull(pending.exploration.challengeImpact())
            val closing = checkNotNull(pending.exploration.disposition).closedQuestNames
            assertEquals(before == opening, "师门接引" in closing)
            assertEquals(before != finished, "校场试武" in closing)
            assertTrue(when (before) {
                opening -> "师门接引和后续的校场试武将关闭" in impact
                introduced -> "校场试武将无法交付" in impact
                else -> "试武通路保留" in impact
            })
            val result = resolve(pending, Disposition.KILL)
            assertEquals(before == opening, introduction in result.state.story.closedQuests)
            assertEquals(before != finished, trial in result.state.story.closedQuests)
            assertEquals(before != opening, result.exploration.sectPreparation?.unlocked)
            assertEquals(before.questRounds, result.state.questRounds)
            assertEquals(before.martialTraining, result.state.martialTraining)
            assertEquals(before.inventory, result.state.inventory)
            assertEquals(before.trialTurnedIn, result.state.trialTurnedIn)
            assertTrue(engine.restoreSavedGame(result.state) is ActionResult.Display)
            if (before == finished) {
                assertEquals(PursuitStatus.WANTED, result.exploration.pursuit?.status)
                val paid = changed(atNpc(result.state, "town_chief"), GameAction.PayRestitution("challenge_master_killed"))
                assertEquals(PursuitStatus.AVAILABLE, paid.exploration.pursuit?.status)
                assertEquals(result.state.story.closedQuests, paid.state.story.closedQuests)
            }
        }
    }

    @Test
    fun finalAttackCostAndConsequenceAreCommittedTogetherAndTheSameChoiceIsRepeatableFromPending() {
        val trained = introduced()
        val start = begin(trained.copy(character = trained.character.copy(
            maxInnerPower = Force.LIGHT.cost, innerPower = Force.LIGHT.cost)), "sample_master")
        val saved = checkNotNull(start.sparring)
        val attack = GameAction.ActInBattle(saved.boutId, 1, CombatAction.Attack(Force.LIGHT))
        val pending = engine.dispatch(start.state, attack, saved) as ActionResult.PendingDisposition
        val resumed = engine.restoreSavedGame(start.state, restart(saved)) as ActionResult.Display
        assertEquals(start.state.character.innerPower, resumed.state.character.innerPower)
        assertEquals(start.state.story, pending.state.story)
        assertEquals(start.state.character.innerPower - Force.LIGHT.cost, pending.state.character.innerPower)
        val selected = resolve(pending, Disposition.KILL)
        assertEquals(selected, resolve(pending, Disposition.KILL))
        assertEquals(pending.state.character.innerPower, selected.state.character.innerPower)
        assertEquals(-20, selected.state.story.reputation)
        assertEquals(setOf("challenge_master_killed"), selected.state.story.wantedIncidents)
        val oldChoice = GameAction.ResolveDisposition(saved.boutId, Disposition.SPARE)
        assertEquals(ActionResult.Blocked(ActionRequirement.SparringChanged), engine.dispatch(selected.state, oldChoice))
    }

    @Test
    fun constableDeparturePreservesAnActivePursuitButClosesNewAssignmentsAndReport() {
        val ready = opening.copy(trialTurnedIn = true, story = StoryState(herbDispute = HerbDisputeStage.REPORT, heardHerbCarrier = true))
        val assigned = changed(atNpc(ready, "town_constable"), GameAction.TalkToNpc("town_constable", 12))
        val round = checkNotNull(assigned.state.pursuitRound)
        val pending = win(begin(assigned.state, "town_constable"))
        val impact = checkNotNull(pending.exploration.challengeImpact())
        assertTrue("原线索和时限" in impact && "药材核查将无法交付" in impact)
        val spared = resolve(pending, Disposition.SPARE)
        assertEquals(assigned.state.story, spared.state.story)
        assertEquals(round, spared.state.pursuitRound)
        assertFalse(checkNotNull(spared.exploration.herbDispute).constableGone)
        val departed = resolve(pending, Disposition.KILL)
        assertEquals(round, departed.state.pursuitRound)
        assertEquals(PursuitStatus.ACTIVE, departed.exploration.pursuit?.status)
        assertTrue(checkNotNull(departed.exploration.herbDispute).constableGone)
        val place = content.locations.single { it.id == round.locationId }
        val target = departed.state.copy(position = WorldPosition(place.sceneId, checkNotNull(round.generatedTarget).spot.approach))
        val targetBattle = changed(target, GameAction.BeginFormalBattle(round.encounterId, 2))
        val victory = attack(targetBattle) as ActionResult.Changed
        assertEquals(round.copy(completed = true), victory.state.pursuitRound)
        assertEquals(ready.experience + round.experience, victory.state.experience)
        assertEquals(ready.potential + round.potential, victory.state.potential)
        assertEquals(PursuitStatus.ISSUER_GONE, victory.exploration.pursuit?.status)
        assertTrue(engine.restoreSavedGame(victory.state, victory.sparring) is ActionResult.Display)
    }

    @Test
    fun permanentDepartureClosesOnlyUpcomingServicesAndRestitutionClearsOneIncidentAtATime() {
        val starting = opening.copy(story = StoryState(reputation = 80), inventory = mapOf("ration" to 4))
        val constable = resolve(win(begin(starting, "town_constable")), Disposition.KILL)
        assertEquals(50, constable.state.story.reputation)
        assertEquals(setOf("challenge_constable_killed"), constable.state.story.wantedIncidents)
        assertNull(constable.exploration.dialogue)
        assertEquals(starting.experience, constable.state.experience)
        assertEquals(starting.potential, constable.state.potential)

        val master = resolve(win(begin(constable.state, "sample_master")), Disposition.KILL)
        val state = master.state
        assertEquals(30, state.story.reputation)
        assertEquals(2, state.story.wantedIncidents.size)
        assertEquals("sample_master", state.story.closedQuests["sample_sect_introduction"])
        val attempt = GameAction.AcceptQuest("training_message", "confirm_arrangement", 0)
        assertEquals(ActionResult.Blocked(ActionRequirement.NpcServicesClosed("师父")), engine.dispatch(state, attempt))
        val entrance = content.scenes.single { it.id == "east_fields" }.exits.single { it.requiresIntroduction }
        assertEquals(ActionResult.Blocked(ActionRequirement.NpcServicesClosed("师父")), engine.dispatch(
            state.copy(position = WorldPosition("east_fields", entrance.tile)), GameAction.Move(entrance.direction),
        ))

        val action = GameAction.PayRestitution("challenge_master_killed")
        assertEquals(ActionResult.Blocked(ActionRequirement.RestitutionUnavailable), engine.dispatch(state, action))
        val first = changed(atNpc(state, "town_chief"), action).state
        assertEquals(2, first.inventory["ration"])
        assertEquals(setOf("challenge_constable_killed"), first.story.wantedIncidents)
        assertEquals(ActionResult.Blocked(ActionRequirement.RestitutionUnavailable), engine.dispatch(first, action))
        val second = changed(first, GameAction.PayRestitution("challenge_constable_killed")).state
        assertNull(second.inventory["ration"])
        assertTrue(second.story.wantedIncidents.isEmpty())
        assertEquals(state.story.deaths, second.story.deaths)
        assertEquals(30, second.story.reputation)
        assertTrue(engine.restoreSavedGame(second) is ActionResult.Display)
    }

    private fun introduced() = opening.copy(
        questRounds = mapOf("sample_sect_introduction" to QuestRound(1, "confirm_trial", QuestStage.TURNED_IN)),
        martialTraining = MartialTrainingState("qingheng", mapOf(
            "basic_unarmed" to 1, "shouxian_palm" to 1, "sample_basic_staff" to 1, "sample_training_staff" to 1,
        )),
        inventory = mapOf("ration" to 2, "cloth_wristguard" to 1), experience = 39, potential = 21,
    )

    private fun atNpc(state: GameState, npcId: String): GameState {
        val actor = content.npcs.single { it.id == npcId }
        val place = content.locations.single { it.id == actor.locationId }
        return state.copy(position = WorldPosition(place.sceneId, place.tile))
    }

    // Deterministic high-stat fixtures isolate the disposition from combat balance.
    private fun begin(state: GameState, npcId: String, strength: Int = 220): ActionResult.Changed {
        val place = atNpc(state, npcId)
        val npc = content.npcs.single { it.id == npcId }
        val boosted = place.copy(character = place.character.copy(attributes = place.character.attributes.copy(strength = strength, agility = 40)))
        return changed(boosted, GameAction.BeginFormalBattle(npc.challengeEncounterId, 2))
    }

    private fun restart(saved: SavedSparring) = Json.decodeFromString<SavedSparring>(Json.encodeToString(saved))

    private fun attack(active: ActionResult.Changed): ActionResult {
        val fight = checkNotNull(active.sparring)
        return engine.dispatch(active.state, GameAction.AttackSparring(fight.boutId, fight.fight.rounds.size + 1), fight)
    }

    private fun win(started: ActionResult.Changed) = attack(started) as ActionResult.PendingDisposition

    private fun resolve(pending: ActionResult.PendingDisposition, disposition: Disposition) =
        engine.dispatch(pending.state, GameAction.ResolveDisposition(pending.battle.boutId, disposition), pending.battle) as ActionResult.Changed

    private fun changed(state: GameState, action: GameAction) = engine.dispatch(state, action) as ActionResult.Changed
}
