package com.baijin.game.core

import com.baijin.game.core.content.CombatArtRequirement
import com.baijin.game.core.content.BookMoveStyle
import com.baijin.game.core.content.CombatArtSlot
import com.baijin.game.core.content.CombatMoveDefinition
import com.baijin.game.core.content.GameContent

enum class Force(val cost: Int, val power: Int) {
    NONE(0, 0), LIGHT(3, 2), STRONG(6, 4),
}

sealed interface CombatAction {
    data class Attack(val force: Force = Force.NONE) : CombatAction
    data class Move(val moveId: String, val force: Force = Force.NONE) : CombatAction
    data object Breath : CombatAction
    data class Medicine(val itemId: String) : CombatAction
    data object Flee : CombatAction
}

data class CombatOption(
    val action: CombatAction,
    val name: String,
    val requirement: ActionRequirement?,
    val cost: Int = 0,
    val recovery: Int = 0,
    val quantity: Int = 0,
)

data class CombatOptions(
    val moves: List<CombatOption>,
    val medicines: List<CombatOption>,
    val innerPowerUnlocked: Boolean,
    val breath: CombatOption,
    val fleePercent: Int?,
)

internal class CombatActions(
    private val content: GameContent,
    private val inventory: Inventory,
    private val martialTraining: MartialTraining,
) {
    private val arts = content.martialArts.associateBy { it.id }
    private val moves = content.combatMoves.associateBy { it.id }
    private val staff = content.openingTraining?.staff

    fun options(state: GameState, fight: SparringState, force: Force): CombatOptions {
        val learned = content.combatMoves.filter { move ->
            if (move.bookMoveStyle != null) move.id in state.martialTraining.masteredBookMoves
            else move.requirements.all { state.martialTraining.levelOf(it.artId) >= it.level }
        }.map { move ->
            val selected = if (move.effect == null) force else Force.NONE
            val action = CombatAction.Move(move.id, selected)
            CombatOption(action, move.name, block(state, fight, action), move.innerPowerCost + selected.cost)
        }
        val medicines = content.items.filter { it.healthRecovery != null && it.id in state.inventory }.map { item ->
            val action = CombatAction.Medicine(item.id)
            val recovery = inventory.medicineUse(state, item.id, inCombat = true)?.let { it.after - it.current } ?: 0
            CombatOption(action, item.name, block(state, fight, action), recovery = recovery,
                quantity = state.inventory.getValue(item.id))
        }
        val breathAction = CombatAction.Breath
        return CombatOptions(learned, medicines, innerPowerUnlocked(state),
            CombatOption(breathAction, "吸气", block(state, fight, breathAction), BREATH_COST),
            fight.fleePercent().takeIf { fight.formal })
    }

    fun move(state: GameState, fight: SparringState, action: CombatAction): CombatMoveDefinition? {
        val move = (action as? CombatAction.Move)?.let { moves[it.moveId] } ?: return null
        return when (move.bookMoveStyle) {
            BookMoveStyle.SEEK_OPENING -> move.copy(variance = fight.damageVariance,
                hit = 10 + martialTraining.effectiveAttackLevel(state.martialTraining, fight.player.weaponType) / 30)
            BookMoveStyle.RETURN_EDGE -> move.copy(variance = fight.damageVariance,
                power = (fight.player.attack.power.toLong() * 3 / 10).toInt())
            null -> move
        }
    }

    fun block(state: GameState, fight: SparringState, action: CombatAction): ActionRequirement? = when (action) {
        is CombatAction.Attack -> attackCost(state, fight, action.force, 0)
        is CombatAction.Move -> moveBlock(state, fight, action)
        CombatAction.Breath -> when {
            !innerPowerUnlocked(state) -> ActionRequirement.InnerPowerActionsLocked
            fight.player.health == fight.player.effectiveMaxHealth -> ActionRequirement.CombatHealthFull
            else -> innerPowerBlock(fight, BREATH_COST)
        }
        is CombatAction.Medicine -> when (val block = inventory.medicineBlock(state, action.itemId, inCombat = true)) {
            ActionRequirement.HealingUnavailable -> ActionRequirement.CombatHealthFull
            else -> block
        }
        CombatAction.Flee -> ActionRequirement.FleeUnavailable.takeUnless { fight.formal }
    }

    private fun moveBlock(state: GameState, fight: SparringState, action: CombatAction.Move): ActionRequirement? {
        val move = moves[action.moveId] ?: return ActionRequirement.MoveUnavailable
        val weapon = fight.player.weaponType
        val training = state.martialTraining
        if (move.bookMoveStyle != null && move.id !in training.masteredBookMoves) return ActionRequirement.MoveUnavailable
        if ((move.unarmed && weapon != null) || (move.weapon != null && move.weapon != weapon)) {
            return ActionRequirement.CombatWeaponRequired(move.weapon)
        }
        val requirements = if (move.bookMoveStyle == BookMoveStyle.RETURN_EDGE) {
            val required = move.requirements.firstOrNull { it.artId == content.basicWeaponArts[weapon] }
                ?: return ActionRequirement.SwordOrSaberRequired
            listOf(required)
        } else move.requirements
        for (required in requirements) {
            val name = arts.getValue(required.artId).name
            if (training.levelOf(required.artId) < required.level) {
                return ActionRequirement.MartialLevelRequired(name, required.level)
            }
            if (!applies(training, weapon, required)) return ActionRequirement.CombatArtNotApplied(name)
        }
        fight.player.effects[move.id]?.let {
            return ActionRequirement.CombatEffectActive(move.name, it.remainingActions)
        }
        if (move.effect != null && action.force != Force.NONE) return ActionRequirement.MoveUnavailable
        return attackCost(state, fight, action.force, move.innerPowerCost)
    }

    private fun applies(training: MartialTrainingState, weapon: WeaponType?, requirement: CombatArtRequirement): Boolean =
        requirement.slot == CombatArtSlot.BASIC || requirement.artId == when (requirement.slot) {
            CombatArtSlot.BASIC -> null
            CombatArtSlot.UNARMED -> training.appliedUnarmedArtId
            CombatArtSlot.WEAPON -> training.appliedWeaponArts[weapon]
                ?: training.appliedStaffArtId.takeIf { weapon == WeaponType.STAFF }
            CombatArtSlot.LIGHTNESS -> training.appliedLightnessArtId
            CombatArtSlot.INNER -> training.appliedInnerArtId
            CombatArtSlot.PARRY -> training.appliedParryArtId
        }

    private fun innerPowerUnlocked(state: GameState) = staff?.preparation(state)?.unlocked == true

    private fun attackCost(state: GameState, fight: SparringState, force: Force, cost: Int): ActionRequirement? {
        if (force != Force.NONE && !innerPowerUnlocked(state)) return ActionRequirement.InnerPowerActionsLocked
        return innerPowerBlock(fight, cost + force.cost)
    }

    private fun innerPowerBlock(fight: SparringState, cost: Int) =
        (cost - fight.player.innerPower).takeIf { it > 0 }?.let(ActionRequirement::CombatInnerPowerMissing)
}

internal const val BREATH_COST = 4
internal const val BREATH_RECOVERY = 8
