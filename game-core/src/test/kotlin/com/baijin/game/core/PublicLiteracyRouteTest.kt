package com.baijin.game.core

import com.baijin.game.core.content.LocationDefinition
import com.baijin.game.core.content.loadBundledSample
import org.junit.Assert.assertEquals
import org.junit.Test

class PublicLiteracyRouteTest {
    private val content = loadBundledSample()
    private val engine = GameEngine(content) { 44 }
    private val study = checkNotNull(content.study)
    private val granny = content.supplies.sellerNpcId
    private val ration = content.supplies.foodItemId
    private var state = changed(null, GameAction.Start(Gender.MALE, engine.creation.balancedAttributes)).state

    @Test
    fun aNewPlayerCanFundHydrateAndTakeTheFirstLiteracyLesson() {
        walkTo(locationOf(granny))
        act(GameAction.TalkToNpc(granny, 0))
        val round = state.questRounds.getValue("granny_housework")
        val job = content.quests.single { it.id == "granny_housework" }
            .objectives.single { it.id == round.objectiveId }
        walkTo(place(checkNotNull(job.locationId)))
        state = engine.doChoreAt(state, place(checkNotNull(job.locationId)))
        walkTo(locationOf(granny))
        repeat(2) { act(GameAction.BuyFood(granny)) }
        walkTo(place("town_hall_water_jar"))
        val atWater = engine.dispatch(state, GameAction.InspectLocation) as ActionResult.Display
        assertEquals(true, atWater.exploration.wellHere)
        act(GameAction.Drink)
        assertEquals(120, state.water)
        val beforeWalk = state.gameTime
        val walked = walkTo(locationOf(study.literacyTeacher.npcId))
        assertEquals(walked.toLong(), state.gameTime - beforeWalk)
        act(GameAction.Eat(ration))
        assertEquals(220, state.food)
        val before = state
        val inspected = engine.dispatch(state, GameAction.InspectLocation) as ActionResult.Display
        assertEquals(20, inspected.exploration.permanentAttributes?.current?.insight)
        assertEquals(110, before.coins)
        assertEquals(10, before.potential)
        val lesson = GameAction.StudyArt(study.literacyArtId, StudyMethod.LESSON)
        act(lesson)
        assertEquals(before.coins - 5, state.coins)
        assertEquals(before.potential - 1, state.potential)
        assertEquals(before.gameTime + 4, state.gameTime)
        assertEquals(80 * STUDY_PROGRESS_SCALE, state.martialTraining.studyProgress[study.literacyArtId])
        println("legal start → housework → public water jar → scholar: water walk=$walked, lesson time=${state.gameTime}, coins=${state.coins}, potential=${state.potential}, exp=${state.experience}, food=${state.food}, water=${state.water}")
    }

    @Test
    fun anInsightFocusedLegalCreationCanMeetTheTaijiSwordInsightGateAtTheStart() {
        val atStart = changed(null, GameAction.Start(Gender.MALE, Attributes(
            strength = 13, agility = 17, insight = 30, constitution = 20,
        )))
        assertEquals(30, atStart.exploration.permanentAttributes?.current?.insight)
        assertEquals(0, atStart.state.martialTraining.levelOf(study.literacyArtId))
    }

    private data class PathNode(val state: GameState, val path: List<Direction>)

    private fun walkTo(target: LocationDefinition): Int {
        val dest = WorldPosition(target.sceneId, target.tile)
        val queue = ArrayDeque<PathNode>()
        val seen = mutableSetOf(state.position)
        queue.addLast(PathNode(state, emptyList()))
        while (queue.isNotEmpty()) {
            val node = queue.removeFirst()
            if (node.state.position == dest) {
                for (direction in node.path) act(GameAction.Move(direction))
                assertEquals(node.state, state)
                return node.path.size
            }
            for (direction in Direction.entries) {
                val next = engine.dispatch(node.state, GameAction.Move(direction)) as? ActionResult.Changed
                if (next != null && seen.add(next.state.position)) {
                    queue.addLast(PathNode(next.state, node.path + direction))
                }
            }
        }
        error("No legal route from ${state.position} to ${target.id}")
    }

    private fun place(id: String) = content.locations.single { it.id == id }
    private fun locationOf(id: String) = place(content.npcs.single { it.id == id }.locationId)
    private fun act(action: GameAction) { state = changed(state, action).state }

    private fun changed(state: GameState?, action: GameAction): ActionResult.Changed {
        val result = engine.dispatch(state, action)
        check(result is ActionResult.Changed) { "$action at ${state?.position}: $result" }
        return result
    }
}
