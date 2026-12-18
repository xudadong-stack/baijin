package com.baijin.game.core

import com.baijin.game.core.content.GameContent
import com.baijin.game.core.content.CombatArtSlot
import com.baijin.game.core.content.GameTimeDefinition
import com.baijin.game.core.content.ItemDefinition
import com.baijin.game.core.content.LocationDefinition
import com.baijin.game.core.content.NpcDefinition
import com.baijin.game.core.content.NpcService
import com.baijin.game.core.content.OpeningSparringDefinition
import com.baijin.game.core.content.SceneDefinition
import com.baijin.game.core.content.SectStudyTier
import com.baijin.game.core.content.SupplyDefinition
import com.baijin.game.core.content.ShopUnlock
import java.util.UUID
import kotlin.random.Random
import kotlinx.serialization.Serializable
import kotlinx.serialization.Transient

@Serializable
data class GameState(
    val contentVersion: Int,
    val position: WorldPosition,
    val facing: Direction,
    val character: CharacterState,
    val gameTime: Long,
    val food: Int,
    val water: Int,
    val coins: Int,
    val inventory: Map<String, Int> = emptyMap(),
    val potential: Int = 0,
    val experience: Int = 0,
    val affinities: Map<String, Int> = emptyMap(),
    val questRounds: Map<String, QuestRound> = emptyMap(),
    val martialTraining: MartialTrainingState = MartialTrainingState(),
    val lastSparring: SparringReceipt? = null,
    val equipped: Map<EquipmentSlot, String> = emptyMap(),
    // Set by either trial's confirmation after the player has won.
    val trialTurnedIn: Boolean = false,
    val wonEncounters: Set<String> = emptySet(),
    val gatheringReadyAt: Map<String, Long> = emptyMap(),
    val pursuitRound: PursuitRound? = null,
    val story: StoryState = StoryState(),
    val sealTrials: SealTrialProgress = SealTrialProgress(),
    val publicTrialPrepared: Boolean = false,
    val publicTrialConfirmed: Boolean = false,
    val finale: FinaleProgress = FinaleProgress(),
    val cultivation: InnerCultivationState = InnerCultivationState(),
    // Older saves only record action time. Use it once as the best available estimate in seconds.
    val playedMillis: Long = gameTime.coerceIn(0, Long.MAX_VALUE / 1000) * 1000,
    val recoveryMillis: Int = 0,
    val ageHealthCredit: Int = 0,
    val constitutionGrowthCredit: Int = 0,
    val platinum: PlatinumProgress = PlatinumProgress(),
    // Only the open interaction needs this choice. Saved battles already identify their opponent.
    @Transient internal val interactingNpcId: String? = null,
    // One roll per contact with a live fugitive. A battle takes its own persistent copy.
    @Transient internal val pursuitContactSeed: Long? = null,
) {
    val maxFood: Int get() = character.attributes.foodCapacity
    val maxWater: Int get() = character.attributes.waterCapacity
    val hasSupplies: Boolean get() = food > 0 && water > 0
}

sealed interface GameAction {
    data class Start(val gender: Gender, val attributes: Attributes) : GameAction
    data class Move(val direction: Direction) : GameAction
    data object Meditate : GameAction
    data object HealWounds : GameAction
    data class ReceiveInnerInstruction(val npcId: String) : GameAction
    data object InspectLocation : GameAction
    data class InspectNpc(val npcId: String, val seed: Long = Random.nextLong()) : GameAction
    data class BuyFood(val npcId: String) : GameAction
    data class BuyItem(val npcId: String, val itemId: String) : GameAction
    data class SellItem(val npcId: String, val itemId: String) : GameAction
    data class Gather(val seed: Long = Random.nextLong()) : GameAction
    data class ExchangeItems(val npcId: String) : GameAction
    data class Eat(val itemId: String) : GameAction
    data class UseMedicine(val itemId: String) : GameAction
    data class Equip(val itemId: String) : GameAction
    data class Unequip(val slot: EquipmentSlot, val itemId: String) : GameAction
    data object Drink : GameAction
    data class AdvanceHousework(val work: HouseworkRun) : GameAction
    data class TalkToNpc(val npcId: String, val seed: Long = Random.nextLong()) : GameAction
    data class AcceptQuest(val questId: String, val objectiveId: String, val previousRound: Int) : GameAction
    data class CompleteQuestObjective(val questId: String, val objectiveId: String, val round: Int) : GameAction
    data class TurnInQuest(val questId: String, val round: Int) : GameAction
    data class JoinSect(val npcId: String, val sectId: String) : GameAction
    data class JoinFormalSect(val npcId: String, val sectId: String) : GameAction
    data class LearnMartialArt(val npcId: String, val artId: String, val targetLevel: Int) : GameAction
    data class StudyArt(val artId: String, val method: StudyMethod, val bookId: String? = null) : GameAction
    data class MasterBookMove(val bookId: String) : GameAction
    data class MasterSectMove(val moveId: String) : GameAction
    data class TakeHiddenBook(val itemId: String) : GameAction
    data object EnrollPublicTrial : GameAction
    data class SetArtApplication(val slot: CombatArtSlot, val weapon: WeaponType?, val artId: String?) : GameAction
    data class BeginSparring(val npcId: String, val seed: Long = Random.nextLong()) : GameAction
    data class AttackSparring(val boutId: String, val roundNumber: Int) : GameAction
    data class BeginFormalBattle(val encounterId: String, val seed: Long = Random.nextLong()) : GameAction
    data class ActInBattle(val boutId: String, val roundNumber: Int, val action: CombatAction) : GameAction
    data class ResolveDisposition(val boutId: String, val choice: Disposition) : GameAction
    data class PayRestitution(val eventId: String) : GameAction
    data class ChooseHerbDispute(val choice: HerbDisputeChoice) : GameAction
    data object OpenSealTrials : GameAction
    data class ActAtSealSite(val activity: SealActivity) : GameAction
    data class ChooseAtGate(val choice: GateChoice) : GameAction
    data class ClaimSparringLoot(val boutId: String) : GameAction
    data class ReadBeforeSparring(val boutId: String) : GameAction
}

data class Exploration(
    val scene: SceneDefinition,
    val locations: List<LocationDefinition>,
    val currentLocation: LocationDefinition?,
    val locationName: String,
    val appearanceDescription: String?,
    val timeRules: GameTimeDefinition,
    val supplies: SupplyDefinition,
    val items: List<ItemDefinition>,
    val wellHere: Boolean,
    val dialogue: NpcDialogue?,
    val npcMarkers: List<NpcMarker>,
    val quests: List<QuestView>,
    val martialTraining: MartialTrainingView,
    val inventory: InventoryView,
    val shop: ShopView? = null,
    val sectPreparation: SectPreparation? = null,
    val formalBattleIds: List<String> = emptyList(),
    val npcChallenge: OpeningSparringDefinition? = null,
    val npcFirstVictory: NpcFirstVictoryView? = null,
    val gathering: GatheringView? = null,
    val exchange: ExchangeView? = null,
    val pursuit: PursuitView? = null,
    val disposition: DispositionView? = null,
    val restitution: List<RestitutionView> = emptyList(),
    val herbDispute: HerbDisputeView? = null,
    val sealTrials: SealTrialsView? = null,
    val publicLessons: List<StudyOption> = emptyList(),
    val formalSectTraining: FormalSectTrainingView? = null,
    val sectLessons: List<StudyOption> = emptyList(),
    val selfPractice: List<StudyOption> = emptyList(),
    val bookStudy: List<StudyOption> = emptyList(),
    val bookMoveOptions: List<BookMoveOption> = emptyList(),
    val sectMoveOptions: List<SectMoveOption> = emptyList(),
    val studyExamQuestIds: List<String> = emptyList(),
    val innerInstruction: InnerInstructionView? = null,
    val meditation: MeditationView? = null,
    val innerHealing: InnerHealingView? = null,
    val age: Long? = null,
    val healthPerTick: Int = 0,
    val permanentAttributes: PermanentAttributes? = null,
    val hiddenBook: HiddenBookView? = null,
    val publicTrial: PublicTrialView? = null,
    val finale: FinaleView? = null,
)

sealed interface ActionResult {
    data class Changed(
        val state: GameState,
        val exploration: Exploration,
        val sparring: SavedSparring? = null,
        val completedSparringRound: SparringRound? = null,
    ) : ActionResult
    data class Display(
        val state: GameState,
        val exploration: Exploration,
        val sparring: SavedSparring? = null,
        val housework: HouseworkRun? = null,
    ) : ActionResult
    data class Blocked(val requirement: ActionRequirement) : ActionResult
    data class PendingDisposition(
        val state: GameState,
        val exploration: Exploration,
        val battle: SavedSparring,
        val round: SparringRound,
    ) : ActionResult
}

sealed interface ActionRequirement {
    data object StartRequired : ActionRequirement
    data class ContentVersionMismatch(val expected: Int, val actual: Int) : ActionRequirement
    data class UnknownLocation(val locationId: String) : ActionRequirement
    data class UnknownScene(val sceneId: String) : ActionRequirement
    data object InvalidPosition : ActionRequirement
    data object InvalidCharacterState : ActionRequirement
    data class AttributeOutOfRange(val min: Int, val max: Int) : ActionRequirement
    data object AttributeBudgetMismatch : ActionRequirement
    data object PathBlocked : ActionRequirement
    data object ExitUnavailable : ActionRequirement
    data object RoadIntroductionRequired : ActionRequirement
    data class ExplorationQuestRequired(val questName: String) : ActionRequirement
    data object ExplorationTrialRequired : ActionRequirement
    data class ExplorationTokensRequired(val current: Int, val needed: Int) : ActionRequirement
    data object GatheringUnavailable : ActionRequirement
    data class GatheringRest(val remaining: Long) : ActionRequirement
    data class GatheringHealth(val cost: Int, val current: Int) : ActionRequirement
    data class GatheringToolsMissing(val names: List<String>) : ActionRequirement
    data object ExchangeUnavailable : ActionRequirement
    data object RestitutionUnavailable : ActionRequirement
    data object HerbDisputeUnavailable : ActionRequirement
    data object HerbReportSuspended : ActionRequirement
    data object SealTrialUnavailable : ActionRequirement
    data object SealTrialAlreadyRecorded : ActionRequirement
    data class SealTokensMissing(val names: List<String>) : ActionRequirement
    data class FinaleGateRequired(val missingSeal: Boolean, val missingChoice: Boolean) : ActionRequirement
    data object FinaleAlreadyChosen : ActionRequirement
    data class NpcServicesClosed(val name: String) : ActionRequirement
    data class ExchangeItemsMissing(val name: String, val required: Int, val available: Int) : ActionRequirement
    data object TimeLimitReached : ActionRequirement
    data object InvalidInventory : ActionRequirement
    data object EquipmentLocked : ActionRequirement
    data object EquipmentChanged : ActionRequirement
    data object ItemNotEquipment : ActionRequirement
    data object ItemMissing : ActionRequirement
    data object ItemNotHealing : ActionRequirement
    data object HealingUnavailable : ActionRequirement
    data object NoWound : ActionRequirement
    data object InnerHealingUnavailable : ActionRequirement
    data object InnerHealingArtRequired : ActionRequirement
    data class InnerHealingSevereWound(val current: Int, val minimum: Int) : ActionRequirement
    data class InnerHealingLevelRequired(val current: Int, val minimum: Int) : ActionRequirement
    data class InnerHealingCapacityRequired(val current: Int, val minimum: Int) : ActionRequirement
    data class InnerHealingPowerRequired(val current: Int, val minimum: Int) : ActionRequirement
    data class EquipmentAttributeRequired(val attribute: Attribute, val level: Int, val current: Int) : ActionRequirement
    data class EquipmentArtRequired(val name: String, val level: Int, val current: Int) : ActionRequirement
    data object SellerUnavailable : ActionRequirement
    data object SellerTooFar : ActionRequirement
    data object ItemNotSoldHere : ActionRequirement
    data object ItemNotBoughtHere : ActionRequirement
    data object ItemQuestBound : ActionRequirement
    data object ItemWorn : ActionRequirement
    data object TradeCoinLimit : ActionRequirement
    data class ShopProgressRequired(val unlock: ShopUnlock) : ActionRequirement
    data class CoinsMissing(val amount: Int) : ActionRequirement
    data object InventoryFull : ActionRequirement
    data object ItemNotEdible : ActionRequirement
    data object FoodMissing : ActionRequirement
    data object FoodFull : ActionRequirement
    data object SuppliesFull : ActionRequirement
    data object WellTooFar : ActionRequirement
    data object WaterFull : ActionRequirement
    data object InvalidQuestState : ActionRequirement
    data object QuestUnavailable : ActionRequirement
    data object TrialIntroductionRequired : ActionRequirement
    data object CommissionIntroductionRequired : ActionRequirement
    data class DeliveryLoadMismatch(val name: String) : ActionRequirement
    data class QuestMaterialMissing(val name: String) : ActionRequirement
    data class QuestItemMissing(val name: String, val worn: Boolean) : ActionRequirement
    data object QuestLocation : ActionRequirement
    data class HouseworkHealth(val cost: Int, val current: Int, val limit: Int) : ActionRequirement
    data object QuestRoundChanged : ActionRequirement
    data object QuestAlreadyActive : ActionRequirement
    data object QuestAlreadyTurnedIn : ActionRequirement
    data class HouseworkRetired(val experience: Int) : ActionRequirement
    data object RewardLimit : ActionRequirement
    data object InvalidMartialTraining : ActionRequirement
    data object TrainingUnavailable : ActionRequirement
    data object StudyNeedsSupplies : ActionRequirement
    data object CultivationAlreadyInstructed : ActionRequirement
    data object StudyWounded : ActionRequirement
    data class StudyInnerPowerMissing(val needed: Int) : ActionRequirement
    data class StudyExperienceRequired(val needed: Int) : ActionRequirement
    data class StudyLimitReached(val level: Int) : ActionRequirement
    data class BookEquipmentRequired(val name: String) : ActionRequirement
    data object BookMoveAlreadyMastered : ActionRequirement
    data object SectMoveAlreadyMastered : ActionRequirement
    data object SectMoveTeacherRequired : ActionRequirement
    data class SectMoveTierRequired(val tier: SectStudyTier) : ActionRequirement
    data object StudyExamPreviousRequired : ActionRequirement
    data object IndependentBookArtRequired : ActionRequirement
    data object BookAlreadyTaken : ActionRequirement
    data object PublicTrialAlreadyEnrolled : ActionRequirement
    data object PublicTrialEnrollmentRequired : ActionRequirement
    data object TrainingLocation : ActionRequirement
    data class AlreadyInSect(val name: String) : ActionRequirement
    data class SectEnrollmentGender(val gender: Gender) : ActionRequirement
    data class SectStudyInsightRequired(val minimum: Int) : ActionRequirement
    data object SectRequired : ActionRequirement
    data class MartialLevelRequired(val name: String, val level: Int) : ActionRequirement
    data class PotentialMissing(val amount: Int) : ActionRequirement
    data object MartialLevelChanged : ActionRequirement
    data object OpeningTrainingComplete : ActionRequirement
    data object ArtApplicationUnavailable : ActionRequirement
    data object SparringUnavailable : ActionRequirement
    data object SparringChanged : ActionRequirement
    data object InvalidSparring : ActionRequirement
    data object InnerPowerActionsLocked : ActionRequirement
    data object MoveUnavailable : ActionRequirement
    data object FleeUnavailable : ActionRequirement
    data object CombatHealthFull : ActionRequirement
    data class CombatWeaponRequired(val weapon: WeaponType?) : ActionRequirement
    data object SwordOrSaberRequired : ActionRequirement
    data class CombatArtNotApplied(val name: String) : ActionRequirement
    data class CombatEffectActive(val name: String, val remaining: Int) : ActionRequirement
    data class CombatInnerPowerMissing(val amount: Int) : ActionRequirement
}

class GameEngine(
    private val content: GameContent,
    private val drawLuck: (IntRange) -> Int = { it.random() },
) {
    private val locations = content.locations.associateBy(LocationDefinition::id)
    private val locationsByScene = content.locations.groupBy(LocationDefinition::sceneId)
    private val scenes = content.scenes.associateBy(SceneDefinition::id)
    private val exits = content.scenes.flatMap { scene -> scene.exits.map { it.id to (scene to it) } }.toMap()
    private val npcs = content.npcs.associateBy { it.id }
    private val sealTrials = SealTrials(content)
    private val pursuit = Pursuit(content, sealTrials)
    private val npcTiles = content.npcs.mapNotNull { npc ->
        if (pursuit.usesProfile(npc.id)) return@mapNotNull null
        val place = locations[npc.locationId] ?: return@mapNotNull null
        place.objectTile?.let { WorldPosition(place.sceneId, it) to npc }
    }.toMap()
    private val platinumWorld = if (content.contentVersion == PLATINUM_CONTENT_VERSION) PlatinumWorld(content) else null
    val creation get() = content.creation
    val contentVersion get() = content.contentVersion
    private val time get() = content.time
    private val supplies get() = content.supplies
    private val items = content.items.associateBy(ItemDefinition::id)
    private val itemIds = items.keys
    private val staff = content.openingTraining?.staff
    private val trialQuestId = content.quests.firstOrNull { q -> q.objectives.any { it.encounterId == "training_yard_trial" } }?.id
    private val martialTraining = MartialTraining(content)
    private val growth = PermanentGrowth(content)
    private val formalSect = FormalSectTraining(content)
    private val study = Study(content, growth, formalSect, sealTrials)
    private val cultivation = InnerCultivation(content, growth)
    private val ageRules = content.time.unitsPerYear?.let(::AgeRules)
    private val vitals = VitalRules(content, growth, ageRules)
    private val publicTrial = PublicTrial(content)
    private val story = StoryProgress(content)
    private val herbDispute = HerbDispute(content)
    private val finale = Finale(content)
    private val quests = StarterQuests(content, martialTraining, study, pursuit, growth, ::npcPresent)
    private val inventory = Inventory(content)
    private val shops = Shops(content, inventory)
    private val activities = ExplorationActivities(content)
    private val combat = CombatActions(content, inventory, martialTraining)
    private val formalBattles = content.formalBattles.associate { encounter ->
        encounter.id to encounter.copy(opponent = encounter.opponent.withEquipment(items))
    }

    private fun npcPresent(state: GameState, npc: NpcDefinition) =
        story.present(state, npc) && pursuit.present(state, npc) && herbDispute.present(state, npc)

    private fun firstVictory(state: GameState, npc: NpcDefinition): NpcFirstVictoryView? =
        npc.firstVictory?.let { reward ->
            NpcFirstVictoryView(reward, reward.encounterId != npc.challengeEncounterId,
                state.trialTurnedIn && sealTrials.tokenCount(state) >= reward.minimumTokens,
                reward.encounterId in state.wonEncounters)
        }

    constructor(content: GameContent, archived: GameContent) : this(content) {
        require(archived.contentVersion == 5 && content.contentVersion == PLATINUM_CONTENT_VERSION)
        checkNotNull(platinumWorld).archive = PlatinumLegacyQuests(archived, content)
    }

    val legacyQuests: PlatinumLegacyQuests? get() = platinumWorld?.archive
    private val platinumBattle by lazy { PlatinumBattle(content, inventory, martialTraining, combat, legacyQuests) }

    fun platinumInspection(state: GameState, number: Int): String =
        if (contentVersion == PLATINUM_BATTLE_CONTENT && state.contentVersion == contentVersion) {
            platinumBattle.inspect(state, number) ?: "此人当前不在场。"
        } else "此人当前不在场。"

    fun platinumChallenge(state: GameState, number: Int, seed: Long = Random.nextLong()): ActionResult {
        if (contentVersion != PLATINUM_BATTLE_CONTENT || state.contentVersion != contentVersion) {
            return ActionResult.Blocked(ActionRequirement.SparringUnavailable)
        }
        val scene = scenes[state.position.sceneId]
            ?: return ActionResult.Blocked(ActionRequirement.UnknownScene(state.position.sceneId))
        if (!scene.isWalkable(state.position.tile)) return ActionResult.Blocked(ActionRequirement.InvalidPosition)
        if (!hasValidCharacterState(state) || state.platinum.morality !in 0..255) {
            return ActionResult.Blocked(ActionRequirement.InvalidCharacterState)
        }
        if (!inventory.validState(state)) return ActionResult.Blocked(ActionRequirement.InvalidInventory)
        return platinumBattle.start(state, number, seed) { active, battle -> describe(active, scene, battle) }
    }

    fun validPlatinumBattle(state: GameState, battle: SavedSparring): Boolean =
        contentVersion == PLATINUM_BATTLE_CONTENT && state.contentVersion == contentVersion &&
            scenes[state.position.sceneId]?.isWalkable(state.position.tile) == true &&
            hasValidCharacterState(state) && inventory.validState(state) && platinumBattle.valid(state, battle)

    fun startSparring(state: GameState?, npcId: String, seed: Long = Random.nextLong()): SparringStart =
        startBattle(state, content.openingSparring?.takeIf { it.npcId == npcId }, formal = false, seed)

    fun combatOptions(state: GameState, battle: SavedSparring, force: Force): CombatOptions =
        if (battle.historicalSource == HistoricalSparringSource.V9_CONTENT_3_OPENING) {
            CombatOptions(emptyList(), emptyList(), false,
                CombatOption(CombatAction.Breath, "吸气", ActionRequirement.MoveUnavailable), null)
        } else combat.options(state, battle.fight, force)

    private fun startBattle(
        state: GameState?,
        definition: OpeningSparringDefinition?,
        formal: Boolean,
        seed: Long,
    ): SparringStart {
        if (contentVersion == PLATINUM_BATTLE_CONTENT) return SparringStart.Unavailable
        val inspection = when (val result = dispatch(state, GameAction.InspectLocation)) {
            is ActionResult.Display -> result
            is ActionResult.Blocked -> return SparringStart.InvalidExploration(result.requirement)
            is ActionResult.Changed, is ActionResult.PendingDisposition -> error("Inspecting must preserve the exploration state")
        }
        if (definition == null) return SparringStart.Unavailable
        val npc = if (formal && finale.isEncounter(definition.id)) {
            if (inspection.state.finale.ending != null) return SparringStart.Unavailable
            finale.opponentAt(inspection.state)?.takeIf { npcPresent(inspection.state, it) }
        } else inspection.exploration.dialogue?.npc
        if (npc?.id != definition.npcId || (!formal && NpcService.SPAR !in npc.services)) {
            return SparringStart.WrongLocation
        }
        val introduced = inspection.exploration.sectPreparation?.unlocked == true
        definition.requiresQuestId?.let { inspection.state.story.closedQuests[it] }?.let { npcId ->
            return SparringStart.InvalidExploration(ActionRequirement.NpcServicesClosed(npcs.getValue(npcId).name))
        }
        if (!definition.isOpen(inspection.state, introduced)) return SparringStart.Unavailable
        if (!sealTrials.permits(inspection.state, definition.id)) return SparringStart.Unavailable
        if (!publicTrial.permits(inspection.state, definition.id)) return SparringStart.Unavailable
        if (!study.permitsExamBattle(inspection.state, definition.requiresQuestId)) return SparringStart.Unavailable
        if (pursuit.encounter(definition.id) != null && !pursuit.canStart(inspection.state, definition.id)) {
            return SparringStart.Unavailable
        }
        val character = inspection.state.character
        if (character.health == 0) return SparringStart.NoHealth
        val training = inspection.exploration.martialTraining
        val weapon = inventory.weapon(inspection.state)
        val equipmentStats = inspection.exploration.inventory.stats
        val lightness = martialTraining.lightness(inspection.state.martialTraining)
        val parry = if (introduced) martialTraining.parry(inspection.state.martialTraining, weapon?.weaponType) else 0
        val opponent = definition.opponent
        return SparringStart.Started(SparringState(
            encounterId = definition.id,
            opponentId = npc.id,
            opponentName = npc.name,
            explorationAtStart = inspection.state,
            player = SparringFighter(
                strength = character.attributes.openingRating(Attribute.STRENGTH),
                agility = character.attributes.openingRating(Attribute.AGILITY),
                luck = character.luck,
                health = character.health,
                maxHealth = character.maxHealth,
                effectiveMaxHealth = character.effectiveMaxHealth,
                innerPower = character.innerPower,
                maxInnerPower = character.maxInnerPower,
                attack = weapon?.let { martialTraining.weaponAttack(inspection.state, it) } ?: training.unarmedAttack,
                defense = definition.playerDefense.copy(
                    protection = (definition.playerDefense.protection.toLong() + equipmentStats.protection)
                        .coerceAtMost(Int.MAX_VALUE.toLong()).toInt(),
                    baseParryPercent = definition.playerDefense.baseParryPercent + equipmentStats.parry + parry,
                    evasionBonus = definition.playerDefense.evasionBonus + equipmentStats.evasion + lightness,
                ),
                attackLines = martialTraining.attackLines(inspection.state.martialTraining, weapon?.weaponType),
                weaponType = weapon?.weaponType,
                lightnessBonus = lightness,
            ),
            opponent = SparringFighter(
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
                defense = opponent.defense.copy(evasionBonus = opponent.defense.evasionBonus + opponent.lightnessBonus),
                attackLines = martialTraining.attackLines(opponent.attackArtId, opponent.weaponType),
                weaponType = opponent.weaponType,
                lightnessBonus = opponent.lightnessBonus,
            ),
            damageVariance = definition.damageVariance,
            nextRoundSeed = seed,
            formal = formal,
        ))
    }

    fun dispatch(state: GameState?, action: GameAction, sparring: SavedSparring? = null): ActionResult {
        if (action is GameAction.Start && sparring == null) return start(action)
        if (state == null) return ActionResult.Blocked(ActionRequirement.StartRequired)
        versionMismatch(state.contentVersion)?.let { return it }
        val scene = scenes[state.position.sceneId]
            ?: return ActionResult.Blocked(ActionRequirement.UnknownScene(state.position.sceneId))
        if (!scene.isWalkable(state.position.tile)) return ActionResult.Blocked(ActionRequirement.InvalidPosition)
        if (!hasValidCharacterState(state)) return ActionResult.Blocked(ActionRequirement.InvalidCharacterState)
        if (platinumWorld != null) {
            if (!platinumWorld.valid(state, scene)) return ActionResult.Blocked(ActionRequirement.InvalidQuestState)
            if (sparring != null && !validPlatinumBattle(state, sparring)) {
                return ActionResult.Blocked(ActionRequirement.InvalidSparring)
            }
        } else {
            if (state.wonEncounters.any { it !in formalBattles && it != content.openingSparring?.id }) {
                return ActionResult.Blocked(ActionRequirement.InvalidSparring)
            }
            if (!martialTraining.validState(state) || !formalSect.validState(state) || !study.validState(state) || !cultivation.validState(state)) {
                return ActionResult.Blocked(ActionRequirement.InvalidMartialTraining)
            }
            if (!quests.validState(state, sparring) || !pursuit.validState(state) || !story.validState(state) || !publicTrial.validState(state) ||
                !herbDispute.validState(state) || !sealTrials.validState(state) || !finale.validState(state)) {
                return ActionResult.Blocked(ActionRequirement.InvalidQuestState)
            }
        }
        if (!inventory.validState(state) || (platinumWorld == null && !activities.validState(state))) {
            return ActionResult.Blocked(ActionRequirement.InvalidInventory)
        }
        if (sparring != null) return playSparring(state, scene, sparring, action)
        if (platinumWorld != null) {
            // No action submitted by an obsolete dialog may revive a retired quest or sale.
            when (action) {
                is GameAction.AttackSparring, is GameAction.ActInBattle, is GameAction.ResolveDisposition,
                is GameAction.ClaimSparringLoot, is GameAction.ReadBeforeSparring,
                GameAction.InspectLocation, is GameAction.InspectNpc, is GameAction.Move,
                is GameAction.Equip, is GameAction.Unequip, is GameAction.UseMedicine, is GameAction.Eat,
                GameAction.Drink, GameAction.HealWounds, is GameAction.TakeHiddenBook,
                is GameAction.MasterBookMove, is GameAction.MasterSectMove, is GameAction.SetArtApplication -> Unit
                GameAction.Meditate -> {
                    val turn = cultivation.platinumRound(state)
                    if (turn == null || turn.outcome == MeditationRules.Outcome.NOT_ENABLED) {
                        return ActionResult.Blocked(ActionRequirement.TrainingUnavailable)
                    }
                    val next = state.copy(character = state.character.copy(
                        innerPower = turn.currentInnerPower, maxInnerPower = turn.maxInnerPower))
                    return advance(vitals.refresh(next), scene, turn.time, meditating = false)
                }
                else -> return ActionResult.Blocked(ActionRequirement.QuestLocation)
            }
        }

        return when (action) {
            GameAction.InspectLocation -> ActionResult.Display(state, describe(state, scene))
            is GameAction.InspectNpc -> {
                val focused = state.copy(interactingNpcId = action.npcId, pursuitContactSeed =
                    if (action.npcId == ACTIVE_TARGET_ID && PlatinumPursuit.activeTarget(state.platinum.pursuit) != null) {
                        action.seed
                    } else null)
                val view = describe(focused, scene)
                if (view.dialogue?.npc?.id == action.npcId ||
                    (view.finale?.site == FinaleSite.ARENA && finale.opponentAt(state)?.id == action.npcId)
                ) ActionResult.Display(focused, view) else ActionResult.Blocked(ActionRequirement.QuestLocation)
            }
            is GameAction.Move -> move(state, scene, action.direction)
            GameAction.Meditate -> {
                val plan = cultivation.plan(state)
                plan?.view?.requirement?.let { return ActionResult.Blocked(it) }
                if (plan == null && !state.hasSupplies) return ActionResult.Blocked(ActionRequirement.StudyNeedsSupplies)
                advance(state, scene, time.meditationDuration, meditating = true, meditation = plan)
            }
            GameAction.HealWounds -> cultivation.healWounds(state) { next, duration ->
                advance(next, scene, duration, meditating = false)
            }
            is GameAction.ReceiveInnerInstruction -> cultivation.instruct(state, quests.npcAt(state)?.npc?.id, action.npcId) {
                ActionResult.Changed(it, describe(it, scene))
            }
            is GameAction.StudyArt -> study.learn(state, action, quests.npcAt(state)?.npc?.id) { next, duration ->
                advance(vitals.refresh(next), scene, duration, meditating = false)
            }
            is GameAction.MasterBookMove -> study.masterMove(state, action.bookId) { next, duration ->
                advance(next, scene, duration, meditating = false)
            }
            is GameAction.MasterSectMove -> study.masterSectMove(state, action.moveId, quests.npcAt(state)?.npc?.id) { next, duration ->
                advance(next, scene, duration, meditating = false)
            }
            is GameAction.TakeHiddenBook -> {
                val place = locationsByScene[scene.id]?.firstOrNull { it.tile == state.position.tile }
                if (platinumWorld != null) {
                    study.takeBook(state, place?.id, action.itemId)?.let { return it }
                    val next = platinumWorld.takeBook(state, action.itemId)
                        ?: return ActionResult.Blocked(ActionRequirement.InvalidInventory)
                    return ActionResult.Changed(next, describe(next, scene))
                }
                study.takeBook(state, place?.id, action.itemId)
                    ?: state.copy(inventory = state.inventory + (action.itemId to 1)).let { ActionResult.Changed(it, describe(it, scene)) }
            }
            GameAction.EnrollPublicTrial -> publicTrial.enroll(state, quests.npcAt(state)?.npc?.id) {
                ActionResult.Changed(it, describe(it, scene))
            }
            is GameAction.BuyFood -> buyFood(state, scene, action.npcId)
            is GameAction.BuyItem -> shops.buy(state, quests.npcAt(state)?.npc?.id, action.npcId, action.itemId) {
                ActionResult.Changed(it, describe(it, scene))
            }
            is GameAction.SellItem -> shops.sell(state, quests.npcAt(state)?.npc?.id, action.npcId, action.itemId) {
                ActionResult.Changed(it, describe(it, scene))
            }
            is GameAction.Gather -> activities.gather(state, action.seed) { gathered, duration ->
                advance(gathered, scene, duration, meditating = false)
            }
            is GameAction.ExchangeItems -> activities.exchange(state, quests.npcAt(state)?.npc?.id, action.npcId) {
                ActionResult.Changed(it, describe(it, scene))
            }
            is GameAction.PayRestitution -> story.pay(state, quests.npcAt(state)?.npc?.id, action.eventId) {
                ActionResult.Changed(it, describe(it, scene))
            }
            is GameAction.ChooseHerbDispute -> herbDispute.choose(state, quests.npcAt(state)?.npc?.id, action.choice) {
                ActionResult.Changed(it, describe(it, scene))
            }
            GameAction.OpenSealTrials -> sealTrials.open(state, quests.npcAt(state)?.npc?.id) {
                ActionResult.Changed(it, describe(it, scene))
            }
            is GameAction.ActAtSealSite -> sealTrials.act(state, action.activity) { ActionResult.Changed(it, describe(it, scene)) }
            is GameAction.ChooseAtGate -> finale.choose(state, action.choice) { ActionResult.Changed(it, describe(it, scene)) }
            is GameAction.Eat -> eat(state, scene, action.itemId)
            is GameAction.UseMedicine -> inventory.heal(state, action.itemId) { ActionResult.Changed(it, describe(it, scene)) }
            is GameAction.Equip -> inventory.equip(state, action.itemId) { ActionResult.Changed(it, describe(it, scene)) }
            is GameAction.Unequip -> inventory.unequip(state, action.slot, action.itemId) {
                ActionResult.Changed(it, describe(it, scene))
            }
            GameAction.Drink -> drink(state, scene)
            is GameAction.AdvanceHousework -> questResult(quests.advanceWork(state, action.work), scene)
            is GameAction.TalkToNpc -> talkToNpc(state, scene, action)
            is GameAction.AcceptQuest -> questResult(quests.accept(state, action), scene)
            is GameAction.CompleteQuestObjective -> questResult(quests.complete(state, action), scene)
            is GameAction.TurnInQuest -> questResult(quests.turnIn(state, action), scene)
            is GameAction.JoinSect -> withTrainer(state, action.npcId) {
                martialTraining.join(state, action.sectId) { next -> ActionResult.Changed(next, describe(next, scene)) }
            }
            is GameAction.JoinFormalSect -> formalSect.join(state, quests.npcAt(state)?.npc?.id, action) { next ->
                ActionResult.Changed(next, describe(next, scene))
            }
            is GameAction.LearnMartialArt -> withTrainer(state, action.npcId) {
                martialTraining.learn(state, action.artId, action.targetLevel) { next ->
                    ActionResult.Changed(next, describe(next, scene))
                }
            }
            is GameAction.SetArtApplication -> martialTraining.apply(state, action, inventory.weapon(state)?.weaponType) { next ->
                if (next == state) ActionResult.Display(state, describe(state, scene))
                else ActionResult.Changed(next, describe(next, scene))
            }
            is GameAction.BeginSparring -> beginBattle(state, scene, startSparring(state, action.npcId, action.seed))
            is GameAction.BeginFormalBattle -> beginBattle(state, scene,
                startBattle(state, formalBattles[action.encounterId] ?: pursuit.encounter(action.encounterId), formal = true, action.seed))
            is GameAction.AttackSparring, is GameAction.ActInBattle, is GameAction.ResolveDisposition,
            is GameAction.ClaimSparringLoot, is GameAction.ReadBeforeSparring ->
                ActionResult.Blocked(ActionRequirement.SparringChanged)
            is GameAction.Start -> error("Start is handled before inspecting an existing character")
        }
    }

    private fun beginBattle(state: GameState, scene: SceneDefinition, start: SparringStart): ActionResult = when (start) {
        is SparringStart.Started -> {
            val fight = start.state
            val first = firstVictory(state, npcs.getValue(fight.opponentId))
            val eligible = first != null && first.reward.encounterId == fight.encounterId && first.unlocked && !first.granted
            ActionResult.Changed(state, describe(state, scene),
                SavedSparring(UUID.randomUUID().toString(), fight, awardsNpcFirstVictory = eligible))
        }
        is SparringStart.InvalidExploration -> ActionResult.Blocked(start.requirement)
        else -> ActionResult.Blocked(ActionRequirement.SparringUnavailable)
    }

    private fun playSparring(
        state: GameState,
        scene: SceneDefinition,
        battle: SavedSparring,
        requested: GameAction,
    ): ActionResult {
        if (contentVersion == PLATINUM_BATTLE_CONTENT) {
            if (!inventory.validState(state)) return ActionResult.Blocked(ActionRequirement.InvalidSparring)
            return platinumBattle.play(state, battle, requested) { active, live -> describe(active, scene, live) }
        }
        if (battle.platinum != null) return ActionResult.Blocked(ActionRequirement.InvalidSparring)
        val action = if (requested is GameAction.AttackSparring) {
            GameAction.ActInBattle(requested.boutId, requested.roundNumber, CombatAction.Attack())
        } else requested
        val fight = battle.fight
        val v9Opening = battle.historicalSource == HistoricalSparringSource.V9_CONTENT_3_OPENING
        if (v9Opening && (!fight.matchesV9Opening() || (battle.result == null && lacksV9OpeningLootDefinition()))) {
            return ActionResult.Blocked(ActionRequirement.InvalidSparring)
        }
        val pursuitBattle = pursuit.encounter(fight.encounterId)
        if (pursuitBattle != null && !pursuit.matchesBattle(state, battle)) return ActionResult.Blocked(ActionRequirement.InvalidSparring)
        val definition = when {
            v9Opening -> v9OpeningSparring
            fight.formal -> formalBattles[fight.encounterId] ?: pursuitBattle
            else -> content.openingSparring
        }
        val npc = when {
            pursuitBattle != null -> pursuit.targetAt(state)
            finale.isEncounter(fight.encounterId) -> finale.opponentAt(state)?.takeIf { npcPresent(state, it) }
            else -> quests.npcAt(state, fight.opponentId)?.npc
        }
        if (definition?.id != fight.encounterId || definition.npcId != fight.opponentId || npc?.id != fight.opponentId) {
            return ActionResult.Blocked(ActionRequirement.InvalidSparring)
        }
        val win = battle.result as? SparringResult.Victory
        val first = if (battle.awardsNpcFirstVictory) {
            val view = firstVictory(state, npc)
            if (view == null || !view.unlocked || view.reward.encounterId != definition.id ||
                view.granted != (win != null) || (win != null && (win.coinsGranted != view.reward.coins ||
                    view.reward.items.any { (id, count) -> win.loot[id] != count }))) {
                return ActionResult.Blocked(ActionRequirement.InvalidSparring)
            }
            view.reward
        } else {
            // Personal items cannot also appear in this encounter's ordinary or quest loot.
            val reward = npc.firstVictory
            if (win != null && reward?.encounterId == definition.id && reward.items.keys.any { it in win.loot }) {
                return ActionResult.Blocked(ActionRequirement.InvalidSparring)
            }
            null
        }
        fun changed(next: GameState, sparring: SavedSparring? = null): ActionResult.Changed {
            val settled = if (sparring == null) resumeExplorationGrowth(next) else next
            return ActionResult.Changed(settled, describe(settled, scene, sparring), sparring)
        }

        val stale = ActionResult.Blocked(ActionRequirement.SparringChanged)
        return when (action) {
            GameAction.InspectLocation -> {
                if (!validSparring(state, battle)) return ActionResult.Blocked(ActionRequirement.InvalidSparring)
                ActionResult.Display(state, describe(state, scene, battle), battle)
            }
            GameAction.HealWounds -> ActionResult.Blocked(ActionRequirement.InnerHealingUnavailable)
            is GameAction.ActInBattle -> {
                if (action.boutId != battle.boutId || battle.result != null ||
                    fight.outcome != SparringOutcome.IN_PROGRESS || action.roundNumber != fight.rounds.size + 1) return stale
                val choice = action.action
                if (v9Opening && choice != CombatAction.Attack()) return ActionResult.Blocked(ActionRequirement.MoveUnavailable)
                combat.block(state, fight, choice)?.let { return ActionResult.Blocked(it) }
                val medicine = choice as? CombatAction.Medicine
                val use = medicine?.let { inventory.medicineUse(state, it.itemId, inCombat = true) }
                val recovery = use?.primary?.gain ?: 0
                val next = (if (v9Opening) fight.attackV9Opening(action.roundNumber)
                else fight.advance(action.roundNumber, choice, combat.move(state, fight, choice), recovery,
                    definition.opponent.move, medicine?.let { items.getValue(it.itemId).name },
                    challengeReply = definition.challengeReply(fight, content.items),
                    formalAttack = combat.formalAttack(state, fight, choice))) ?: return stale
                val after = (medicine?.let { state.consumeOne(it.itemId) } ?: state).afterRound(next.player)
                val settled = when (next.outcome) {
                    SparringOutcome.IN_PROGRESS -> changed(after, battle.copy(fight = next))
                    SparringOutcome.ESCAPED -> changed(after.copy(lastSparring = SparringReceipt(
                        battle.boutId, escapeNotice = checkNotNull(next.rounds.last().playerAction).text,
                    )))
                    SparringOutcome.VICTORY -> {
                        val disposition = story.view(after, definition)
                        if (disposition != null) return ActionResult.PendingDisposition(after,
                            describe(after, scene, battle).copy(disposition = disposition), battle.copy(fight = next), next.rounds.last())
                        val loot = definition.drawLoot(after, Random(next.nextRoundSeed)::nextLong)
                            ?: return ActionResult.Blocked(ActionRequirement.InventoryFull)
                        val completedPursuit = if (pursuitBattle == null) null else pursuit.complete(after, definition.id)
                        val experience = completedPursuit?.experience
                            ?: if (definition.id in after.wonEncounters) 0 else definition.firstVictoryExperience
                        val potential = completedPursuit?.potential ?: 0
                        val coins = completedPursuit?.totalCoins ?: first?.coins ?: 0
                        if (first?.items?.any { (id, count) -> (after.inventory[id] ?: 0) > Int.MAX_VALUE - count } == true) {
                            return ActionResult.Blocked(ActionRequirement.InventoryFull)
                        }
                        if (after.experience > Int.MAX_VALUE - experience || after.potential > Int.MAX_VALUE - potential ||
                            after.coins > Int.MAX_VALUE - coins) {
                            return ActionResult.Blocked(ActionRequirement.RewardLimit)
                        }
                        val won = after.copy(
                            coins = after.coins + coins,
                            experience = after.experience + experience,
                            potential = after.potential + potential,
                            wonEncounters = if (first != null || (completedPursuit == null && experience > 0))
                                after.wonEncounters + definition.id else after.wonEncounters,
                            pursuitRound = completedPursuit ?: after.pursuitRound,
                        )
                        changed(quests.recordSparringWin(finale.win(won, definition.id), battle), battle.copy(
                            fight = next.copy(explorationAtStart = null),
                            result = SparringResult.Victory(loot + sealTrials.requiredLoot(after, definition.id) +
                                first?.items.orEmpty(), experience, potential, coins),
                        ))
                    }
                    SparringOutcome.DEFEAT -> {
                        val affinity = after.affinities[npc.id] ?: if (v9Opening) 0 else npc.initialAffinity
                        val morality = if (v9Opening) 30 else npc.morality
                        if (morality + affinity < 0) {
                            changed(after, battle.copy(fight = next, result = SparringResult.Death))
                        } else {
                            changed(after.afterRound(next.player, health = 1).copy(
                                lastSparring = SparringReceipt(battle.boutId, "${npc.name}收手，放过了你。"),
                            ))
                        }
                    }
                }
                settled.copy(completedSparringRound = next.rounds.last())
            }
            is GameAction.ResolveDisposition -> {
                if (action.boutId != battle.boutId || battle.result != null || definition.defeatDisposition == null ||
                    fight.outcome != SparringOutcome.VICTORY || fight.explorationAtStart == null) return stale
                val killing = action.choice == Disposition.KILL
                val notice = if (killing) "你击杀了${npc.name}，此事已列入通缉。" else "你放过了${npc.name}。"
                fun finish(next: GameState): ActionResult = changed(next.copy(
                    lastSparring = SparringReceipt(battle.boutId, sparedNotice = notice,
                        disposition = DispositionReceipt(definition.id, action.choice, fight.rounds.last())),
                ))
                if (killing) herbDispute.kill(story.kill(state, definition), definition.id, ::finish) else finish(state)
            }
            is GameAction.ClaimSparringLoot -> {
                val victory = battle.result as? SparringResult.Victory ?: return stale
                if (action.boutId != battle.boutId || action.boutId == state.lastSparring?.boutId) return stale
                val inventory = state.inventory.toMutableMap()
                for ((id, quantity) in victory.loot) {
                    val count = (inventory[id] ?: 0).toLong() + quantity
                    if (count > Int.MAX_VALUE) return ActionResult.Blocked(ActionRequirement.InventoryFull)
                    inventory[id] = count.toInt()
                }
                val claimed = state.copy(inventory = inventory, lastSparring = SparringReceipt(battle.boutId))
                changed(publicTrial.confirm(quests.claimBattleLoot(claimed, battle), battle.fight.encounterId))
            }
            is GameAction.ReadBeforeSparring -> {
                if (action.boutId != battle.boutId || battle.result != SparringResult.Death) return stale
                val before = fight.explorationAtStart ?: return ActionResult.Blocked(ActionRequirement.InvalidSparring)
                changed(before)
            }
            else -> stale
        }
    }

    private fun validSparring(state: GameState, battle: SavedSparring): Boolean {
        val fight = battle.fight
        if (finale.isEncounter(fight.encounterId) && (state.finale.ending != null) != (battle.result is SparringResult.Victory)) return false
        if (battle.boutId.isBlank() || battle.boutId == state.lastSparring?.boutId) return false
        if (fight.opponentName.isBlank() || fight.damageVariance < 0 || fight.escaped) return false
        if (state != state.afterRound(fight.player)) return false
        if (listOf(fight.player, fight.opponent).any {
                it.effectiveMaxHealth !in 1..it.maxHealth || it.health !in 0..it.effectiveMaxHealth ||
                    it.maxInnerPower < 0 || it.innerPower !in 0..it.maxInnerPower || it.luck !in 1..100 ||
                    it.effects.values.any { effect -> effect.remainingActions !in 1..2 }
            }) return false
        if (fight.player.maxHealth != state.character.maxHealth || fight.player.maxInnerPower != state.character.maxInnerPower ||
            (fight.player.health == 0 && fight.opponent.health == 0)) return false
        if (fight.rounds.withIndex().any { (index, round) ->
                round.number != index + 1 ||
                    (round.playerAction == null && round.strikes.none { it.attacker == SparringSide.PLAYER })
            }) return false
        val before = fight.explorationAtStart
        if (before != null) {
            if (before.character.health <= 0 || !hasValidCharacterState(before) || !inventory.validState(before)) return false
            val consumed = fight.rounds.mapNotNull { it.medicineId }.groupingBy { it }.eachCount()
            val remaining = before.inventory.toMutableMap()
            for ((id, count) in consumed) {
                val original = remaining[id] ?: return false
                if (items[id]?.healthRecovery == null || count > original) return false
                if (count == original) remaining.remove(id) else remaining[id] = original - count
            }
            if (before.afterRound(fight.player).copy(inventory = remaining) != state) return false
        }
        return when (val result = battle.result) {
            null -> before != null && fight.outcome == SparringOutcome.IN_PROGRESS
            is SparringResult.Victory -> before == null && fight.rounds.isNotEmpty() && fight.player.health > 0 &&
                fight.outcome == SparringOutcome.VICTORY && result.experienceGranted >= 0 && result.potentialGranted >= 0 &&
                (result.coinsGranted == 0 || battle.awardsNpcFirstVictory || state.pursuitRound?.let {
                    it.completed && it.encounterId == fight.encounterId && it.totalCoins == result.coinsGranted
                } == true) &&
                result.loot.all { (id, quantity) -> id in itemIds && quantity > 0 }
            SparringResult.Death -> before != null && fight.rounds.isNotEmpty() && fight.outcome == SparringOutcome.DEFEAT
        }
    }

    private fun lacksV9OpeningLootDefinition(): Boolean =
        v9OpeningSparring.lootGroups.any { !itemIds.containsAll(it.items.keys) }

    private fun questResult(change: QuestChange, scene: SceneDefinition): ActionResult = when (change) {
        is QuestChange.Changed -> ActionResult.Changed(change.state, describe(change.state, scene))
        is QuestChange.Blocked -> ActionResult.Blocked(change.requirement)
        is QuestChange.Working -> ActionResult.Display(change.state, describe(change.state, scene), housework = change.work)
    }

    private fun withTrainer(state: GameState, npcId: String, action: () -> ActionResult): ActionResult {
        val npc = quests.npcAt(state)?.npc
        if (npc == null || npc.id != npcId || NpcService.TRAINING !in npc.services) {
            return ActionResult.Blocked(ActionRequirement.TrainingLocation)
        }
        if (formalSect.view(state, npcId) != null) return ActionResult.Blocked(ActionRequirement.TrainingUnavailable)
        return action()
    }

    private fun buyFood(state: GameState, scene: SceneDefinition, npcId: String): ActionResult {
        if (!shops.servesFood(npcId)) return ActionResult.Blocked(ActionRequirement.SellerUnavailable)
        return shops.buy(state, quests.npcAt(state)?.npc?.id, npcId, supplies.foodItemId) {
            ActionResult.Changed(it, describe(it, scene))
        }
    }

    private fun eat(state: GameState, scene: SceneDefinition, itemId: String): ActionResult {
        val use = items[itemId]?.let { inventory.foodUse(state, it) }
            ?: return ActionResult.Blocked(ActionRequirement.ItemNotEdible)
        val count = state.inventory[itemId] ?: 0
        if (count == 0) return ActionResult.Blocked(ActionRequirement.FoodMissing)
        if (!use.canUse) return ActionResult.Blocked(
            if (use.water == null) ActionRequirement.FoodFull else ActionRequirement.SuppliesFull
        )
        val next = state.consumeOne(itemId).copy(food = use.primary.after, water = use.water?.after ?: state.water)
        return ActionResult.Changed(next, describe(next, scene))
    }

    private fun drink(state: GameState, scene: SceneDefinition): ActionResult {
        if (!canDrinkAt(state.position)) return ActionResult.Blocked(ActionRequirement.WellTooFar)
        if (state.water == state.maxWater) return ActionResult.Blocked(ActionRequirement.WaterFull)
        val next = state.copy(water = state.water + minOf(supplies.waterGain, state.maxWater - state.water))
        return ActionResult.Changed(next, describe(next, scene))
    }

    private fun canDrinkAt(position: WorldPosition): Boolean = locationsByScene[position.sceneId].orEmpty()
        .any { it.tile == position.tile && it.kind == com.baijin.game.core.content.LandmarkKind.WELL }

    private fun start(action: GameAction.Start): ActionResult {
        if (Attribute.entries.any { action.attributes[it] !in creation.attributeRange }) {
            return ActionResult.Blocked(ActionRequirement.AttributeOutOfRange(creation.minAttribute, creation.maxAttribute))
        }
        if (creation.remainingPoints(action.attributes) != 0L) {
            return ActionResult.Blocked(ActionRequirement.AttributeBudgetMismatch)
        }
        val location = locations[content.startLocationId]
            ?: return ActionResult.Blocked(ActionRequirement.UnknownLocation(content.startLocationId))
        val scene = scenes.getValue(location.sceneId)
        val range = 1..creation.maxLuckDraw
        val draw = drawLuck(range)
        check(draw in range) { "The luck draw must be in $range" }
        val state = openingState(location, action.gender, action.attributes, draw)
        return ActionResult.Changed(state, describe(state, scene))
    }

    fun restoreLegacyLocation(contentVersion: Int, locationId: String): ActionResult {
        if (contentVersion != 1 && !isBeforeHomeRenovation(contentVersion) && !isBeforeTrade(contentVersion)) {
            versionMismatch(contentVersion)?.let { return it }
        }
        val location = locations[locationId]
            ?: return ActionResult.Blocked(ActionRequirement.UnknownLocation(locationId))
        val state = openingState(location, Gender.MALE, creation.balancedAttributes, minOf(40, creation.maxLuckDraw))
        return dispatch(state, GameAction.InspectLocation)
    }

    fun restoreVersionOne(state: GameState): ActionResult {
        if (state.contentVersion != 1) return restoreSavedGame(state)
        if (!LegacyWorldLayout.valid(state.position)) return ActionResult.Blocked(ActionRequirement.InvalidPosition)
        val id = if (state.position.sceneId == "town" && state.position.tile == Tile(4, 7)) {
            "granny_service"
        } else LegacyWorldLayout.destination(state.position)
        val destination = locations.getValue(id)
        val migrated = state.copy(contentVersion = content.contentVersion,
            position = WorldPosition(destination.sceneId, destination.tile))
        return inspectRestoredGame(migrated, null)
    }

    /** Conversion is deliberately separate from battle restoration. */
    fun fromArchivedExploration(state: GameState): ActionResult {
        if (platinumWorld == null || state.contentVersion != 5) {
            return ActionResult.Blocked(ActionRequirement.ContentVersionMismatch(contentVersion, state.contentVersion))
        }
        val migrated = try {
            PlatinumLegacyConversion.convert(state, content)
        } catch (_: kotlinx.serialization.SerializationException) {
            return ActionResult.Blocked(ActionRequirement.InvalidInventory)
        }
        return restoreSavedGame(migrated)
    }

    fun restoreSavedGame(state: GameState, battle: SavedSparring? = null): ActionResult {
        val homeRenovated = isBeforeHomeRenovation(state.contentVersion)
        val position = restoredSouthRoadPosition(restoredResidentPosition(state, battle))
        val relocatedBattle = if (battle != null && position != state.position &&
            battle.fight.explorationAtStart?.position == state.position) {
            battle.copy(fight = battle.fight.copy(explorationAtStart =
                battle.fight.explorationAtStart?.copy(position = position)))
        } else battle
        if (!homeRenovated && !isBeforeTrade(state.contentVersion)) {
            return inspectRestoredGame(if (position == state.position) state else state.copy(position = position), relocatedBattle)
        }
        val home = scenes[position.sceneId]?.takeIf { homeRenovated && it.id == "player_home" }
        if (home != null && !LegacyWorldLayout.validHomeInVersionTwo(position.tile)) {
            return ActionResult.Blocked(ActionRequirement.InvalidPosition)
        }
        val destination = if (home != null && !home.isWalkable(position.tile)) {
            WorldPosition(home.id, locations.getValue("player_home_start").tile)
        } else position
        val beforeBattle = relocatedBattle?.fight?.explorationAtStart
        if (beforeBattle != null && beforeBattle.contentVersion != state.contentVersion) {
            return ActionResult.Blocked(ActionRequirement.InvalidSparring)
        }
        val migratedBattle = relocatedBattle?.copy(fight = relocatedBattle.fight.copy(
            explorationAtStart = beforeBattle?.copy(contentVersion = contentVersion),
        ))
        return inspectRestoredGame(state.copy(contentVersion = contentVersion, position = destination), migratedBattle)
    }

    private fun restoredResidentPosition(state: GameState, battle: SavedSparring?): WorldPosition {
        val world = platinumWorld ?: return state.position
        val fight = battle?.fight
        val oldStand = when (fight?.opponentId) {
            "town_scholar" -> WorldPosition("town_hall", Tile(3, 6))
            "pingan_little_scribe" -> WorldPosition("training_yard", Tile(7, 8))
            "town_constable" -> WorldPosition("town_hall", Tile(8, 5))
            "pingan_search_officer" -> WorldPosition("town_hall", Tile(3, 8))
            "unplaced_single_leg_bandit" -> WorldPosition("east_fields", Tile(5, 3))
            "roadwork_steward" -> WorldPosition("roadwork", Tile(5, 4))
            "shang_ping_asi" -> WorldPosition("world_shang", Tile(7, 6))
            "shang_gate_runner" -> WorldPosition("world_shang", Tile(11, 20))
            "yunv_li_qingzhao" -> WorldPosition("world_yunv", Tile(24, 20))
            else -> null
        }
        if (oldStand != null && fight != null && fight.explorationAtStart?.position == state.position &&
            state.position.sceneId == oldStand.sceneId && state.position.tile.isAdjacentTo(oldStand.tile)) {
            val npc = npcs.getValue(fight.opponentId)
            val place = locations.getValue(npc.locationId)
            return WorldPosition(place.sceneId, place.tile)
        }
        if (state.position.sceneId !in setOf("south_road", "town_hall", "training_yard", "world_shang", "world_yunv")) return state.position
        val resident = world.markers(state).firstOrNull {
            it.id in setOf("town_scholar", "pingan_little_scribe", "town_constable", "pingan_search_officer",
                "unplaced_single_leg_bandit", "roadwork_steward", "shang_ping_asi", "shang_gate_runner",
                "yunv_li_qingzhao") &&
                it.tile == state.position.tile
        } ?: return state.position
        return WorldPosition(state.position.sceneId, resident.serviceTile)
    }

    /** Preserve usable old positions and relocate former south-road grass or removed eastern cells. */
    private fun restoredSouthRoadPosition(position: WorldPosition): WorldPosition {
        if (position.sceneId != "south_road") return position
        val scene = scenes[position.sceneId] ?: return position
        val tile = position.tile
        if (scene.width != 14 || scene.isWalkable(tile)) return position
        val former = listOf("..........#...........", "................#.#...", "....##.#..........#...",
            "......................", "....#.................", ".#...#.....#....#.....", "....##............#.#.")
        if (former.getOrNull(tile.y)?.getOrNull(tile.x) != '.') return position
        val preferred = when (tile) {
            Tile(20, 0) -> Tile(12, 0)
            Tile(20, 1) -> Tile(12, 1)
            Tile(18, 3) -> Tile(10, 0)
            Tile(18, 4) -> Tile(10, 1)
            Tile(20, 4) -> Tile(12, 5)
            Tile(20, 5) -> Tile(12, 6)
            Tile(8, 5) -> Tile(5, 5)
            Tile(8, 6) -> Tile(5, 6)
            else -> Tile((tile.x * 13 + 10) / 21, minOf(tile.y, 3))
        }
        val bank = scene.tiles.flatMapIndexed { y, row ->
            row.mapIndexedNotNull { x, kind -> Tile(x, y).takeIf { kind == '.' } }
        }.minByOrNull { kotlin.math.abs(it.x - preferred.x) + kotlin.math.abs(it.y - preferred.y) }
        return if (bank == null) position else position.copy(tile = bank)
    }

    fun recoverBlockedHistoricalSparring(state: GameState, battle: SavedSparring): ActionResult.Display? {
        val fight = battle.fight
        val before = fight.explorationAtStart ?: return null
        if (battle.historicalSource != HistoricalSparringSource.V9_CONTENT_3_OPENING ||
            battle.result != null || !lacksV9OpeningLootDefinition() || !fight.matchesV9Opening() ||
            !validSparring(state, battle) || !matchesV9OpeningPreBattleResources(before.character, fight)
        ) return null
        val restored = restoreSavedGame(before) as? ActionResult.Display ?: return null
        return restored.takeIf { it.exploration.dialogue?.npc?.id == fight.opponentId }
    }

    private fun matchesV9OpeningPreBattleResources(before: CharacterState, fight: SparringState): Boolean {
        // Archived regular strikes only deduct health. Other battle resources stay at their opening values.
        if (before.innerPower != fight.player.innerPower || before.effectiveMaxHealth != fight.player.effectiveMaxHealth) {
            return false
        }
        var playerHealth = before.health
        var opponentHealth = v9OpeningSparring.opponent.maxHealth
        for (round in fight.rounds) {
            if (round.strikes.size != 2 || round.resultText != null || round.medicineId != null) return false
            val (attack, reply) = round.strikes
            if (attack.damage !in 0 until opponentHealth || reply.damage !in 0 until playerHealth) return false
            opponentHealth -= attack.damage
            playerHealth -= reply.damage
            if (attack.defenderHealth != opponentHealth || reply.defenderHealth != playerHealth) return false
        }
        return playerHealth == fight.player.health && opponentHealth == fight.opponent.health
    }

    private fun inspectRestoredGame(savedState: GameState, savedBattle: SavedSparring?): ActionResult {
        if (platinumWorld != null) {
            val candidate = if (savedBattle == null) vitals.refresh(savedState) else savedState
            return dispatch(candidate, GameAction.InspectLocation, savedBattle)
        }
        val destination = savedBattle?.let { relocatedShangChallenge(savedState, it.fight) }
        val state = if (destination == null) savedState else savedState.copy(position = destination)
        val battle = if (destination != null) savedBattle.copy(fight = savedBattle.fight.copy(
            explorationAtStart = savedBattle.fight.explorationAtStart?.copy(position = destination),
        )) else savedBattle
        val weapon = inventory.weapon(state)?.weaponType
        val restored = if (battle != null && battle.fight.player.weaponType == null && weapon != null) {
            battle.copy(fight = battle.fight.copy(player = battle.fight.player.copy(weaponType = weapon)))
        } else battle
        val inspected = dispatch(state, GameAction.InspectLocation, restored)
        if (inspected !is ActionResult.Display) return inspected
        val beforeSettlement = if (battle == null) resumeExplorationGrowth(state) else state
        val settled = quests.settlePreviouslyCompletedObjectives(beforeSettlement)
        if (settled == state) return inspected
        val settledBattle = restored?.copy(fight = restored.fight.copy(
            explorationAtStart = restored.fight.explorationAtStart?.let(quests::settlePreviouslyCompletedObjectives),
        ))
        return ActionResult.Display(settled, describe(settled, inspected.exploration.scene, settledBattle), settledBattle)
    }

    private fun relocatedShangChallenge(state: GameState, fight: SparringState): WorldPosition? {
        val oldPosition = WorldPosition("world_shang", Tile(27, 20))
        if (state.position != oldPosition || !fight.formal || fight.opponentId != "shang_shang_jianming") return null
        val before = fight.explorationAtStart
        if (before != null && before.position != oldPosition) return null
        val opponent = npcs[fight.opponentId] ?: return null
        if (fight.encounterId != opponent.challengeEncounterId) return null
        val place = locations[opponent.locationId]?.takeIf { it.sceneId == "shang_upper_hall" } ?: return null
        return WorldPosition(place.sceneId, place.tile)
    }

    private fun isBeforeHomeRenovation(version: Int): Boolean = version == 2 && contentVersion in 3..5

    private fun isBeforeTrade(version: Int): Boolean = version in 3..4 && contentVersion in (version + 1)..5

    private fun openingState(location: LocationDefinition, gender: Gender, attributes: Attributes, draw: Int): GameState {
        val min = creation.minAttribute
        val luck = draw + ((attributes.insight - min) + (attributes.constitution - min)) / 2
        val weights = content.appearance.weights
        val weighted = (attributes.strength - min).toLong() * weights.strength +
            (attributes.agility - min).toLong() * weights.agility +
            (attributes.insight - min).toLong() * weights.insight +
            (attributes.constitution - min).toLong() * weights.constitution
        val appearanceScore = weighted * 3 / 10 + luck / 2
        val maxHealth = creation.healthBase + creation.healthPerConstitution * attributes.constitution
        val maxInnerPower = creation.innerPowerBase + creation.innerPowerPerConstitution * attributes.constitution
        val character = CharacterState(
            gender, attributes, luck, content.appearance.tierFor(appearanceScore),
            maxHealth, maxHealth, maxHealth, maxInnerPower, maxInnerPower,
        )
        return GameState(
            content.contentVersion, WorldPosition(location.sceneId, location.tile), Direction.SOUTH, character,
            gameTime = 0, food = supplies.initialFood, water = supplies.initialWater, coins = creation.initialCoins,
        )
    }

    private fun resumeExplorationGrowth(state: GameState): GameState {
        val old = state.character.attributes
        val migrated = if (old.isLegacy()) {
            val innate = Attribute.entries.fold(old) { values, attr -> values.withValue(attr, formalAttribute(old, attr)) }
            state.copy(character = state.character.copy(attributes = innate))
        } else state
        return vitals.refresh(migrated)
    }

    /** Called by the foreground clock, separately from movement, travel and training costs. */
    fun elapse(
        state: GameState, millis: Long, busy: Boolean = false,
        posture: ExplorationPosture = ExplorationPosture.STANDING,
    ): GameState = vitals.elapse(state, millis, busy, posture)

    /** Keep the fight and rollback clocks in sync. Growth waits until the player returns to exploration. */
    fun elapseInBattle(state: GameState, battle: SavedSparring, millis: Long): Pair<GameState, SavedSparring> {
        require(millis >= 0)
        val played = state.playedMillis + minOf(millis, Long.MAX_VALUE - state.playedMillis)
        val before = battle.fight.explorationAtStart?.copy(playedMillis = played)
        return state.copy(playedMillis = played) to battle.copy(fight = battle.fight.copy(explorationAtStart = before))
    }

    private fun move(state: GameState, scene: SceneDefinition, direction: Direction): ActionResult {
        val tile = state.position.tile
        val next = tile.step(direction)
        val destination = WorldPosition(scene.id, next)
        if (platinumWorld != null) {
            if (platinumWorld.markers(state).any { it.tile == next }) return ActionResult.Blocked(ActionRequirement.PathBlocked)
        } else quests.touchWorksite(state, destination)?.let { return questResult(it, scene) }
        // Only block entry, so saves made before NPC collision can still move off an occupied tile.
        if (platinumWorld == null && (pursuit.occupies(state, destination) ||
            npcTiles[destination]?.let { npcPresent(state, it) } == true || finale.marker(scene.id)?.tile == next)) {
            return ActionResult.Blocked(ActionRequirement.PathBlocked)
        }
        val exit = scene.exits.firstOrNull { !it.onEntry && it.tile == tile && it.direction == direction }
            ?: scene.exits.firstOrNull { it.onEntry && it.tile == next }
        if (exit != null) {
            if (platinumWorld != null) {
                if (exit.id == content.finale?.gateExitId && !SectStones.complete(state.sealTrials)) {
                    return ActionResult.Blocked(ActionRequirement.SealTokensMissing(
                        SealStoneSect.entries.filterNot(state.sealTrials.registeredSects::contains)
                            .map { PlatinumNpcProfiles.byOriginalNumber(it.holderNumber)!!.name }))
                }
            } else finale.gateBlock(state, exit.id)?.let { return ActionResult.Blocked(it) }
            val (destinationScene, destinationExit) = exit.destinationExitId?.let(exits::get)
                ?: return ActionResult.Blocked(ActionRequirement.ExitUnavailable)
            if (platinumWorld == null) {
                if (exit.requiresIntroduction && staff?.preparation(state)?.unlocked != true &&
                    !(exit.permitsPublicTrial && state.hasPublicQualification)) {
                    state.story.closedQuests[staff?.questId]?.let { return ActionResult.Blocked(ActionRequirement.NpcServicesClosed(npcs.getValue(it).name)) }
                    return ActionResult.Blocked(ActionRequirement.RoadIntroductionRequired)
                }
                if (exit.requiresTrialCompletion && !state.trialTurnedIn) {
                    state.story.closedQuests[trialQuestId]?.let { return ActionResult.Blocked(ActionRequirement.NpcServicesClosed(npcs.getValue(it).name)) }
                }
                activities.routeBlock(state, exit.requiredCompletedQuestId, exit.requiresTrialCompletion, exit.minimumSectTokens)
                    ?.let { return ActionResult.Blocked(it) }
            }
            val moved = state.copy(
                position = WorldPosition(destinationScene.id, destinationExit.returnTile),
                facing = destinationExit.direction.opposite,
                interactingNpcId = null, pursuitContactSeed = null,
            )
            val arrival = if (platinumWorld == null) quests.arrive(moved, destinationScene.id) else moved
            return advance(arrival, destinationScene, 1, meditating = false)
        }
        if (!scene.isWalkable(next)) return ActionResult.Blocked(ActionRequirement.PathBlocked)
        val moved = state.copy(position = destination, facing = direction, interactingNpcId = null, pursuitContactSeed = null)
        return advance(moved, scene, 1, meditating = false)
    }

    private fun advance(
        state: GameState, scene: SceneDefinition, units: Int, meditating: Boolean,
        meditation: InnerCultivation.MeditationPlan? = null,
    ): ActionResult {
        if (state.gameTime > Long.MAX_VALUE - units) return ActionResult.Blocked(ActionRequirement.TimeLimitReached)

        // Action time drives quests and cooldowns. Only the foreground clock consumes provisions.
        val character = state.character
        val recovery = when {
            meditation != null -> meditation.view.recovery
            meditating -> minOf(character.maxInnerPower - character.innerPower,
                (time.meditationRecovery.toLong() * units).coerceAtMost(Int.MAX_VALUE.toLong()).toInt())
            else -> 0
        }
        val next = state.copy(
            gameTime = state.gameTime + units,
            character = character.copy(innerPower = character.innerPower + recovery,
                maxInnerPower = character.maxInnerPower + (meditation?.view?.newCapacity ?: 0)),
            cultivation = meditation?.settled ?: state.cultivation,
        )
        val result = if (meditation != null && meditation.view.newCapacity > 0) vitals.refresh(next) else next
        return ActionResult.Changed(result, describe(result, scene))
    }

    private fun talkToNpc(state: GameState, scene: SceneDefinition, action: GameAction.TalkToNpc): ActionResult {
        val npcId = action.npcId
        val dialogue = quests.npcAt(state)
        if (dialogue?.npc?.id != npcId) return ActionResult.Blocked(ActionRequirement.QuestLocation)

        val next = herbDispute.heard(pursuit.assign(quests.assignOnDialogue(state, npcId, action.seed), npcId, action.seed), npcId)
        val exploration = describe(next, scene)
        val task = exploration.quests.firstOrNull { view ->
            view.quest.giverNpcId == npcId && view.round != state.questRounds[view.quest.id]
        } ?: exploration.quests.firstOrNull { view ->
            (view.canCompleteHere && view.objective?.npcId == npcId) ||
                (!view.quest.sectDrill && view.round?.stage == QuestStage.READY && view.quest.turnInNpcId == npcId)
        } ?: exploration.quests.firstOrNull { view ->
            !view.quest.itemCommission && !view.quest.sectDrill && view.quest.giverNpcId == npcId &&
                view.acceptanceBlock == null
        }
        val opening = when {
            next.pursuitRound != state.pursuitRound -> NpcOpening.PursuitAssignment
            next.story.herbDispute != state.story.herbDispute -> NpcOpening.HerbCarrierStatement
            task != null -> NpcOpening.Task(task.quest.id)
            else -> NpcOpening.SmallTalk(dialogue.topics.randomOrNull(Random(action.seed)))
        }
        val conversation = exploration.copy(dialogue = dialogue.copy(opening = opening))
        return if (next == state) ActionResult.Display(next, conversation)
            else ActionResult.Changed(next, conversation)
    }

    private fun describe(current: GameState, scene: SceneDefinition, battle: SavedSparring? = null): Exploration {
        // The menu selection is transient. After a restart the fight determines which neighbor is active.
        val state = if (battle == null) current else current.copy(interactingNpcId = battle.fight.opponentId)
        val landmarks = locationsByScene[scene.id].orEmpty()
        val here = landmarks.firstOrNull { it.tile == state.position.tile }
        val exit = scene.exits.firstOrNull { it.tile == state.position.tile }
        val description = content.appearance.descriptions[state.character.appearanceTier - 1]
        val age = ageRules?.ageAt(state.playedMillis / 1000)
        val appearance = if (age != null && age < AgeRules.ADULT_AGE) null else when (state.character.gender) {
            Gender.MALE -> description.male
            Gender.FEMALE -> description.female
        }
        if (platinumWorld != null) {
            val markers = platinumWorld.markers(state)
            val speaker = platinumWorld.dialogue(state, markers)
            return Exploration(scene, landmarks, here, here?.name ?: exit?.name ?: scene.name, appearance, time,
                supplies, content.items, canDrinkAt(state.position), speaker, markers, emptyList(),
                martialTraining.view(state, inventory.weapon(state)?.weaponType), inventory.view(state),
                shop = speaker?.npc?.let { shops.view(state, it.id) },
                formalBattleIds = listOfNotNull(speaker?.npc?.challengeEncounterId),
                hiddenBook = study.hiddenBook(state, here?.id)?.takeIf { book ->
                    FishingBook.entries.any { it.itemId == book.itemId && it !in state.platinum.fishing.claimedBooks }
                },
                innerHealing = cultivation.healingView(state), age = age,
                healthPerTick = vitals.healthPerTick(state), permanentAttributes = growth.view(state))
        }
        val dialogue = quests.npcAt(state)
        val preparation = staff?.preparation(state)
        val activePursuit = state.pursuitRound?.takeIf {
            it.targetNpcId == dialogue?.npc?.id && pursuit.canStart(state, it.encounterId)
        }
        return Exploration(scene, landmarks, here, here?.name ?: exit?.name ?: scene.name, appearance, time,
            supplies, content.items, canDrinkAt(state.position), dialogue,
            quests.markers(state, scene.id) + listOfNotNull(finale.marker(scene.id)),
            quests.views(state), martialTraining.view(state, inventory.weapon(state)?.weaponType), inventory.view(state),
            dialogue?.npc?.let { shops.view(state, it.id) },
            preparation,
            formalBattleIds = content.formalBattles.filter {
                it.npcId == dialogue?.npc?.id && it.isOpen(state, preparation?.unlocked == true) &&
                    state.story.closedQuests[it.requiresQuestId] == null && sealTrials.permits(state, it.id) &&
                    publicTrial.permits(state, it.id) && !finale.isEncounter(it.id) && study.permitsExamBattle(state, it.requiresQuestId)
            }.map { it.id } + listOfNotNull(activePursuit?.encounterId),
            npcChallenge = activePursuit?.let { pursuit.encounter(it.encounterId) }
                ?: dialogue?.npc?.let { formalBattles[it.challengeEncounterId] },
            npcFirstVictory = dialogue?.npc?.let { firstVictory(state, it) },
            gathering = activities.gatheringView(state, here?.id),
            exchange = dialogue?.npc?.let { activities.exchangeView(state, it.id) },
            pursuit = pursuit.view(state),
            restitution = story.restitutionViews(state, dialogue?.npc?.id),
            herbDispute = herbDispute.view(state, dialogue?.npc?.id),
            sealTrials = sealTrials.view(state, here?.id),
            publicLessons = study.lessons(state, dialogue?.npc?.id),
            formalSectTraining = formalSect.view(state, dialogue?.npc?.id),
            sectLessons = study.sectLessons(state, dialogue?.npc?.id),
            selfPractice = study.practices(state),
            bookStudy = study.readings(state),
            bookMoveOptions = study.bookMoveOptions(state),
            sectMoveOptions = study.sectMoveOptions(state, dialogue?.npc?.id),
            studyExamQuestIds = study.examsAt(dialogue?.npc?.id),
            innerInstruction = cultivation.instruction(state, dialogue?.npc?.id),
            meditation = cultivation.plan(state)?.view,
            innerHealing = cultivation.healingView(state),
            age = age,
            healthPerTick = vitals.healthPerTick(state),
            permanentAttributes = content.study?.let { growth.view(state) },
            hiddenBook = study.hiddenBook(state, here?.id),
            publicTrial = publicTrial.view(state, dialogue?.npc?.id),
            finale = finale.view(state, here?.id),
        )
    }

    private fun OpeningSparringDefinition.isOpen(state: GameState, introduced: Boolean): Boolean {
        if (demonstration != null || (requiresIntroduction && !introduced) ||
            (requiresQuestId != null && requiresQuestId !in state.questRounds)) return false
        val first = firstVictory(state, npcs.getValue(npcId)) ?: return true
        // A shared ordinary challenge remains playable even before it can grant the first-win prize.
        return id != first.reward.encounterId || !first.separateChallenge || first.unlocked
    }

    private fun versionMismatch(actual: Int): ActionResult.Blocked? =
        if (actual == content.contentVersion) null
        else ActionResult.Blocked(ActionRequirement.ContentVersionMismatch(content.contentVersion, actual))

    private fun hasValidCharacterState(state: GameState): Boolean {
        val character = state.character
        val ageCredit = state.ageHealthCredit
        val ageCeiling = ageRules?.healthBonusAt(Long.MAX_VALUE) ?: 0
        return state.gameTime >= 0 && state.coins >= 0 && state.playedMillis >= 0 &&
            state.recoveryMillis in 0 until time.recoverySeconds * 1000 &&
            state.constitutionGrowthCredit in 0..growth.constitutionBonus(state) &&
            ageCredit in 0..(ageRules?.healthBonusAt(state.playedMillis / 1000) ?: 0) && ageCredit % 5 == 0 &&
            character.maxHealth <= Int.MAX_VALUE - (ageCeiling - ageCredit) &&
            state.food in 0..state.maxFood && state.water in 0..state.maxWater &&
            Attribute.entries.all { character.attributes[it] > 0 } &&
            character.luck in 1..100 && character.appearanceTier in 1..content.appearance.descriptions.size &&
            character.effectiveMaxHealth in 1..character.maxHealth && character.health in 0..character.effectiveMaxHealth &&
            character.maxInnerPower >= 0 && character.innerPower >= 0 &&
            (platinumWorld != null || character.innerPower <= character.maxInnerPower)
    }
}
