package com.baijin.game.core

import com.baijin.game.core.content.loadBundledSample
import com.baijin.game.core.content.pursuitEncounterId
import kotlinx.serialization.json.Json
import kotlin.random.Random
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class PursuitTest {
    private val content = loadBundledSample()
    private val engine = GameEngine(content) { 44 }
    private val config = checkNotNull(content.pursuit)
    private val pursuit = Pursuit(content)
    private val issuer = config.issuerNpcId
    private val opening = changed(null, GameAction.Start(Gender.MALE, engine.creation.balancedAttributes)).state
    private val seeds = generateSequence(0L) { it + 1 }

    @Test
    fun onlyTalkingAfterTrialAssignsAndTheRandomChoicePersists() {
        val before = atNpc(opening, issuer)
        assertNull(inspect(before).state.pursuitRound)
        assertTrue(engine.dispatch(before, GameAction.TalkToNpc(issuer, 1)) is ActionResult.Display)
        val ready = before.copy(trialTurnedIn = true, gameTime = 90)
        assertEquals(PursuitStatus.AVAILABLE, inspect(ready).exploration.pursuit?.status)
        for ((index, target) in config.candidateNpcIds.withIndex()) {
            val seed = seeds.first { Random(it).nextInt(config.candidateNpcIds.size) == index }
            val assigned = changed(ready, GameAction.TalkToNpc(issuer, seed))
            assertEquals(NpcOpening.PursuitAssignment, assigned.exploration.dialogue?.opening)
            val round = checkNotNull(assigned.state.pursuitRound)
            assertEquals(target, round.targetNpcId)
            assertEquals(90L, round.acceptedAt)
            val resumed = inspect(restart(assigned.state))
            assertEquals(round, resumed.state.pursuitRound)
            assertNotNull(resumed.exploration.pursuit?.placeName)
            assertTrue(engine.dispatch(resumed.state, GameAction.TalkToNpc(issuer, seed + 1)) is ActionResult.Display)
            val near = atPursuitTarget(resumed.state)
            val currentNpc = inspect(near).exploration
            assertEquals(target, currentNpc.dialogue?.npc?.id)
            assertEquals(round.generatedTarget?.name, currentNpc.dialogue?.npc?.name)
            assertEquals(round.generatedTarget?.name, resumed.exploration.pursuit?.targetName)
            assertTrue(currentNpc.npcMarkers.any { it.id == target })
            assertEquals(round.encounterId, currentNpc.npcChallenge?.id)
            assertNull(inspect(atNpc(ready, target)).exploration.dialogue)
        }
    }

    @Test
    fun generatedTargetCanBeMetFromAnotherSideUntilExpiry() {
        val ready = atNpc(opening, issuer).copy(trialTurnedIn = true)
        val round = seeds.take(256).map { checkNotNull(pursuit.assign(ready, issuer, it).pursuitRound) }
            .first { it.generatedTarget?.spot?.occupied == Tile(1, 10) }
        val generated = checkNotNull(round.generatedTarget)
        val side = listOf(Tile(1, 9), Tile(2, 10)).single { it != generated.spot.approach }
        val state = ready.copy(pursuitRound = round, position = WorldPosition("west_orchard", side))
        val action = GameAction.InspectNpc(round.targetNpcId)
        val contact = engine.dispatch(state, action) as ActionResult.Display
        assertEquals(generated.name, contact.exploration.dialogue?.npc?.name)
        val battle = changed(contact.state, GameAction.BeginFormalBattle(round.encounterId))
        assertEquals(round.targetNpcId, battle.sparring?.fight?.opponentId)
        assertEquals(ActionResult.Blocked(ActionRequirement.QuestLocation),
            engine.dispatch(state.copy(gameTime = 1200), action))
    }

    @Test
    fun assigningOneProfileCanGenerateDifferentNamesAndPositionsInEverySearchArea() {
        val ready = atNpc(opening, issuer).copy(trialTurnedIn = true)
        val profile = config.candidateNpcIds.first()
        val rounds = (0L..255L).map { seed ->
            checkNotNull(changed(ready, GameAction.TalkToNpc(issuer, seed)).state.pursuitRound)
        }.filter { it.targetNpcId == profile }
        assertEquals(config.spawnAreas.map { it.locationId }.toSet(), rounds.map { it.locationId }.toSet())
        assertTrue(rounds.mapNotNull { it.generatedTarget?.name }.distinct().size > 20)

        for ((area, targets) in rounds.groupBy { it.locationId }) {
            assertTrue(area, targets.mapNotNull { it.generatedTarget?.spot?.occupied }.distinct().size > 1)
            val round = targets.first()
            val generated = checkNotNull(round.generatedTarget)
            val near = atPursuitTarget(ready.copy(pursuitRound = round))
            val direction = Direction.entries.single { near.position.tile.step(it) == generated.spot.occupied }
            assertEquals(ActionResult.Blocked(ActionRequirement.PathBlocked), engine.dispatch(near, GameAction.Move(direction)))
            assertNull(inspect(near.copy(gameTime = 1200)).exploration.dialogue)
            val battle = checkNotNull(changed(near, GameAction.BeginFormalBattle(round.encounterId, 2)).sparring)
            assertEquals(generated.name, battle.fight.opponentName)
            assertTrue(engine.restoreSavedGame(restart(near), battle) is ActionResult.Display)
            val altered = round.copy(generatedTarget = generated.copy(name = "虚构的无效名字"))
            assertTrue(engine.restoreSavedGame(near.copy(pursuitRound = altered)) is ActionResult.Blocked)
        }
    }

    @Test
    fun signingWindowAndAllTierTransitionsUseTheSavedAssignmentTime() {
        fun talkAt(state: GameState, elapsed: Long) = engine.dispatch(atNpc(state, issuer).copy(gameTime = elapsed),
            GameAction.TalkToNpc(issuer, 431))

        for (tier in 1..10) {
            val before = withRound(tier)
            assertTrue(talkAt(before, 1199) is ActionResult.Display)
            val reassigned = talkAt(before, 1200) as ActionResult.Changed
            assertEquals((tier - 1).coerceAtLeast(1), reassigned.state.pursuitRound?.tier)
            assertEquals(1200L, reassigned.state.pursuitRound?.acceptedAt)
            val completed = before.copy(pursuitRound = before.pursuitRound?.copy(completed = true))
            assertTrue(talkAt(completed, 300) is ActionResult.Display)
            val next = talkAt(completed, 301) as ActionResult.Changed
            assertEquals(if (tier == 10) 2 else tier + 1, next.state.pursuitRound?.tier)
        }

        for ((draw, expectedExperience) in listOf(0 to 400, 79 to 795)) {
            val seed = seeds.first {
                val random = Random(it)
                random.nextInt(config.candidateNpcIds.size)
                random.nextInt(80) == draw
            }
            val finished = withRound(4).let { it.copy(pursuitRound = it.pursuitRound?.copy(completed = true), gameTime = 301) }
            val round = checkNotNull(changed(atNpc(finished, issuer), GameAction.TalkToNpc(issuer, seed)).state.pursuitRound)
            assertEquals(expectedExperience, round.experience)
            assertEquals(expectedExperience / 4, round.potential)
        }
    }

    @Test
    fun onlyNewTierTenAssignmentsWithFourDistinctSealsGetTheBonus() {
        val tokens = content.sectTokenItems.values.toList()
        for (tier in 1..10) {
            val previous = if (tier == 1) opening.copy(trialTurnedIn = true) else withRound(tier - 1).let {
                it.copy(pursuitRound = it.pursuitRound!!.copy(completed = true), gameTime = 301)
            }
            fun assigned(count: Int): GameState {
                val state = atNpc(previous.copy(inventory = tokens.take(count).associateWith { 4 }), issuer)
                return changed(state, GameAction.TalkToNpc(issuer, 431)).state
            }
            val ordinary = checkNotNull(assigned(0).pursuitRound)
            assertEquals(tier, ordinary.tier)
            assertEquals(10, ordinary.totalCoins)
            for (count in listOf(1, 3, 4, 5, 6)) {
                val state = assigned(count)
                val round = checkNotNull(inspect(restart(state)).exploration.pursuit?.round)
                val bonus = if (tier == 10 && count >= 4) 5000 else 0
                assertEquals(ordinary.copy(bonusCoins = bonus), round)
                assertEquals(10, round.lootCoins)
                assertEquals(10 + bonus, round.totalCoins)
            }
        }
    }

    @Test
    fun expiryClearsTheBonusAndOnlyAFreshTierTenAssignmentCanEarnItAgain() {
        val tokens = content.sectTokenItems.values.take(4).associateWith { 1 }
        val nine = withRound(9)
        fun next(state: GameState, time: Long) = changed(atNpc(state, issuer).copy(gameTime = time),
            GameAction.TalkToNpc(issuer, 123)).state
        val ten = next(nine.copy(inventory = tokens, pursuitRound = nine.pursuitRound!!.copy(completed = true)), 301)
        val round = checkNotNull(ten.pursuitRound)
        assertEquals(5010, round.totalCoins)
        val expired = atPursuitTarget(ten.copy(gameTime = 1501))
        assertEquals(ActionResult.Blocked(ActionRequirement.SparringUnavailable),
            engine.dispatch(expired, GameAction.BeginFormalBattle(round.encounterId)))
        val lower = next(expired, 1501)
        val reissued = checkNotNull(lower.pursuitRound)
        assertEquals(9, reissued.tier)
        assertEquals(10, reissued.totalCoins)
        assertEquals(ten.coins, lower.coins)
        val newTen = next(lower.copy(pursuitRound = reissued.copy(completed = true)), 1802)
        assertEquals(5010, newTen.pursuitRound!!.totalCoins)
        for (bad in listOf(ten.copy(pursuitRound = round.copy(bonusCoins = 5001)),
            lower.copy(pursuitRound = reissued.copy(bonusCoins = 5000)))) {
            assertEquals(ActionResult.Blocked(ActionRequirement.InvalidQuestState), engine.restoreSavedGame(bad))
        }
    }

    @Test
    fun beginningAt1199CanFinishAndPaysOnceAcrossResultRestore() {
        val ready = withRound(5, experience = 795).copy(gameTime = 1199, experience = 900, potential = 50)
        val round = checkNotNull(ready.pursuitRound)
        val atTarget = atNpc(ready, round.targetNpcId).let { state ->
            state.copy(character = state.character.copy(attributes = state.character.attributes.copy(strength = 125)))
        }
        val wrongTier = GameAction.BeginFormalBattle(pursuitEncounterId(round.targetNpcId, 6), 0)
        assertEquals(ActionResult.Blocked(ActionRequirement.SparringUnavailable), engine.dispatch(atTarget, wrongTier))
        val start = GameAction.BeginFormalBattle(round.encounterId, 2)
        assertEquals(ActionResult.Blocked(ActionRequirement.SparringUnavailable), engine.dispatch(atTarget.copy(gameTime = 1200), start))
        var current = changed(atTarget, start)
        repeat(10) {
            val saved = checkNotNull(current.sparring)
            if (saved.result == null) current = changed(current.state,
                GameAction.ActInBattle(saved.boutId, saved.fight.rounds.size + 1, CombatAction.Attack()), saved)
        }
        val saved = checkNotNull(current.sparring)
        val win = saved.result as SparringResult.Victory
        assertEquals(10, win.coinsGranted)
        assertEquals(ready.coins + 10, current.state.coins)
        assertEquals(795, win.experienceGranted)
        assertEquals(198, win.potentialGranted)
        assertEquals(1695, current.state.experience)
        assertEquals(248, current.state.potential)
        assertEquals(1199L, current.state.gameTime)
        assertTrue(checkNotNull(current.state.pursuitRound).completed)
        assertNull(current.exploration.dialogue)
        val restored = engine.restoreSavedGame(restart(current.state),
            Json.decodeFromString<SavedSparring>(Json.encodeToString(SavedSparring.serializer(), saved))) as ActionResult.Display
        val confirmed = changed(restored.state, GameAction.ClaimSparringLoot(saved.boutId), restored.sparring)
        assertEquals(ready.coins + 10, confirmed.state.coins)
        assertEquals(1695, confirmed.state.experience)
        assertEquals(248, confirmed.state.potential)
        assertEquals(ActionResult.Blocked(ActionRequirement.SparringChanged),
            engine.dispatch(confirmed.state, GameAction.ClaimSparringLoot(saved.boutId)))
    }

    @Test
    fun newAndLegacyTargetsAreReachableFromTheConstableWithoutTokensOrSideQuests() {
        val from = atNpc(opening, issuer).copy(trialTurnedIn = true)
        val legacyRounds = config.candidateNpcIds.map { id ->
            PursuitRound(1, id, content.npcs.single { it.id == id }.locationId, pursuitEncounterId(id, 1), 0, 80)
        }
        val generatedRounds = config.spawnAreas.map { area ->
            seeds.map { pursuit.assign(from, issuer, it).pursuitRound }.filterNotNull().first { it.locationId == area.locationId }
        }
        for (round in legacyRounds + generatedRounds) {
            val initial = from.copy(pursuitRound = round)
            val visited = mutableSetOf(initial.position)
            val queue = ArrayDeque(listOf(initial))
            val target = if (round.generatedTarget == null) atNpc(from, round.targetNpcId).position
                else atPursuitTarget(initial).position
            var duration: Long? = null
            while (queue.isNotEmpty() && duration == null) {
                val state = queue.removeFirst()
                if (state.position == target) duration = state.gameTime
                else for (direction in Direction.entries) {
                    val step = engine.dispatch(state, GameAction.Move(direction)) as? ActionResult.Changed ?: continue
                    if (visited.add(step.state.position)) queue.addLast(step.state)
                }
            }
            assertTrue("${round.locationId} reachable in $duration units", duration != null && duration <= 80)
            val occupied = round.generatedTarget?.spot?.occupied
                ?: content.locations.single { it.id == round.locationId }.objectTile
            val direction = Direction.entries.single { target.tile.step(it) == occupied }
            assertEquals(ActionResult.Blocked(ActionRequirement.PathBlocked),
                engine.dispatch(initial.copy(position = target), GameAction.Move(direction)))
            assertFalse(inspect(from.copy(position = target)).exploration.npcMarkers.any { it.id == round.targetNpcId })
        }
    }

    @Test
    fun eachTierUsesTheCorrectWeightedLootBoundary() {
        for (tier in 1..10) {
            val encounter = checkNotNull(pursuit.encounter(pursuitEncounterId(config.candidateNpcIds.first(), tier)))
            val (rows, ids) = when (tier) {
                in 1..3 -> listOf(50L, 25, 15, 6, 4) to listOf(null, "wound_balm", "leather_headband", "short_edge_sword", "square_training_saber")
                in 4..7 -> listOf(60L, 23, 12, 5) to listOf(null, "tied_handguard", "ironbound_staff", "broad_sword")
                else -> listOf(57L, 20, 15, 5, 3) to listOf(null, "road_leather_armour", "narrow_long_saber", "heavy_boots", "plated_coat")
            }
            var lo = 0L
            for ((weight, item) in rows.zip(ids)) {
                val expected = item?.let { mapOf(it to 1) }.orEmpty()
                assertEquals(expected, encounter.drawLoot(opening) { lo })
                assertEquals(expected, encounter.drawLoot(opening) { lo + weight - 1 })
                lo += weight
            }
            assertEquals(100L, lo)
            assertEquals(60 + 4 * tier, encounter.opponent.maxHealth)
            assertEquals(30 + 2 * tier, encounter.opponent.maxInnerPower)
        }
    }

    private fun withRound(tier: Int, experience: Int = 80 * tier): GameState {
        val target = content.npcs.single { it.id == config.candidateNpcIds.first() }
        return opening.copy(trialTurnedIn = true,
            pursuitRound = PursuitRound(tier, target.id, target.locationId, pursuitEncounterId(target.id, tier), 0, experience))
    }

    private fun atNpc(state: GameState, id: String): GameState {
        val locationId = content.npcs.single { it.id == id }.locationId
        val location = content.locations.single { it.id == locationId }
        return state.copy(position = WorldPosition(location.sceneId, location.tile))
    }

    private fun atPursuitTarget(state: GameState): GameState {
        val round = checkNotNull(state.pursuitRound)
        val place = content.locations.single { it.id == round.locationId }
        return state.copy(position = WorldPosition(place.sceneId, checkNotNull(round.generatedTarget).spot.approach))
    }

    private fun restart(state: GameState) = Json.decodeFromString<GameState>(Json.encodeToString(GameState.serializer(), state))

    private fun inspect(state: GameState) = engine.dispatch(state, GameAction.InspectLocation) as ActionResult.Display

    private fun changed(state: GameState?, action: GameAction, battle: SavedSparring? = null) =
        engine.dispatch(state, action, battle) as ActionResult.Changed
}
