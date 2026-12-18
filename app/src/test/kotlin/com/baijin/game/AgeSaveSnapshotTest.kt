package com.baijin.game

import com.baijin.game.core.ActionRequirement
import com.baijin.game.core.ActionResult
import com.baijin.game.core.AgeRules
import com.baijin.game.core.GameAction
import com.baijin.game.core.GameEngine
import com.baijin.game.core.GameState
import com.baijin.game.core.NpcOpening
import com.baijin.game.core.QuestRound
import com.baijin.game.core.QuestStage
import com.baijin.game.core.content.AffinityBand
import com.baijin.game.core.content.ContentLoadResult
import com.baijin.game.core.content.ContentLoader
import com.baijin.game.core.content.DialogueAgeVariant
import org.junit.Assert.assertEquals
import org.junit.Test

class AgeSaveSnapshotTest {
    private val year = 10L // Synthetic fixture. The bundled clock stays uncalibrated.
    private val master = "sample_master"
    private val message = "training_message"
    private val childLine = "孩子，我得先把粮晒透，再扫屋子。趁天好，一口气就能做完。"

    private fun freshEngine(): GameEngine {
        val json = checkNotNull(javaClass.getResource("/content/sample.json")).readText(Charsets.UTF_8)
        val sample = (ContentLoader.load(json) as ContentLoadResult.Loaded).content
        val content = sample.copy(
            time = sample.time.copy(unitsPerYear = year),
            npcs = sample.npcs.map { npc ->
                if (npc.id != "sample_granny") npc else npc.copy(dialogue = npc.dialogue.mapValues { (_, topics) ->
                    topics.map { topic ->
                        if (topic.title != "问她一早忙什么") topic else
                            topic.copy(ageVariants = listOf(DialogueAgeVariant(childLine, maxAge = 17)))
                    }
                })
            },
        )
        return GameEngine(content) { error("Restoring a save must not draw luck") }
    }

    private fun initial(location: String): GameState {
        val engine = freshEngine()
        return (engine.restoreLegacyLocation(engine.contentVersion, location) as ActionResult.Display).state
    }

    private fun restart(save: String) = SaveSnapshot.restore(save, freshEngine()) as ActionResult.Display

    @Test fun reopeningBeforeAndAfterTheBirthdayReusesSavedTimeAndAppearance() {
        val start = initial("granny_service")
        val before = start.copy(playedMillis = (4 * year - 1) * 1000, experience = 5000,
            character = start.character.copy(appearanceTier = 4))
        val oldSave = SaveSnapshot.encode(before)
        val rules = AgeRules(year)
        val restored = restart(oldSave)
        assertEquals(17L, rules.ageAt(restored.state.playedMillis / 1000))
        assertEquals(60, rules.healthBonusAt(restored.state.playedMillis / 1000))
        val minor = restored.exploration.dialogue!!.topics
        assertEquals(3, minor.size)
        assertEquals(childLine, minor.first().text)

        val next = freshEngine().dispatch(restored.state, GameAction.Meditate) as ActionResult.Changed
        val newSave = SaveSnapshot.encode(freshEngine().elapse(next.state, 1000, busy = true))
        assertEquals(restored.state, restart(oldSave).state)
        val adult = restart(newSave)
        assertEquals(before.gameTime + restored.exploration.timeRules.meditationDuration, adult.state.gameTime)
        assertEquals(18L, rules.ageAt(adult.state.playedMillis / 1000))
        assertEquals(80, rules.healthBonusAt(adult.state.playedMillis / 1000))
        assertEquals(4, adult.state.character.appearanceTier)
        assertEquals(start.character.luck, adult.state.character.luck)
        val topics = adult.exploration.dialogue!!.topics
        assertEquals(4, topics.size)
        assertEquals("先把粮晒透，再扫屋子。天色好，倒能一口气做完。", topics.first().text)
        assertEquals(adult.state, restart(SaveSnapshot.encode(adult.state)).state)
    }

    @Test fun v6MessageRoundOnlyGrantsAffinityOnItsFirstActualTurnIn() {
        val base = initial("town_training_shed").copy(contentVersion = 3, food = 375, water = 360, playedMillis = (4 * year - 1) * 1000)
        val turnIn = GameAction.TurnInQuest(message, 1)
        fun legacy(stage: QuestStage, affinity: Int): ActionResult.Display {
            val state = base.copy(
                potential = if (stage == QuestStage.TURNED_IN) 26 else 0,
                affinities = mapOf(master to affinity, "sample_granny" to -25),
                questRounds = mapOf(message to QuestRound(1, "confirm_arrangement", stage)),
            )
            return restart(SaveSnapshot.encode(state).asLegacySupplies(6))
        }
        fun checkCompleted(state: GameState, affinity: Int, band: AffinityBand) {
            val restored = restart(SaveSnapshot.encode(state))
            assertEquals(state, restored.state)
            assertEquals(26, state.potential)
            assertEquals(QuestRound(1, "confirm_arrangement", QuestStage.TURNED_IN), state.questRounds[message])
            assertEquals(mapOf(master to affinity, "sample_granny" to -25), state.affinities)
            assertEquals(band, restored.exploration.dialogue!!.affinity)
            val engine = freshEngine()
            val talk = engine.dispatch(state, GameAction.TalkToNpc(master, 0)) as ActionResult.Display
            assertEquals(state, talk.state)
            assertEquals(band, talk.exploration.dialogue!!.affinity)
            assertEquals(ActionResult.Blocked(ActionRequirement.QuestRoundChanged), engine.dispatch(state, turnIn))
        }

        for (saved in listOf(0, 19)) {
            val completed = legacy(QuestStage.TURNED_IN, saved)
            assertEquals(AffinityBand.NORMAL, completed.exploration.dialogue!!.affinity)
            checkCompleted(completed.state, saved, AffinityBand.NORMAL)
        }
        for ((saved, earned) in mapOf(0 to 20, 99 to 100)) {
            val ready = legacy(QuestStage.READY, saved)
            assertEquals(0, ready.state.potential)
            assertEquals(saved, ready.state.affinities[master])
            val engine = freshEngine()
            val talk = engine.dispatch(ready.state, GameAction.TalkToNpc(master, 0)) as ActionResult.Display
            assertEquals(NpcOpening.Task(message), talk.exploration.dialogue!!.opening)
            assertEquals(ready.state, talk.state)
            val paid = engine.dispatch(ready.state, turnIn) as ActionResult.Changed
            checkCompleted(paid.state, earned, AffinityBand.CLOSE)
        }
    }
}
