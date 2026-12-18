package com.baijin.game

import com.baijin.game.core.GameState
import com.baijin.game.core.content.GameContent

/** State is available only for interactive exploration. Callbacks run after the save succeeds. */
internal interface PlatinumHost {
    val content: GameContent
    val state: GameState?
    fun trainingActive(active: Boolean) = Unit
    fun submit(expected: GameState, proposed: GameState, notice: String? = null, saved: () -> Unit = {}): Boolean
}
