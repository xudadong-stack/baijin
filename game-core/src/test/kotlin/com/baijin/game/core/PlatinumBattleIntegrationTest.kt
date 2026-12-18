package com.baijin.game.core

import com.baijin.game.core.content.ItemDefinition
import com.baijin.game.core.content.LocationDefinition
import com.baijin.game.core.content.PursuitSpot
import com.baijin.game.core.content.loadBundledSample
import kotlinx.serialization.json.Json
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class PlatinumBattleIntegrationTest {
    private val legacy = loadBundledSample()
    private val arena = LocationDefinition("time_end_finale", "时空的尽头", "world_time_end", Tile(24, 9))
    private val testSword = ItemDefinition("integration_test_sword", "测试剑",
        equipment = EquipmentDefinition(EquipmentSlot.WEAPON, WeaponType.SWORD, EquipmentStats(power = 4000)))
    private val content = legacy.copy(
        contentVersion = 6,
        openingTraining = legacy.openingTraining?.copy(staff = null),
        locations = legacy.locations + arena,
        items = legacy.items + testSword + PlatinumGoods.all.filter { good -> legacy.items.none { it.id == good.id } }
            .map { ItemDefinition(it.id, it.name) },
    )
    private val engine = GameEngine(content) { 25 }
    private val opening = (engine.dispatch(null, GameAction.Start(Gender.MALE, engine.creation.balancedAttributes))
        as ActionResult.Changed).state

    @Test
    fun theCatalogLoadsEveryProfileAndRetainsAllThirteenSecondSlotExceptions() {
        val profiles = PlatinumNpcProfiles.all
        val loaded = profiles.associate { it.originalNumber to it.loadForBattle() }
        val exceptions = profiles.filter { !it.isFinale && it.goods[1]?.equipped != true }
        assertEquals(127, loaded.size)
        assertEquals(listOf(20, 26, 31, 35, 71, 72, 76, 77, 78, 103, 105, 112, 124),
            exceptions.map { it.originalNumber })
        for (profile in exceptions) {
            val stats = loaded.getValue(profile.originalNumber).attributes
            assertEquals(profile.attributes.strength, stats.strength)
            assertEquals(profile.attributes.dexterity, stats.agility)
            assertEquals(profile.combat.armor, stats.armor)
        }
        assertEquals(listOf(0, 2, 1), listOf(26, 72, 124).map { loaded.getValue(it).attackRatingIndex })
        assertEquals(38 to 37, loaded.getValue(44).attributes.run { strength to agility })
    }

    @Test
    fun ordinaryChallengesUseTheirOwnProfilesAndCanOnlyStartFromANeighbor() {
        for (number in listOf(26, 28, 43, 44, 72, 93, 103, 110, 124)) {
            val profile = checkNotNull(PlatinumNpcProfiles.byOriginalNumber(number))
            val at = atResident(opening, number)
            val start = open(at, number)
            val fight = checkNotNull(start.sparring).fight
            val loaded = profile.loadForBattle()
            assertEquals(profile.id, fight.opponentId)
            assertEquals(profile.combat.health, fight.opponent.health)
            assertEquals(profile.combat.maxInnerPower, fight.opponent.maxInnerPower)
            assertEquals(loaded.attributes.strength, fight.opponent.strength)
            assertEquals(loaded.attributes.armor, fight.opponent.defense.protection)
            assertTrue(engine.platinumInspection(at, number).contains(profile.name))
            assertTrue(engine.validPlatinumBattle(at, checkNotNull(start.sparring)))
            assertEquals(ActionResult.Blocked(ActionRequirement.SparringUnavailable),
                engine.platinumChallenge(opening, number, 4))
            assertEquals(ActionResult.Blocked(ActionRequirement.SparringUnavailable),
                engine.platinumChallenge(at.copy(platinum = at.platinum.copy(removed = setOf(profile.id))), number, 4))
        }
    }

    @Test
    fun aSavedOrdinaryWinResumesDispositionAndOnlyTheCommittedChoiceSettles() {
        val start = atResident(strongPlayer(), 37).copy(platinum = PlatinumProgress(
            commissions = PlatinumCommissionState(kill = PlatinumCommissionSlot(PlatinumCommissionStage.ACTIVE, target = 37)),
        ))
        val pending = result(open(start, 37)) as ActionResult.PendingDisposition
        val battle = Json.decodeFromString<SavedSparring>(Json.encodeToString(pending.battle))
        val state = Json.decodeFromString<GameState>(Json.encodeToString(pending.state))
        val restored = engine.restoreSavedGame(state, battle) as ActionResult.Display
        assertTrue(restored.exploration.disposition != null)
        assertEquals(start.coins, restored.state.coins)
        val choose = GameAction.ResolveDisposition(battle.boutId, Disposition.KILL)
        val paid = engine.dispatch(restored.state, choose, restored.sparring) as ActionResult.Changed
        assertNull(paid.sparring)
        val words = checkNotNull(paid.state.platinum.lastResult)
        assertTrue(words.startsWith(battle.fight.opponentName + "「"))
        val resumed = Json.decodeFromString<GameState>(Json.encodeToString(paid.state))
        assertEquals(words, resumed.lastSparring?.sparedNotice)
        assertEquals(words, resumed.platinum.lastResult)
        assertEquals(start.coins + checkNotNull(PlatinumNpcProfiles.byOriginalNumber(37)).coins, paid.state.coins)
        assertEquals(131, paid.state.platinum.morality)
        assertEquals(PlatinumCommissionStage.ACHIEVED, paid.state.platinum.commissions.kill.stage)
        assertEquals(1, paid.state.platinum.kills.ordinary)
        assertTrue("pingan_salt_merchant" in paid.state.platinum.removed)
        assertTrue(engine.dispatch(paid.state, choose) is ActionResult.Blocked)
        assertFalse(engine.validPlatinumBattle(paid.state, battle))
    }

    @Test
    fun aFullBagStillRegistersTheSectAndSpareAllowsAnotherPaidVictory() {
        val sword = checkNotNull(PlatinumGoods.byOriginalNumber(17)).id
        val stone = checkNotNull(PlatinumGoods.byOriginalNumber(77))
        val strong = strongPlayer()
        val start = atResident(strong, 48).copy(inventory = strong.inventory + (sword to 19))
        fun spare(state: GameState): GameState {
            val pending = result(open(state, 48)) as ActionResult.PendingDisposition
            return (engine.dispatch(pending.state,
                GameAction.ResolveDisposition(pending.battle.boutId, Disposition.SPARE), pending.battle)
                as ActionResult.Changed).state
        }
        val first = spare(start)
        assertEquals(setOf(SealStoneSect.BAGUA), first.sealTrials.registeredSects)
        assertEquals(start.inventory, first.inventory)
        assertTrue(checkNotNull(first.platinum.lastResult).contains("${stone.name}（未入包）"))
        val second = spare(first)
        assertEquals(first.sealTrials, second.sealTrials)
        assertEquals(first.coins + 100, second.coins)
        assertFalse(checkNotNull(second.platinum.lastResult).contains(stone.name))
    }

    @Test
    fun defeatSpareReturnsWithZeroHealthAndDeathRestoresTheWholeSnapshot() {
        val weak = opening.copy(character = opening.character.copy(health = 1))
        val benevolent = atResident(weak, 2)
        val spared = result(open(benevolent, 2)) as ActionResult.Changed
        assertNull(spared.sparring)
        assertEquals(0, spared.state.character.health)
        assertTrue(checkNotNull(spared.state.platinum.lastResult).contains("「承让了。」"))

        val immoral = benevolent.copy(platinum = benevolent.platinum.copy(morality = 127))
        val dead = result(open(immoral, 2)) as ActionResult.Changed
        val battle = checkNotNull(dead.sparring)
        assertEquals(SparringResult.Death, battle.result)
        assertTrue(battle.fight.rounds.last().resultText.orEmpty().endsWith("「你，去死吧！」"))
        val restored = engine.restoreSavedGame(dead.state, Json.decodeFromString(Json.encodeToString(battle)))
            as ActionResult.Display
        val rollback = engine.dispatch(restored.state, GameAction.ReadBeforeSparring(battle.boutId), restored.sparring)
            as ActionResult.Changed
        assertEquals(immoral, rollback.state)
    }

    @Test
    fun pursuitPaysTheWeaponFromEachContactAndOnlyCompletesOnKill() {
        val npc = content.npcs.first { it.id == "pingan_salt_merchant" }
        val place = content.locations.first { it.id == npc.locationId }
        val scene = content.scenes.first { it.id == place.sceneId }
        val spot = Direction.entries.map { place.tile.step(it) }
            .first { scene.isWalkable(it) && it != place.objectTile && scene.exits.none { exit -> exit.tile == it } }
        val round = PlatinumPursuitRound(1, "虚构目标", 0, place.id,
            PursuitSpot(spot, place.tile), acceptedSecond = 1, experience = 100)
        val start = atResident(strongPlayer(), 37).copy(platinum = PlatinumProgress(pursuit = round))
        fun settle(state: GameState, choice: Disposition): GameState {
            val sect = if (choice == Disposition.SPARE) PursuitSect.IGA else PursuitSect.SNOW
            val seed = (0L..99L).first { PursuitSect.entries.random(kotlin.random.Random(it)) == sect }
            val contact = state.copy(pursuitContactSeed = seed)
            val commenced = open(contact, 125)
            val battle = checkNotNull(commenced.sparring)
            assertEquals("platinum_target_125", battle.fight.opponentId)
            assertEquals(round.name, battle.fight.opponentName)
            val pending = result(commenced) as ActionResult.PendingDisposition
            val restored = Json.decodeFromString<SavedSparring>(Json.encodeToString(pending.battle))
            val paid = (engine.dispatch(pending.state, GameAction.ResolveDisposition(restored.boutId, choice), restored)
                as ActionResult.Changed).state
            val weaponId = checkNotNull(PlatinumGoods.byOriginalNumber(sect.weaponNumber)).id
            assertEquals(1, paid.inventory[weaponId])
            return paid
        }
        assertTrue(engine.platinumInspection(start, 125).contains("约 30 岁"))
        val spared = settle(start, Disposition.SPARE)
        assertEquals(start.coins + 10, spared.coins)
        assertEquals(round, spared.platinum.pursuit)
        assertEquals(start.experience, spared.experience)
        val lootId = (spared.inventory.keys - start.inventory.keys).single()
        val killed = settle(spared, Disposition.KILL)
        assertEquals(spared.coins + 10, killed.coins)
        assertEquals(1, killed.inventory[lootId])
        assertTrue(killed.platinum.pursuit?.completed == true)
        assertEquals(1, killed.platinum.kills.pursuit)
        assertEquals(spared.experience + 100, killed.experience)
        assertEquals(spared.potential + 25, killed.potential)
        assertEquals(ActionResult.Blocked(ActionRequirement.SparringUnavailable), engine.platinumChallenge(killed, 125))
    }

    @Test
    fun theActualFinaleEntranceSelectsOneOpponentAndDoesNotAwardLoot() {
        val ready = strongPlayer().copy(
            position = WorldPosition(arena.sceneId, arena.tile),
            sealTrials = SealTrialProgress(registeredSects = SealStoneSect.entries.toSet()),
        )
        val monk = PlatinumNpcProfiles.TOWN_MONK_ID
        for ((morality, expectedAlive, expectedDead) in listOf(
            Triple(99, 126, 128), Triple(100, 126, 126), Triple(159, 126, 126), Triple(160, 127, 127),
        )) {
            for (removed in listOf(emptySet(), setOf(monk))) {
                val expected = if (removed.isEmpty()) expectedAlive else expectedDead
                val state = ready.copy(platinum = PlatinumProgress(morality = morality, removed = removed))
                for (number in 126..128) {
                    val start = engine.platinumChallenge(state, number, 7L)
                    if (number != expected) {
                        assertEquals(ActionResult.Blocked(ActionRequirement.SparringUnavailable), start)
                        continue
                    }
                    val live = checkNotNull((start as ActionResult.Changed).sparring)
                    assertNull(engine.combatOptions(state, live, Force.NONE).fleePercent)
                    assertEquals(ActionResult.Blocked(ActionRequirement.FleeUnavailable), engine.dispatch(state,
                        GameAction.ActInBattle(live.boutId, 1, CombatAction.Flee), live))
                    if (number == 127) assertEquals(60, live.fight.opponent.bloodDrainLevel)
                }
            }
        }
        val oldChoice = content.locations.first { it.id == "pass_choice" }
        val wrongPosition = ready.copy(position = WorldPosition(oldChoice.sceneId, oldChoice.tile))
        assertEquals(ActionResult.Blocked(ActionRequirement.SparringUnavailable), engine.platinumChallenge(wrongPosition, 126))
        val won = result(open(ready, 126)) as ActionResult.Changed
        assertEquals(FinaleOpponent.WOSHISHUI, won.state.finale.platinumEnding)
        assertEquals(ready.inventory, won.state.inventory)
        assertEquals(ready.coins, won.state.coins)
        val battle = checkNotNull(won.sparring)
        assertEquals(SparringResult.Victory(emptyMap()), battle.result)
        assertTrue(engine.validPlatinumBattle(won.state, battle))
        val cleared = engine.dispatch(won.state, GameAction.ClaimSparringLoot(battle.boutId), battle) as ActionResult.Changed
        assertNull(cleared.sparring)
        assertEquals(ActionResult.Blocked(ActionRequirement.SparringUnavailable), engine.platinumChallenge(cleared.state, 126))
    }

    @Test
    fun onlyAnActualEscapeGetsThePartingLine() {
        val state = atResident(strongPlayer(), 2)
        val turns = (1L..80L).asSequence().map { seed ->
            val active = engine.platinumChallenge(state, 2, seed) as ActionResult.Changed
            val battle = checkNotNull(active.sparring)
            engine.dispatch(active.state, GameAction.ActInBattle(battle.boutId, 1, CombatAction.Flee), battle)
                as ActionResult.Changed
        }
        val failed = turns.first { it.sparring != null }
        assertNull(failed.state.platinum.lastResult)
        val escaped = turns.first { it.sparring == null }.state
        val message = checkNotNull(escaped.platinum.lastResult)
        assertTrue(message.contains("「哼，哪里逃！」") && message.contains("撤离"))
        assertEquals(message, escaped.lastSparring?.escapeNotice)
    }

    private fun strongPlayer() = opening.copy(
        character = opening.character.copy(health = 30_000, maxHealth = 30_000, effectiveMaxHealth = 30_000),
        inventory = mapOf(testSword.id to 1),
        equipped = mapOf(EquipmentSlot.WEAPON to testSword.id),
    )

    private fun atResident(state: GameState, number: Int): GameState {
        val profile = checkNotNull(PlatinumNpcProfiles.byOriginalNumber(number))
        val npc = content.npcs.first { it.id == profile.id }
        val place = content.locations.first { it.id == npc.locationId }
        return state.copy(position = WorldPosition(place.sceneId, place.tile))
    }

    private fun open(state: GameState, number: Int): ActionResult.Changed {
        val result = engine.platinumChallenge(state, number, 7L)
        check(result is ActionResult.Changed) { "Expected NPC $number to start, got $result" }
        return result
    }

    private fun result(start: ActionResult.Changed): ActionResult {
        var active = start
        repeat(100) {
            val battle = checkNotNull(active.sparring)
            val attack = GameAction.AttackSparring(battle.boutId, battle.fight.rounds.size + 1)
            val next = engine.dispatch(active.state, attack, battle)
            if (next !is ActionResult.Changed || next.sparring == null || next.sparring.result != null) return next
            active = next
        }
        error("The test bout did not end within 100 rounds")
    }
}
