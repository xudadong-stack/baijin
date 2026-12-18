package com.baijin.game.core

import com.baijin.game.core.content.GameContent
import com.baijin.game.core.content.ItemDefinition
import com.baijin.game.core.content.MartialArtGrant
import kotlinx.serialization.Serializable

@Serializable
enum class EquipmentSlot { WEAPON, HEAD, BODY, HANDS, FEET }

@Serializable
enum class WeaponType { SWORD, SABER, STAFF, WHIP }

@Serializable
data class EquipmentDefinition(
    val slot: EquipmentSlot,
    val weaponType: WeaponType? = null,
    val stats: EquipmentStats = EquipmentStats(),
    val requiredAttributes: Map<Attribute, Int> = emptyMap(),
    val requiredArt: MartialArtGrant? = null,
)

@Serializable
data class EquipmentStats(
    val power: Int = 0,
    val hit: Int = 0,
    val parry: Int = 0,
    val protection: Int = 0,
    val evasion: Int = 0,
) {
    operator fun plus(other: EquipmentStats) = EquipmentStats(
        power + other.power, hit + other.hit, parry + other.parry,
        protection + other.protection, evasion + other.evasion,
    )
}

enum class InventoryEffect { FOOD, HEAL, REPAIR_WOUND }

data class InventoryReading(
    val amount: Int,
    val current: Int,
    val maximum: Int,
    val after: Int = current + minOf(amount, maximum - current),
) {
    val gain: Int get() = after - current
}

data class InventoryUse(
    val effect: InventoryEffect,
    val primary: InventoryReading,
    val water: InventoryReading? = null,
) {
    val canUse: Boolean get() = primary.gain > 0 || (water?.gain ?: 0) > 0
}

data class InventoryStack(
    val item: ItemDefinition,
    val quantity: Int,
    val worn: Boolean,
    val use: InventoryUse?,
    val equipBlock: ActionRequirement?,
) {
    val available: Int get() = quantity - if (worn) 1 else 0
}

data class InventoryView(
    val stacks: List<InventoryStack>,
    val equipped: Map<EquipmentSlot, String>,
    val equipmentUnlocked: Boolean,
    val stats: EquipmentStats,
)

internal class Inventory(private val content: GameContent) {
    private val growth = PermanentGrowth(content)
    private val items = content.items.associateBy(ItemDefinition::id)
    private val arts = content.martialArts.associateBy { it.id }
    private val staff = content.openingTraining?.staff

    fun equipmentUnlocked(state: GameState) =
        content.contentVersion == PLATINUM_CONTENT_VERSION || state.publicTrialPrepared || (staff?.preparation(state)?.unlocked ?: true)

    fun validState(state: GameState): Boolean =
        state.inventory.all { (id, count) -> id in items && count > 0 } &&
            state.equipped.all { (slot, id) ->
                val gear = items[id]?.equipment
                gear?.slot == slot && equipBlock(state, gear) == null && (state.inventory[id] ?: 0) > 0
            }

    fun view(state: GameState): InventoryView {
        val stacks = content.items.mapNotNull { item ->
            val quantity = state.inventory[item.id] ?: return@mapNotNull null
            InventoryStack(
                item, quantity, state.isWearing(item.id), use(state, item),
                item.equipment?.let { equipBlock(state, it) },
            )
        }
        return InventoryView(stacks, state.equipped, equipmentUnlocked(state), stats(state))
    }

    fun stats(state: GameState): EquipmentStats =
        state.equipped.values.fold(EquipmentStats()) { total, id -> total + gear(id).stats }

    fun weapon(state: GameState): EquipmentDefinition? = items[state.equipped[EquipmentSlot.WEAPON]]?.equipment

    fun equip(state: GameState, itemId: String, changed: (GameState) -> ActionResult): ActionResult {
        val gear = items[itemId]?.equipment ?: return ActionResult.Blocked(ActionRequirement.ItemNotEquipment)
        if ((state.inventory[itemId] ?: 0) == 0) return ActionResult.Blocked(ActionRequirement.ItemMissing)
        equipBlock(state, gear)?.let { return ActionResult.Blocked(it) }
        if (state.equipped[gear.slot] == itemId) return ActionResult.Blocked(ActionRequirement.EquipmentChanged)
        return changed(state.copy(equipped = state.equipped + (gear.slot to itemId)))
    }

    fun unequip(
        state: GameState, slot: EquipmentSlot, expectedItemId: String, changed: (GameState) -> ActionResult,
    ): ActionResult {
        if (!equipmentUnlocked(state)) return ActionResult.Blocked(ActionRequirement.EquipmentLocked)
        if (state.equipped[slot] != expectedItemId) return ActionResult.Blocked(ActionRequirement.EquipmentChanged)
        return changed(state.copy(equipped = state.equipped - slot))
    }

    fun heal(state: GameState, itemId: String, changed: (GameState) -> ActionResult): ActionResult {
        medicineBlock(state, itemId)?.let { return ActionResult.Blocked(it) }
        val use = checkNotNull(medicineUse(state, itemId))
        val character = when (use.effect) {
            InventoryEffect.HEAL -> state.character.copy(health = use.primary.after)
            InventoryEffect.REPAIR_WOUND -> state.character.copy(effectiveMaxHealth = use.primary.after)
            InventoryEffect.FOOD -> error("Food is handled separately")
        }
        return changed(state.consumeOne(itemId).copy(character = character))
    }

    fun medicineBlock(state: GameState, itemId: String, inCombat: Boolean = false): ActionRequirement? {
        val use = medicineUse(state, itemId, inCombat) ?: return ActionRequirement.ItemNotHealing
        if (itemId !in state.inventory) return ActionRequirement.ItemMissing
        if (state.character.health == 0 || !use.canUse) {
            return if (use.effect == InventoryEffect.REPAIR_WOUND) ActionRequirement.NoWound
                else ActionRequirement.HealingUnavailable
        }
        return null
    }

    fun medicineUse(state: GameState, itemId: String, inCombat: Boolean = false): InventoryUse? =
        items[itemId]?.let { use(state, it) }?.takeIf {
            it.effect == InventoryEffect.HEAL || (!inCombat && it.effect == InventoryEffect.REPAIR_WOUND)
        }

    private fun gear(itemId: String) = checkNotNull(items.getValue(itemId).equipment)

    fun foodUse(state: GameState, item: ItemDefinition): InventoryUse? {
        val amount = content.supplies.foodGainFor(item) ?: return null
        return InventoryUse(
            InventoryEffect.FOOD,
            InventoryReading(amount, state.food, state.maxFood),
            item.waterGain?.let { InventoryReading(it, state.water, state.maxWater) },
        )
    }

    private fun use(state: GameState, item: ItemDefinition): InventoryUse? {
        foodUse(state, item)?.let { return it }
        val character = state.character
        item.healthRecovery?.let { recover ->
            val health = character.health
            val limit = character.effectiveMaxHealth
            val after = if (health > 0) health + recover.coerceAtMost(limit - health) else health
            return InventoryUse(InventoryEffect.HEAL, InventoryReading(recover, health, limit, after))
        }
        val repair = item.woundRecovery ?: return null
        val limit = character.effectiveMaxHealth
        val after = if (character.health > 0) limit + minOf(repair, character.maxHealth - limit) else limit
        return InventoryUse(InventoryEffect.REPAIR_WOUND, InventoryReading(repair, limit, character.maxHealth, after))
    }

    private fun equipBlock(state: GameState, gear: EquipmentDefinition): ActionRequirement? {
        if (!equipmentUnlocked(state)) return ActionRequirement.EquipmentLocked
        gear.requiredAttributes.entries.firstOrNull { growth.value(state, it.key) < it.value }?.let {
            return ActionRequirement.EquipmentAttributeRequired(it.key, it.value, growth.value(state, it.key))
        }
        gear.requiredArt?.let { required ->
            val current = state.martialTraining.levelOf(required.martialArtId)
            if (current < required.level) {
                return ActionRequirement.EquipmentArtRequired(arts.getValue(required.martialArtId).name, required.level, current)
            }
        }
        return null
    }
}

internal fun GameState.consumeOne(itemId: String): GameState {
    val count = inventory.getValue(itemId)
    return copy(inventory = if (count == 1) inventory - itemId else inventory + (itemId to count - 1))
}

private fun GameState.isWearing(itemId: String): Boolean = itemId in equipped.values

internal fun GameState.availableQuantity(itemId: String): Int =
    (inventory[itemId] ?: 0) - if (isWearing(itemId)) 1 else 0
