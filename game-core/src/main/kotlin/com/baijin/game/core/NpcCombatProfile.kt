package com.baijin.game.core

/** The four unsigned byte fields to which NPC equipment and basics can contribute. */
internal data class NpcCombatAttributes(
    val strength: Int,
    val agility: Int,
    val damage: Int,
    val armor: Int,
) {
    init {
        require(listOf(strength, agility, damage, armor).all { it in 0..255 })
    }

    /** A null modifier means its slot is not equipped. A marked item can contribute zero. */
    fun load(
        weaponDamage: Int?,
        armorProtection: Int?,
        basicUnarmed: Int?,
        basicLightness: Int?,
    ): NpcCombatAttributes {
        val loadedDamage = (damage + (weaponDamage ?: 0)) and 0xff
        if (armorProtection == null) return copy(damage = loadedDamage)

        return NpcCombatAttributes(
            strength = (strength + (basicUnarmed ?: 0) / 10) and 0xff,
            agility = (agility + (basicLightness ?: 0) / 10) and 0xff,
            damage = loadedDamage,
            armor = (armor + armorProtection) and 0xff,
        )
    }

    fun attackRatingIndex(addForce: Int): Int =
        ((strength + damage + (addForce and 0xff) / 2) / 20).coerceAtMost(5)
}

internal fun npcAgeDecade(age: Int): Int = age / 10 * 10

internal fun npcEffectiveSkill(basic: Int?, enabledSpecial: Int?): Int =
    basic?.let { it / 2 + (enabledSpecial ?: 0) } ?: 0

internal fun npcMartialRatingIndex(attack: Int, lightness: Int, parry: Int): Int =
    ((attack + (lightness + parry) / 2) / 15).coerceAtMost(49)
