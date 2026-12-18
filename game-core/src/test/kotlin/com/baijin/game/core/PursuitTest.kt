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
            val near = atNpc(resumed.state, target)
            val currentNpc = inspect(near).exploration
            assertEquals(target, currentNpc.dialogue?.npc?.id)
            assertTrue(currentNpc.npcMarkers.any { it.id == target })
            assertEquals(round.encounterId, currentNpc.npcChallenge?.id)
            assertNull(inspect(atNpc(ready, target)).exploration.dialogue)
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
        assertEquals(1695, confirmed.state.experience)
        assertEquals(248, confirmed.state.potential)
        assertEquals(ActionResult.Blocked(ActionRequirement.SparringChanged),
            engine.dispatch(confirmed.state, GameAction.ClaimSparringLoot(saved.boutId)))
    }

    @Test
    fun candidatesAreReachableFromTheConstableWithoutAnyTokenOrSideQuest() {
        val from = atNpc(opening, issuer).copy(trialTurnedIn = true)
        val startingPositions = config.candidateNpcIds.associateWith { atNpc(from, it).position }
        for (id in config.candidateNpcIds) {
            val round = PursuitRound(1, id, content.npcs.single { it.id == id }.locationId, pursuitEncounterId(id, 1), 0, 80)
            val initial = from.copy(pursuitRound = round)
            val visited = mutableSetOf(initial.position)
            val queue = ArrayDeque(listOf(initial))
            val target = startingPositions.getValue(id)
            var duration: Long? = null
            while (queue.isNotEmpty() && duration == null) {
                val state = queue.removeFirst()
                if (state.position == target) duration = state.gameTime
                else for (direction in Direction.entries) {
                    val step = engine.dispatch(state, GameAction.Move(direction)) as? ActionResult.Changed ?: continue
                    if (visited.add(step.state.position)) queue.addLast(step.state)
                }
            }
            assertTrue("$id reachable in $duration units", duration != null && duration <= 80)
            val occupied = content.locations.single { it.id == round.locationId }.objectTile
            val direction = Direction.entries.single { target.tile.step(it) == occupied }
            assertEquals(ActionResult.Blocked(ActionRequirement.PathBlocked),
                engine.dispatch(initial.copy(position = target), GameAction.Move(direction)))
            assertFalse(inspect(from.copy(position = target)).exploration.npcMarkers.any { it.id == id })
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

    private fun restart(state: GameState) = Json.decodeFromString<GameState>(Json.encodeToString(GameState.serializer(), state))

    private fun inspect(state: GameState) = engine.dispatch(state, GameAction.InspectLocation) as ActionResult.Display

    private fun changed(state: GameState?, action: GameAction, battle: SavedSparring? = null) =
        engine.dispatch(state, action, battle) as ActionResult.Changed
}
