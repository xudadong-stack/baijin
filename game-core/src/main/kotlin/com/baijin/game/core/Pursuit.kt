package com.baijin.game.core

import com.baijin.game.core.content.GameContent
import com.baijin.game.core.content.LocationDefinition
import com.baijin.game.core.content.NpcDefinition
import com.baijin.game.core.content.PursuitSpot
import com.baijin.game.core.content.pursuitEncounterId
import com.baijin.game.core.content.spots
import kotlinx.serialization.Serializable
import kotlin.random.Random

@Serializable
data class PursuitRound(
    val tier: Int,
    val targetNpcId: String,
    val locationId: String,
    val encounterId: String,
    val acceptedAt: Long,
    val experience: Int,
    val completed: Boolean = false,
    val generatedTarget: GeneratedPursuitTarget? = null,
    // Fixed when the constable issues this round. Existing assignments keep their original pay.
    val bonusCoins: Int = 0,
) {
    val potential get() = experience / 4
    val lootCoins get() = 10
    val totalCoins get() = lootCoins + bonusCoins
}

@Serializable
data class GeneratedPursuitTarget(val name: String, val spot: PursuitSpot)

enum class PursuitStatus { TRIAL_REQUIRED, AVAILABLE, ACTIVE, EXPIRED, COOLDOWN, NEXT_AVAILABLE, WANTED, ISSUER_GONE }

data class PursuitView(
    val status: PursuitStatus,
    val round: PursuitRound?,
    val targetName: String?,
    val placeName: String?,
    val remainingTime: Long,
)

internal class Pursuit(content: GameContent, private val sealTrials: SealTrials = SealTrials(content)) {
    private val config = content.pursuit
    private val candidates = config?.candidateNpcIds.orEmpty()
    private val npcs = content.npcs.associateBy { it.id }
    private val locations = content.locations.associateBy { it.id }
    private val legacyLocations = candidates.mapNotNull { npcs[it]?.locationId }.toSet()
    private val spawnOptions = config?.spawnAreas.orEmpty().associate { area ->
        area.locationId to area.spots(content, legacyLocations)
    }.filterValues { it.isNotEmpty() }
    private val encounters = config?.encounters(content).orEmpty().associateBy { it.id }
    private val generatedNames = surnames.flatMap { surname -> givenNames.map { surname + it } }
        .filterNot(content.npcs.mapTo(mutableSetOf()) { it.name }::contains)

    fun encounter(id: String) = encounters[id]

    fun isIssuer(npcId: String) = config?.issuerNpcId == npcId

    private fun eligible(state: GameState, round: PursuitRound) =
        !round.completed && state.gameTime - round.acceptedAt < TIME_LIMIT

    fun usesProfile(npcId: String) = npcId in candidates

    fun present(state: GameState, npc: NpcDefinition) = !usesProfile(npc.id) ||
        state.pursuitRound?.let { it.targetNpcId == npc.id && eligible(state, it) } == true

    private fun name(round: PursuitRound) = round.generatedTarget?.name ?: npcs[round.targetNpcId]?.name

    private fun location(round: PursuitRound): LocationDefinition? = locations[round.locationId]?.let { clue ->
        val spot = round.generatedTarget?.spot ?: return@let clue
        clue.copy(tile = spot.approach, objectTile = spot.occupied)
    }

    fun targetAt(state: GameState): NpcDefinition? {
        val round = state.pursuitRound ?: return null
        val place = location(round) ?: return null
        if (!state.position.canReachNpc(place)) return null
        return npcs[round.targetNpcId]?.copy(name = checkNotNull(name(round)), locationId = place.id)
    }

    fun marker(state: GameState, sceneId: String): NpcMarker? {
        val round = state.pursuitRound?.takeIf { eligible(state, it) } ?: return null
        val place = location(round)?.takeIf { it.sceneId == sceneId } ?: return null
        return NpcMarker(checkNotNull(name(round)), place.objectTile ?: place.tile, place.tile, round.targetNpcId)
    }

    fun occupies(state: GameState, position: WorldPosition): Boolean {
        val round = state.pursuitRound?.takeIf { eligible(state, it) } ?: return false
        val place = location(round) ?: return false
        return place.sceneId == position.sceneId && place.objectTile == position.tile
    }

    fun validState(state: GameState): Boolean {
        val round = state.pursuitRound ?: return true
        if (round.tier !in 1..10) return false
        if (round.bonusCoins != 0 && (round.tier != 10 || round.bonusCoins != FOUR_SEAL_BONUS)) return false
        val generated = round.generatedTarget
        val validTarget = if (generated == null) npcs[round.targetNpcId]?.locationId == round.locationId
            else generated.name in generatedNames && generated.spot in spawnOptions[round.locationId].orEmpty()
        return state.trialTurnedIn && round.targetNpcId in candidates &&
            validTarget &&
            round.encounterId == pursuitEncounterId(round.targetNpcId, round.tier) && round.encounterId in encounters &&
            round.acceptedAt in 0..state.gameTime && round.experience in (80 * round.tier)..(159 * round.tier) &&
            round.experience % round.tier == 0
    }

    fun view(state: GameState): PursuitView? {
        if (config == null) return null
        val round = state.pursuitRound
        val elapsed = round?.let { state.gameTime - it.acceptedAt } ?: 0
        val status = when {
            !state.trialTurnedIn -> PursuitStatus.TRIAL_REQUIRED
            round != null && eligible(state, round) -> PursuitStatus.ACTIVE
            config.issuerNpcId in state.story.deaths -> PursuitStatus.ISSUER_GONE
            state.story.wantedIncidents.isNotEmpty() -> PursuitStatus.WANTED
            round == null -> PursuitStatus.AVAILABLE
            round.completed && elapsed > COOLDOWN -> PursuitStatus.NEXT_AVAILABLE
            round.completed -> PursuitStatus.COOLDOWN
            else -> PursuitStatus.EXPIRED
        }
        val remaining = when (status) {
            PursuitStatus.ACTIVE -> TIME_LIMIT - elapsed
            PursuitStatus.COOLDOWN -> COOLDOWN + 1 - elapsed
            else -> 0
        }
        return PursuitView(status, round, round?.let(::name),
            round?.let { locations[it.locationId]?.name }, remaining)
    }

    fun assign(state: GameState, npcId: String, seed: Long): GameState {
        if (!isIssuer(npcId)) return state
        val view = view(state) ?: return state
        val tier = when (view.status) {
            PursuitStatus.AVAILABLE -> 1
            PursuitStatus.NEXT_AVAILABLE -> if (checkNotNull(view.round).tier == 10) 2 else view.round.tier + 1
            PursuitStatus.EXPIRED -> (checkNotNull(view.round).tier - 1).coerceAtLeast(1)
            else -> return state
        }
        val random = Random(seed)
        val target = npcs.getValue(candidates.random(random))
        val experience = (80 + random.nextInt(80)) * tier
        val siteId = spawnOptions.keys.random(random)
        val previous = view.round?.takeIf { it.locationId == siteId }?.let(::location)?.objectTile
        val spot = spawnOptions.getValue(siteId).filter { it.occupied != previous }.random(random)
        val newName = generatedNames.filterNot { it == view.targetName }.random(random)
        val round = PursuitRound(tier, target.id, siteId, pursuitEncounterId(target.id, tier), state.gameTime,
            experience, generatedTarget = GeneratedPursuitTarget(newName, spot),
            bonusCoins = if (tier == 10 && sealTrials.tokenCount(state) >= 4) FOUR_SEAL_BONUS else 0)
        return state.copy(pursuitRound = round)
    }

    fun canStart(state: GameState, encounterId: String) =
        state.pursuitRound?.let { it.encounterId == encounterId && eligible(state, it) } == true

    fun matchesBattle(state: GameState, saved: SavedSparring): Boolean {
        val fight = saved.fight
        val round = state.pursuitRound ?: return false
        val won = saved.result as? SparringResult.Victory
        return fight.formal && fight.encounterId == round.encounterId && fight.opponentId == round.targetNpcId &&
            fight.opponentName == name(round) &&
            state.gameTime - round.acceptedAt < TIME_LIMIT &&
            if (won == null) !round.completed && fight.explorationAtStart?.pursuitRound == round
            else round.completed && won.experienceGranted == round.experience && won.potentialGranted == round.potential &&
                // Old results from before coin awards have no coinsGranted field.
                (won.coinsGranted == round.totalCoins || (round.bonusCoins == 0 && won.coinsGranted == 0))
    }

    fun complete(state: GameState, encounterId: String): PursuitRound? =
        state.pursuitRound?.takeIf { it.encounterId == encounterId && !it.completed }?.copy(completed = true)

    private companion object {
        const val FOUR_SEAL_BONUS = 5_000
        const val TIME_LIMIT = 1200L
        const val COOLDOWN = 300L
        val surnames = listOf("沈", "邵", "姜", "卢", "杜", "罗", "纪", "叶", "陶", "姚", "严", "范", "莫", "侯", "徐", "郑")
        val givenNames = listOf("松年", "景川", "和生", "承远", "泊舟", "望山", "少言", "仲秋",
            "守义", "闻溪", "青岑", "知行", "庆安", "文朴", "怀岳", "照野")
    }
}
