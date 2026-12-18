package com.baijin.game.core

import com.baijin.game.core.content.AffinityBand
import com.baijin.game.core.content.ContentLoadResult
import com.baijin.game.core.content.ContentLoader
import com.baijin.game.core.content.DialogueAgeVariant
import com.baijin.game.core.content.GameContent
import com.baijin.game.core.content.NpcService
import kotlinx.serialization.json.Json
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.random.Random

class DialogueAgeTest {
    private val sample = (ContentLoader.load(checkNotNull(javaClass.getResource("/content/sample.json"))
        .readText(Charsets.UTF_8)) as ContentLoadResult.Loaded).content
    private val year = 10L // Test fixture only. Q651 requires measured normal completions.
    private val granny = "sample_granny"
    private val childLine = "孩子，我得先把粮晒透，再扫屋子。趁天好，一口气就能做完。"
    private val originalLine = "先把粮晒透，再扫屋子。天色好，倒能一口气做完。"

    private fun fixture(
        variants: List<DialogueAgeVariant> = listOf(DialogueAgeVariant(childLine, maxAge = 17)),
        unitsPerYear: Long? = year,
    ) = sample.copy(
        time = sample.time.copy(unitsPerYear = unitsPerYear),
        npcs = sample.npcs.map { npc ->
            if (npc.id != granny) npc else npc.copy(dialogue = npc.dialogue.mapValues { (band, topics) ->
                if (band != AffinityBand.NORMAL) topics else topics.map { topic ->
                    if (topic.title == "问她一早忙什么") topic.copy(ageVariants = variants) else topic
                }
            })
        },
    )

    private fun load(content: GameContent) =
        (ContentLoader.load(Json.encodeToString(content)) as ContentLoadResult.Loaded).content

    private fun GameEngine.at(location: String) =
        (restoreLegacyLocation(contentVersion, location) as ActionResult.Display).state

    private fun GameEngine.dialogue(state: GameState) =
        (dispatch(state, GameAction.InspectLocation) as ActionResult.Display).exploration.dialogue!!

    @Test fun noClockPreservesExistingAppearanceFilterAndOriginalText() {
        val engine = GameEngine(load(fixture(unitsPerYear = null)))
        val state = engine.at("granny_service")
        for (tier in 1..7) {
            val topics = engine.dialogue(state.copy(character = state.character.copy(appearanceTier = tier))).topics
            assertEquals(if (tier < 4) 3 else 4, topics.size)
            assertEquals(originalLine, topics.first().text)
        }
    }

    @Test fun minorsHaveTheSameThreeOrFourCandidatesAtEveryTierAndAdultFilteringStartsAtEighteen() {
        val content = load(fixture())
        val engine = GameEngine(content)
        val home = engine.at("granny_service").copy(experience = 5000)
        val seamstress = engine.at("town_mending_stall")
        val normal = content.npcs.single { it.id == "town_seamstress" }.dialogue.getValue(AffinityBand.NORMAL)
        assertEquals(4, normal.size)
        for (time in listOf(0L, year, 2 * year, 4 * year - 1, 4 * year, 8 * year)) {
            for (tier in 1..7) {
                val state = home.copy(playedMillis = time * 1000, character = home.character.copy(appearanceTier = tier))
                val minor = time < 4 * year
                val topics = engine.dialogue(state).topics
                assertEquals(listOf("问她一早忙什么", "问家务的做法", "买路上的干粮"), topics.take(3).map { it.title })
                assertEquals(if (minor) childLine else originalLine, topics.first().text)
                assertEquals(listOf(null, NpcService.HOUSEWORK, NpcService.FOOD), topics.take(3).map { it.service })
                assertEquals(if (minor || tier < 4) 3 else 4, topics.size)
                if (topics.size == 4) {
                    assertEquals("问粮袋是谁补的", topics.last().title)
                    assertEquals("市街缝补摊那位。她一眼就看出我总从右边提袋子，特地给那处多走了两针。", topics.last().text)
                }
                assertEquals(normal, engine.dialogue(state.copy(position = seamstress.position)).topics)
                // Exercise the real opening for each possible index, including the continuation buttons.
                for (index in topics.indices) {
                    val seed = (0L..100L).first { Random(it).nextInt(topics.size) == index }
                    val talk = engine.dispatch(state, GameAction.TalkToNpc(granny, seed)) as ActionResult.Display
                    assertEquals(state, talk.state)
                    assertEquals(NpcOpening.SmallTalk(topics[index]), talk.exploration.dialogue!!.opening)
                }
            }
        }
    }

    @Test fun inclusiveVariantsInAnyOrderKeepTheOriginalTextInGapsAndPreserveService() {
        val variants = listOf(
            DialogueAgeVariant("四十", 40, 40), DialogueAgeVariant("少年", maxAge = 17),
            DialogueAgeVariant("长者", minAge = 60), DialogueAgeVariant("三十至三十九", 30, 39),
        )
        val fixture = fixture(variants)
        val engine = GameEngine(load(fixture.copy(npcs = fixture.npcs.map { npc ->
            if (npc.id != granny) npc else npc.copy(dialogue = npc.dialogue.mapValues { (_, topics) ->
                topics.map { if (it.service == NpcService.FOOD) it.copy(ageVariants = variants) else it }
            })
        })))
        val home = engine.at("granny_service").copy(experience = 5000)
        val originalFood = sample.npcs.single { it.id == granny }.dialogue.getValue(AffinityBand.NORMAL)
            .single { it.service == NpcService.FOOD }
        for ((age, line) in mapOf(17 to "少年", 18 to null, 29 to null, 30 to "三十至三十九", 39 to "三十至三十九",
            40 to "四十", 41 to null, 59 to null, 60 to "长者", 90 to "长者")) {
            val state = home.copy(playedMillis = (age - 14) * year * 1000)
            val topics = engine.dialogue(state).topics
            assertEquals(line ?: originalLine, topics.first().text)
            val food = topics.single { it.service == NpcService.FOOD }
            assertEquals(originalFood.copy(text = line ?: originalFood.text, ageVariants = variants), food)
        }
    }

    @Test fun aSingleEligibleTopicStillYieldsItsAgeVariantAfterAnAutomaticAssignment() {
        val content = fixture()
        val engine = GameEngine(load(content.copy(npcs = content.npcs.map { npc ->
            if (npc.id != granny) npc else npc.copy(dialogue = npc.dialogue.mapValues { (_, topics) ->
                topics.map { if (it.ageVariants.isEmpty()) it.copy(minAppearanceTier = 1) else it }
            })
        })))
        val start = engine.at("granny_service")
        val talk = GameAction.TalkToNpc(granny, 0)
        val assigned = engine.dispatch(start, talk) as ActionResult.Changed
        assertEquals(NpcOpening.Task("granny_housework"), assigned.exploration.dialogue!!.opening)
        val next = engine.dispatch(assigned.state, talk) as ActionResult.Display
        assertEquals(assigned.state, next.state)
        val dialogue = next.exploration.dialogue!!
        assertEquals(childLine, dialogue.topics.single().text)
        assertEquals(NpcOpening.SmallTalk(dialogue.topics.single()), dialogue.opening)
    }

    @Test fun invalidBoundsAndSharedEndpointsAreReportedAtTheirOriginalJsonPaths() {
        fun paths(content: GameContent): Set<String> =
            (ContentLoader.load(Json.encodeToString(content)) as ContentLoadResult.Invalid).issues.map { it.path }.toSet()
        for (invalid in listOf(0L, -1L)) {
            assertEquals(setOf("$.time.unitsPerYear"), paths(fixture(unitsPerYear = invalid)))
        }
        val path = "$.npcs[${sample.npcs.indexOfFirst { it.id == granny }}].dialogue.NORMAL[0].ageVariants"
        fun invalid(vararg variants: DialogueAgeVariant) = paths(fixture(variants.toList()))
        assertEquals(setOf("$path[0]"), invalid(DialogueAgeVariant("无条件")))
        assertEquals(setOf("$path[0].text"), invalid(DialogueAgeVariant(" ", 30)))
        assertEquals(setOf("$path[0].maxAge"), invalid(DialogueAgeVariant("倒置", 30, 29)))
        assertEquals(setOf("$path[0].maxAge"), invalid(DialogueAgeVariant("负数", maxAge = -1)))
        assertEquals(setOf("$path[0].minAge"), invalid(DialogueAgeVariant("负数", minAge = -1)))
        assertEquals(setOf("$path[0]"), invalid(DialogueAgeVariant("无条件"), DialogueAgeVariant("有上限", maxAge = 17)))
        assertEquals(setOf("$path[0]"), invalid(DialogueAgeVariant("乙", 40, 49), DialogueAgeVariant("甲", 30, 40)))
        assertEquals(setOf("$path[1]"), invalid(DialogueAgeVariant("甲", maxAge = 30), DialogueAgeVariant("乙", 30)))
        assertEquals(setOf("$path[1]"), invalid(DialogueAgeVariant("甲", 18), DialogueAgeVariant("乙", 20, 25)))
        load(fixture(listOf(DialogueAgeVariant("甲", 30, 39), DialogueAgeVariant("乙", 40, 49))))
    }

    @Test fun emptySmallTalkNeverBlocksTaskPriorityOrTheMastersSeparateCommission() {
        val master = "sample_master"
        val intro = "sample_sect_introduction"
        val wristguard = "spare_wristguard"
        val test = fixture()
        val engine = GameEngine(load(test.copy(npcs = test.npcs.map { npc ->
            if (npc.id != master) npc else npc.copy(dialogue = npc.dialogue.mapValues { (_, topics) ->
                topics.map { it.copy(maxAppearanceTier = 7) }
            })
        })))
        fun change(state: GameState, action: GameAction) = (engine.dispatch(state, action) as ActionResult.Changed).state
        fun open(state: GameState): NpcDialogue {
            val talk = engine.dispatch(state, GameAction.TalkToNpc(master, 0)) as ActionResult.Display
            assertEquals(state, talk.state)
            return talk.exploration.dialogue!!.also {
                assertTrue(it.topics.isEmpty())
                assertTrue(NpcService.SECT in it.npc.services)
            }
        }
        val initial = engine.at("town_training_shed").copy(potential = 26,
            questRounds = mapOf("training_message" to QuestRound(1, "confirm_arrangement", QuestStage.TURNED_IN)))
        val trained = listOf(
            GameAction.JoinSect(master, "qingheng"), GameAction.LearnMartialArt(master, "basic_unarmed", 1),
            GameAction.LearnMartialArt(master, "shouxian_palm", 1),
        ).fold(initial, ::change)
        for ((value, band) in mapOf(-20 to AffinityBand.WARY, 0 to AffinityBand.NORMAL, 20 to AffinityBand.CLOSE)) {
            val before = trained.copy(affinities = mapOf(master to value))
            val offer = open(before)
            assertEquals(band, offer.affinity)
            assertEquals(NpcOpening.Task(intro), offer.opening)
            assertFalse(NpcService.COMMISSION in offer.npc.services)
            val accepted = change(before, GameAction.AcceptQuest(intro, "confirm_trial", 0))
            val ready = change(accepted, GameAction.CompleteQuestObjective(intro, "confirm_trial", 1))
            assertEquals(NpcOpening.Task(intro), open(ready).opening)
            val paid = change(ready, GameAction.TurnInQuest(intro, 1))
            val parallel = change(paid, GameAction.AcceptQuest("training_yard_trial", "win_trial", 0))
                .copy(inventory = paid.inventory + ("cloth_wristguard" to 1))
            val commission = change(parallel, GameAction.AcceptQuest(wristguard, "deliver_wristguard", 0))
            for (state in listOf(parallel, commission)) {
                val dialogue = open(state)
                assertEquals(NpcOpening.SmallTalk(null), dialogue.opening)
                assertTrue(NpcService.COMMISSION in dialogue.npc.services)
            }
            val delivered = change(commission, GameAction.TurnInQuest(wristguard, 1))
            assertEquals(QuestStage.TURNED_IN, delivered.questRounds[wristguard]?.stage)
            assertEquals(1, delivered.inventory["thick_cloth_wristguard"])
            assertEquals(before.affinities, delivered.affinities)
        }
    }
}
