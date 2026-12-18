package com.baijin.game.core

import com.baijin.game.core.content.GameContent
import com.baijin.game.core.content.NpcDefinition
import com.baijin.game.core.content.pursuitEncounterId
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
) {
    val potential get() = experience / 4
}

enum class PursuitStatus { TRIAL_REQUIRED, AVAILABLE, ACTIVE, EXPIRED, COOLDOWN, NEXT_AVAILABLE, WANTED, ISSUER_GONE }

data class PursuitView(
    val status: PursuitStatus,
    val round: PursuitRound?,
    val targetName: String?,
    val placeName: String?,
    val remainingTime: Long,
)

internal class Pursuit(content: GameContent) {
    private val config = content.pursuit
    private val candidates = config?.candidateNpcIds.orEmpty()
    private val npcs = content.npcs.associateBy { it.id }
    private val locations = content.locations.associateBy { it.id }
    private val encounters = config?.encounters(content).orEmpty().associateBy { it.id }

    fun encounter(id: String) = encounters[id]

    fun isIssuer(npcId: String) = config?.issuerNpcId == npcId

    private fun eligible(state: GameState, round: PursuitRound) =
        !round.completed && state.gameTime - round.acceptedAt < TIME_LIMIT

    fun present(state: GameState, npc: NpcDefinition) = npc.id !in candidates ||
        state.pursuitRound?.let { it.targetNpcId == npc.id && eligible(state, it) } == true

    fun validState(state: GameState): Boolean {
        val round = state.pursuitRound ?: return true
        return state.trialTurnedIn && round.targetNpcId in candidates &&
            npcs[round.targetNpcId]?.locationId == round.locationId &&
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
        return PursuitView(status, round, round?.let { npcs[it.targetNpcId]?.name },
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
        val round = PursuitRound(tier, target.id, target.locationId, pursuitEncounterId(target.id, tier), state.gameTime,
            (80 + random.nextInt(80)) * tier)
        return state.copy(pursuitRound = round)
    }

    fun canStart(state: GameState, encounterId: String) =
        state.pursuitRound?.let { it.encounterId == encounterId && eligible(state, it) } == true

    fun matchesBattle(state: GameState, saved: SavedSparring): Boolean {
        val fight = saved.fight
        val round = state.pursuitRound ?: return false
        val won = saved.result as? SparringResult.Victory
        return fight.formal && fight.encounterId == round.encounterId && fight.opponentId == round.targetNpcId &&
            state.gameTime - round.acceptedAt < TIME_LIMIT &&
            if (won == null) !round.completed && fight.explorationAtStart?.pursuitRound == round
            else round.completed && won.experienceGranted == round.experience && won.potentialGranted == round.potential
    }

    fun complete(state: GameState, encounterId: String): PursuitRound? =
        state.pursuitRound?.takeIf { it.encounterId == encounterId && !it.completed }?.copy(completed = true)

    private companion object {
        const val TIME_LIMIT = 1200L
        const val COOLDOWN = 300L
    }
}
