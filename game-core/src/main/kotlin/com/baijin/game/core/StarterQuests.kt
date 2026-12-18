package com.baijin.game.core

import com.baijin.game.core.content.AffinityBand
import com.baijin.game.core.content.CommissionTarget
import com.baijin.game.core.content.DialogueTopic
import com.baijin.game.core.content.GameContent
import com.baijin.game.core.content.HouseworkDefinition
import com.baijin.game.core.content.NpcDefinition
import com.baijin.game.core.content.NpcService
import com.baijin.game.core.content.OpeningStaffDefinition
import com.baijin.game.core.content.QuestDefinition
import com.baijin.game.core.content.QuestObjective
import kotlinx.serialization.Serializable
import kotlin.random.Random

enum class MoralityBand { SELF_SERVING, NEUTRAL, BENEVOLENT }

sealed interface NpcOpening {
    data class Task(val questId: String) : NpcOpening
    data object PursuitAssignment : NpcOpening
    data object HerbCarrierStatement : NpcOpening
    data class SmallTalk(val topic: DialogueTopic?) : NpcOpening
}

data class NpcDialogue(
    val npc: NpcDefinition,
    val affinity: AffinityBand,
    val topics: List<DialogueTopic>,
    val opening: NpcOpening? = null,
) {
    val morality: MoralityBand = when {
        npc.morality <= -20 -> MoralityBand.SELF_SERVING
        npc.morality >= 20 -> MoralityBand.BENEVOLENT
        else -> MoralityBand.NEUTRAL
    }
}

// Picking a random index resolves only the selected line, after the engine has checked task priority.
private class AgeDialogueTopics(
    private val eligible: List<DialogueTopic>,
    private val age: Long,
) : AbstractList<DialogueTopic>() {
    override val size get() = eligible.size

    override fun get(index: Int): DialogueTopic {
        val topic = eligible[index]
        val variant = topic.ageVariants.firstOrNull { age in it.ages } ?: return topic
        return topic.copy(text = variant.text)
    }
}

@Serializable
enum class QuestStage { IN_PROGRESS, READY, TURNED_IN }

@Serializable
data class QuestRound(
    val number: Int,
    val objectiveId: String,
    val stage: QuestStage,
    val pendingBoutId: String? = null,
    val commission: CommissionPayment? = null,
)

@Serializable
data class CommissionPayment(val base: Int, val inPotential: Boolean) {
    val experience get() = if (inPotential) 0 else base * 3
    val potential get() = if (inPotential) base * 3 / 2 else 0
}

internal fun CommissionTarget.draw(experience: Int, luck: Int, insight: Int, random: Random): CommissionPayment {
    val multiplier = when ((experience / 10_000) and 255) {
        in 0..9 -> 1
        in 10..99 -> 2
        else -> 3
    }
    // Each division in the original reward calculation truncates separately.
    val total = experience.toLong() + this.experience
    val scaled = 200L * rank / size * multiplier * experience / total * this.experience / total
    val lucky = random.nextInt(luck.coerceAtLeast(1))
    val bonus = (lucky + random.nextInt(insight.coerceAtLeast(1))) and 255
    val base = if (scaled + bonus >= 200) 200 + lucky else scaled.toInt() + bonus
    return CommissionPayment(base, inPotential = random.nextInt(10) < 3)
}

data class SectPreparation(val questId: String, val stage: QuestStage?) {
    val unlocked: Boolean get() = stage == QuestStage.TURNED_IN
}

internal fun OpeningStaffDefinition.preparation(state: GameState) =
    SectPreparation(questId, state.questRounds[questId]?.stage)

// Item availability can change after acceptance, so readiness is never persisted for a commission.
private val QuestDefinition.turnInStage: QuestStage
    get() = if (itemCommission) QuestStage.IN_PROGRESS else QuestStage.READY

data class QuestView(
    val quest: QuestDefinition,
    val round: QuestRound?,
    val objective: QuestObjective?,
    val objectivePlace: String?,
    val giverPlace: String,
    val turnInPlace: String,
    val acceptanceBlock: ActionRequirement?,
    val canCompleteHere: Boolean,
    val turnInBlock: ActionRequirement? = null,
    val giverSite: String = giverPlace,
    val objectiveSite: String? = objectivePlace,
    val turnInSite: String = turnInPlace,
    val giverName: String = giverPlace,
    val turnInName: String = turnInPlace,
    val grantedArtNames: List<String> = emptyList(),
) {
    val awaitsTurnIn: Boolean get() = round?.stage == quest.turnInStage
    val awaitsConfirmation: Boolean get() = round?.pendingBoutId != null
}

data class NpcMarker(val name: String, val tile: Tile, val serviceTile: Tile, val id: String)

internal class StarterQuests(
    private val content: GameContent,
    private val training: MartialTraining,
    private val study: Study,
    private val pursuit: Pursuit,
    private val growth: PermanentGrowth,
    private val isPresent: (GameState, NpcDefinition) -> Boolean,
) {
    private val quests = content.quests.filter { it.objectives.isNotEmpty() }.associateBy { it.id }
    private val npcs = content.npcs.associateBy { it.id }
    private val residents = content.npcs.filterNot { pursuit.usesProfile(it.id) }
    private val locations = content.locations.associateBy { it.id }
    private val worksites = buildMap {
        for (quest in quests.values) for (objective in quest.objectives) {
            if (objective.housework == null) continue
            val site = locations.getValue(checkNotNull(objective.locationId))
            put(WorldPosition(site.sceneId, checkNotNull(site.objectTile)), quest to objective)
        }
    }
    private val scenes = content.scenes.associateBy { it.id }
    private val staff = content.openingTraining?.staff
    private val ageRules = content.time.unitsPerYear?.let(::AgeRules)

    private fun QuestDefinition.introductionMet(state: GameState) =
        !requiresIntroduction || staff?.preparation(state)?.unlocked == true ||
            (state.hasPublicQualification && (deliverySceneId != null || dialogueItemDelivery))

    fun validState(state: GameState, battle: SavedSparring?): Boolean =
        state.potential >= 0 && state.experience >= 0 &&
            state.affinities.all { (id, value) -> id in npcs && value in -100..100 } &&
            state.questRounds.all { (id, round) ->
                val quest = quests[id]
                quest != null && round.number > 0 && study.examinationBlock(state, id) == null &&
                    (quest.repeats || round.number == 1) &&
                    (!quest.itemCommission || (round.stage != QuestStage.READY && quest.introductionMet(state))) &&
                    (quest.deliverySceneId == null && !quest.dialogueItemDelivery || quest.introductionMet(state)) &&
                    quest.objectives.any { it.id == round.objectiveId &&
                        (round.commission == null || it.commissionTarget != null && round.commission.base in 0..455) } &&
                    if (quest.sectDrill) training.introductionBlock(state) == null &&
                        validDrillRound(quest, round, battle)
                    else round.pendingBoutId == null
            }

    private fun validDrillRound(quest: QuestDefinition, round: QuestRound, battle: SavedSparring?): Boolean {
        val before = battle?.fight?.explorationAtStart
        if (before != null && before.questRounds[quest.id] != round) return false
        // A pending win and its unclaimed result must be restored together.
        val expectedBout = battle?.takeIf {
            round.stage == QuestStage.IN_PROGRESS && it.result is SparringResult.Victory &&
                !it.fight.formal && it.fight.encounterId == quest.objectives.single().encounterId
        }?.boutId
        return round.pendingBoutId == expectedBout
    }

    private fun nearbyNpc(state: GameState, selected: String? = state.interactingNpcId): NpcDefinition? {
        val position = state.position
        fun available(npc: NpcDefinition) =
            position.canReachNpc(locations.getValue(npc.locationId)) && isPresent(state, npc)

        val target = pursuit.targetAt(state)?.takeIf { isPresent(state, it) }
        if (selected != null) {
            if (pursuit.usesProfile(selected)) return target?.takeIf { it.id == selected }
            return npcs[selected]?.takeIf(::available)
        }
        // Keep the configured approach as the default for Enter and old saves.
        val nearby = residents.filter(::available)
        return nearby.firstOrNull { at(state, it.locationId) }
            ?: target?.takeIf { pursuit.marker(state, position.sceneId)?.serviceTile == position.tile }
            ?: nearby.firstOrNull { locations.getValue(it.locationId).objectTile == position.tile.step(state.facing) }
            ?: target ?: nearby.firstOrNull()
    }

    fun npcAt(state: GameState, selected: String? = state.interactingNpcId): NpcDialogue? {
        val npc = nearbyNpc(state, selected) ?: return null
        val affinity = when (state.affinities[npc.id] ?: npc.initialAffinity) {
            in -100..-20 -> AffinityBand.WARY
            in 20..100 -> AffinityBand.CLOSE
            else -> AffinityBand.NORMAL
        }
        val age = ageRules?.ageAt(state.playedMillis / 1000)
        val eligible = npc.dialogue.getValue(affinity).filter { topic ->
            if (age != null && age < AgeRules.ADULT_AGE) {
                topic.minAppearanceTier == null && topic.maxAppearanceTier == null
            } else {
                state.character.appearanceTier in (topic.minAppearanceTier ?: 1)..(topic.maxAppearanceTier ?: Int.MAX_VALUE)
            }
        }
        val topics = if (age == null) eligible else AgeDialogueTopics(eligible, age)
        val hideCommission = NpcService.COMMISSION in npc.services && quests.values.none {
            it.itemCommission && it.giverNpcId == npc.id && it.introductionMet(state)
        }
        val speaker = if (hideCommission) npc.copy(services = npc.services - NpcService.COMMISSION) else npc
        return NpcDialogue(speaker, affinity, topics)
    }

    fun markers(state: GameState, scene: String): List<NpcMarker> = residents.mapNotNull { npc ->
        val place = locations.getValue(npc.locationId)
        if (place.sceneId == scene && isPresent(state, npc)) NpcMarker(npc.name, place.objectTile ?: place.tile, place.tile, npc.id) else null
    } + listOfNotNull(pursuit.marker(state, scene))

    fun views(state: GameState): List<QuestView> = quests.values.map { quest ->
        val round = state.questRounds[quest.id]
        val objective = quest.objectives.firstOrNull { it.id == round?.objectiveId }
        val closed = closure(state, quest.id)
        QuestView(
            quest, round, objective, objective?.let { target ->
                target.npcId?.let(::npcPlace) ?: locationPlace(target.locationId!!)
            },
            npcPlace(quest.giverNpcId), npcPlace(quest.turnInNpcId), acceptanceBlock(state, quest, round),
            canCompleteHere = closed == null && !quest.itemCommission && !quest.dialogueItemDelivery && quest.deliverySceneId == null &&
                round?.stage == QuestStage.IN_PROGRESS &&
                objective != null && objective.housework == null && objective.encounterId == null && atObjective(state, objective),
            turnInBlock = closed ?: if ((quest.itemCommission || quest.dialogueItemDelivery) && round?.stage == quest.turnInStage ||
                quest.deliverySceneId != null && round != null && round.stage != QuestStage.TURNED_IN) {
                itemBlock(state, quest)
            } else null,
            giverSite = locations.getValue(npcLocation(quest.giverNpcId)).name,
            objectiveSite = objective?.let { it.npcId?.let(::npcLocation) ?: it.locationId }?.let { locations.getValue(it).name },
            turnInSite = locations.getValue(npcLocation(quest.turnInNpcId)).name,
            giverName = npcs.getValue(quest.giverNpcId).name,
            turnInName = npcs.getValue(quest.turnInNpcId).name,
            grantedArtNames = quest.reward.martialArts.map { grant -> content.martialArts.first { it.id == grant.martialArtId }.name },
        )
    }

    fun accept(state: GameState, action: GameAction.AcceptQuest): QuestChange {
        val quest = quests[action.questId] ?: return QuestChange.Blocked(ActionRequirement.QuestUnavailable)
        if (quest.assignOnDialogue) return QuestChange.Blocked(ActionRequirement.QuestUnavailable)
        closure(state, quest.id)?.let { return QuestChange.Blocked(it) }
        if (nearbyNpc(state)?.id != quest.giverNpcId) return QuestChange.Blocked(ActionRequirement.QuestLocation)
        val round = state.questRounds[quest.id]
        if ((round?.number ?: 0) != action.previousRound) return QuestChange.Blocked(ActionRequirement.QuestRoundChanged)
        acceptanceBlock(state, quest, round)?.let { return QuestChange.Blocked(it) }
        val objective = quest.objectives.find { it.id == action.objectiveId }
            ?: return QuestChange.Blocked(ActionRequirement.QuestUnavailable)
        val loaded = if (quest.deliverySceneId != null) {
            val load = quest.turnInItems.single()
            state.copy(inventory = state.inventory + (load.itemId to load.quantity))
        } else state
        return change(loaded, quest, QuestRound(action.previousRound + 1, objective.id, QuestStage.IN_PROGRESS))
    }

    fun arrive(state: GameState, sceneId: String): GameState =
        quests.values.fold(state) { current, quest ->
            val round = current.questRounds[quest.id]
            if (quest.deliverySceneId == sceneId && round?.stage == QuestStage.IN_PROGRESS &&
                itemBlock(current, quest) == null) {
                change(current, quest, round.copy(stage = QuestStage.READY)).state
            } else current
        }

    fun assignOnDialogue(state: GameState, npcId: String, seed: Long): GameState {
        val random = Random(seed)
        return quests.values.fold(state) { current, quest ->
            val round = current.questRounds[quest.id]
            when {
                quest.giverNpcId != npcId || !quest.assignOnDialogue -> current
                quest.dialogueItemDelivery && round?.stage == QuestStage.IN_PROGRESS ->
                    change(current, quest, round.copy(stage = QuestStage.READY)).state
                round?.stage == QuestStage.IN_PROGRESS && closure(current, quest.id) == null &&
                    quest.objectives.any { it.id == round.objectiveId && !it.fitsCapacity(current) } -> {
                    // The same paid round remains active, even if experience crossed the retirement threshold.
                    val lighter = quest.objectives.filter { it.fitsCapacity(current) }.randomOrNull(random)
                        ?: return@fold current
                    change(current, quest, round.copy(objectiveId = lighter.id)).state
                }
                acceptanceBlock(current, quest, round) == null -> {
                    val objective = quest.objectives.filter { it.fitsCapacity(current) }.random(random)
                    val payment = objective.commissionTarget?.draw(current.experience, current.character.luck,
                        growth.value(current, Attribute.INSIGHT), random)
                    change(current, quest, QuestRound((round?.number ?: 0) + 1, objective.id,
                        QuestStage.IN_PROGRESS, commission = payment)).state
                }
                else -> current
            }
        }
    }

    /** A push against the prop starts work. Nothing is written until the last cue expires. */
    fun touchWorksite(state: GameState, target: WorldPosition): QuestChange? {
        val (quest, objective) = worksites[target] ?: return null
        val round = state.questRounds[quest.id]
        if (round?.stage != QuestStage.IN_PROGRESS || round.objectiveId != objective.id) {
            return QuestChange.Blocked(ActionRequirement.PathBlocked)
        }
        return work(state, target, quest, objective, round, 0)
    }

    fun advanceWork(state: GameState, previous: HouseworkRun): QuestChange {
        val (quest, objective) = worksites[previous.target] ?: return QuestChange.Blocked(ActionRequirement.QuestLocation)
        val round = state.questRounds[quest.id]
        if (quest.id != previous.questId || round?.stage != QuestStage.IN_PROGRESS ||
            round.number != previous.round || round.objectiveId != objective.id || previous.objective != objective) {
            return QuestChange.Blocked(ActionRequirement.QuestRoundChanged)
        }
        if (state.position != previous.origin) return QuestChange.Blocked(ActionRequirement.QuestLocation)
        return work(state, previous.target, quest, objective, round, previous.index + 1)
    }

    private fun work(
        state: GameState, target: WorldPosition, quest: QuestDefinition, objective: QuestObjective,
        round: QuestRound, index: Int,
    ): QuestChange {
        closure(state, quest.id)?.let { return QuestChange.Blocked(it) }
        val task = checkNotNull(objective.housework)
        val hero = state.character
        if (hero.health < task.healthCost) {
            return QuestChange.Blocked(ActionRequirement.HouseworkHealth(task.healthCost, hero.health, hero.effectiveMaxHealth))
        }
        if (index < task.steps.size) {
            return QuestChange.Working(state, HouseworkRun(quest.id, round.number, objective, state.position, target, index))
        }
        return settle(state.copy(character = hero.copy(health = hero.health - task.healthCost)), quest, round)
    }

    fun complete(state: GameState, action: GameAction.CompleteQuestObjective): QuestChange {
        val quest = quests[action.questId] ?: return QuestChange.Blocked(ActionRequirement.QuestUnavailable)
        closure(state, quest.id)?.let { return QuestChange.Blocked(it) }
        val round = state.questRounds[quest.id]
        if (round?.number != action.round || round.stage != QuestStage.IN_PROGRESS ||
            round.objectiveId != action.objectiveId
        ) return QuestChange.Blocked(ActionRequirement.QuestRoundChanged)
        val objective = quest.objectives.first { it.id == round.objectiveId }
        if (quest.itemCommission || quest.dialogueItemDelivery || quest.deliverySceneId != null ||
            objective.encounterId != null || objective.housework != null) {
            return QuestChange.Blocked(ActionRequirement.QuestUnavailable)
        }
        if (!atObjective(state, objective)) return QuestChange.Blocked(ActionRequirement.QuestLocation)
        if (quest.settleOnObjective) return settle(state, quest, round)
        return change(state, quest, round.copy(stage = QuestStage.READY))
    }

    fun turnIn(state: GameState, action: GameAction.TurnInQuest): QuestChange {
        val quest = quests[action.questId] ?: return QuestChange.Blocked(ActionRequirement.QuestUnavailable)
        closure(state, quest.id)?.let { return QuestChange.Blocked(it) }
        if (nearbyNpc(state)?.id != quest.turnInNpcId) return QuestChange.Blocked(ActionRequirement.QuestLocation)
        val round = state.questRounds[quest.id]
        if (round?.number != action.round || round.stage != quest.turnInStage) {
            return QuestChange.Blocked(ActionRequirement.QuestRoundChanged)
        }
        return settle(state, quest, round)
    }

    fun settlePreviouslyCompletedObjectives(state: GameState): GameState =
        state.questRounds.entries.fold(state) { current, (id, round) ->
            val quest = quests.getValue(id)
            if (quest.settleOnObjective && !quest.dialogueItemDelivery && round.stage == QuestStage.READY) {
                (settle(current, quest, round) as? QuestChange.Changed)?.state ?: current
            } else current
        }

    fun recordSparringWin(state: GameState, battle: SavedSparring): GameState {
        if (battle.fight.formal) return state
        val before = battle.fight.explorationAtStart ?: return state
        return state.questRounds.entries.fold(state) { current, (id, round) ->
            val quest = quests.getValue(id)
            if (quest.sectDrill && round.stage == QuestStage.IN_PROGRESS && before.questRounds[id] == round &&
                quest.objectives.single().encounterId == battle.fight.encounterId) {
                change(current, quest, round.copy(pendingBoutId = battle.boutId)).state
            } else current
        }
    }

    fun claimBattleLoot(state: GameState, battle: SavedSparring): GameState =
        state.questRounds.entries.fold(state) { current, (id, round) ->
            val quest = quests.getValue(id)
            val objective = quest.objectives.first { it.id == round.objectiveId }
            if (round.stage == QuestStage.IN_PROGRESS && objective.encounterId == battle.fight.encounterId &&
                (!quest.sectDrill || round.pendingBoutId == battle.boutId) &&
                quest.turnInItems.all { (state.inventory[it.itemId] ?: 0) >= it.quantity }) {
                change(current, quest, round.copy(stage = QuestStage.READY, pendingBoutId = null)).state
            } else current
        }

    private fun itemBlock(state: GameState, quest: QuestDefinition): ActionRequirement? {
        val missing = quest.turnInItems.firstOrNull {
            val available = state.availableQuantity(it.itemId)
            if (quest.deliverySceneId != null) available != it.quantity else available < it.quantity
        }
            ?: return null
        if (quest.deliverySceneId != null) {
            return ActionRequirement.DeliveryLoadMismatch(content.items.first { it.id == missing.itemId }.name)
        }
        if (quest.dialogueItemDelivery) {
            return ActionRequirement.QuestMaterialMissing(content.items.first { it.id == missing.itemId }.name)
        }
        if (!quest.itemCommission) return ActionRequirement.ItemMissing
        val item = content.items.first { it.id == missing.itemId }
        return ActionRequirement.QuestItemMissing(item.name, item.id in state.equipped.values)
    }

    private fun settle(state: GameState, quest: QuestDefinition, round: QuestRound): QuestChange {
        val isIntroduction = quest.id == staff?.questId
        if (isIntroduction) training.introductionBlock(state)?.let { return QuestChange.Blocked(it) }
        // Existing saves may have an open round from before rewards were stored on acceptance.
        val payment = round.commission ?: quest.objectives.first { it.id == round.objectiveId }.commissionTarget?.draw(
            state.experience, state.character.luck, growth.value(state, Attribute.INSIGHT),
            Random(31L * round.number + round.objectiveId.hashCode()))
        val reward = if (payment == null) quest.reward else quest.reward.copy(
            experience = payment.experience, potential = payment.potential)
        if (state.coins > Int.MAX_VALUE - reward.coins || state.potential > Int.MAX_VALUE - reward.potential ||
            state.experience > Int.MAX_VALUE - reward.experience
        ) return QuestChange.Blocked(ActionRequirement.RewardLimit)
        itemBlock(state, quest)?.let { return QuestChange.Blocked(it) }
        val inventory = state.inventory.toMutableMap()
        for (required in quest.turnInItems) {
            val remaining = inventory.getValue(required.itemId) - required.quantity
            if (remaining == 0) inventory.remove(required.itemId) else inventory[required.itemId] = remaining
        }
        for (grant in reward.items) {
            val held = inventory[grant.itemId] ?: 0
            if (held > Int.MAX_VALUE - grant.quantity) return QuestChange.Blocked(ActionRequirement.InventoryFull)
            inventory[grant.itemId] = held + grant.quantity
        }
        val martialTraining = if (isIntroduction) {
            val learned = state.martialTraining.levels.toMutableMap()
            for (grant in reward.martialArts) {
                learned[grant.martialArtId] = maxOf(learned[grant.martialArtId] ?: 0, grant.level)
            }
            state.martialTraining.copy(levels = learned,
                appliedStaffArtId = state.martialTraining.appliedStaffArtId ?: staff?.appliedArtId)
        } else state.martialTraining
        val affinities = quest.turnInAffinity?.let { effect ->
            val npc = npcs.getValue(quest.turnInNpcId)
            val prior = state.affinities[npc.id] ?: npc.initialAffinity
            state.affinities + (npc.id to (prior + effect.increase).coerceAtMost(100))
        } ?: state.affinities
        val paid = state.copy(
            coins = state.coins + reward.coins,
            potential = state.potential + reward.potential,
            experience = state.experience + reward.experience,
            inventory = inventory,
            martialTraining = martialTraining,
            affinities = affinities,
            trialTurnedIn = state.trialTurnedIn || quest.objectives.any { it.encounterId == "training_yard_trial" },
        )
        return change(paid, quest, round.copy(stage = QuestStage.TURNED_IN, commission = payment))
    }

    private fun QuestObjective.fitsCapacity(state: GameState): Boolean =
        (housework?.healthCost ?: 0) <= state.character.effectiveMaxHealth

    private fun acceptanceBlock(state: GameState, quest: QuestDefinition, round: QuestRound?): ActionRequirement? {
        closure(state, quest.id)?.let { return it }
        val active = round != null && round.stage != QuestStage.TURNED_IN
        if (active && quest.objectives.any { it.fitsCapacity(state) }) return ActionRequirement.QuestAlreadyActive
        val limit = quest.repeatBelowExperience
        return when {
            !quest.repeats && round != null -> ActionRequirement.QuestAlreadyTurnedIn
            !active && limit != null && state.experience >= limit -> ActionRequirement.HouseworkRetired(limit)
            round?.number == Int.MAX_VALUE -> ActionRequirement.QuestUnavailable
            quest.objectives.none { it.fitsCapacity(state) } -> ActionRequirement.HouseworkHealth(
                quest.objectives.minOf { checkNotNull(it.housework).healthCost },
                state.character.health, state.character.effectiveMaxHealth,
            )
            quest.id == staff?.questId || quest.sectDrill -> training.introductionBlock(state)
            !quest.introductionMet(state) ->
                if (quest.itemCommission) ActionRequirement.CommissionIntroductionRequired
                else if (quest.deliverySceneId != null || quest.dialogueItemDelivery) ActionRequirement.RoadIntroductionRequired
                else ActionRequirement.TrialIntroductionRequired
            quest.deliverySceneId != null && quest.turnInItems.any { (state.inventory[it.itemId] ?: 0) != 0 } ->
                ActionRequirement.QuestAlreadyActive
            else -> study.examinationBlock(state, quest.id)
        }
    }

    private fun closure(state: GameState, questId: String) = state.story.closedQuests[questId]?.let {
        ActionRequirement.NpcServicesClosed(npcs.getValue(it).name)
    }

    private fun change(state: GameState, quest: QuestDefinition, round: QuestRound): QuestChange.Changed =
        QuestChange.Changed(state.copy(questRounds = state.questRounds + (quest.id to round)))

    private fun atObjective(state: GameState, objective: QuestObjective) =
        objective.npcId?.let { nearbyNpc(state)?.id == it } ?: at(state, objective.locationId!!)

    private fun npcLocation(id: String) = npcs.getValue(id).locationId

    private fun npcPlace(id: String) = locationPlace(npcLocation(id), npcs.getValue(id).name)

    private fun locationPlace(id: String, name: String? = null): String {
        val location = locations.getValue(id)
        return "${scenes.getValue(location.sceneId).name} · ${name ?: location.name}"
    }

    private fun at(state: GameState, locationId: String): Boolean {
        val location = locations.getValue(locationId)
        return state.position.sceneId == location.sceneId && state.position.tile == location.tile
    }
}

/** Transient, issued by a collision. Each advance follows one visible cue, including the closing cue. */
class HouseworkRun internal constructor(
    val questId: String,
    val round: Int,
    val objective: QuestObjective,
    internal val origin: WorldPosition,
    internal val target: WorldPosition,
    val index: Int,
) {
    val task: HouseworkDefinition get() = checkNotNull(objective.housework)
    val cue get() = task.steps[index]
    val direction = Direction.entries.single { origin.tile.step(it) == target.tile }

    companion object {
        const val CUE_MILLIS = 1875L
    }
}

internal sealed interface QuestChange {
    data class Working(val state: GameState, val work: HouseworkRun) : QuestChange
    data class Changed(val state: GameState) : QuestChange
    data class Blocked(val requirement: ActionRequirement) : QuestChange
}
