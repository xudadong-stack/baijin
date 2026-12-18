package com.baijin.game.core

import kotlinx.serialization.json.Json
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class PlatinumFinaleTest {
    private val progress = FinaleProgress()
    private val allStones = SealTrialProgress(registeredSects = SealStoneSect.entries.toSet())

    @Test
    fun oneOpponentIsSelectedAtEachMoralityBoundaryRegardlessOfBagOrOldGateChoice() {
        val cases = listOf(
            Triple(0, FinaleOpponent.WOSHISHUI, FinaleOpponent.DAODE_MONK),
            Triple(99, FinaleOpponent.WOSHISHUI, FinaleOpponent.DAODE_MONK),
            Triple(100, FinaleOpponent.WOSHISHUI, FinaleOpponent.WOSHISHUI),
            Triple(159, FinaleOpponent.WOSHISHUI, FinaleOpponent.WOSHISHUI),
            Triple(160, FinaleOpponent.DONGFANG_QIUBAI, FinaleOpponent.DONGFANG_QIUBAI),
            Triple(255, FinaleOpponent.DONGFANG_QIUBAI, FinaleOpponent.DONGFANG_QIUBAI),
        )
        for ((morality, liveMonk, deadMonk) in cases) {
            assertEquals(liveMonk, PlatinumFinale.opponent(allStones, progress, morality, townMonkKilled = false))
            assertEquals(deadMonk, PlatinumFinale.opponent(allStones, progress, morality, townMonkKilled = true))
        }
        assertFalse(allStones.opened)
        assertFalse(allStones.verified)
        assertNull(progress.choice)
    }

    @Test
    fun fiveRegisteredSectsAndOldVerificationCannotUnlockAnEncounter() {
        val five = allStones.copy(opened = true, verified = true,
            registeredSects = allStones.registeredSects - SealStoneSect.TAIJI)
        for (morality in listOf(99, 100, 159, 160)) {
            assertNull(PlatinumFinale.opponent(five, progress, morality, townMonkKilled = false))
            assertNull(PlatinumFinale.opponent(five, progress, morality, townMonkKilled = true))
        }
    }

    @Test
    fun threeExclusiveBattleIdentitiesRoundTripToThreeDistinctEndings() {
        val ids = mapOf(
            "finale_woshishui" to 126,
            "finale_dongfang_qiubai" to 127,
            "finale_daode_monk" to 128,
        )
        assertNull(PlatinumFinale.opponentForBattle("town_monk"))
        assertNull(PlatinumFinale.opponentForBattle("seal_gate_trial"))
        assertEquals(12, PlatinumFinale.TOWN_MONK_NUMBER)
        for ((npcId, npcNumber) in ids) {
            val startedOpponent = checkNotNull(PlatinumFinale.opponentForBattle(npcId))
            assertEquals(npcNumber, startedOpponent.npcNumber)
            assertEquals(npcNumber == 128, startedOpponent.canReturnBeforeBattle)

            val won = PlatinumFinale.recordVictory(progress, startedOpponent, 321)
            val restored = Json.decodeFromString<FinaleProgress>(Json.encodeToString(won))
            assertEquals(won, restored)
            assertTrue(restored.completed)
            assertNull(restored.ending)
            assertEquals(startedOpponent, restored.platinumEnding)
            assertEquals(321L, restored.firstWinGameTime)
            assertTrue(PlatinumFinale.validProgress(allStones, restored, 400))
            assertFalse(PlatinumFinale.validProgress(allStones, restored, 320))
            assertFalse(PlatinumFinale.validProgress(SealTrialProgress(), restored, 400))
            assertFalse(PlatinumFinale.validProgress(allStones, restored.copy(firstWinGameTime = null), 400))
            assertFalse(PlatinumFinale.validProgress(allStones, restored.copy(ending = Ending.GATE_ARCHIVE), 400))
            assertNull(PlatinumFinale.opponent(allStones, restored, 255, townMonkKilled = true))
            val next = FinaleOpponent.entries.first { it != startedOpponent }
            assertEquals(restored, PlatinumFinale.recordVictory(restored, next, 500))
        }
    }

    @Test
    fun completedOldGamePreservesItsChoiceEndingAndCompletionTime() {
        val old = Json.decodeFromString<FinaleProgress>(
            """{"choice":"PUBLISH_RECORD","ending":"RESTITUTION","firstWinGameTime":312}""",
        )
        assertTrue(old.completed)
        assertEquals(GateChoice.PUBLISH_RECORD, old.choice)
        assertEquals(Ending.RESTITUTION, old.ending)
        assertEquals(312L, old.firstWinGameTime)
        assertNull(old.platinumEnding)
        assertTrue(PlatinumFinale.validProgress(SealTrialProgress(), old, 350))
        assertNull(PlatinumFinale.opponent(allStones, old, 99, townMonkKilled = true))
        assertEquals(old, PlatinumFinale.recordVictory(old, FinaleOpponent.DAODE_MONK, 380))
    }
}
