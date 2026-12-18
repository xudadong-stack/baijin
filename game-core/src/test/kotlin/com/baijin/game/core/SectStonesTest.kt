package com.baijin.game.core

import kotlinx.serialization.SerializationException
import kotlinx.serialization.json.Json
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test

class SectStonesTest {
    private val stone = "triangular_slab"
    private val version5Tokens = listOf(
        "stone_sect_token" to SealStoneSect.BAGUA,
        "duchuan_sect_token" to SealStoneSect.HUAJIAN,
        "qingheng_sect_token" to SealStoneSect.HONGLIAN,
        "pines_sect_token" to SealStoneSect.YINGA,
        "herbs_sect_token" to SealStoneSect.TAIJI,
        "gate_sect_token" to SealStoneSect.SNOW,
    )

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
        assertEquals(stone, SectStones.ITEM_ID)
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
    fun all64Version5TokenCombinationsPreserveQuantitiesAcrossRecoveryAndRetry() {
        for (mask in 0 until (1 shl version5Tokens.size)) {
            val held = version5Tokens.filterIndexed { index, _ -> (mask and (1 shl index)) != 0 }
            val legacyItems = held.mapIndexed { index, (id, _) -> id to index + 2 }.toMap()
            val otherItems = mapOf("bamboo_rod" to 2, "crucian_carp" to 7)
            val legacy = oldState(legacyItems + otherItems)
            val source = Json.encodeToString(legacy)
            val expectedSects = held.map { it.second }.toSet()
            val expectedInventory = if (legacyItems.isEmpty()) otherItems else otherItems +
                (stone to legacyItems.values.sum())
            val expected = legacy.copy(
                inventory = expectedInventory,
                sealTrials = legacy.sealTrials.copy(registeredSects = expectedSects),
            )

            val migrated = SectStones.migrateVersion5Inventory(Json.decodeFromString(source))
            val restored = Json.decodeFromString<GameState>(Json.encodeToString(migrated))
            assertEquals("mask=$mask first conversion", expected, migrated)
            assertEquals("mask=$mask retry from the same archive", expected,
                SectStones.migrateVersion5Inventory(Json.decodeFromString(source)))
            assertEquals("mask=$mask restore of persisted conversion", expected,
                SectStones.migrateVersion5Inventory(restored))
            assertEquals("mask=$mask six-school requirement", held.size == 6, SectStones.complete(restored.sealTrials))
            for (sect in expectedSects) {
                assertNull("mask=$mask ordinary victory after migration",
                    SectStones.register(restored.sealTrials, sect.holderNumber))
            }
        }
    }

    @Test
    fun existingStoneStackAndRegistrationsMergeWithoutLosingHeldItems() {
        val legacy = oldState(mapOf("stone_sect_token" to 2, "gate_sect_token" to 3, stone to 4))
        val registeredBefore = legacy.copy(
            sealTrials = legacy.sealTrials.copy(registeredSects = setOf(SealStoneSect.BAGUA, SealStoneSect.TAIJI)),
        )
        val migrated = SectStones.migrateVersion5Inventory(registeredBefore)

        assertEquals(mapOf(stone to 9), migrated.inventory)
        assertEquals(setOf(SealStoneSect.BAGUA, SealStoneSect.TAIJI, SealStoneSect.SNOW), migrated.sealTrials.registeredSects)
        assertSame(migrated, SectStones.migrateVersion5Inventory(migrated))
    }

    @Test
    fun oldClueAndWonEncounterWithoutReceivedItemRemainHistory() {
        val legacy = oldState(emptyMap())
        val migration = SectStones.migrateVersion5Inventory(legacy)
        assertSame(legacy, migration)
        assertTrue(migration.sealTrials.registeredSects.isEmpty())
        assertEquals(setOf("seal_trial_stone"), migration.sealTrials.clues)
        assertEquals(setOf("seal_trial_stone"), migration.wonEncounters)
    }

    @Test
    fun allThreeLegacyEndingsRemainCompletedAfterMigratingAllSixTokens() {
        val legacy = oldState(version5Tokens.associate { (id, _) -> id to 1 })
        for (ending in Ending.entries) {
            val completion = FinaleProgress(GateChoice.PUBLISH_RECORD, ending, firstWinGameTime = 300L)
            val before = legacy.copy(
                sealTrials = legacy.sealTrials.copy(verified = true),
                finale = completion,
            )
            val migrated = SectStones.migrateVersion5Inventory(before)
            val restored = SectStones.migrateVersion5Inventory(Json.decodeFromString(Json.encodeToString(migrated)))

            assertEquals(before.copy(inventory = mapOf(stone to 6), sealTrials =
                before.sealTrials.copy(registeredSects = SealStoneSect.entries.toSet())), restored)
            assertTrue(restored.finale.completed)
            assertTrue(PlatinumFinale.validProgress(restored.sealTrials, restored.finale, restored.gameTime))
            assertNull(PlatinumFinale.opponent(restored.sealTrials, restored.finale, 99, townMonkKilled = true))
        }
    }

    @Test
    fun migrationOnlyAppliesToContentVersion5() {
        val legacy = oldState(mapOf("stone_sect_token" to 2))
        for (version in listOf(4, 6)) {
            val state = legacy.copy(contentVersion = version)
            assertSame(state, SectStones.migrateVersion5Inventory(state))
        }
    }

    @Test
    fun unrepresentableStoneQuantityRejectsConversion() {
        val legacy = oldState(mapOf("stone_sect_token" to Int.MAX_VALUE, "gate_sect_token" to 1))
        assertThrows(SerializationException::class.java) { SectStones.migrateVersion5Inventory(legacy) }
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
        martialTraining = MartialTrainingState(sectId = "duchuan", levels = mapOf("basic_staff" to 12)),
        wonEncounters = setOf("seal_trial_stone"),
        sealTrials = Json.decodeFromString<SealTrialProgress>(
            """{"opened":true,"clues":["seal_trial_stone"],"verified":false}""",
        ),
    )
}
