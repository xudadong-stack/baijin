package com.baijin.game.core

import kotlinx.serialization.Serializable

@Serializable
enum class Gender { MALE, FEMALE }

enum class Attribute { STRENGTH, AGILITY, INSIGHT, CONSTITUTION }

/** Current exploration posture, supplied by the foreground session. */
enum class ExplorationPosture(val recoveryMultiplier: Int) {
    STANDING(1), CROSS_LEGGED(2),
}

@Serializable
data class Attributes(val strength: Int, val agility: Int, val insight: Int, val constitution: Int) {
    operator fun get(attribute: Attribute): Int = when (attribute) {
        Attribute.STRENGTH -> strength
        Attribute.AGILITY -> agility
        Attribute.INSIGHT -> insight
        Attribute.CONSTITUTION -> constitution
    }

    // Opening combat profiles and early lesson discounts use the 4..10 scale.
    internal fun openingRating(attribute: Attribute): Int =
        if (this[attribute] !in 10..30 || isLegacy()) this[attribute] else 1 + (this[attribute] * 3 + 5) / 10

    // Innate strength also applies to an archived battle still waiting to migrate its attributes.
    val foodCapacity: Int get() = (formalAttribute(this, Attribute.STRENGTH) + 5) * 15
    val waterCapacity: Int get() = (formalAttribute(this, Attribute.STRENGTH) + 4) * 15

    internal fun isLegacy(): Boolean =
        Attribute.entries.all { this[it] in 4..10 } && strength + agility + insight + constitution == 28

    fun withValue(attribute: Attribute, value: Int): Attributes = when (attribute) {
        Attribute.STRENGTH -> copy(strength = value)
        Attribute.AGILITY -> copy(agility = value)
        Attribute.INSIGHT -> copy(insight = value)
        Attribute.CONSTITUTION -> copy(constitution = value)
    }
}

@Serializable
data class CharacterState(
    val gender: Gender,
    val attributes: Attributes,
    val luck: Int,
    val appearanceTier: Int,
    val health: Int,
    val maxHealth: Int,
    val effectiveMaxHealth: Int,
    val innerPower: Int,
    val maxInnerPower: Int,
)
