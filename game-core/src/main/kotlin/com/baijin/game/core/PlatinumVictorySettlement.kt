package com.baijin.game.core

internal data class PlatinumVictoryOutcome(
    val state: GameState,
    val playerMorality: Int,
    val killedResident: String?,
    val effects: PlatinumKillEffects,
    val coinsGranted: Int,
    val itemAttempts: List<NpcLootAttempt>,
)

/** Calculates one proposed award from the locked opponent. Saving and replay checks belong to the bout. */
internal class PlatinumVictorySettlement(private val bag: PlatinumBag) {
    private val stoneId = checkNotNull(PlatinumGoods.byOriginalNumber(SectStones.ITEM_NUMBER)).id

    fun resident(
        state: GameState,
        choice: Disposition,
        opponent: LoadedPlatinumNpc,
        playerMorality: Int,
        commissions: PlatinumCommissionState,
        pursuit: PlatinumPursuitRound?,
        counts: PlatinumKillCounts,
    ): PlatinumVictoryOutcome? {
        val profile = opponent.profile
        if (profile.originalNumber !in 1..124) return null
        val killed = choice == Disposition.KILL
        val effects = if (killed) PlatinumPursuit.killEffects(commissions, pursuit, counts, profile.originalNumber, null)
            else PlatinumKillEffects(commissions, pursuit, counts)
        val loot = settleNpcLoot(
            state, profile.coins, opponent.carriedItemIds,
            beforeItem = { proposed, id ->
                if (id != stoneId) proposed else {
                    SectStones.register(proposed.sealTrials, profile.originalNumber)?.let { proposed.copy(sealTrials = it) }
                }
            },
            tryAddOne = bag::add,
        ) ?: return null
        return PlatinumVictoryOutcome(
            loot.state,
            if (killed) playerMoralityAfterNpcKill(playerMorality, profile.morality) else playerMorality,
            profile.id.takeIf { killed },
            effects,
            profile.coins,
            loot.attempts,
        )
    }

    fun pursuitTarget(
        state: GameState,
        choice: Disposition,
        opponent: PlatinumPursuitProfile,
        playerMorality: Int,
        commissions: PlatinumCommissionState,
        pursuit: PlatinumPursuitRound?,
        counts: PlatinumKillCounts,
    ): PlatinumVictoryOutcome? {
        if (PlatinumPursuit.activeTarget(pursuit) != opponent.round) return null
        val effects = if (choice == Disposition.KILL) {
            PlatinumPursuit.killEffects(commissions, pursuit, counts, opponent.number, opponent.round)
        } else PlatinumKillEffects(commissions, pursuit, counts)
        if (state.experience > Int.MAX_VALUE - effects.experience ||
            state.potential > Int.MAX_VALUE - effects.potential) return null

        val weapon = checkNotNull(PlatinumGoods.byOriginalNumber(opponent.weaponNumber))
        val loot = settleNpcLoot(state, opponent.lootCoins, listOf(weapon.id),
            beforeItem = { proposed, _ -> proposed }, tryAddOne = bag::add) ?: return null
        val awarded = loot.state.copy(
            experience = loot.state.experience + effects.experience,
            potential = loot.state.potential + effects.potential,
        )
        return PlatinumVictoryOutcome(awarded, playerMorality, null, effects, opponent.lootCoins, loot.attempts)
    }
}
