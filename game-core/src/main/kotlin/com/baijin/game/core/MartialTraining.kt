package com.baijin.game.core

import com.baijin.game.core.content.GameContent
import com.baijin.game.core.content.CombatArtSlot
import com.baijin.game.core.content.MartialArtDefinition
import com.baijin.game.core.content.OpeningMartialArtLevel
import com.baijin.game.core.content.OpeningSectDefinition
import kotlinx.serialization.Serializable

@Serializable
data class MartialTrainingState(
    val sectId: String? = null,
    val levels: Map<String, Int> = emptyMap(),
    val appliedUnarmedArtId: String? = null,
    val appliedStaffArtId: String? = null,
    val appliedWeaponArts: Map<WeaponType, String> = emptyMap(),
    val appliedLightnessArtId: String? = null,
    val appliedInnerArtId: String? = null,
    val appliedParryArtId: String? = null,
    val studyProgress: Map<String, Int> = emptyMap(),
    val studiedArts: Set<String> = emptySet(),
    val masteredBookMoves: Set<String> = emptySet(),
    val formalMembership: FormalSectMembership? = null,
    val masteredSectMoves: Set<String> = emptySet(),
) {
    fun levelOf(artId: String): Int = levels[artId] ?: 0
}

data class MartialTrainingView(
    val sect: OpeningSectDefinition?,
    val sectChoices: List<OpeningSectDefinition>,
    val lessons: List<MartialLesson>,
    val appliedUnarmedArt: MartialArtDefinition?,
    val unarmedAttack: UnarmedAttack,
    val staffTraining: List<Pair<MartialArtDefinition, Int>> = emptyList(),
    val appliedStaffArt: MartialArtDefinition? = null,
    val applications: List<ArtApplication> = emptyList(),
    val formalSectName: String? = null,
    val learnedArts: List<MartialArtDefinition> = emptyList(),
)

data class ArtApplication(
    val slot: CombatArtSlot,
    val weapon: WeaponType?,
    val choices: List<MartialArtDefinition>,
    val selectedId: String?,
)

data class MartialLesson(
    val art: MartialArtDefinition,
    val level: Int,
    val nextCost: Int?,
    val requirement: ActionRequirement?,
)

@Serializable
data class UnarmedAttack(
    val power: Int,
    val hitBonus: Int,
    val criticalBonusBasisPoints: Int,
)

internal fun unarmedAttack(
    strength: Int,
    basic: OpeningMartialArtLevel? = null,
    applied: OpeningMartialArtLevel? = null,
): UnarmedAttack {
    val power = 4L + strength + (basic?.powerBonus ?: 0) + (applied?.powerBonus ?: 0)
    return UnarmedAttack(
        power = power.coerceAtMost(Int.MAX_VALUE.toLong()).toInt(),
        hitBonus = applied?.hitBonus ?: 0,
        criticalBonusBasisPoints = applied?.criticalBonusBasisPoints ?: 0,
    )
}

internal class MartialTraining(private val content: GameContent) {
    private val arts = content.martialArts.associateBy { it.id }
    private val basic = content.openingTraining?.basicUnarmedArtId?.let(arts::getValue)
    private val sects = content.openingTraining?.sects.orEmpty()
    private val sectsById = sects.associateBy { it.id }
    private val formalSects = content.study?.sects.orEmpty().associateBy { it.id }
    private val platinum = content.contentVersion == 6
    private val staff = content.openingTraining?.staff
    private val equipmentArtIds = content.items.mapNotNull { it.equipment?.requiredArt?.martialArtId }.toSet()
    private val staffArtIds = listOfNotNull(staff?.basicArtId, staff?.appliedArtId)
    private val studiedArts = content.study?.let { study ->
        study.basicTeacher.artIds + study.literacyTeacher.artIds + study.books.flatMap { it.artIds } +
            study.sects.flatMap { sect -> sect.courses.map { it.artId } }
    }.orEmpty().toSet()

    fun validState(state: GameState): Boolean {
        val training = state.martialTraining
        if (platinum) {
            return training.levels.all { (id, level) -> level in 1..(arts[id]?.maxLevel ?: 0) } &&
                validApplications(training) && (training.sectId == null || training.sectId in sectsById)
        }
        val sect = training.sectId?.let { sectsById[it] ?: return false }
        val sectArtId = sect?.unarmedArtId
        val basicLevel = basic?.let { training.levelOf(it.id) } ?: 0
        val sectLevel = sectArtId?.let(training::levelOf) ?: 0
        val expectedApplied = sectArtId.takeIf { sectLevel > 0 }
        val introductionComplete = staff?.preparation(state)?.unlocked == true
        val expectedStaffArt = staff?.appliedArtId?.takeIf { introductionComplete }
        fun appliedArtValid(id: String, slot: CombatArtSlot, weapon: WeaponType? = null): Boolean =
            training.levelOf(id) > 0 && arts[id]?.let { it.combatSlot == slot && it.weaponType == weapon } == true
        return training.levels.all { (id, level) ->
            when {
                id in studiedArts && id in training.studiedArts -> level in 1..arts.getValue(id).maxLevel
                id == basic?.id || id == sectArtId -> level in 1..arts.getValue(id).openingLevels.size &&
                    (level <= 2 || introductionComplete)
                id in staffArtIds || (sect != null && introductionComplete && id in equipmentArtIds) ->
                    level in 1..arts.getValue(id).maxLevel
                introductionComplete -> arts[id]?.let { art ->
                    art.combatSlot != null && level in 1..art.openingLevels.size &&
                        (art.sectId == null || art.sectId == sect?.id)
                } == true
                else -> false
            }
        } && sectLevel <= basicLevel && (basicLevel < 2 || sectLevel >= 1 || basic?.id in training.studiedArts) &&
            (training.appliedUnarmedArtId == null || training.appliedUnarmedArtId == expectedApplied ||
                (training.appliedUnarmedArtId in training.studiedArts && appliedArtValid(training.appliedUnarmedArtId, CombatArtSlot.UNARMED))) &&
            (training.appliedStaffArtId == null || training.appliedStaffArtId == expectedStaffArt) &&
            (!introductionComplete || (sectLevel > 0 && staffArtIds.all { training.levelOf(it) > 0 })) &&
            training.appliedWeaponArts.all { (weapon, id) -> appliedArtValid(id, CombatArtSlot.WEAPON, weapon) } &&
            training.appliedLightnessArtId?.let { appliedArtValid(it, CombatArtSlot.LIGHTNESS) } != false &&
            training.appliedInnerArtId?.let { appliedArtValid(it, CombatArtSlot.INNER) } != false &&
            training.appliedParryArtId?.let { id ->
                training.levelOf(id) > 0 && arts[id]?.combatSlot in listOf(CombatArtSlot.WEAPON, CombatArtSlot.UNARMED)
            } != false
    }

    private fun validApplications(training: MartialTrainingState): Boolean {
        fun valid(id: String?, slot: CombatArtSlot, weapon: WeaponType? = null): Boolean =
            id == null || (training.levelOf(id) > 0 && arts[id]?.let { it.combatSlot == slot && it.weaponType == weapon } == true)
        return valid(training.appliedUnarmedArtId, CombatArtSlot.UNARMED) &&
            valid(training.appliedLightnessArtId, CombatArtSlot.LIGHTNESS) &&
            valid(training.appliedInnerArtId, CombatArtSlot.INNER) &&
            training.appliedWeaponArts.all { (weapon, id) -> valid(id, CombatArtSlot.WEAPON, weapon) } &&
            training.appliedStaffArtId.let { it == null || (it == staff?.appliedArtId && training.levelOf(it) > 0) } &&
            training.appliedParryArtId.let {
                it == null || (training.levelOf(it) > 0 && arts[it]?.combatSlot in setOf(CombatArtSlot.WEAPON, CombatArtSlot.UNARMED))
            }
    }

    fun introductionBlock(state: GameState): ActionRequirement? {
        val training = state.martialTraining
        val sect = training.sectId?.let(sectsById::getValue) ?: return ActionRequirement.SectRequired
        return listOfNotNull(basic?.id, sect.unarmedArtId).firstOrNull { training.levelOf(it) < 1 }
            ?.let { ActionRequirement.MartialLevelRequired(arts.getValue(it).name, 1) }
    }

    fun weaponAttack(state: GameState, weapon: EquipmentDefinition): UnarmedAttack {
        val training = state.martialTraining
        val type = checkNotNull(weapon.weaponType)
        val itemId = state.equipped[EquipmentSlot.WEAPON]
        val basicId = basicAttackArt(type, itemId)
        val basicStats = level(training, basicId)
        val base = unarmedAttack(state.character.attributes.openingRating(Attribute.STRENGTH), basicStats,
            level(training, usableAttackArt(training, type, itemId).takeIf { basicStats != null }))
        return base.copy(
            power = (base.power.toLong() + weapon.stats.power).coerceAtMost(Int.MAX_VALUE.toLong()).toInt(),
            hitBonus = base.hitBonus + weapon.stats.hit,
        )
    }

    fun effectiveAttackLevel(training: MartialTrainingState, weapon: WeaponType?, itemId: String? = null): Int {
        val basicId = basicAttackArt(weapon, itemId)
        val basicLevel = basicId?.let(training::levelOf) ?: 0
        val appliedLevel = usableAttackArt(training, weapon, itemId)?.let(training::levelOf) ?: 0
        return basicLevel / 2 + appliedLevel
    }

    private fun basicAttackArt(weapon: WeaponType?, itemId: String?): String? = when (weapon) {
        null -> basic?.id
        WeaponType.STAFF -> if (platinum && itemId != null) {
            when (PlatinumGoods.byStableId(itemId)?.weaponClass) {
                PlatinumWeaponClass.STAFF -> "basic_staff"
                PlatinumWeaponClass.CLUB, null -> "sample_basic_staff"
                else -> null
            }.let { it?.takeIf(arts::containsKey) }
        } else if (platinum) content.basicWeaponArts[weapon] else staff?.basicArtId
        else -> content.basicWeaponArts[weapon]
    }

    private fun usableAttackArt(training: MartialTrainingState, weapon: WeaponType?, itemId: String?): String? {
        val applied = appliedAttackArt(training, weapon)
        if (!platinum || weapon != WeaponType.STAFF || itemId == null || applied == null) return applied
        val basic = basicAttackArt(weapon, itemId) ?: return null
        val support = content.study?.platinum?.supportingArtIds?.get(applied) ?: "sample_basic_staff"
        return applied.takeIf { support == basic }
    }

    fun attackLines(training: MartialTrainingState, weapon: WeaponType?) =
        attackLines(appliedAttackArt(training, weapon), weapon)

    fun attackLines(artId: String?, weapon: WeaponType?) =
        arts[artId]?.openingAttackLines.orEmpty().ifEmpty { weaponAttackLines(weapon) }

    fun lightness(training: MartialTrainingState) =
        (level(training, content.basicLightnessArtId)?.evasionBonus ?: 0) +
            (level(training, training.appliedLightnessArtId)?.evasionBonus ?: 0)

    fun parry(training: MartialTrainingState, weapon: WeaponType?): Int {
        val applied = arts[training.appliedParryArtId]?.takeIf { it.id == appliedAttackArt(training, weapon) }
        return (level(training, content.basicParryArtId)?.parryBonus ?: 0) +
            (level(training, applied?.id)?.parryBonus ?: 0)
    }

    private fun level(training: MartialTrainingState, id: String?): OpeningMartialArtLevel? {
        val art = arts[id] ?: return null
        val learned = training.levelOf(art.id)
        if (learned == 0 || art.openingLevels.isEmpty()) return null
        return art.openingLevels[minOf(learned, art.openingLevels.size) - 1]
    }

    fun appliedAttackArt(training: MartialTrainingState, weapon: WeaponType?): String? = when (weapon) {
        null -> training.appliedUnarmedArtId
        WeaponType.STAFF -> training.appliedWeaponArts[weapon] ?: training.appliedStaffArtId
        else -> training.appliedWeaponArts[weapon]
    }

    fun weaponAttackLines(type: WeaponType?) = when (type) {
        WeaponType.STAFF -> listOf("横棍进步，顺势点出", "拧身递棍，直取对手中路", "收回棍尾，转势迎面挑出")
        WeaponType.SWORD -> listOf("提剑向前，剑锋一送", "转腕递剑，循来势平刺", "向旁移步，剑尖斜挑")
        WeaponType.SABER -> listOf("进步扬刀，斜斩而下", "收刀到身侧，借转身横扫", "错开半步，顺势挥刀")
        WeaponType.WHIP -> listOf("扬腕送鞭，鞭梢一甩", "转身抖腕，鞭梢从侧面甩出", "收住鞭身，向前踏步挥出")
        null -> emptyList()
    }

    fun view(state: GameState, weapon: WeaponType? = null): MartialTrainingView {
        val training = state.martialTraining
        val sect = training.sectId?.let(sectsById::getValue)
        val sectArt = sect?.unarmedArtId?.let(arts::getValue)
        val applied = training.appliedUnarmedArtId?.let(arts::getValue)
        val basicStats = level(training, basic?.id)
        val appliedStats = level(training, applied?.id)
        return MartialTrainingView(
            sect = sect,
            sectChoices = if (sect == null && training.formalMembership == null) sects else emptyList(),
            lessons = listOfNotNull(basic, sectArt).map { lesson(state, it) },
            appliedUnarmedArt = applied,
            unarmedAttack = unarmedAttack(state.character.attributes.openingRating(Attribute.STRENGTH), basicStats, appliedStats),
            staffTraining = staffArtIds.mapNotNull { id ->
                training.levelOf(id).takeIf { it > 0 }?.let { arts.getValue(id) to it }
            },
            appliedStaffArt = appliedAttackArt(training, WeaponType.STAFF)?.let(arts::getValue),
            applications = applications(state, weapon),
            formalSectName = training.formalMembership?.let {
                if (it.sectId == XIAOYAO_SECT_ID) "逍遥派" else formalSects[it.sectId]?.name
            },
            learnedArts = content.martialArts.filter { training.levelOf(it.id) > 0 },
        )
    }

    fun apply(
        state: GameState, action: GameAction.SetArtApplication, activeWeapon: WeaponType?,
        changed: (GameState) -> ActionResult,
    ): ActionResult {
        val proposed = applicationState(state, action, activeWeapon)
            ?: return ActionResult.Blocked(ActionRequirement.ArtApplicationUnavailable)
        return changed(proposed)
    }

    fun applicationState(state: GameState, action: GameAction.SetArtApplication, activeWeapon: WeaponType?): GameState? {
        val option = applications(state, activeWeapon).firstOrNull { it.slot == action.slot && it.weapon == action.weapon }
            ?: return null
        val artId = action.artId
        if (artId != null && option.choices.none { it.id == artId }) {
            return null
        }
        val training = state.martialTraining
        val selected = when (action.slot) {
            CombatArtSlot.UNARMED -> training.copy(appliedUnarmedArtId = artId)
            CombatArtSlot.LIGHTNESS -> training.copy(appliedLightnessArtId = artId)
            CombatArtSlot.INNER -> training.copy(appliedInnerArtId = artId)
            CombatArtSlot.PARRY -> training.copy(appliedParryArtId = artId)
            CombatArtSlot.WEAPON -> {
                val weapon = checkNotNull(action.weapon)
                val legacy = artId != null && artId == staff?.appliedArtId
                training.copy(
                    appliedWeaponArts = if (legacy || artId == null) training.appliedWeaponArts - weapon
                        else training.appliedWeaponArts + (weapon to artId),
                    appliedStaffArtId = if (weapon == WeaponType.STAFF) artId.takeIf { legacy } else training.appliedStaffArtId,
                )
            }
            CombatArtSlot.BASIC -> return null
        }
        return state.copy(martialTraining = selected)
    }

    fun applications(state: GameState, activeWeapon: WeaponType?): List<ArtApplication> = buildList {
        val training = state.martialTraining
        val known = training.levels.keys.mapNotNull(arts::get)
        fun append(slot: CombatArtSlot, weapon: WeaponType?, choices: List<MartialArtDefinition>, selectedId: String?) {
            if (choices.isNotEmpty() || selectedId != null) add(ArtApplication(slot, weapon, choices, selectedId))
        }
        append(CombatArtSlot.UNARMED, null, known.filter { it.combatSlot == CombatArtSlot.UNARMED }, training.appliedUnarmedArtId)
        for (weapon in WeaponType.entries) {
            val choices = known.filter { (it.combatSlot == CombatArtSlot.WEAPON && it.weaponType == weapon) ||
                (weapon == WeaponType.STAFF && it.id == staff?.appliedArtId && staff?.preparation(state)?.unlocked == true) }
            append(CombatArtSlot.WEAPON, weapon, choices, appliedAttackArt(training, weapon))
        }
        append(CombatArtSlot.LIGHTNESS, null, known.filter { it.combatSlot == CombatArtSlot.LIGHTNESS }, training.appliedLightnessArtId)
        append(CombatArtSlot.INNER, null, known.filter { it.combatSlot == CombatArtSlot.INNER }, training.appliedInnerArtId)
        if (platinum || staff?.preparation(state)?.unlocked == true) {
            val art = usableAttackArt(training, activeWeapon, state.equipped[EquipmentSlot.WEAPON])?.let(arts::get)
            val allowed = art?.takeIf { it.combatSlot == CombatArtSlot.WEAPON || it.combatSlot == CombatArtSlot.UNARMED }
            append(CombatArtSlot.PARRY, null, listOfNotNull(allowed), training.appliedParryArtId)
        }
    }

    fun join(state: GameState, sectId: String, changed: (GameState) -> ActionResult): ActionResult {
        val training = state.martialTraining
        training.formalMembership?.let {
            return ActionResult.Blocked(ActionRequirement.AlreadyInSect(formalSects[it.sectId]?.name ?: "逍遥派"))
        }
        if (training.sectId != null) {
            return ActionResult.Blocked(ActionRequirement.AlreadyInSect(sectsById.getValue(training.sectId).name))
        }
        if (sectId !in sectsById) return ActionResult.Blocked(ActionRequirement.TrainingUnavailable)
        return changed(state.copy(martialTraining = training.copy(sectId = sectId)))
    }

    fun learn(state: GameState, artId: String, targetLevel: Int, changed: (GameState) -> ActionResult): ActionResult {
        val training = state.martialTraining
        val sectArtId = training.sectId?.let { sectsById.getValue(it).unarmedArtId }
        if (artId != basic?.id && artId != sectArtId) {
            return ActionResult.Blocked(ActionRequirement.TrainingUnavailable)
        }
        val lesson = lesson(state, arts.getValue(artId))
        if (targetLevel != lesson.level + 1) return ActionResult.Blocked(ActionRequirement.MartialLevelChanged)
        lesson.requirement?.let { return ActionResult.Blocked(it) }
        val learned = training.copy(
            levels = training.levels + (artId to targetLevel),
            appliedUnarmedArtId = if (artId == sectArtId && targetLevel == 1) artId else training.appliedUnarmedArtId,
        )
        return changed(state.copy(potential = state.potential - checkNotNull(lesson.nextCost), martialTraining = learned))
    }

    private fun lesson(state: GameState, art: MartialArtDefinition): MartialLesson {
        val training = state.martialTraining
        val level = training.levelOf(art.id)
        val next = art.openingLevels.getOrNull(level)?.takeIf { level < 2 }
            ?: return MartialLesson(art, level, null, ActionRequirement.OpeningTrainingComplete)
        val discount = (state.character.attributes.openingRating(Attribute.INSIGHT) - 4).coerceAtLeast(0) / 2
        val cost = (next.potentialCost - discount).coerceAtLeast(1)
        val basicArt = checkNotNull(basic)
        val sect = training.sectId?.let(sectsById::getValue)
        val requirement = when {
            art.id == basicArt.id && level > 0 && sect == null -> ActionRequirement.SectRequired
            art.id == basicArt.id && level > 0 && sect != null && training.levelOf(sect.unarmedArtId) == 0 ->
                ActionRequirement.MartialLevelRequired(arts.getValue(sect.unarmedArtId).name, 1)
            art.id != basicArt.id && training.levelOf(basicArt.id) < level + 1 ->
                ActionRequirement.MartialLevelRequired(basicArt.name, level + 1)
            state.potential < cost -> ActionRequirement.PotentialMissing(cost - state.potential)
            else -> null
        }
        return MartialLesson(art, level, cost, requirement)
    }
}
