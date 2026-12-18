package com.baijin.game.core

import kotlinx.serialization.json.Json
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test

class SectStonesTest {
    private val stone = "test_stone_077"

    @Test
    fun sixOriginalHoldersEachRegisterOnceAndOnlyTheSixthOpensTheFinale() {
        val holders = linkedMapOf(
            111 to SealStoneSect.SNOW,
            48 to SealStoneSect.BAGUA,
            102 to SealStoneSect.TAIJI,
            59 to SealStoneSect.HUAJIAN,
            81 to SealStoneSect.HONGLIAN,
            95 to SealStoneSect.YINGA,
        )
        var state = oldState(inventory = (1..20).associate { "occupied_$it" to 1 })
        val fullBag = state.inventory
        val registered = mutableSetOf<SealStoneSect>()
        assertEquals(77, SectStones.ITEM_NUMBER)
        for ((npcNumber, sect) in holders) {
            assertFalse(SectStones.complete(state.sealTrials))
            val progress = checkNotNull(SectStones.register(state.sealTrials, npcNumber))
            state = state.copy(sealTrials = progress)
            registered += sect
            assertEquals(registered, state.sealTrials.registeredSects)
            assertNull(SectStones.register(state.sealTrials, npcNumber))
        }

        assertEquals(fullBag, state.inventory)
        assertNull(state.inventory[stone])
        assertTrue(SectStones.complete(state.sealTrials))
        assertEquals(FinaleOpponent.WOSHISHUI,
            PlatinumFinale.opponent(state.sealTrials, state.finale, 128, townMonkKilled = false))
        assertEquals(state.sealTrials, Json.decodeFromString<SealTrialProgress>(Json.encodeToString(state.sealTrials)))
    }

    @Test
    fun nonHoldersAndFinaleOpponentsCannotRegisterStones() {
        val originalHolders = setOf(48, 59, 81, 95, 102, 111)
        for (number in (1..128).filterNot(originalHolders::contains)) {
            assertNull(SectStones.register(SealTrialProgress(), number))
        }
    }

    @Test
    fun migrationCountsHeldMappedTokensOnceAndPreservesHistoryAndOtherHoldings() {
        // Fictional bindings exercise the conversion without assuming a historical crosswalk.
        val mapping = mapOf("old_a" to SealStoneSect.BAGUA, "old_b" to SealStoneSect.SNOW)
        val legacy = oldState(inventory = mapOf("old_a" to 6, "old_b" to 2, "other_item" to 7))
        val migrated = SectStones.migrateLegacyInventory(legacy, mapping, stone)

        assertEquals(mapOf(stone to 2, "other_item" to 7), migrated.inventory)
        assertEquals(setOf(SealStoneSect.BAGUA, SealStoneSect.SNOW), migrated.sealTrials.registeredSects)
        assertEquals(legacy.copy(inventory = migrated.inventory, sealTrials =
            legacy.sealTrials.copy(registeredSects = migrated.sealTrials.registeredSects)), migrated)
        assertSame(migrated, SectStones.migrateLegacyInventory(migrated, mapping, stone))
        assertNull(SectStones.register(migrated.sealTrials, 48))
    }

    @Test
    fun mappingSharedByTwoOldIdsAndExistingRegistrationCannotIssueAnotherStone() {
        val mapping = mapOf("old_a" to SealStoneSect.BAGUA, "old_alias_a" to SealStoneSect.BAGUA)
        val legacy = oldState(mapOf("old_a" to 2, "old_alias_a" to 3, "unmapped" to 1))
        val first = SectStones.migrateLegacyInventory(legacy, mapping, stone)
        assertEquals(mapOf(stone to 1, "unmapped" to 1), first.inventory)

        val registeredBefore = legacy.copy(sealTrials = legacy.sealTrials.copy(
            registeredSects = setOf(SealStoneSect.BAGUA),
        ))
        val migrated = SectStones.migrateLegacyInventory(registeredBefore, mapping, stone)
        assertEquals(mapOf("unmapped" to 1), migrated.inventory)
        assertEquals(registeredBefore.sealTrials, migrated.sealTrials)
    }

    @Test
    fun oldClueAndWonEncounterWithoutReceivedItemRemainHistory() {
        val legacy = oldState(emptyMap())
        val migration = SectStones.migrateLegacyInventory(legacy, mapOf("old_a" to SealStoneSect.BAGUA), stone)
        assertSame(legacy, migration)
        assertTrue(migration.sealTrials.registeredSects.isEmpty())
        assertEquals(setOf("seal_trial_stone"), migration.sealTrials.clues)
        assertEquals(setOf("seal_trial_stone"), migration.wonEncounters)
    }

    private fun oldState(inventory: Map<String, Int>): GameState = GameState(
        contentVersion = 5,
        position = WorldPosition("old_pass", Tile(5, 1)),
        facing = Direction.NORTH,
        character = CharacterState(
            gender = Gender.FEMALE,
            attributes = Attributes(20, 20, 20, 20),
            luck = 16,
            appearanceTier = 0,
            health = 140,
            maxHealth = 140,
            effectiveMaxHealth = 140,
            innerPower = 0,
            maxInnerPower = 0,
        ),
        gameTime = 312,
        food = 375,
        water = 360,
        coins = 125,
        inventory = inventory,
        wonEncounters = setOf("seal_trial_stone"),
        sealTrials = Json.decodeFromString<SealTrialProgress>(
            """{"opened":true,"clues":["seal_trial_stone"],"verified":false}""",
        ),
    )
}
