package com.baijin.game.core

import com.baijin.game.core.content.GameContent
import java.util.UUID

internal class PlatinumBattle(
    content: GameContent,
    private val inventory: Inventory,
    training: MartialTraining,
    private val actions: CombatActions,
    private val archive: PlatinumLegacyQuests? = null,
) {
    private val rules = PlatinumBattleRules(content, inventory, training, archive)
    private val items = content.items.associateBy { it.id }

    fun inspect(state: GameState, number: Int): String? = rules.opponentAt(state, number)?.let(rules::inspect)

    fun start(
        contact: GameState, number: Int, seed: Long, describe: (GameState, SavedSparring?) -> Exploration,
    ): ActionResult {
        val npcSeed = if (number == PlatinumPursuit.TARGET) contact.pursuitContactSeed ?: seed else seed
        val state = contact.copy(interactingNpcId = null, pursuitContactSeed = null)
        val opponent = rules.opponentAt(state, number, npcSeed)
            ?: return ActionResult.Blocked(ActionRequirement.SparringUnavailable)
        if (state.character.health <= 0) return ActionResult.Blocked(ActionRequirement.SparringUnavailable)
        val fight = SparringState(
            opponent.encounterId, opponent.id, opponent.name, state,
            rules.player(state), opponent.fighter, damageVariance = 0, nextRoundSeed = seed, formal = true,
            escapeForbidden = opponent.finale != null, platinumFleeBonus = 20,
        )
        val battle = SavedSparring(UUID.randomUUID().toString(), fight, platinum = SavedPlatinumBattle(number, seed, npcSeed))
        return ActionResult.Changed(state, describe(state, battle), battle)
    }

    fun valid(state: GameState, battle: SavedSparring): Boolean = verifiedOpponent(state, battle) != null

    private fun verifiedOpponent(state: GameState, battle: SavedSparring): PlatinumOpponent? {
        val locked = battle.platinum ?: return null
        val fight = battle.fight
        val before = fight.explorationAtStart ?: return null
        if (state.contentVersion != PLATINUM_BATTLE_CONTENT || before.contentVersion != state.contentVersion ||
            !fight.formal || fight.escaped || fight.damageVariance != 0 || battle.historicalSource != null ||
            battle.awardsNpcFirstVictory || battle.boutId.isBlank() || battle.boutId == state.lastSparring?.boutId ||
            before.character.health <= 0 || before.platinum.morality !in 0..255 || !inventory.validState(before)) return null

        val opponent = rules.opponentAt(before, locked.npcNumber, locked.npcActionSeed) ?: return null
        if (opponent.id != fight.opponentId || opponent.encounterId != fight.encounterId || opponent.name != fight.opponentName ||
            fight.escapeForbidden != (opponent.finale != null) || (fight.platinumFleeBonus ?: -1) !in 0..255) return null
        if (!matchesFighter(fight.player, rules.player(before)) || !matchesFighter(fight.opponent, opponent.fighter) ||
            (fight.player.health == 0 && fight.opponent.health == 0)) return null
        if (fight.rounds.isEmpty() && (fight.nextRoundSeed != locked.openingSeed || fight.player != rules.player(before) ||
                fight.opponent != opponent.fighter || fight.attackRotations.isNotEmpty() || fight.platinumFleeBonus != 20)) return null
        if (fight.rounds.withIndex().any { (index, round) ->
                round.number != index + 1 ||
                    (round.playerAction == null && round.strikes.none { it.attacker == SparringSide.PLAYER })
            }) return null
        if (fight.outcome != SparringOutcome.IN_PROGRESS && fight.rounds.lastOrNull()?.resultText == null) return null
        val inventory = before.inventory.toMutableMap()
        for ((id, count) in fight.rounds.mapNotNull { it.medicineId }.groupingBy { it }.eachCount()) {
            val held = inventory[id] ?: return null
            if (items[id]?.healthRecovery == null || count > held) return null
            if (count == held) inventory.remove(id) else inventory[id] = held - count
        }
        val postRound = before.afterRound(fight.player).copy(inventory = inventory)
        val expected = when (battle.result) {
            null -> when (fight.outcome) {
                SparringOutcome.IN_PROGRESS -> postRound
                SparringOutcome.VICTORY -> postRound.takeIf { !opponent.archived && opponent.finale == null && fight.rounds.isNotEmpty() }
                else -> null
            }
            SparringResult.Death -> postRound.takeIf { fight.outcome == SparringOutcome.DEFEAT && fight.rounds.isNotEmpty() }
            is SparringResult.Victory -> when {
                fight.outcome != SparringOutcome.VICTORY || fight.rounds.isEmpty() -> null
                opponent.archived -> archive?.completePursuit(postRound, battle.copy(result = null))
                    ?.takeIf { it.victory == battle.result }?.state
                opponent.finale != null && battle.result == SparringResult.Victory(emptyMap()) ->
                    finishFinale(postRound, opponent.finale, opponent.name)
                else -> null
            }
        }
        return opponent.takeIf { expected == state }
    }

    private fun matchesFighter(current: SparringFighter, initial: SparringFighter): Boolean =
        current.effectiveMaxHealth in 1..initial.effectiveMaxHealth &&
            current.health in 0..current.effectiveMaxHealth &&
            // Meditation can charge beyond nominal capacity before the next expansion.
            current.innerPower in 0..maxOf(initial.maxInnerPower, initial.innerPower) &&
            current.effects.values.all { it.remainingActions in 1..2 } &&
            current.copy(health = initial.health, innerPower = initial.innerPower,
                effectiveMaxHealth = initial.effectiveMaxHealth, effects = emptyMap()) == initial

    fun play(
        state: GameState, battle: SavedSparring, requested: GameAction,
        describe: (GameState, SavedSparring?) -> Exploration,
    ): ActionResult {
        val opponent = verifiedOpponent(state, battle) ?: return ActionResult.Blocked(ActionRequirement.InvalidSparring)
        val fight = battle.fight
        val stale = ActionResult.Blocked(ActionRequirement.SparringChanged)
        val action = if (requested is GameAction.AttackSparring)
            GameAction.ActInBattle(requested.boutId, requested.roundNumber, CombatAction.Attack()) else requested
        val pending = battle.result == null && fight.outcome == SparringOutcome.VICTORY
        fun changed(next: GameState, live: SavedSparring? = null, round: SparringRound? = null) =
            ActionResult.Changed(next, describe(next, live), live, round)

        return when (action) {
            GameAction.InspectLocation -> {
                val view = describe(state, battle)
                ActionResult.Display(state, if (pending) view.copy(disposition = disposition(state, opponent)) else view, battle)
            }
            is GameAction.ActInBattle -> {
                if (action.boutId != battle.boutId || pending || battle.result != null) return stale
                actions.block(state, fight, action.action)?.let { return ActionResult.Blocked(it) }
                val medicine = action.action as? CombatAction.Medicine
                val recovery = medicine?.let { inventory.medicineUse(state, it.itemId, inCombat = true)?.primary?.gain } ?: 0
                val next = fight.advance(action.roundNumber, action.action, actions.move(state, fight, action.action),
                    recovery, medicineName = medicine?.let { items[it.itemId]?.name },
                    formalAttack = actions.formalAttack(state, fight, action.action)) ?: return stale
                val after = (medicine?.let { state.consumeOne(it.itemId) } ?: state).afterRound(next.player)
                val turn = battle.copy(fight = next)
                val last = next.rounds.last()
                when (next.outcome) {
                    SparringOutcome.IN_PROGRESS -> changed(after, turn, last)
                    SparringOutcome.ESCAPED -> {
                        // fight.s jumps to fail_quit with carry set on a successful escape.
                        val retreat = checkNotNull(last.playerAction).text
                        val report = if (opponent.archived || battle.platinum?.npcActionSeed == null) retreat
                            else "${opponent.name}「哼，哪里逃！」\n$retreat"
                        changed(after.copy(
                            lastSparring = SparringReceipt(battle.boutId, escapeNotice = report),
                            platinum = after.platinum.copy(lastResult = report),
                        ), round = last)
                    }
                    SparringOutcome.DEFEAT -> {
                        val spared = opponent.finale == null && npcSparesDefeatedPlayer(after.platinum.morality, opponent.morality)
                        if (!spared) {
                            val ending = last.copy(resultText = last.resultText + "\n${opponent.name}「你，去死吧！」")
                            val completed = next.copy(rounds = next.rounds.dropLast(1) + ending)
                            changed(after, turn.copy(fight = completed, result = SparringResult.Death), ending)
                        } else {
                            val report = "${opponent.name}「承让了。」\n${opponent.name}收手，放过了你。"
                            changed(after.copy(lastSparring = SparringReceipt(battle.boutId, sparedNotice = report),
                                platinum = after.platinum.copy(lastResult = report)), round = last)
                        }
                    }
                    SparringOutcome.VICTORY -> {
                        val ending = opponent.finale
                        if (opponent.archived) {
                            val cleared = archive?.completePursuit(after, turn) ?: return stale
                            cleared.requirement?.let { return ActionResult.Blocked(it) }
                            changed(cleared.state, turn.copy(result = checkNotNull(cleared.victory)), last)
                        } else if (ending != null) changed(finishFinale(after, ending, opponent.name),
                            turn.copy(result = SparringResult.Victory(emptyMap())), last)
                        else ActionResult.PendingDisposition(after,
                            describe(after, turn).copy(disposition = disposition(after, opponent)), turn, last)
                    }
                }
            }
            is GameAction.ResolveDisposition -> {
                if (action.boutId != battle.boutId || !pending) return stale
                val outcome = rules.settle(state, opponent, action.choice)
                    ?: return ActionResult.Blocked(ActionRequirement.RewardLimit)
                val report = rules.report(outcome, opponent, action.choice, fight.nextRoundSeed)
                val progress = outcome.state.platinum
                changed(outcome.state.copy(
                    platinum = progress.copy(
                        morality = outcome.playerMorality,
                        removed = outcome.killedResident?.let { progress.removed + it } ?: progress.removed,
                        commissions = outcome.effects.commissions, pursuit = outcome.effects.round, kills = outcome.effects.counts,
                        lastResult = report,
                    ),
                    lastSparring = SparringReceipt(battle.boutId, sparedNotice = report,
                        disposition = DispositionReceipt(fight.encounterId, action.choice, fight.rounds.last())),
                ))
            }
            is GameAction.ClaimSparringLoot -> {
                if (action.boutId != battle.boutId || battle.result !is SparringResult.Victory) return stale
                val inventory = state.inventory.toMutableMap()
                for ((id, amount) in battle.result.loot) {
                    val total = (inventory[id] ?: 0).toLong() + amount
                    if (total > Int.MAX_VALUE) return ActionResult.Blocked(ActionRequirement.InventoryFull)
                    inventory[id] = total.toInt()
                }
                changed(state.copy(inventory = inventory, lastSparring = SparringReceipt(battle.boutId)))
            }
            is GameAction.ReadBeforeSparring -> {
                if (action.boutId != battle.boutId || battle.result != SparringResult.Death) return stale
                changed(checkNotNull(fight.explorationAtStart))
            }
            else -> stale
        }
    }

    private fun disposition(state: GameState, opponent: PlatinumOpponent) =
        DispositionView(opponent.name,
            state.platinum.morality - playerMoralityAfterNpcKill(state.platinum.morality, opponent.morality), emptyList())

    private fun finishFinale(state: GameState, ending: FinaleOpponent, name: String): GameState = state.copy(
        finale = PlatinumFinale.recordVictory(state.finale, ending, state.gameTime),
        platinum = state.platinum.copy(lastResult = "战胜$name，已记录结局。"),
    )
}
