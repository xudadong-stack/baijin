package com.baijin.game.core

import com.baijin.game.core.content.AffinityBand
import com.baijin.game.core.content.GameContent
import com.baijin.game.core.content.NpcDefinition
import com.baijin.game.core.content.SceneDefinition

const val PLATINUM_CONTENT_VERSION = 6
const val ACTIVE_TARGET_ID = "platinum_target_125"

fun platinumNumber(id: String): Int? =
    if (id == ACTIVE_TARGET_ID) 125 else PlatinumNpcProfiles.byStableId(id)?.originalNumber

fun GameState.finaleOpponent(): FinaleOpponent? = PlatinumFinale.opponent(
    sealTrials, finale, platinum.morality, PlatinumNpcProfiles.TOWN_MONK_ID in platinum.removed,
)

/** The live roster is a projection. No extra townspeople are created for quests or the ending. */
internal class PlatinumWorld(private val content: GameContent) {
    var archive: PlatinumLegacyQuests? = null
    private val places = content.locations.associateBy { it.id }
    private val residents = content.npcs.filter { (platinumNumber(it.id) ?: 0) in 1..124 }
    private val byScene = residents.groupBy { places.getValue(it.locationId).sceneId }
    private val artIds = content.martialArts.mapTo(hashSetOf()) { it.id }
    private val members = residents.mapTo(hashSetOf()) { it.id }
    private val fishing = PlatinumFishing(
        PlatinumGoods.all.associate { it.originalNumber to it.id }, PlatinumInventoryBag,
    )

    fun markers(state: GameState): List<NpcMarker> = buildList {
        val scene = state.position.sceneId
        for (npc in byScene[scene].orEmpty()) {
            if (npc.id in state.platinum.removed) continue
            val place = places.getValue(npc.locationId)
            add(NpcMarker(npc.name, place.objectTile ?: place.tile, place.tile, npc.id))
        }
        archive?.pursuitMarker(state, scene)?.let { add(it.copy(id = ACTIVE_TARGET_ID)) }
        val active = PlatinumPursuit.activeTarget(state.platinum.pursuit)
        if (active != null && active.sceneId(places) == scene) {
            add(NpcMarker(active.name, active.spot.occupied, active.spot.approach, ACTIVE_TARGET_ID))
        }
    }

    fun dialogue(state: GameState, markers: List<NpcMarker>): NpcDialogue? {
        val here = state.position.tile
        val adjacent = markers.filter { here.isAdjacentTo(it.tile) }
        val id = state.interactingNpcId
        val selected = if (id != null) adjacent.firstOrNull { it.id == id }
        else adjacent.firstOrNull { it.serviceTile == here }
            ?: adjacent.firstOrNull { it.tile == here.step(state.facing) } ?: adjacent.firstOrNull()
        selected ?: return null
        val npc = if (selected.id == ACTIVE_TARGET_ID) {
            val location = PlatinumPursuit.activeTarget(state.platinum.pursuit)?.locationId
                ?: state.pursuitRound?.locationId ?: return null
            NpcDefinition(ACTIVE_TARGET_ID, selected.name, location, "", ACTIVE_TARGET_ID,
                0, 0, 50, emptyMap())
        } else residents.first { it.id == selected.id }
        return NpcDialogue(npc, AffinityBand.NORMAL, emptyList())
    }

    fun valid(state: GameState, scene: SceneDefinition): Boolean {
        val p = state.platinum
        if (p.morality !in 0..255 || !members.containsAll(p.removed)) return false
        if (p.studyProgress.any { (id, v) ->
                id !in artIds || v.denominator <= 0 || v.numerator !in 0 until v.denominator
            }) return false
        if (state.martialTraining.levels.any { (id, level) -> id !in artIds || level !in 0..300 }) return false
        if (!PlatinumFinale.validProgress(state.sealTrials, state.finale, state.gameTime)) return false
        if (!fishing.validState(state, p.fishing)) return false
        PlatinumPursuit.activeTarget(p.pursuit)?.let { active ->
            val region = content.scenes.firstOrNull { it.id == active.sceneId(places) } ?: return false
            val spot = active.spot
            if (!region.isWalkable(spot.occupied) || !region.isWalkable(spot.approach) ||
                !spot.occupied.isAdjacentTo(spot.approach)) return false
        }
        return scene.isWalkable(state.position.tile) && markers(state).none { it.tile == state.position.tile }
    }

    fun takeBook(state: GameState, itemId: String): GameState? {
        val book = FishingBook.entries.firstOrNull { it.itemId == itemId } ?: return null
        val change = fishing.claimBook(state, state.platinum.fishing, book) ?: return null
        return change.state.copy(platinum = state.platinum.copy(fishing = change.fishing))
    }
}
