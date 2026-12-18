package com.baijin.game.core

import com.baijin.game.core.content.FormalDefenseLevels
import com.baijin.game.core.content.GameContent
import com.baijin.game.core.content.NpcDefinition
import com.baijin.game.core.content.OpeningSparringDefinition
import com.baijin.game.core.content.SparringDefenseDefinition
import com.baijin.game.core.content.SparringOpponentDefinition
import kotlin.random.Random

internal const val PLATINUM_BATTLE_CONTENT = 6
private const val PURSUIT_BATTLE_ID = "platinum_target_125"

// fight.s kill_npc: the first two rolls both select the gender-specific line.
internal fun platinumLastWords(gender: Int, roll: Int): String = when (roll) {
    0, 1 -> if (gender == 0) "二十年后又是一条好汉！" else "啊-----！"
    2 -> "可恶！我怎么会死呢。"
    3 -> "我会在地狱里等着你的。"
    4 -> "有的人活着，他已经死了，有……哎，我还没说完……"
    else -> error("Invalid last words roll")
}

internal data class PlatinumOpponent(
    val id: String,
    val encounterId: String,
    val name: String,
    val fighter: SparringFighter,
    val morality: Int,
    val resident: LoadedPlatinumNpc? = null,
    val pursuit: PlatinumPursuitProfile? = null,
    val finale: FinaleOpponent? = null,
    val description: String = "",
    val archived: Boolean = false,
)

internal class PlatinumBattleRules(
    private val content: GameContent,
    private val inventory: Inventory,
    private val training: MartialTraining,
    private val archive: PlatinumLegacyQuests? = null,
) {
    private val growth = PermanentGrowth(content)
    private val locations = content.locations.associateBy { it.id }
    private val scenes = content.scenes.associateBy { it.id }
    private val residents = content.npcs.associateBy { it.id }
    private val battles = content.formalBattles.associateBy { it.id }
    private val settlement by lazy { PlatinumVictorySettlement(PlatinumEquipmentBag(content.items)) }

    fun opponentAt(
        state: GameState, number: Int, npcSeed: Long? = state.pursuitContactSeed ?: Random.nextLong(),
    ): PlatinumOpponent? {
        if (number == PlatinumPursuit.TARGET) return pursuitAt(state, npcSeed)
        val profile = PlatinumNpcProfiles.byOriginalNumber(number) ?: return null
        val npc = residents[profile.id]
        val ending = if (profile.isFinale) {
            val arena = locations["time_end_finale"] ?: return null
            if (state.position != WorldPosition(arena.sceneId, arena.tile)) return null
            val monkId = PlatinumNpcProfiles.TOWN_MONK_ID
            val monkKilled = monkId in state.platinum.removed || monkId in state.story.deaths
            PlatinumFinale.opponent(state.sealTrials, state.finale, state.platinum.morality, monkKilled)
                ?.takeIf { it.npcNumber == number } ?: return null
        } else {
            if (npc == null || profile.id in state.platinum.removed || profile.id in state.story.deaths) return null
            val place = locations[npc.locationId] ?: return null
            if (!state.position.canReachNpc(place)) return null
            null
        }
        val loaded = profile.loadForBattle()
        val weapon = loaded.weapon?.weaponClass?.battleType()
        val encounter = npc?.challengeEncounterId ?: "${profile.id}_challenge"
        return PlatinumOpponent(
            profile.id, encounter, npc?.name ?: profile.name,
            fighter(
                strength = loaded.attributes.strength,
                agility = loaded.attributes.agility,
                luck = profile.attributes.luck,
                health = profile.combat.health,
                maxHealth = profile.combat.maxHealth,
                effectiveMaxHealth = profile.combat.effectiveMaxHealth,
                innerPower = profile.combat.innerPower,
                maxInnerPower = profile.combat.maxInnerPower,
                damage = loaded.attributes.damage,
                guard = loaded.attributes.armor,
                hit = profile.combat.attack,
                evasion = profile.combat.defense,
                attackLevel = loaded.attackLevel,
                lightness = loaded.lightnessLevel,
                parry = loaded.parryLevel,
                baseParry = battles[encounter]?.opponent?.defense?.baseParryPercent ?: 0,
                weapon = weapon,
                lines = if (npcSeed == null) null else loaded.platinumAttackLines(),
                drain = profile.skills.firstOrNull { it.symbol == "XI_KF" }?.level ?: 0,
            ),
            profile.morality, resident = loaded, finale = ending, description = npc?.description.orEmpty(),
        )
    }

    private fun pursuitAt(state: GameState, npcSeed: Long?): PlatinumOpponent? {
        val old = state.pursuitRound
        if (old != null && state.platinum.pursuit == null) {
            val prior = archive?.pursuitBattleAt(state, old.encounterId) ?: return null
            return PlatinumOpponent(old.targetNpcId, old.encounterId, prior.npc.name, prior.fighter(),
                prior.npc.morality, archived = true, description = prior.npc.description)
        }
        val round = PlatinumPursuit.activeTarget(state.platinum.pursuit) ?: return null
        val sceneId = round.sceneId(locations)
        if (state.position.sceneId != sceneId || !state.position.tile.isAdjacentTo(round.spot.occupied) ||
            scenes[sceneId]?.isWalkable(round.spot.occupied) != true) return null

        val stats = inventory.stats(state)
        val character = state.character
        val innate = character.attributes
        val source = PursuitSourceStats(
            stats.hit, stats.evasion, inventory.weapon(state)?.stats?.power ?: 0, stats.protection,
            innate.strength, innate.agility, innate.insight, innate.constitution, character.appearanceTier, character.luck,
            state.experience, character.maxHealth, character.maxInnerPower, state.martialTraining.levels.values,
        )
        val seed = npcSeed ?: (round.acceptedSecond xor round.hashCode().toLong())
        val profile = PlatinumPursuit.profile(round, source, { number ->
            checkNotNull(PlatinumGoods.byOriginalNumber(number)?.damageOrArmor)
        }, Random(seed)) ?: return null
        val loaded = profile.stats
        val weapon = PlatinumGoods.byOriginalNumber(profile.weaponNumber)?.weaponClass?.battleType()
        val level = profile.skills.getValue(2)
        val health = profile.maxHealth.coerceAtLeast(1)
        return PlatinumOpponent(
            PURSUIT_BATTLE_ID, PURSUIT_BATTLE_ID, round.name,
            fighter(loaded.strength, loaded.agility, loaded.luck, health, health, health,
                profile.innerPower, loaded.maxInnerPower, loaded.damage and 0xff, loaded.armor,
                loaded.attack, loaded.defense, level / 2 + level, level / 2 + level, level / 2 + level,
                baseParry = 0, weapon = weapon,
                lines = if (npcSeed == null) null else profile.platinumAttackLines()),
            profile.morality, pursuit = profile,
        )
    }

    private fun LegacyPursuitBattle.fighter(): SparringFighter {
        val opponent = definition.opponent
        return SparringFighter(
            strength = opponent.strength,
            agility = opponent.agility,
            luck = npc.luck,
            health = opponent.maxHealth,
            maxHealth = opponent.maxHealth,
            effectiveMaxHealth = opponent.maxHealth,
            innerPower = opponent.maxInnerPower,
            maxInnerPower = opponent.maxInnerPower,
            attack = unarmedAttack(opponent.strength).let {
                it.copy(power = (it.power.toLong() + opponent.powerBonus).coerceAtMost(Int.MAX_VALUE.toLong()).toInt(),
                    hitBonus = opponent.hitBonus)
            },
            defense = opponent.defense.copy(
                evasionBonus = opponent.defense.evasionBonus + opponent.lightnessBonus,
                formalLevels = opponent.defense.formalLevels ?: FormalDefenseLevels(0, 0),
            ),
            attackLines = training.attackLines(opponent.attackArtId, opponent.weaponType),
            weaponType = opponent.weaponType,
            lightnessBonus = opponent.lightnessBonus,
        )
    }

    fun player(state: GameState): SparringFighter {
        val character = state.character
        val stats = inventory.stats(state)
        val weapon = inventory.weapon(state)
        val arts = state.martialTraining
        val lightness = (content.basicLightnessArtId?.let(arts::levelOf) ?: 0) / 2 +
            (arts.appliedLightnessArtId?.let(arts::levelOf) ?: 0)
        val appliedAttack = when (val type = weapon?.weaponType) {
            null -> arts.appliedUnarmedArtId
            WeaponType.STAFF -> arts.appliedWeaponArts[type] ?: arts.appliedStaffArtId
            else -> arts.appliedWeaponArts[type]
        }
        val basicAttack = when (val type = weapon?.weaponType) {
            null -> content.openingTraining?.basicUnarmedArtId
            WeaponType.STAFF -> {
                val item = state.equipped[EquipmentSlot.WEAPON]?.let(PlatinumGoods::byStableId)
                when (item?.weaponClass) {
                    PlatinumWeaponClass.STAFF -> content.basicWeaponArts[type]
                    else -> "sample_basic_staff"
                }
            }
            else -> content.basicWeaponArts[type]
        }
        val attack = (basicAttack?.let(arts::levelOf) ?: 0) / 2 + (appliedAttack?.let(arts::levelOf) ?: 0)
        val parry = (content.basicParryArtId?.let(arts::levelOf) ?: 0) / 2 +
            (arts.appliedParryArtId?.takeIf { it == appliedAttack }?.let(arts::levelOf) ?: 0)
        val inner = ((content.study?.basicInnerArtId?.let(arts::levelOf) ?: 0) / 2) +
            (arts.appliedInnerArtId?.let(arts::levelOf) ?: 0)
        return fighter(
            growth.value(state, Attribute.STRENGTH), growth.value(state, Attribute.AGILITY), character.luck,
            character.health, character.maxHealth, character.effectiveMaxHealth,
            character.innerPower, character.maxInnerPower,
            weapon?.stats?.power ?: 0, stats.protection, stats.hit, stats.evasion,
            attack, lightness, parry, 5 + stats.parry, weapon?.weaponType,
            arts.levelOf(BloodDrain.ART_ID), inner,
        ).copy(attackLines = training.attackLines(arts, weapon?.weaponType))
    }

    fun settle(state: GameState, opponent: PlatinumOpponent, choice: Disposition): PlatinumVictoryOutcome? {
        val progress = state.platinum
        return if (opponent.pursuit != null) settlement.pursuitTarget(
            state, choice, opponent.pursuit, progress.morality, progress.commissions, progress.pursuit, progress.kills,
        ) else settlement.resident(state, choice, checkNotNull(opponent.resident),
            progress.morality, progress.commissions, progress.pursuit, progress.kills)
    }

    fun report(
        outcome: PlatinumVictoryOutcome, opponent: PlatinumOpponent, choice: Disposition, seed: Long,
    ): String = buildString {
        val gender = opponent.pursuit?.round?.gender ?: checkNotNull(opponent.resident).profile.genderValue
        val line = if (choice == Disposition.SPARE) "……" else platinumLastWords(gender, Random(seed).nextInt(5))
        appendLine("${opponent.name}「$line」")
        append(if (choice == Disposition.KILL) "你击杀了${opponent.name}，此人已离场。" else "你放过了${opponent.name}。")
        if (outcome.coinsGranted > 0) append("\n获得 ${outcome.coinsGranted} 铜。")
        if (outcome.effects.experience > 0) {
            append("\n获得 ${outcome.effects.experience} 实战经验、${outcome.effects.potential} 潜能。")
        }
        if (outcome.itemAttempts.isNotEmpty()) {
            append("\n")
            append(outcome.itemAttempts.joinToString("、") { attempt ->
                val name = PlatinumGoods.byStableId(attempt.itemId)?.name ?: attempt.itemId
                if (attempt.received) name else "${name}（未入包）"
            })
        }
    }

    fun inspect(opponent: PlatinumOpponent): String {
        if (opponent.archived) return "${opponent.name}\n${opponent.description}\n气血 ${opponent.fighter.maxHealth}"
        val resident = opponent.resident
        val target = opponent.pursuit
        val age = resident?.profile?.ageDecade ?: checkNotNull(target).ageBand
        val fighter = opponent.fighter
        val defense = checkNotNull(fighter.defense.formalLevels)
        val martial = resident?.martialRatingIndex
            ?: npcMartialRatingIndex(checkNotNull(fighter.platinumAttackLevel), defense.effectiveLightness, defense.effectiveParry)
        val attack = resident?.attackRatingIndex ?: NpcCombatAttributes(
            fighter.strength and 0xff, fighter.agility and 0xff, checkNotNull(target).stats.damage and 0xff,
            fighter.defense.protection and 0xff,
        ).attackRatingIndex(checkNotNull(target).addForce)
        val equipment = resident?.equippedNames ?: listOfNotNull(
            target?.weaponNumber?.let(PlatinumGoods::byOriginalNumber)?.name,
        )
        return buildString {
            append(opponent.name)
            append(if (age == 0) "\n未满十岁" else "\n约 ${age} 岁")
            append("\n武艺　").append(martialLabels[martial])
            append("\n出手　").append(attackLabels[attack])
            append("\n穿戴　").append(equipment.joinToString("、").ifEmpty { "无" })
            if (opponent.description.isNotBlank()) append("\n\n").append(opponent.description)
        }
    }

    private fun fighter(
        strength: Int, agility: Int, luck: Int, health: Int, maxHealth: Int, effectiveMaxHealth: Int,
        innerPower: Int, maxInnerPower: Int, damage: Int, guard: Int, hit: Int, evasion: Int,
        attackLevel: Int, lightness: Int, parry: Int, baseParry: Int, weapon: WeaponType?,
        drain: Int = 0, inner: Int = 0, lines: List<String>? = null,
    ) = SparringFighter(
        strength, agility, luck, health, maxHealth, effectiveMaxHealth, innerPower, maxInnerPower,
        UnarmedAttack((5L + strength + attackLevel / 5 + damage).coerceIn(0, Int.MAX_VALUE.toLong()).toInt(), hit, 0),
        SparringDefenseDefinition(baseParry, guard, evasion, FormalDefenseLevels(lightness, parry)),
        attackLines = lines ?: training.attackLines(null, weapon), weaponType = weapon, lightnessBonus = lightness,
        platinumAttackLevel = attackLevel, bloodDrainLevel = drain, platinumInnerLevel = inner,
    )
}

/** Configuration entry for a resident; dynamic pursuit and finale are selected by the engine. */
fun platinumEncounter(npc: NpcDefinition, baseParryPercent: Int = 0): OpeningSparringDefinition {
    val profile = requireNotNull(PlatinumNpcProfiles.byStableId(npc.id)).also { require(!it.isFinale) }
    val loaded = profile.loadForBattle()
    val attributes = loaded.attributes
    return OpeningSparringDefinition(
        id = npc.challengeEncounterId,
        npcId = npc.id,
        playerDefense = SparringDefenseDefinition(5),
        opponent = SparringOpponentDefinition(
            strength = attributes.strength, agility = attributes.agility,
            maxHealth = profile.combat.maxHealth, maxInnerPower = profile.combat.maxInnerPower,
            defense = SparringDefenseDefinition(baseParryPercent, attributes.armor, profile.combat.defense,
                FormalDefenseLevels(loaded.lightnessLevel, loaded.parryLevel)),
            powerBonus = attributes.damage, weaponType = loaded.weapon?.weaponClass?.battleType(),
            hitBonus = profile.combat.attack,
        ),
        damageVariance = 0,
    )
}

private fun PlatinumWeaponClass.battleType(): WeaponType? = when (this) {
    PlatinumWeaponClass.SWORD -> WeaponType.SWORD
    PlatinumWeaponClass.SABER -> WeaponType.SABER
    PlatinumWeaponClass.STAFF, PlatinumWeaponClass.CLUB -> WeaponType.STAFF
    PlatinumWeaponClass.WHIP -> WeaponType.WHIP
    else -> null
}

private val martialLabels = listOf(
    "尚未入门", "开始习武", "略识拳路", "初学招式", "脚步渐稳",
    "已习基础", "步法有章", "拳脚有度", "架势渐成", "起落有序",
    "出招稳妥", "攻防有节", "招法连贯", "身手灵活", "应变从容",
    "招式纯熟", "颇有功底", "举动沉稳", "招路渐广", "进退自如",
    "运用自如", "长于应变", "攻守兼备", "劲力周全", "技艺深厚",
    "善察破绽", "发收由心", "招式严整", "妙用纯熟", "造诣已深",
    "精通其道", "随手成招", "应敌有余", "功力精纯", "独有心得",
    "颇具宗师风范", "攻守圆熟", "一门大成", "造诣精深", "技压群雄",
    "武学卓绝", "一身本事少有敌手", "出招收势浑然一体", "武道有成", "功力罕见",
    "境界深远", "有宗师气象", "出手已臻化境", "罕遇匹敌", "难测深浅",
)
private val attackLabels = listOf("出手轻缓", "出手稳健", "出手凌厉", "力道雄浑", "劲势逼人", "威势惊人")
