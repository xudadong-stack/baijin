package com.baijin.game.core

import com.baijin.game.core.content.GameContent
import kotlinx.serialization.Serializable
import kotlinx.serialization.SerializationException

@Serializable
data class SealTrialProgress(
    val opened: Boolean = false,
    val clues: Set<String> = emptySet(),
    val verified: Boolean = false,
    val registeredSects: Set<SealStoneSect> = emptySet(),
)

@Serializable
enum class SealStoneSect(val holderNumber: Int) {
    BAGUA(48),
    HUAJIAN(59),
    HONGLIAN(81),
    YINGA(95),
    TAIJI(102),
    SNOW(111),
}

object SectStones {
    const val ITEM_NUMBER = 77
    const val ITEM_ID = "triangular_slab"

    private val byHolder = SealStoneSect.entries.associateBy { it.holderNumber }
    private val version5TokenSects = mapOf(
        "stone_sect_token" to SealStoneSect.BAGUA,
        "duchuan_sect_token" to SealStoneSect.HUAJIAN,
        "qingheng_sect_token" to SealStoneSect.HONGLIAN,
        "pines_sect_token" to SealStoneSect.YINGA,
        "herbs_sect_token" to SealStoneSect.TAIJI,
        "gate_sect_token" to SealStoneSect.SNOW,
    )

    fun complete(progress: SealTrialProgress): Boolean =
        progress.registeredSects.size == SealStoneSect.entries.size

    /** At a stone slot during ordinary victory settlement, null means to skip the slot. */
    fun register(progress: SealTrialProgress, holderNumber: Int): SealTrialProgress? {
        val sect = byHolder[holderNumber] ?: return null
        if (sect in progress.registeredSects) return null
        return progress.copy(registeredSects = progress.registeredSects + sect)
    }

    /** Call on the restored exploration state before advancing its content version. */
    fun migrateVersion5Inventory(state: GameState): GameState {
        if (state.contentVersion != 5) return state

        val heldTokens = version5TokenSects.filterKeys { (state.inventory[it] ?: 0) > 0 }
        if (heldTokens.isEmpty()) return state

        val stoneCount = (state.inventory[ITEM_ID] ?: 0).toLong() +
            heldTokens.keys.sumOf { state.inventory.getValue(it).toLong() }
        if (stoneCount > Int.MAX_VALUE) throw SerializationException("The migrated stone count exceeds the inventory range")
        return state.copy(
            inventory = (state.inventory - heldTokens.keys) + (ITEM_ID to stoneCount.toInt()),
            sealTrials = state.sealTrials.copy(registeredSects = state.sealTrials.registeredSects + heldTokens.values),
        )
    }
}

enum class SealActivity { NOTE_CLUE, VERIFY }

data class SealTrialView(val name: String, val encounterId: String, val cluePlace: String, val token: String,
    val minimumTokens: Int, val known: Boolean, val collected: Boolean)

data class SealTrialsView(val ready: Boolean, val opened: Boolean, val verified: Boolean, val activity: SealActivity?,
    val trials: List<SealTrialView>)

internal class SealTrials(content: GameContent) {
    private val config = content.sealTrials
    private val entries = config?.trials.orEmpty()
    private val locations = content.locations.associateBy { it.id }
    private val scenes = content.scenes.associateBy { it.id }
    private val tokens = content.sectTokenItems
    private val items = content.items.associateBy { it.id }
    private val encounters = entries.associateBy { it.encounterId }

    fun tokenCount(state: GameState) = entries.count { tokens.getValue(it.tokenKey) in state.inventory }

    fun validState(state: GameState): Boolean {
        val progress = state.sealTrials
        if (!progress.opened) return progress.clues.isEmpty() && !progress.verified
        return config != null && state.trialTurnedIn && progress.clues.all { it in encounters } &&
            (!progress.verified || tokenCount(state) == entries.size)
    }

    fun view(state: GameState, placeId: String?): SealTrialsView? {
        val rule = config ?: return null
        val activity = when {
            placeId == rule.sealLocationId -> SealActivity.VERIFY
            entries.any { it.clueLocationId == placeId } -> SealActivity.NOTE_CLUE
            else -> null
        }
        return SealTrialsView(state.trialTurnedIn, state.sealTrials.opened, state.sealTrials.verified, activity, entries.map { entry ->
            val place = locations.getValue(entry.clueLocationId)
            val tokenId = tokens.getValue(entry.tokenKey)
            SealTrialView(entry.name, entry.encounterId, "${scenes.getValue(place.sceneId).name} · ${place.name}", items.getValue(tokenId).name,
                entry.minimumTokens, entry.encounterId in state.sealTrials.clues, tokenId in state.inventory)
        })
    }

    fun open(state: GameState, nearbyNpc: String?, changed: (GameState) -> ActionResult): ActionResult {
        if (config == null || nearbyNpc != config.hostNpcId) return ActionResult.Blocked(ActionRequirement.QuestLocation)
        if (!state.trialTurnedIn) return ActionResult.Blocked(ActionRequirement.ExplorationTrialRequired)
        if (state.sealTrials.opened) return ActionResult.Blocked(ActionRequirement.SealTrialAlreadyRecorded)
        return changed(state.copy(sealTrials = state.sealTrials.copy(opened = true)))
    }

    fun act(state: GameState, action: SealActivity, changed: (GameState) -> ActionResult): ActionResult {
        val rule = config ?: return ActionResult.Blocked(ActionRequirement.SealTrialUnavailable)
        if (!state.sealTrials.opened) return ActionResult.Blocked(ActionRequirement.SealTrialUnavailable)
        val progress = state.sealTrials
        val next = when (action) {
            SealActivity.NOTE_CLUE -> {
                val entry = entries.firstOrNull { at(state, it.clueLocationId) } ?: return ActionResult.Blocked(ActionRequirement.QuestLocation)
                val held = tokenCount(state)
                if (held < entry.minimumTokens) return ActionResult.Blocked(ActionRequirement.ExplorationTokensRequired(held, entry.minimumTokens))
                if (entry.encounterId in progress.clues) return ActionResult.Blocked(ActionRequirement.SealTrialAlreadyRecorded)
                progress.copy(clues = progress.clues + entry.encounterId)
            }
            SealActivity.VERIFY -> {
                if (!at(state, rule.sealLocationId)) return ActionResult.Blocked(ActionRequirement.QuestLocation)
                val missing = entries.filter { tokens.getValue(it.tokenKey) !in state.inventory }
                if (missing.isNotEmpty()) return ActionResult.Blocked(ActionRequirement.SealTokensMissing(missing.map { items.getValue(tokens.getValue(it.tokenKey)).name }))
                if (progress.verified) return ActionResult.Blocked(ActionRequirement.SealTrialAlreadyRecorded)
                progress.copy(verified = true)
            }
        }
        return changed(state.copy(sealTrials = next))
    }

    fun permits(state: GameState, encounterId: String): Boolean {
        val entry = encounters[encounterId] ?: return true
        return state.sealTrials.opened && entry.encounterId in state.sealTrials.clues && tokenCount(state) >= entry.minimumTokens
    }

    fun requiredLoot(state: GameState, encounterId: String): Map<String, Int> {
        val token = encounters[encounterId]?.let { tokens.getValue(it.tokenKey) } ?: return emptyMap()
        return if (token in state.inventory) emptyMap() else mapOf(token to 1)
    }

    private fun at(state: GameState, placeId: String) = locations[placeId]?.let {
        state.position == WorldPosition(it.sceneId, it.tile)
    } == true
}
