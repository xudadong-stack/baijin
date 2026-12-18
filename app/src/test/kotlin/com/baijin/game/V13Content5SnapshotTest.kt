package com.baijin.game

import com.baijin.game.core.ActionRequirement
import com.baijin.game.core.ActionResult
import com.baijin.game.core.Ending
import com.baijin.game.core.EquipmentSlot
import com.baijin.game.core.GameAction
import com.baijin.game.core.GameEngine
import com.baijin.game.core.GateChoice
import com.baijin.game.core.QuestRound
import com.baijin.game.core.QuestStage
import com.baijin.game.core.SparringResult
import com.baijin.game.core.content.ContentLoadResult
import com.baijin.game.core.content.ContentLoader
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class V13Content5SnapshotTest {
    private val content = (ContentLoader.load(resource("/content/sample.json")) as ContentLoadResult.Loaded).content
    private val engine = GameEngine(content) { error("Cold restoration must not draw luck") }

    @Test
    fun restoresHistoricalAndContinuableEvidenceWithTheCurrentReader() {
        val loaded = restore("history")
        val state = loaded.state
        assertEquals(271, state.coins)
        assertEquals(43, state.potential)
        assertEquals(3_900_000, state.experience)
        assertEquals("challenge_master_killed", state.story.deaths["sample_master"])
        assertEquals(15, state.affinities["sample_master"])
        assertEquals(listOf(-9, 11, 8, -4),
            listOf("pingan_butcher", "wudang_guest_daoist", "yunv_xue_tao", "snow_xue_qianrou")
                .map(state.affinities::getValue))
        assertEquals(QuestRound(1, "confirm_arrangement", QuestStage.TURNED_IN), state.questRounds["training_message"])
        assertEquals(QuestRound(3, "deliver_stone", QuestStage.IN_PROGRESS), state.questRounds["haul_stone"])
        assertEquals(QuestRound(1, "bring_cloth", QuestStage.IN_PROGRESS), state.questRounds["mending_cloth"])
        assertEquals(QuestRound(7, "fetch_water", QuestStage.IN_PROGRESS), state.questRounds["granny_housework"])
        assertEquals(listOf(QuestStage.TURNED_IN, QuestStage.IN_PROGRESS, QuestStage.TURNED_IN, QuestStage.IN_PROGRESS),
            listOf("literacy_middle_exam", "literacy_advanced_exam", "basic_middle_exam", "basic_advanced_exam")
                .map { state.questRounds.getValue(it).stage })
        assertEquals(260, state.martialTraining.levelOf("sample_basic_staff"))
        assertEquals(205, state.martialTraining.levelOf("literacy"))
        assertNull(state.martialTraining.levels["basic_lightness"])
        assertEquals(mapOf("sample_basic_staff" to 31, "basic_saber" to 5400, "literacy" to 17,
            "basic_lightness" to 19),
            state.martialTraining.studyProgress)
        assertEquals(mapOf(EquipmentSlot.HEAD to "reading_glasses", EquipmentSlot.HANDS to "cloth_wristguard"), state.equipped)
        assertEquals(listOf(2, 2, 29, 2, 2, 1),
            listOf("bamboo_rod", "woven_creel", "crucian_carp", "reading_glasses", "stone_sect_token", "qingheng_sect_token")
                .map(state.inventory::getValue))
        assertEquals(20, state.questRounds["town_visit"]?.commission?.base)
        assertEquals(true, state.questRounds["town_visit"]?.commission?.inPotential)
        assertEquals(state, reopen(loaded).state)
    }

    @Test
    fun theOldReaderSettlesReadyHouseworkOnceOnRestoration() {
        val history = restore("history").state
        val ready = restore("housework-ready")
        assertEquals(QuestRound(7, "fetch_water", QuestStage.TURNED_IN), ready.state.questRounds["granny_housework"])
        assertEquals(50, ready.state.coins - history.coins)
        assertEquals(10, ready.state.potential - history.potential)
        assertEquals(20, ready.state.experience - history.experience)
        assertEquals(ready.state, reopen(ready).state)
    }

    @Test
    fun restoresTheArchivedEndingWithoutASecondWinOrAward() {
        val loaded = restore("ended")
        val state = loaded.state
        assertEquals(GateChoice.SEAL_NAMES, state.finale.choice)
        assertEquals(Ending.GATE_ARCHIVE, state.finale.ending)
        assertEquals(48L, state.finale.firstWinGameTime)
        assertEquals(true, state.sealTrials.verified)
        assertEquals(content.sectTokenItems.values.toSet(), state.inventory.keys.intersect(content.sectTokenItems.values.toSet()))
        assertEquals(state, reopen(loaded).state)
    }

    @Test
    fun activeAndPendingVersionsReplayTheSameBoutAndGrantTheLootOnlyOnce() {
        var active = restore("active-bout")
        val pending = restore("pending-bout")
        val first = checkNotNull(active.sparring)
        val locked = checkNotNull(pending.sparring)
        val loot = mapOf("sample_light_wood_staff" to 1, "cloth_cap" to 1)
        assertEquals("opening_sparring", first.fight.encounterId)
        assertEquals("town_sparring_partner", first.fight.opponentId)
        assertEquals(1, first.fight.rounds.size)
        assertNull(first.result)
        assertEquals(locked.boutId, first.boutId)
        assertEquals(SparringResult.Victory(loot), locked.result)
        assertEquals(mapOf("ration" to 2), pending.state.inventory)
        for (index in first.fight.rounds.size until locked.fight.rounds.size) {
            val action = GameAction.AttackSparring(first.boutId, index + 1)
            val result = engine.dispatch(active.state, action, active.sparring) as ActionResult.Changed
            active = restoreEncoded(SaveSnapshot.encode(result.state, result.sparring))
        }
        assertEquals(locked, active.sparring)
        val claim = GameAction.ClaimSparringLoot(locked.boutId)
        val granted = engine.dispatch(pending.state, claim, pending.sparring) as ActionResult.Changed
        val claimed = restore("claimed-bout")
        assertEquals(loot + ("ration" to 2), claimed.state.inventory)
        assertEquals(granted.state, claimed.state)
        assertEquals(claimed.state, reopen(claimed).state)
        assertEquals(ActionResult.Blocked(ActionRequirement.SparringChanged), engine.dispatch(claimed.state, claim))
    }

    private fun restore(name: String): ActionResult.Display {
        val json = resource("/saves/v13-content5-$name.json")
        val envelope = Json.parseToJsonElement(json).jsonObject
        assertEquals("13", envelope.getValue("schemaVersion").jsonPrimitive.content)
        assertEquals("5", envelope.getValue("state").jsonObject.getValue("contentVersion").jsonPrimitive.content)
        return restoreEncoded(json)
    }

    private fun reopen(loaded: ActionResult.Display): ActionResult.Display =
        restoreEncoded(SaveSnapshot.encode(loaded.state, loaded.sparring))

    private fun restoreEncoded(encoded: String): ActionResult.Display {
        val result = SaveSnapshot.restore(encoded, engine)
        check(result is ActionResult.Display) { "Expected a display from the v13 reader, got $result" }
        return result
    }

    private fun resource(name: String) = checkNotNull(javaClass.getResource(name)).readText()
}
