package com.baijin.game.core

import com.baijin.game.core.content.NpcService
import com.baijin.game.core.content.SectStudyTier
import com.baijin.game.core.content.loadBundledSample
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test

class RegionalInstructorsTest {
    private val content = loadBundledSample()
    private val engine = GameEngine(content) { 44 }

    private data class Instructor(val npcId: String, val sectId: String, val sceneId: String, val spot: Tile, val artId: String)

    private val instructors = listOf(
        Instructor("shang_baozhen", "bagua", "world_shang", Tile(29, 15), "bagua_roaming_palm"),
        Instructor("snow_drill_instructor", "snow", "world_snow", Tile(5, 15), "snow_thirteen_forms"),
        Instructor("teng_wangwan", "yinga", "world_island", Tile(30, 10), "river_maple_saber"),
        Instructor("fang_elder", "honglian", "world_wuzhi", Tile(29, 6), "honglian_whirling_staff"),
        Instructor("ping_granny", "huajian", "world_yunv", Tile(24, 16), "three_flowers_inner"),
    )

    @Test
    fun eachInstructorCanBeReachedAndInteractedWithFromTheRegionalEntrance() {
        for (instructor in instructors) {
            val npc = content.npcs.single { it.id == instructor.npcId }
            val entrance = entranceState(instructor, Gender.FEMALE)
            val join = GameAction.JoinFormalSect(npc.id, instructor.sectId)
            assertEquals(ActionResult.Blocked(ActionRequirement.QuestLocation), engine.dispatch(entrance, join))

            val arrival = reachInstructor(instructor, entrance)
            val exploration = arrival.exploration
            assertEquals(npc, exploration.dialogue?.npc)
            assertTrue(npc.description.isNotBlank())
            assertEquals(listOf(NpcService.TRAINING), npc.services)
            val marker = exploration.npcMarkers.single { it.id == npc.id }
            assertEquals(instructor.spot, marker.tile)
            assertEquals(instructor.spot.step(Direction.SOUTH), marker.serviceTile)
            assertEquals(ActionResult.Blocked(ActionRequirement.PathBlocked),
                engine.dispatch(arrival.state, GameAction.Move(Direction.NORTH)))

            val talk = engine.dispatch(arrival.state, GameAction.TalkToNpc(npc.id, seed = 44)) as ActionResult.Display
            val opening = talk.exploration.dialogue?.opening as NpcOpening.SmallTalk
            assertNotNull(opening.topic)
            val encounter = checkNotNull(exploration.npcChallenge)
            assertEquals(npc.challengeEncounterId, encounter.id)
            assertEquals(npc.id, encounter.npcId)
            assertNotNull(change(arrival.state, GameAction.BeginFormalBattle(encounter.id, seed = 44)).sparring)

            val trained = change(arrival.state.copy(food = 100, water = 100, experience = 10, potential = 12), join)
            assertEquals(SectStudyTier.ENTRY, trained.exploration.formalSectTraining?.tier)
            assertEquals(instructor.sectId, trained.state.martialTraining.formalMembership?.sectId)
            assertEquals(100, trained.exploration.sectLessons.single { it.artId == instructor.artId }.levelLimit)

            val lesson = trained.exploration.sectLessons.single { it.artId == "basic_inner" }
            val learned = change(trained.state, GameAction.StudyArt(lesson.artId, StudyMethod.SECT_LESSON))
            assertTrue(lesson.gain > 0)
            assertEquals(lesson.nextLevel, learned.state.martialTraining.levelOf(lesson.artId))
            assertEquals(lesson.nextProgress, learned.state.martialTraining.studyProgress[lesson.artId] ?: 0)
            assertEquals(trained.state.coins, learned.state.coins)
            assertEquals(trained.state.potential - lesson.potential, learned.state.potential)
            assertEquals(trained.state.gameTime + lesson.elapsed, learned.state.gameTime)
            val restored = engine.restoreSavedGame(learned.state, null) as ActionResult.Display
            assertEquals(learned.state.martialTraining, restored.state.martialTraining)
            assertEquals(SectStudyTier.ENTRY, restored.exploration.formalSectTraining?.tier)
        }
    }

    @Test
    fun enrollmentRequiresTheAppropriateCharacterAndOneFormalSectAtATime() {
        val huajian = instructors.single { it.sectId == "huajian" }
        val rejected = reachInstructor(huajian, entranceState(huajian, Gender.MALE))
        val joinHuajian = GameAction.JoinFormalSect(huajian.npcId, huajian.sectId)
        assertEquals(ActionRequirement.SectEnrollmentGender(Gender.FEMALE),
            rejected.exploration.formalSectTraining?.enrollmentBlock)
        assertEquals(ActionResult.Blocked(ActionRequirement.SectEnrollmentGender(Gender.FEMALE)),
            engine.dispatch(rejected.state, joinHuajian))
        assertTrue(rejected.exploration.sectLessons.isEmpty())

        val bagua = instructors.single { it.sectId == "bagua" }
        val baguaArrival = reachInstructor(bagua, entranceState(bagua, Gender.FEMALE))
        val member = change(baguaArrival.state, GameAction.JoinFormalSect(bagua.npcId, bagua.sectId)).state
        val atHuajian = member.copy(position = WorldPosition(huajian.sceneId, huajian.spot.step(Direction.SOUTH)))
        assertEquals(ActionResult.Blocked(ActionRequirement.AlreadyInSect("八卦门")), engine.dispatch(atHuajian, joinHuajian))
    }

    private fun entranceState(instructor: Instructor, gender: Gender): GameState {
        val scene = content.scenes.single { it.id == instructor.sceneId }
        val player = change(null, GameAction.Start(gender, engine.creation.balancedAttributes)).state
        val entrance = scene.exits.single { it.id == "${scene.id}_e1" }
        return player.copy(position = WorldPosition(scene.id, entrance.returnTile))
    }

    private fun reachInstructor(instructor: Instructor, entrance: GameState): ActionResult.Changed {
        val destination = instructor.spot.step(Direction.SOUTH)
        val visited = mutableSetOf(entrance.position.tile)
        val pending = ArrayDeque(listOf(entrance))
        while (pending.isNotEmpty()) {
            val current = pending.removeFirst()
            for (direction in Direction.entries) {
                val move = engine.dispatch(current, GameAction.Move(direction)) as? ActionResult.Changed ?: continue
                val position = move.state.position
                if (position.sceneId != instructor.sceneId || !visited.add(position.tile)) continue
                if (position.tile == destination) return move
                pending.addLast(move.state)
            }
        }
        error("The regional entrance cannot reach ${instructor.npcId}")
    }

    private fun change(state: GameState?, action: GameAction): ActionResult.Changed =
        engine.dispatch(state, action) as ActionResult.Changed
}
