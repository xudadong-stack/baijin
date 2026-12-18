package com.baijin.game.core

import com.baijin.game.core.content.LocationDefinition
import org.junit.Assert.assertEquals

/** Push against the actual prop and play through every cue, without skipping the closing cue. */
internal fun GameEngine.doChoreAt(state: GameState, site: LocationDefinition): GameState {
    val direction = Direction.entries.single { state.position.tile.step(it) == site.objectTile }
    var result = dispatch(state, GameAction.Move(direction))
    for (index in 0..4) {
        val display = result as? ActionResult.Display ?: error("Expected cue $index, got $result")
        assertEquals(state, display.state)
        val work = checkNotNull(display.housework)
        assertEquals(index, work.index)
        assertEquals(direction, work.direction)
        assertEquals(site.id, work.objective.locationId)
        result = dispatch(state, GameAction.AdvanceHousework(work))
    }
    return (result as ActionResult.Changed).state
}
