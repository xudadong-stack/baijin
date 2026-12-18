package com.baijin.game.core

internal data class LoadedPlatinumNpc(
    val profile: PlatinumNpcProfile,
    val attributes: NpcCombatAttributes,
    val weapon: PlatinumGood?,
    val equippedNames: List<String>,
    val carriedItemIds: List<String?>,
    val attackLevel: Int,
    val attackArtNumber: Int,
    val attackArtLevel: Int,
    val lightnessLevel: Int,
    val parryLevel: Int,
) {
    val martialRatingIndex: Int get() = npcMartialRatingIndex(attackLevel, lightnessLevel, parryLevel)
    val attackRatingIndex: Int get() = attributes.attackRatingIndex(profile.combat.force)
}

internal fun PlatinumNpcProfile.loadForBattle(): LoadedPlatinumNpc {
    fun PlatinumNpcItem.good() = checkNotNull(PlatinumGoods.byOriginalNumber(originalNumber)) {
        "Missing good $originalNumber on NPC ${this@loadForBattle.originalNumber}"
    }

    val skillsByNumber = skills.associateBy(PlatinumNpcSkill::originalNumber)
    val weapon = goods.getOrNull(0)?.takeIf { it.equipped }?.good()
    val armor = goods.getOrNull(1)?.takeIf { it.equipped }?.good()
    val attributes = NpcCombatAttributes(attributes.strength, attributes.dexterity, combat.damage, combat.armor).load(
        weapon?.let { checkNotNull(it.damageOrArmor) },
        armor?.let { checkNotNull(it.damageOrArmor) },
        skillsByNumber[1]?.level,
        skillsByNumber[7]?.level,
    )

    fun appliedNumber(applicationIndex: Int): Int? {
        val application = appliedSkillBytes[applicationIndex]
        return if (application and 0x80 == 0) null else application and 0x7f
    }

    fun effectiveLevel(basicNumber: Int, applicationIndex: Int) =
        npcEffectiveSkill(skillsByNumber[basicNumber]?.level, skillsByNumber[appliedNumber(applicationIndex)]?.level)

    val attackBasic = when (weapon?.weaponClass) {
        null -> 1
        PlatinumWeaponClass.SWORD -> 2
        PlatinumWeaponClass.SABER -> 3
        PlatinumWeaponClass.CLUB -> 4
        PlatinumWeaponClass.STAFF -> 5
        PlatinumWeaponClass.WHIP -> 6
        else -> error("No basic art is defined for equipped ${weapon.weaponClass} on NPC $originalNumber")
    }

    val attackSlot = if (weapon == null) 0 else 1
    val attackArt = appliedNumber(attackSlot) ?: attackBasic
    return LoadedPlatinumNpc(
        this,
        attributes,
        weapon,
        visibleEquipment.map { it.good().name },
        goods.take(4).map { item -> item?.good()?.id },
        effectiveLevel(attackBasic, attackSlot),
        attackArt,
        skillsByNumber[attackArt]?.level ?: 0,
        effectiveLevel(basicNumber = 7, applicationIndex = 2),
        effectiveLevel(basicNumber = 8, applicationIndex = 4),
    )
}
