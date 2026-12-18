package com.baijin.game.core.content

import com.baijin.game.core.EquipmentDefinition
import com.baijin.game.core.WeaponType
import kotlinx.serialization.Serializable

@Serializable
data class GameContent(
    val contentVersion: Int,
    val startLocationId: String,
    val locations: List<LocationDefinition>,
    val npcs: List<NpcDefinition>,
    val quests: List<QuestDefinition>,
    val martialArts: List<MartialArtDefinition>,
    val items: List<ItemDefinition>,
    val appearance: AppearanceDefinition,
    val scenes: List<SceneDefinition>,
    val creation: CharacterCreationDefinition,
    val time: GameTimeDefinition,
    val supplies: SupplyDefinition,
    val openingTraining: OpeningTrainingDefinition? = null,
    val openingSparring: OpeningSparringDefinition? = null,
    val shops: List<ShopDefinition> = emptyList(),
    val sectTokenItems: Map<String, String> = emptyMap(),
    val formalBattles: List<OpeningSparringDefinition> = emptyList(),
    val combatMoves: List<CombatMoveDefinition> = emptyList(),
    val basicWeaponArts: Map<WeaponType, String> = emptyMap(),
    val basicLightnessArtId: String? = null,
    val basicParryArtId: String? = null,
    val gatheringSites: List<GatheringDefinition> = emptyList(),
    val exchanges: List<ExchangeDefinition> = emptyList(),
    val pursuit: PursuitDefinition? = null,
    val restitution: RestitutionDefinition? = null,
    val herbDispute: HerbDisputeDefinition? = null,
    val sealTrials: SealTrialDefinition? = null,
    val finale: FinaleDefinition? = null,
    val study: StudyDefinition? = null,
    val publicTrial: PublicTrialDefinition? = null,
)

@Serializable
data class ShopDefinition(val npcId: String, val stock: List<ShopStock>, val earlyBuyback: Boolean = false)

@Serializable
data class ShopStock(
    val itemId: String,
    val forSale: Boolean = false,
    val buysBack: Boolean = true,
    val unlock: ShopUnlock = ShopUnlock.INTRODUCTION,
)

@Serializable
enum class ShopUnlock { START, INTRODUCTION, TRIAL, TWO_TOKENS, FOUR_TOKENS }

@Serializable
data class SupplyDefinition(
    val sellerNpcId: String,
    val foodItemId: String,
    val initialFood: Int,
    val initialWater: Int,
    val foodGain: Int,
    val wellLocationId: String,
    val waterGain: Int,
) {
    fun foodGainFor(item: ItemDefinition): Int? =
        if (item.id == foodItemId) foodGain else item.foodGain
}

interface ContentEntry {
    val id: String
    val name: String
}

@Serializable
data class NpcDefinition(
    override val id: String,
    override val name: String,
    val locationId: String,
    val description: String,
    val challengeEncounterId: String,
    val morality: Int,
    val initialAffinity: Int,
    val luck: Int,
    val dialogue: Map<AffinityBand, List<DialogueTopic>>,
    val services: List<NpcService> = emptyList(),
    val localTopic: NpcLocalTopic? = null,
    val firstVictory: NpcFirstVictory? = null,
) : ContentEntry

/** Personal belongings are separate from combat equipment and shop stock. */
@Serializable
data class NpcFirstVictory(
    val encounterId: String,
    val coins: Int = 0,
    val items: Map<String, Int> = emptyMap(),
    val minimumTokens: Int = 0,
    val personalTrial: Boolean = false,
)

@Serializable
data class NpcLocalTopic(val label: String, val text: String, val beforeChallenge: Boolean = false)

@Serializable
enum class AffinityBand { WARY, NORMAL, CLOSE }

@Serializable
enum class NpcService {
    HOUSEWORK, FOOD, MESSAGE, MESSAGE_HINT, SECT, TRAINING, SPAR, FIND, HERBS, SHOP, TRIAL, COMMISSION, DELIVERY, EXCHANGE, PURSUIT,
    RESTITUTION, HERB_DISPUTE, SEAL_TRIALS, PUBLIC_STUDY,
}

@Serializable
data class DialogueTopic(
    val title: String,
    val text: String,
    val minAppearanceTier: Int? = null,
    val maxAppearanceTier: Int? = null,
    val service: NpcService? = null,
    val ageVariants: List<DialogueAgeVariant> = emptyList(),
)

@Serializable
data class DialogueAgeVariant(
    val text: String,
    val minAge: Long? = null,
    val maxAge: Long? = null,
) {
    internal val ages get() = (minAge ?: 0L)..(maxAge ?: Long.MAX_VALUE)
}

@Serializable
data class QuestDefinition(
    override val id: String,
    override val name: String,
    val giverNpcId: String,
    val turnInNpcId: String,
    val reward: QuestReward,
    val objectives: List<QuestObjective> = emptyList(),
    val repeatBelowExperience: Int? = null,
    val assignOnDialogue: Boolean = false,
    val settleOnObjective: Boolean = false,
    val requiresIntroduction: Boolean = false,
    val turnInItems: List<ItemAmount> = emptyList(),
    val repeatable: Boolean = false,
    val itemCommission: Boolean = false,
    val sectDrill: Boolean = false,
    val deliverySceneId: String? = null,
    val turnInAffinity: TurnInAffinity? = null,
) : ContentEntry {
    val repeats: Boolean get() = repeatable || repeatBelowExperience != null
    val dialogueItemDelivery: Boolean get() = assignOnDialogue && settleOnObjective && turnInItems.isNotEmpty()
}

@Serializable
data class TurnInAffinity(val increase: Int, val reply: String)

@Serializable
data class QuestObjective(
    override val id: String,
    override val name: String,
    val actionLabel: String,
    val locationId: String? = null,
    val npcId: String? = null,
    val completionText: String,
    val assignmentText: String? = null,
    val encounterId: String? = null,
    val housework: HouseworkDefinition? = null,
    val commissionTarget: CommissionTarget? = null,
) : ContentEntry

@Serializable
data class CommissionTarget(val rank: Int, val size: Int, val experience: Int)

@Serializable
data class HouseworkDefinition(val healthCost: Int, val steps: List<String>)

@Serializable
data class QuestReward(
    val coins: Int,
    val potential: Int,
    val experience: Int,
    val items: List<ItemAmount>,
    val martialArts: List<MartialArtGrant>,
)

@Serializable
data class ItemAmount(val itemId: String, val quantity: Int)

@Serializable
data class MartialArtGrant(val martialArtId: String, val level: Int)

@Serializable
data class MartialArtDefinition(
    override val id: String,
    override val name: String,
    val maxLevel: Int,
    val openingLevels: List<OpeningMartialArtLevel> = emptyList(),
    val openingAttackLines: List<String> = emptyList(),
    val combatSlot: CombatArtSlot? = null,
    val weaponType: WeaponType? = null,
    val sectId: String? = null,
) : ContentEntry

@Serializable
data class OpeningMartialArtLevel(
    val potentialCost: Int,
    val powerBonus: Int,
    val hitBonus: Int = 0,
    val criticalBonusBasisPoints: Int = 0,
    val parryBonus: Int = 0,
    val evasionBonus: Int = 0,
)

@Serializable
data class OpeningTrainingDefinition(
    val basicUnarmedArtId: String,
    val sects: List<OpeningSectDefinition>,
    val staff: OpeningStaffDefinition? = null,
)

@Serializable
data class OpeningStaffDefinition(val questId: String, val basicArtId: String, val appliedArtId: String)

@Serializable
data class OpeningSectDefinition(
    override val id: String,
    override val name: String,
    val unarmedArtId: String,
) : ContentEntry

@Serializable
enum class ItemKind { GENERAL, MATERIAL, QUEST, MEDICINE }

@Serializable
data class ItemDefinition(
    override val id: String,
    override val name: String,
    val equipment: EquipmentDefinition? = null,
    val healthRecovery: Int? = null,
    val description: String? = null,
    val kind: ItemKind = ItemKind.GENERAL,
    val woundRecovery: Int? = null,
    val foodGain: Int? = null,
    val waterGain: Int? = null,
    val faceValue: Int? = null,
) : ContentEntry {
    val resaleValue: Int? get() = faceValue?.let { (it * 7L / 10).toInt() }
}

@Serializable
data class AppearanceDefinition(
    val weights: AppearanceWeights,
    val thresholds: List<Int>,
    val descriptions: List<AppearanceDescription>,
) {
    internal fun tierFor(score: Long): Int = 1 + thresholds.count { score >= it }
}

@Serializable
data class AppearanceWeights(
    val strength: Int,
    val agility: Int,
    val insight: Int,
    val constitution: Int,
)

@Serializable
data class AppearanceDescription(val male: String, val female: String)
