package com.baijin.game

import com.baijin.game.core.*
import com.baijin.game.core.content.ContentLoadResult
import com.baijin.game.core.content.ContentLoader
import com.baijin.game.core.content.NpcService
import kotlin.random.Random
import org.junit.Assert.*
import org.junit.Test

class PlatinumProductionTest {
    private fun resource(path: String) = checkNotNull(javaClass.getResource(path)).readText()
    private val base = (ContentLoader.load(resource("/content/sample.json")) as ContentLoadResult.Loaded).content
    private val content = PlatinumContent.create(base)
    private val old = GameEngine(base) { it.first }
    private val engine = GameEngine(content, base)
    private val start = GameAction.Start(Gender.FEMALE, content.creation.balancedAttributes)
    private val created = (engine.dispatch(null, start) as ActionResult.Changed).state

    private fun read(json: String): ActionResult.Display {
        val restored = SaveSnapshot.inspect(json, engine, old).result
        check(restored is ActionResult.Display) { restored.toString() }
        return restored
    }

    @Test fun allResidentsCanBeReachedInspectedAndChallengedWithProductionData() {
        val town = PlatinumTown(content)
        val study = checkNotNull(PlatinumLearning.create(content))
        val roster = content.npcs.mapNotNull { platinumNumber(it.id) }
        assertEquals((1..124).toList(), roster.sorted())
        assertEquals(127, PlatinumNpcProfiles.all.size)
        for (number in roster) {
            val npc = content.npcs.single { platinumNumber(it.id) == number }
            val site = content.locations.single { it.id == npc.locationId }
            val state = created.copy(position = WorldPosition(site.sceneId, site.tile))
            val focused = engine.dispatch(state, GameAction.InspectNpc(npc.id))
            check(focused is ActionResult.Display) { "${npc.id} cannot select: $focused" }
            assertEquals(npc, focused.exploration.dialogue?.npc)
            assertTrue(npc.id, town.canReach(focused.state, number))
            assertTrue(npc.id, town.talk(focused.state, number, Random(0)).text.isNotBlank())
            if (npc.services.any { it == NpcService.TRAINING || it == NpcService.PUBLIC_STUDY }) {
                assertNotNull(npc.id, study.teacher(focused.state, number))
            }
            assertTrue(npc.id, engine.platinumInspection(focused.state, number).contains(npc.name))
            val challenge = engine.platinumChallenge(focused.state, number, number.toLong())
            check(challenge is ActionResult.Changed) { "${npc.id} cannot challenge: $challenge" }
            val battle = checkNotNull(challenge.sparring)
            assertEquals(npc.id, battle.fight.opponentId)
            assertEquals(npc.id, battle, read(SaveSnapshot.encode(challenge.state, battle)).sparring)
            val gone = state.copy(platinum = state.platinum.copy(removed = setOf(npc.id)))
            assertTrue(engine.dispatch(gone, GameAction.InspectNpc(npc.id)) is ActionResult.Blocked)
            assertFalse(town.canReach(gone, number))
        }
    }

    @Test fun tokensMigrateThroughRealSaveReaderWithQuantityAndNoDuplicateRecords() {
        val oldStart = (old.dispatch(null, start) as ActionResult.Changed).state
        val oldIds = listOf("stone", "duchuan", "qingheng", "pines", "herbs", "gate").map { it + "_sect_token" }
        val sects = listOf(SealStoneSect.BAGUA, SealStoneSect.HUAJIAN, SealStoneSect.HONGLIAN,
            SealStoneSect.YINGA, SealStoneSect.TAIJI, SealStoneSect.SNOW)
        for (mask in 0..63) {
            val selected = oldIds.indices.filter { mask and (1 shl it) != 0 }
            val amounts = selected.associate { oldIds[it] to (it + 2) }
            val archived = oldStart.copy(inventory = amounts)
            val json = SaveSnapshot.encode(archived)
            val result = read(json).state
            assertEquals(6, result.contentVersion)
            assertEquals(selected.map(sects::get).toSet(), result.sealTrials.registeredSects)
            assertEquals(amounts.values.sum(), result.inventory[SectStones.ITEM_ID] ?: 0)
            assertTrue(oldIds.none(result.inventory::containsKey))
            assertEquals(result, read(SaveSnapshot.encode(result)).state)
            assertEquals(archived, (SaveSnapshot.restore(json, old) as ActionResult.Display).state)
        }
    }

    @Test fun archivedFightsKeepTheirLockedResultsAndOtherProgressCanBeResaved() {
        for (name in listOf("history", "housework-ready", "ended", "active-bout", "pending-bout", "claimed-bout")) {
            val json = resource("/saves/v13-content5-$name.json")
            val before = SaveSnapshot.restore(json, old) as ActionResult.Display
            val migrated = read(json)
            assertEquals(name, if (before.sparring == null) 6 else 5, migrated.state.contentVersion)
            assertEquals(name, before.sparring, migrated.sparring)
            assertEquals(name, before.state.coins, migrated.state.coins)
            assertEquals(name, before.state.experience, migrated.state.experience)
            assertEquals(name, before.state.questRounds, migrated.state.questRounds)
            assertEquals(name, migrated.state, read(SaveSnapshot.encode(migrated.state, migrated.sparring)).state)
        }
    }

    @Test fun archivedPursuitKeepsTheOriginalTargetPayoutAndOneLootClaim() {
        val oldStart = (old.dispatch(null, start) as ActionResult.Changed).state
        val npc = base.npcs.first { it.id == checkNotNull(base.pursuit).candidateNpcIds.first() }
        val location = base.locations.single { it.id == npc.locationId }
        val round = PursuitRound(10, npc.id, npc.locationId, "${npc.id}_pursuit_10", 0, 1250, bonusCoins = 5000)
        val archived = oldStart.copy(trialTurnedIn = true, pursuitRound = round, gameTime = 300,
            position = WorldPosition(location.sceneId, location.tile))
        val migrated = read(SaveSnapshot.encode(archived))
        assertTrue(migrated.exploration.npcMarkers.any { it.id == ACTIVE_TARGET_ID })
        val state = migrated.state.copy(
            character = migrated.state.character.copy(health = 30000, maxHealth = 30000, effectiveMaxHealth = 30000),
            martialTraining = MartialTrainingState(levels = mapOf("basic_unarmed" to 300, "basic_lightness" to 300)),
        )
        val loaded = engine.dispatch(state, GameAction.InspectNpc(ACTIVE_TARGET_ID)) as ActionResult.Display
        assertTrue(engine.platinumInspection(loaded.state, 125).contains(npc.name))
        var active = engine.platinumChallenge(loaded.state, 125, 2L) as ActionResult.Changed
        for (turn in 1..256) {
            val battle = checkNotNull(active.sparring)
            if (battle.result != null) break
            active = engine.dispatch(active.state, GameAction.AttackSparring(battle.boutId, turn), battle) as ActionResult.Changed
        }
        val pending = read(SaveSnapshot.encode(active.state, active.sparring))
        val result = checkNotNull(pending.sparring)
        assertTrue(result.result is SparringResult.Victory)
        assertEquals(state.coins + round.totalCoins, pending.state.coins)
        assertEquals(state.experience + round.experience, pending.state.experience)
        val claim = GameAction.ClaimSparringLoot(result.boutId)
        val done = engine.dispatch(pending.state, claim, result) as ActionResult.Changed
        assertTrue(done.state.pursuitRound?.completed == true)
        assertFalse(done.exploration.npcMarkers.any { it.id == ACTIVE_TARGET_ID })
        assertTrue(engine.dispatch(done.state, claim) is ActionResult.Blocked)
    }

    @Test fun productionEndingsRequireAllSixRegistrationsAndKeepTheirIdentityOnReload() {
        val site = content.locations.single { it.id == PlatinumContent.TIME_END_FINALE }
        val here = created.copy(position = WorldPosition(site.sceneId, site.tile))
        assertNull(here.finaleOpponent())
        for (ending in FinaleOpponent.entries) {
            val morality = when (ending) {
                FinaleOpponent.WOSHISHUI -> 100
                FinaleOpponent.DONGFANG_QIUBAI -> 160
                FinaleOpponent.DAODE_MONK -> 99
            }
            val state = here.copy(sealTrials = SealTrialProgress(registeredSects = SealStoneSect.entries.toSet()),
                platinum = PlatinumProgress(morality = morality, removed = setOf(PlatinumNpcProfiles.TOWN_MONK_ID)))
            assertEquals(ending, state.finaleOpponent())
            val open = engine.platinumChallenge(state, ending.npcNumber, 504L) as ActionResult.Changed
            val restored = read(SaveSnapshot.encode(open.state, open.sparring))
            assertEquals(ending.npcId, restored.sparring?.fight?.opponentId)
            assertTrue(checkNotNull(restored.sparring).fight.escapeForbidden)
        }
    }

    @Test fun chargedInnerPowerSurvivesStartingARoundAndRestoringTheFight() {
        val npc = content.npcs.first { it.id == "pingan_little_scribe" }
        val site = content.locations.first { it.id == npc.locationId }
        val state = created.copy(character = created.character.copy(maxInnerPower = 100, innerPower = 203),
            position = WorldPosition(site.sceneId, site.tile))
        val begun = engine.platinumChallenge(state, 28, 42L) as ActionResult.Changed
        val battle = checkNotNull(begun.sparring)
        assertTrue(engine.validPlatinumBattle(state, battle))
        val first = engine.dispatch(state, GameAction.AttackSparring(battle.boutId, 1), battle) as ActionResult.Changed
        val resumed = read(SaveSnapshot.encode(first.state, first.sparring))
        assertEquals(203, resumed.state.character.innerPower)
    }

    @Test fun constableIssuesOnlyOneRealDynamicTargetAndRestoresItsExactLocation() {
        val issuer = content.npcs.first { it.id == "town_constable" }
        val site = content.locations.first { it.id == issuer.locationId }
        val state = created.copy(position = WorldPosition(site.sceneId, site.tile))
        val town = PlatinumTown(content)
        val assignment = checkNotNull(town.talk(state, 3, Random(125)).proposed)
        val round = checkNotNull(assignment.platinum.pursuit)
        val scene = content.scenes.single { it.id == round.locationId }
        val at = assignment.copy(position = WorldPosition(scene.id, round.spot.approach))
        val reloaded = read(SaveSnapshot.encode(at))
        val marker = reloaded.exploration.npcMarkers.single { it.id == ACTIVE_TARGET_ID }
        assertEquals(round.spot.occupied, marker.tile)
        assertEquals(round.name, marker.name)
        assertTrue(town.canReach(at, 125))
        val started = engine.platinumChallenge(at, 125, 125L) as ActionResult.Changed
        val saved = read(SaveSnapshot.encode(started.state, started.sparring))
        assertEquals(round.name, saved.sparring?.fight?.opponentName)
        assertEquals(started.sparring, saved.sparring)
        val completed = at.copy(platinum = at.platinum.copy(pursuit = round.copy(completed = true)))
        assertTrue(read(SaveSnapshot.encode(completed)).exploration.npcMarkers.none { it.id == ACTIVE_TARGET_ID })
        assertTrue(engine.platinumChallenge(completed, 125) is ActionResult.Blocked)
    }

    @Test fun allNpcApproachesAndBothFishingSitesAreReachableByNormalMovesFromHome() {
        val byId = content.locations.associateBy { it.id }
        val sites = content.npcs.map { it.locationId } + listOf(PlatinumContent.BASIN_BOOKCASE,
            PlatinumContent.SOUTH_POND, PlatinumContent.RIVER_WHARF, PlatinumContent.STRAW_MAT,
            PlatinumContent.COURTHOUSE_NOTICE, PlatinumContent.TIME_END_FINALE, "pavilion_text", "kiln_chest")
        val goals = sites.associateWith { id ->
            val place = byId.getValue(id)
            WorldPosition(place.sceneId, place.tile)
        }.toMutableMap()
        val seen = mutableSetOf(created.position)
        val pending = ArrayDeque<GameState>()
        pending.add(created)
        while (pending.isNotEmpty() && goals.isNotEmpty()) {
            val state = pending.removeFirst()
            goals.entries.removeAll { it.value == state.position }
            for (direction in Direction.entries) {
                val move = engine.dispatch(state, GameAction.Move(direction))
                if (move is ActionResult.Changed && seen.add(move.state.position)) pending.add(move.state)
            }
        }
        assertTrue("Unreachable from home: ${goals.keys}", goals.isEmpty())
    }
}
