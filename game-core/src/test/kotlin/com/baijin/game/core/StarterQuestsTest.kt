package com.baijin.game.core

import com.baijin.game.core.content.AffinityBand
import com.baijin.game.core.content.ContentLoadResult
import com.baijin.game.core.content.ContentLoader
import com.baijin.game.core.content.NpcService
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.random.Random

class StarterQuestsTest {
    private val content = (ContentLoader.load(checkNotNull(javaClass.getResource("/content/sample.json"))
        .readText(Charsets.UTF_8)) as ContentLoadResult.Loaded).content
    private val engine = GameEngine(content) { 44 }
    private val home = "granny_service"
    private val master = "town_training_shed"
    private val partner = "town_training_east"
    private val housework = "granny_housework"
    private val talkToGranny = GameAction.TalkToNpc("sample_granny", seed = 0)
    private val message = "training_message"
    private val confirm = GameAction.CompleteQuestObjective(message, "confirm_arrangement", 1)

    @Test fun allThreeChoresWorkWithEmptyPurseAndEmptyReserves() {
        val initial = at(home).copy(coins = 0, food = 0, water = 0)
        for ((objective, location) in mapOf(
            "sweep" to "town_granny_yard", "fetch_water" to "town_well", "chop_wood" to "town_firewood",
        )) {
            val accepted = change(initial, talkFor(objective))
            assertEquals(QuestRound(1, objective, QuestStage.IN_PROGRESS), accepted.questRounds[housework])
            val action = GameAction.CompleteQuestObjective(housework, objective, 1)
            assertEquals(ActionResult.Blocked(ActionRequirement.QuestUnavailable), engine.dispatch(accepted, action))
            val atWork = at(location, accepted)
            if (objective == "fetch_water") {
                assertEquals(QuestStage.IN_PROGRESS, change(atWork, GameAction.Drink).questRounds[housework]?.stage)
                assertEquals(ActionResult.Blocked(ActionRequirement.QuestUnavailable),
                    engine.dispatch(at("town_upper_well", accepted), action))
            }
            assertEquals(ActionResult.Blocked(ActionRequirement.QuestUnavailable), engine.dispatch(atWork, action))
            val site = content.locations.single { it.id == location }
            val finished = engine.doChoreAt(atWork, site)
            val cost = mapOf("sweep" to 30, "fetch_water" to 40, "chop_wood" to 50).getValue(objective)
            assertEquals(atWork.character.health - cost, finished.character.health)
            assertEquals(atWork.position, finished.position)
            assertEquals(atWork.water, finished.water)
            assertEquals(atWork.gameTime, finished.gameTime)
            val view = inspect(finished).quests.first { it.quest.id == housework }
            assertEquals(QuestStage.TURNED_IN, view.round?.stage)
            assertEquals(listOf(50, 10, 20), listOf(finished.coins, finished.potential, finished.experience))
            assertEquals(ActionResult.Blocked(ActionRequirement.QuestRoundChanged), engine.dispatch(finished, action))
            assertEquals(ActionResult.Blocked(ActionRequirement.QuestRoundChanged),
                engine.dispatch(at(home, finished), GameAction.TurnInQuest(housework, 1)))
        }
    }

    @Test fun repeatedRoundsAndMessageRemainIndependentAndRejectStaleActions() {
        val start = at(master).copy(coins = 0)
        val acceptMessage = GameAction.AcceptQuest(message, confirm.objectiveId, 0)
        assertFalse(inspect(at(partner, start)).quests.first { it.quest.id == message }.canCompleteHere)
        assertEquals(ActionResult.Blocked(ActionRequirement.QuestRoundChanged), engine.dispatch(at(partner, start), confirm))
        assertEquals(ActionResult.Blocked(ActionRequirement.QuestLocation), engine.dispatch(start, talkToGranny))
        assertEquals(ActionResult.Blocked(ActionRequirement.QuestUnavailable),
            engine.dispatch(at(home, start), GameAction.AcceptQuest(housework, "sweep", 0)))
        var state = change(start, acceptMessage)
        assertTrue(inspect(at(partner, state)).quests.first { it.quest.id == message }.canCompleteHere)
        for (previous in 0..1) {
            if (previous == 1) {
                // Walking between rounds restores enough health for the second sweep.
                repeat(5) {
                    state = change(state, GameAction.Move(Direction.SOUTH))
                    state = change(state, GameAction.Move(Direction.NORTH))
                }
            }
            state = change(at(home, state), talkFor("sweep"))
            val restored = engine.restoreSavedGame(state) as ActionResult.Display
            val repeated = engine.dispatch(restored.state, talkFor("chop_wood")) as ActionResult.Display
            assertEquals(state, repeated.state)
            assertEquals(QuestRound(previous + 1, "sweep", QuestStage.IN_PROGRESS), state.questRounds[housework])
            val atWork = at("town_granny_yard", state)
            if (previous == 1) assertEquals(ActionResult.Blocked(ActionRequirement.QuestRoundChanged),
                engine.dispatch(atWork, GameAction.CompleteQuestObjective(housework, "sweep", 1)))
            state = engine.doChoreAt(atWork, content.locations.single { it.id == "town_granny_yard" })
            assertEquals(QuestStage.IN_PROGRESS, state.questRounds[message]?.stage)
        }
        assertEquals(listOf(100, 20, 40), listOf(state.coins, state.potential, state.experience))
        state = change(at(home, state), GameAction.BuyFood(content.supplies.sellerNpcId))
        assertEquals(80, state.coins)
        state = change(at(partner, state), confirm)
        state = change(at(master, state), GameAction.TurnInQuest(message, 1))
        assertEquals(46, state.potential)
        assertEquals(ActionResult.Blocked(ActionRequirement.QuestAlreadyTurnedIn),
            engine.dispatch(state, acceptMessage.copy(previousRound = 1)))
    }

    @Test fun contactChecksHealthAndRoundAtEveryStageAndOnlyPaysOnce() {
        for ((id, cost) in mapOf("sweep" to 30, "fetch_water" to 40, "chop_wood" to 50)) {
            val accepted = change(at(home), talkFor(id))
            val chore = inspect(accepted).quests.single { it.quest.id == housework }
            val site = content.locations.single { it.id == chore.objective!!.locationId }
            val target = checkNotNull(site.objectTile)
            val scene = content.scenes.single { it.id == site.sceneId }
            for (direction in Direction.entries) {
                val tile = target.step(direction.opposite)
                if (!scene.isWalkable(tile)) continue
                val ready = accepted.copy(position = WorldPosition(site.sceneId, tile),
                    character = accepted.character.copy(health = cost))
                val push = GameAction.Move(direction)
                val tired = ready.copy(character = ready.character.copy(health = cost - 1))
                val missing = ActionResult.Blocked(ActionRequirement.HouseworkHealth(cost, cost-1, ready.character.effectiveMaxHealth))
                assertEquals(missing, engine.dispatch(tired, push))
                assertEquals(ready.questRounds, (engine.restoreSavedGame(tired) as ActionResult.Display).state.questRounds)
                val begun = engine.dispatch(ready, push) as ActionResult.Display
                assertEquals(ready, begun.state)
                var work = checkNotNull(begun.housework)
                repeat(4) {
                    val tick = GameAction.AdvanceHousework(work)
                    assertEquals(missing, engine.dispatch(tired, tick))
                    val next = engine.dispatch(ready, tick) as ActionResult.Display
                    assertEquals(ready, next.state)
                    work = checkNotNull(next.housework)
                }
                val last = GameAction.AdvanceHousework(work)
                assertEquals(ActionResult.Blocked(ActionRequirement.QuestLocation), engine.dispatch(accepted, last))
                val paid = change(ready, last)
                assertEquals(0, paid.character.health)
                assertEquals(50, paid.coins - ready.coins)
                assertEquals(ActionResult.Blocked(ActionRequirement.QuestRoundChanged), engine.dispatch(paid, last))
                assertEquals(ActionResult.Blocked(ActionRequirement.PathBlocked), engine.dispatch(paid, push))
                val restored = engine.restoreSavedGame(paid) as ActionResult.Display
                assertEquals(paid.character.health, restored.state.character.health)
                assertEquals(paid.coins, restored.state.coins)
            }
        }
    }

    @Test fun onlyTheMatchingPropStartsWorkAndDrawingWaterNeverConsumesADrink() {
        val active = change(at(home), talkFor("fetch_water"))
        assertEquals(ActionResult.Blocked(ActionRequirement.PathBlocked),
            engine.dispatch(at("town_granny_yard", active), GameAction.Move(Direction.WEST)))
        assertEquals(ActionResult.Blocked(ActionRequirement.PathBlocked),
            engine.dispatch(at("town_firewood", active), GameAction.Move(Direction.NORTH)))
        val well = content.locations.single { it.id == "town_well" }
        for (water in listOf(0, active.maxWater)) {
            val start = at(well.id, active).copy(water = water)
            val paid = engine.doChoreAt(start, well)
            assertEquals(water, paid.water)
            assertTrue(inspect(paid).wellHere)
            if (water == 0) assertEquals(20, change(paid, GameAction.Drink).water)
        }
        val wood = content.locations.single { it.id == "town_firewood" }
        val legacy = active.copy(position = WorldPosition(wood.sceneId, checkNotNull(wood.objectTile)))
        val restored = engine.restoreSavedGame(legacy) as ActionResult.Display
        assertEquals(wood.tile, change(restored.state, GameAction.Move(Direction.SOUTH)).position.tile)
    }

    @Test fun tooLittleCurrentHealthKeepsTheJobButAnImpossibleCapacityAllowsALighterReplacement() {
        val assigned = change(at(home), talkFor("chop_wood"))
        val low = assigned.copy(character = assigned.character.copy(health = 1))
        assertEquals(low, (engine.dispatch(low, talkFor("sweep")) as ActionResult.Display).state)
        val injured = low.copy(character = low.character.copy(effectiveMaxHealth = 39), experience = 5000)
        val easier = change(injured, talkToGranny)
        assertEquals(injured.copy(questRounds = mapOf(housework to QuestRound(1, "sweep", QuestStage.IN_PROGRESS))), easier)
        val reloaded = (engine.restoreSavedGame(easier) as ActionResult.Display).state
        assertEquals(easier, reloaded)
        val rested = engine.elapse(reloaded, 45_000)
        val done = engine.doChoreAt(at("town_granny_yard", rested), content.locations.single { it.id == "town_granny_yard" })
        assertEquals(1, done.character.health)
        assertEquals(QuestStage.TURNED_IN, done.questRounds[housework]?.stage)
        assertEquals(easier.coins + 50, done.coins)
    }

    @Test fun noJobBelowThirtyAndNoImpossibleDrawAcrossAllCapacityBoundaries() {
        val base = at(home)
        for (limit in listOf(29, 30, 39, 40, 49, 50)) {
            val hurt = base.copy(character = base.character.copy(health = limit, effectiveMaxHealth = limit))
            val seen = (0L..30L).mapNotNull { seed ->
                when (val result = engine.dispatch(hurt, talkToGranny.copy(seed = seed))) {
                    is ActionResult.Display -> {
                        assertEquals(29, limit)
                        assertEquals(ActionRequirement.HouseworkHealth(30, 29, 29),
                            result.exploration.quests.single { it.quest.id == housework }.acceptanceBlock)
                        null
                    }
                    is ActionResult.Changed -> result.state.questRounds.getValue(housework).objectiveId
                    else -> error("Unexpected assignment result $result")
                }
            }.toSet()
            assertEquals(mapOf("sweep" to 30, "fetch_water" to 40, "chop_wood" to 50).filterValues { it <= limit }.keys, seen)
        }
        val assigned = change(base, talkFor("chop_wood"))
        val severe = assigned.copy(character = base.character.copy(health = 29, effectiveMaxHealth = 29))
        assertEquals(severe, (engine.dispatch(severe, talkToGranny) as ActionResult.Display).state)
        val recovered = engine.elapse(severe, 15_000)
        assertEquals("sweep", change(recovered, talkToGranny).questRounds[housework]?.objectiveId)
    }

    @Test fun onlyNewHouseworkIsBlockedAtTheExperienceBoundary() {
        val retired = at(home).copy(experience = 5000)
        assertEquals(retired, (engine.dispatch(retired, talkToGranny) as ActionResult.Display).state)
        assertEquals(ActionRequirement.HouseworkRetired(5000), inspect(retired).quests.first { it.quest.id == housework }.acceptanceBlock)
        assertTrue(NpcService.FOOD in inspect(retired).dialogue!!.npc.services)
        for ((before, during, after) in listOf(Triple(4999, 4999, 5019), Triple(4980, 4980, 5000),
            Triple(4999, 5000, 5020))) {
            val accepted = change(retired.copy(experience = before), talkFor("sweep"))
            val paid = engine.doChoreAt(at("town_granny_yard", accepted.copy(experience = during)),
                content.locations.single { it.id == "town_granny_yard" })
            assertEquals(after, paid.experience)
            val returned = at(home, paid)
            assertEquals(returned, (engine.dispatch(returned, talkToGranny) as ActionResult.Display).state)
        }
    }

    @Test fun chiefVisitsSurviveReloadAndOnlyTheAssignedConversationPaysEachRound() {
        val parlor = "town_chief_parlor"
        val chief = "town_chief"
        val quest = content.quests.single { it.id == "town_visit" }
        val initial = at(parlor).copy(coins = 0, potential = 0, experience = 5000)
        val exploration = inspect(initial)
        assertEquals(chief, exploration.dialogue?.npc?.id)
        assertEquals(NpcMarker("村长", Tile(0, 2), Tile(1, 2), chief),
            exploration.npcMarkers.single { it.id == chief })
        assertEquals(ActionResult.Blocked(ActionRequirement.QuestLocation),
            engine.dispatch(at("town_hall_main_room", initial), GameAction.TalkToNpc(chief, seed = 0)))
        assertFalse(inspect(at(home, initial)).quests.single { it.quest.id == quest.id }.canCompleteHere)

        var state = initial
        for ((index, objective) in quest.objectives.withIndex()) {
            val target = content.npcs.single { it.id == objective.npcId }
            if (index == 0) {
                val earlyTalk = engine.dispatch(at(target.locationId, state), GameAction.TalkToNpc(target.id, 0))
                assertFalse(quest.id in (earlyTalk as ActionResult.Display).state.questRounds)
            }
            val seed = (0L..100L).first { quest.objectives.random(Random(it)) == objective }
            val talk = GameAction.TalkToNpc(chief, seed)
            val accepted = change(at(parlor, state), talk)
            val round = accepted.questRounds.getValue(quest.id)
            val payment = checkNotNull(round.commission)
            assertEquals(QuestRound(index + 1, objective.id, QuestStage.IN_PROGRESS, commission = payment), round)
            val restored = (engine.restoreSavedGame(accepted) as ActionResult.Display).state
            assertEquals(round, restored.questRounds[quest.id])
            assertEquals(restored, (engine.dispatch(restored, talk.copy(seed = seed + 1)) as ActionResult.Display).state)

            val complete = GameAction.CompleteQuestObjective(quest.id, objective.id, round.number)
            assertEquals(ActionResult.Blocked(ActionRequirement.QuestLocation), engine.dispatch(restored, complete))
            val other = quest.objectives.single { it.id != objective.id }
            val otherNpc = content.npcs.single { it.id == other.npcId }
            assertEquals(ActionResult.Blocked(ActionRequirement.QuestLocation),
                engine.dispatch(at(otherNpc.locationId, restored), complete))
            val route = when (target.id) {
                "sample_granny" -> "EEEEEESSSSSWWWSWWSSSWWWWWWWWWWWWNNWWWWSSSSSWWWWWWWWWWNWNNNN"
                "town_physician" -> "EEEEEESSSSSWWWSWWSSSSWS"
                else -> error("A new visit candidate needs an accepted route")
            }
            val atTarget = route.fold(restored) { current, direction ->
                change(current, GameAction.Move(Direction.entries.single { it.name.first() == direction }))
            }
            assertEquals(at(target.locationId, restored).position, atTarget.position)
            assertEquals(restored.gameTime + route.length, atTarget.gameTime)
            val conversation = engine.dispatch(atTarget, GameAction.TalkToNpc(target.id, seed = 0)) as ActionResult.Display
            assertEquals(round, conversation.state.questRounds[quest.id])
            assertTrue(conversation.exploration.quests.single { it.quest.id == quest.id }.canCompleteHere)

            state = change(conversation.state, complete)
            assertEquals(round.copy(stage = QuestStage.TURNED_IN), state.questRounds[quest.id])
            assertEquals(state, (engine.restoreSavedGame(state) as ActionResult.Display).state)
            assertEquals(listOf(0, accepted.potential + payment.potential, accepted.experience + payment.experience),
                listOf(state.coins, state.potential, state.experience))
            assertEquals(ActionResult.Blocked(ActionRequirement.QuestRoundChanged), engine.dispatch(state, complete))
        }
    }

    @Test fun commissionUsesSeparateIntegerDivisionsAndOnlyOneRewardBranch() {
        val target = com.baijin.game.core.content.CommissionTarget(rank = 52, size = 100, experience = 5000)
        val samples = (0L until 100L).map { target.draw(5000, 1, 1, Random(it)) }
        assertEquals(setOf(78 to 0, 0 to 39), samples.map { it.experience to it.potential }.toSet())
        assertTrue(samples.all { it.base == 26 })
        val large = target.copy(experience = 1_000_000)
        assertEquals(78, large.draw(1_000_000, 1, 1, Random(0)).base)
        assertEquals(0, large.draw(0, 0, 1, Random(1)).base)
        assertEquals(78, large.copy(experience = Int.MAX_VALUE).draw(Int.MAX_VALUE, 1, 1, Random(1)).base)
    }

    private fun talkFor(objectiveId: String): GameAction.TalkToNpc {
        val objectives = content.quests.first { it.id == housework }.objectives
        val seed = (0L..100L).first { objectives.random(Random(it)).id == objectiveId }
        return talkToGranny.copy(seed = seed)
    }

    @Test fun npcOpeningDrawsOneEligibleLineAndLeavesTheSaveUntouched() {
        val start = at(home)
        val retired = start.copy(experience = 5000, character = start.character.copy(appearanceTier = 3))
        val candidates = checkNotNull(inspect(retired).dialogue).topics.toSet()
        assertEquals(3, candidates.size)
        val examples = (0L..24L).map { seed ->
            val result = engine.dispatch(retired, talkToGranny.copy(seed = seed)) as ActionResult.Display
            assertEquals(retired, result.state)
            (result.exploration.dialogue?.opening as NpcOpening.SmallTalk).topic
        }.toSet()
        assertEquals(candidates, examples)
        assertEquals(null, inspect(retired).dialogue?.opening)

        val noEligibleTopics = content.copy(npcs = content.npcs.map { npc ->
            if (npc.id != "sample_granny") npc else npc.copy(dialogue = npc.dialogue.mapValues { (_, topics) ->
                topics.map { it.copy(minAppearanceTier = 7, maxAppearanceTier = null) }
            })
        })
        val quiet = GameEngine(noEligibleTopics).dispatch(retired, talkToGranny) as ActionResult.Display
        assertEquals(NpcOpening.SmallTalk(null), quiet.exploration.dialogue?.opening)
        assertTrue(NpcService.FOOD in quiet.exploration.dialogue!!.npc.services)
    }

    @Test fun npcOpeningGivesTaskDialoguePriorityOverSmallTalk() {
        val first = engine.dispatch(at(home), talkToGranny) as ActionResult.Changed
        assertEquals(NpcOpening.Task(housework), first.exploration.dialogue?.opening)
        assertEquals(QuestStage.IN_PROGRESS, first.state.questRounds[housework]?.stage)
        val repeated = engine.dispatch(first.state, talkToGranny.copy(seed = 7)) as ActionResult.Display
        assertEquals(first.state, repeated.state)
        assertTrue(repeated.exploration.dialogue?.opening is NpcOpening.SmallTalk)

        val masterTalk = engine.dispatch(at(master), GameAction.TalkToNpc("sample_master", seed = 0)) as ActionResult.Display
        assertEquals(NpcOpening.Task(message), masterTalk.exploration.dialogue?.opening)
        val accepted = change(at(master), GameAction.AcceptQuest(message, confirm.objectiveId, previousRound = 0))
        val objectiveTalk = engine.dispatch(at(partner, accepted), GameAction.TalkToNpc("town_sparring_partner", seed = 0))
            as ActionResult.Display
        assertEquals(NpcOpening.Task(message), objectiveTalk.exploration.dialogue?.opening)
    }

    @Test fun npcDialogueUsesSavedAffinityAndAppearanceAndKeepsBusinessEntries() {
        val states = mapOf("sample_granny" to home, "town_seamstress" to "town_mending_stall",
            "town_physician" to "town_medicine_stall", "sample_master" to master)
        for ((id, location) in states) {
            val base = at(location).copy(playedMillis = 4 * 43200_000L)
            for ((value, band) in mapOf(-20 to AffinityBand.WARY, -19 to AffinityBand.NORMAL,
                19 to AffinityBand.NORMAL, 20 to AffinityBand.CLOSE)) {
                val state = base.copy(affinities = mapOf(id to value))
                val original = inspect(state).dialogue!!
                assertEquals(band, original.affinity)
                assertEquals(4, original.topics.size)
                assertEquals(state, (engine.dispatch(state, GameAction.InspectLocation) as ActionResult.Display).state)
                if (id == "sample_master") assertTrue(NpcService.SECT in original.npc.services)
                if (id != "sample_master") assertEquals(AffinityBand.NORMAL, inspect(at(master, state)).dialogue!!.affinity)
                val plain = inspect(state.copy(character = state.character.copy(appearanceTier = 1))).dialogue!!
                assertEquals(if (id == "sample_granny" && band == AffinityBand.NORMAL) 3 else 4, plain.topics.size)
                assertEquals(original.npc.services, plain.npc.services)
            }
        }
        val granny = inspect(at(home)).dialogue!!
        for ((value, band) in mapOf(-20 to MoralityBand.SELF_SERVING, -19 to MoralityBand.NEUTRAL,
            19 to MoralityBand.NEUTRAL, 20 to MoralityBand.BENEVOLENT)) {
            assertEquals(band, granny.copy(npc = granny.npc.copy(morality = value)).morality)
        }
    }

    @Test fun messageTurnInAddsAffinityOnceAndOlderCompletedRoundsRetainTheirSavedAffinity() {
        val teacher = "sample_master"
        val other = "sample_granny"
        val turnIn = GameAction.TurnInQuest(message, 1)
        val accepted = change(at(master), GameAction.AcceptQuest(message, confirm.objectiveId, 0))
        val ready = at(master, change(at(partner, accepted), confirm))
        for ((before, after) in mapOf(-1 to 19, 0 to 20, 99 to 100, 100 to 100)) {
            val current = ready.copy(affinities = mapOf(teacher to before, other to -25))
            val paid = change(current, turnIn)
            assertEquals(after, paid.affinities[teacher])
            assertEquals(-25, paid.affinities[other])
            assertEquals(26, paid.potential - current.potential)
            assertEquals(QuestStage.TURNED_IN, paid.questRounds[message]?.stage)
            assertEquals(ActionResult.Blocked(ActionRequirement.QuestRoundChanged), engine.dispatch(paid, turnIn))
            val restored = engine.restoreSavedGame(paid) as ActionResult.Display
            assertEquals(if (after < 20) AffinityBand.NORMAL else AffinityBand.CLOSE, restored.exploration.dialogue?.affinity)
            assertEquals(paid, restored.state)
        }
        val legacy = ready.copy(questRounds = ready.questRounds +
            (message to checkNotNull(ready.questRounds[message]).copy(stage = QuestStage.TURNED_IN)),
            potential = 26, affinities = mapOf(teacher to 19))
        val restored = engine.restoreSavedGame(legacy) as ActionResult.Display
        assertEquals(legacy, restored.state)
        assertEquals(AffinityBand.NORMAL, restored.exploration.dialogue?.affinity)
    }

    private fun inspect(state: GameState) = (engine.dispatch(state, GameAction.InspectLocation) as ActionResult.Display).exploration

    private fun at(locationId: String, state: GameState? = null): GameState {
        val place = content.locations.first { it.id == locationId }
        val start = state ?: (engine.dispatch(null, GameAction.Start(Gender.FEMALE, engine.creation.balancedAttributes))
            as ActionResult.Changed).state
        return start.copy(position = WorldPosition(place.sceneId, place.tile))
    }

    private fun change(state: GameState, action: GameAction) = (engine.dispatch(state, action) as ActionResult.Changed).state
}
