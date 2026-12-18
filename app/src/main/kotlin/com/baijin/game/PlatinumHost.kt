package com.baijin.game

import com.baijin.game.core.GameState
import com.baijin.game.core.ExplorationPosture
import com.baijin.game.core.FishingCatch
import com.baijin.game.core.content.GameContent

/** State is available only for interactive exploration. Callbacks run after the save succeeds. */
internal interface PlatinumHost {
    val content: GameContent
    val legacyQuests: com.baijin.game.core.PlatinumLegacyQuests? get() = null
    val state: GameState?
    fun trainingActive(active: Boolean) = Unit
    fun submit(
        expected: GameState, proposed: GameState, notice: String? = null,
        postureAfterSave: ExplorationPosture? = null, saved: () -> Unit = {},
    ): Boolean
    fun submitFishing(expected: GameState, proposed: GameState, catch: FishingCatch, result: String): Boolean
}
