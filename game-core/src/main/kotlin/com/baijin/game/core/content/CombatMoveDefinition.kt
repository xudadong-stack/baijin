package com.baijin.game.core.content

import com.baijin.game.core.WeaponType
import kotlinx.serialization.Serializable

@Serializable
enum class CombatArtSlot { BASIC, UNARMED, WEAPON, LIGHTNESS, INNER, PARRY }

@Serializable
data class CombatArtRequirement(val artId: String, val level: Int, val slot: CombatArtSlot)

@Serializable
data class CombatEffect(val parry: Int = 0, val evasion: Int = 0)

@Serializable
enum class BookMoveStyle { SEEK_OPENING, RETURN_EDGE }

@Serializable
enum class SectMoveStyle(
    val sectId: String,
    val plannedHits: Int,
    val teachingArtId: String,
    val teachingTier: SectStudyTier,
) {
    THREE_RINGS("taiji", 3, "taiji_sword", SectStudyTier.CORE),
}

@Serializable
data class CombatMoveDefinition(
    override val id: String,
    override val name: String,
    val innerPowerCost: Int,
    val lines: List<String>,
    val requirements: List<CombatArtRequirement> = emptyList(),
    val weapon: WeaponType? = null,
    val unarmed: Boolean = false,
    val power: Int = 0,
    val hit: Int = 0,
    val criticalBasisPoints: Int = 0,
    val variance: Int = 1,
    val wound: Int = 0,
    val showOpening: Boolean = false,
    val effect: CombatEffect? = null,
    val bookMoveStyle: BookMoveStyle? = null,
    val sectMoveStyle: SectMoveStyle? = null,
) : ContentEntry
