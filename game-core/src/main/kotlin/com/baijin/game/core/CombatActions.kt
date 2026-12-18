package com.baijin.game.core

import com.baijin.game.core.content.CombatArtRequirement
import com.baijin.game.core.content.BookMoveStyle
import com.baijin.game.core.content.CombatArtSlot
import com.baijin.game.core.content.CombatMoveDefinition
import com.baijin.game.core.content.GameContent

enum class Force(val cost: Int, val power: Int, val formalOnly: Boolean = false) {
    NONE(0, 0), LIGHT(3, 2), STRONG(6, 4),
    FORMAL_LIGHT(20, 10, true), FORMAL_MEDIUM(40, 20, true), FORMAL_STRONG(80, 40, true),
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
    private val growth = PermanentGrowth(content)

    fun options(state: GameState, fight: SparringState, force: Force): CombatOptions {
        val training = state.martialTraining
        val learned = content.combatMoves.filter { move ->
            when {
                move.sectMoveStyle != null -> move.id in training.masteredSectMoves
                move.bookMoveStyle != null -> move.id in training.masteredBookMoves
                else -> move.requirements.all { training.levelOf(it.artId) >= it.level }
            }
        }.flatMap { move ->
            val choices = when {
                move.sectMoveStyle != null -> Force.entries.filter { it == Force.NONE || it.formalOnly }
                move.effect != null -> listOf(Force.NONE)
                else -> listOf(force)
            }
            choices.map { selected ->
                val action = CombatAction.Move(move.id, selected)
                CombatOption(action, move.name, block(state, fight, action), move.innerPowerCost + selected.cost)
            }
        }
        val medicines = content.items.filter { it.healthRecovery != null && it.id in state.inventory }.map { item ->
            val action = CombatAction.Medicine(item.id)
            val recovery = inventory.medicineUse(state, item.id, inCombat = true)?.primary?.gain ?: 0
            CombatOption(action, item.name, block(state, fight, action), recovery = recovery,
                quantity = state.inventory.getValue(item.id))
        }
        val breathAction = CombatAction.Breath
        return CombatOptions(learned, medicines, innerPowerUnlocked(state),
            CombatOption(breathAction, "吸气", block(state, fight, breathAction), fight.player.breathCost,
                recovery = fight.player.recover(fight.player.breathHealing).health - fight.player.health),
            fight.fleePercent().takeIf { fight.canFlee })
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

    fun formalAttack(state: GameState, fight: SparringState, action: CombatAction): FormalMultiHitAttack? {
        val move = (action as? CombatAction.Move)?.let { moves[it.moveId] } ?: return null
        val style = move.sectMoveStyle ?: return null
        val weapon = checkNotNull(inventory.weapon(state))
        val level = fight.player.platinumAttackLevel
            ?: martialTraining.effectiveAttackLevel(state.martialTraining, weapon.weaponType)
        val strength = fight.player.strength.takeIf { fight.player.platinumAttackLevel != null }
            ?: growth.value(state, Attribute.STRENGTH)
        return FormalMultiHitAttack(
            plannedHits = style.plannedHits,
            attackPower = 5L + strength + level / 5 + weapon.stats.power,
            effectiveAttack = level,
            strength = strength,
            agility = growth.value(state, Attribute.AGILITY),
            hitBonus = inventory.stats(state).hit,
            defenseLevels = checkNotNull(fight.opponent.defense.formalLevels),
        )
    }

    fun block(state: GameState, fight: SparringState, action: CombatAction): ActionRequirement? = when (action) {
        is CombatAction.Attack -> legacyAttackCost(state, fight, action.force, 0)
        is CombatAction.Move -> moveBlock(state, fight, action)
        CombatAction.Breath -> when {
            !innerPowerUnlocked(state) -> ActionRequirement.InnerPowerActionsLocked
            fight.player.health == fight.player.effectiveMaxHealth -> ActionRequirement.CombatHealthFull
            else -> innerPowerBlock(fight, fight.player.breathCost)
        }
        is CombatAction.Medicine -> when (val block = inventory.medicineBlock(state, action.itemId, inCombat = true)) {
            ActionRequirement.HealingUnavailable -> ActionRequirement.CombatHealthFull
            else -> block
        }
        CombatAction.Flee -> ActionRequirement.FleeUnavailable.takeUnless { fight.canFlee }
    }

    private fun moveBlock(state: GameState, fight: SparringState, action: CombatAction.Move): ActionRequirement? {
        val move = moves[action.moveId] ?: return ActionRequirement.MoveUnavailable
        val weapon = fight.player.weaponType
        val training = state.martialTraining
        move.sectMoveStyle?.let { style ->
            if (move.id !in training.masteredSectMoves || training.formalMembership?.sectId != style.sectId ||
                !fight.formal || fight.opponent.defense.formalLevels == null) return ActionRequirement.MoveUnavailable
        }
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
        if (move.sectMoveStyle == null) return legacyAttackCost(state, fight, action.force, move.innerPowerCost)
        if (action.force != Force.NONE) {
            if (!action.force.formalOnly) return ActionRequirement.MoveUnavailable
            val basicInnerArt = content.study?.basicInnerArtId ?: return ActionRequirement.MoveUnavailable
            if (training.levelOf(basicInnerArt) < 30) return ActionRequirement.InnerPowerActionsLocked
        }
        return innerPowerBlock(fight, move.innerPowerCost + action.force.cost)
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

    private fun innerPowerUnlocked(state: GameState) =
        if (state.contentVersion == PLATINUM_BATTLE_CONTENT) {
            (content.study?.basicInnerArtId?.let(state.martialTraining::levelOf) ?: 0) >= 30
        } else staff?.preparation(state)?.unlocked == true

    private fun legacyAttackCost(state: GameState, fight: SparringState, force: Force, cost: Int): ActionRequirement? {
        if (force != Force.NONE && force.formalOnly != (fight.player.platinumAttackLevel != null)) {
            return ActionRequirement.MoveUnavailable
        }
        if (force != Force.NONE && !innerPowerUnlocked(state)) return ActionRequirement.InnerPowerActionsLocked
        return innerPowerBlock(fight, cost + force.cost)
    }

    private fun innerPowerBlock(fight: SparringState, cost: Int) =
        (cost - fight.player.innerPower).takeIf { it > 0 }?.let(ActionRequirement::CombatInnerPowerMissing)
}

internal const val BREATH_COST = 4
internal const val BREATH_RECOVERY = 8
