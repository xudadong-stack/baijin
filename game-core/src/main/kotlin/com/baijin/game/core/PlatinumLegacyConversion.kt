package com.baijin.game.core

import com.baijin.game.core.content.CombatArtSlot
import com.baijin.game.core.content.GameContent
import com.baijin.game.core.content.SectStudyTier
import kotlinx.serialization.SerializationException
import kotlin.math.abs

object PlatinumLegacyConversion {
    private const val LEGACY_VERSION = 5
    private const val PLATINUM_VERSION = 6

    private val oldOpeningArts = setOf(
        "sample_training_staff",
        "shouxian_palm", "dingfeng_sword", "zheshi_saber", "shouxi_inner", "yizhuang_step",
        "huichao_fist", "huiliu_staff", "raojiang_whip", "xingzhou_inner", "hengdu_step",
    )

    /** Convert the validated version-5 exploration state after any old battle or settlement has closed. */
    fun convert(state: GameState, target: GameContent): GameState {
        if (target.contentVersion != PLATINUM_VERSION) {
            throw SerializationException("The target content version is not platinum")
        }
        if (state.contentVersion == target.contentVersion) return state
        if (state.contentVersion != LEGACY_VERSION) {
            throw SerializationException("The source content version must be 5")
        }

        val sealed = SectStones.migrateVersion5Inventory(state)
        val inventory = migrateItems(sealed.inventory, target)
        val removed = state.platinum.removed + state.story.deaths.keys.filter { id ->
            PlatinumNpcProfiles.byStableId(id)?.isFinale == false
        }
        val training = migrateTraining(state, target)
        val fishing = state.platinum.fishing
        return sealed.copy(
            contentVersion = target.contentVersion,
            position = migratePosition(state.position, target, removed),
            inventory = inventory,
            equipped = migrateEquipment(state.equipped, inventory, target),
            martialTraining = training,
            platinum = state.platinum.copy(
                removed = removed,
                fishing = fishing.copy(
                    discoveries = if (PlatinumFishingItems.WILLOW_SWORD in inventory) {
                        fishing.discoveries + FishingExtra.WILLOW_SWORD
                    } else fishing.discoveries,
                    claimedBooks = fishing.claimedBooks + FishingBook.entries.filter { it.itemId in inventory },
                ),
                housework = migrateHousework(state),
                studyProgress = migrateStudyProgress(state, training),
                legacyTraining = state.platinum.legacyTraining ?: state.martialTraining.takeIf { it != training },
            ),
            interactingNpcId = null,
        )
    }

    private fun migrateItems(inventory: Map<String, Int>, target: GameContent): Map<String, Int> {
        val replacements = PlatinumGoods.version5ReplacementItemIds
        val itemIds = target.items.mapTo(mutableSetOf()) { it.id }
        return buildMap {
            for ((oldId, quantity) in inventory) {
                val itemId = replacements[oldId] ?: oldId
                if (itemId !in itemIds) throw SerializationException("Missing item in platinum content: $itemId")
                val merged = (get(itemId) ?: 0).toLong() + quantity
                if (merged > Int.MAX_VALUE) throw SerializationException("The migrated quantity exceeds the inventory range: $itemId")
                put(itemId, merged.toInt())
            }
        }
    }

    private fun migrateEquipment(
        equipped: Map<EquipmentSlot, String>, inventory: Map<String, Int>, target: GameContent,
    ): Map<EquipmentSlot, String> = buildMap {
        for ((slot, oldId) in equipped) {
            if (oldId == "bamboo_rod") continue
            val id = PlatinumGoods.version5ReplacementItemIds[oldId] ?: oldId
            if (id !in inventory || target.items.firstOrNull { it.id == id }?.equipment?.slot != slot) {
                throw SerializationException("The migrated equipment reference is invalid: $id")
            }
            put(slot, id)
        }
    }

    private fun migrateTraining(state: GameState, target: GameContent): MartialTrainingState {
        val old = state.martialTraining
        val arts = target.martialArts.filterNot { it.id in oldOpeningArts }.associateBy { it.id }
        val levels = old.levels.filterKeys(arts::containsKey)
        fun applied(id: String?, slot: CombatArtSlot, weapon: WeaponType? = null): String? =
            id?.takeIf { (levels[it] ?: 0) > 0 && arts[it]?.let { art -> art.combatSlot == slot && art.weaponType == weapon } == true }

        val moves = target.combatMoves.mapTo(mutableSetOf()) { it.id }
        val membership = old.formalMembership
        val taijiTier = when {
            state.questRounds["taiji_advanced_exam"]?.stage != QuestStage.TURNED_IN -> SectStudyTier.ENTRY
            state.questRounds["taiji_core_exam"]?.stage == QuestStage.TURNED_IN -> SectStudyTier.CORE
            else -> SectStudyTier.ADVANCED
        }
        return old.copy(
            sectId = null,
            levels = levels,
            studiedArts = old.studiedArts.intersect(arts.keys),
            studyProgress = emptyMap(),
            appliedUnarmedArtId = applied(old.appliedUnarmedArtId, CombatArtSlot.UNARMED),
            appliedStaffArtId = null,
            appliedWeaponArts = old.appliedWeaponArts.filter { (weapon, id) ->
                applied(id, CombatArtSlot.WEAPON, weapon) != null
            },
            appliedLightnessArtId = applied(old.appliedLightnessArtId, CombatArtSlot.LIGHTNESS),
            appliedInnerArtId = applied(old.appliedInnerArtId, CombatArtSlot.INNER),
            appliedParryArtId = old.appliedParryArtId?.takeIf {
                (levels[it] ?: 0) > 0 && arts[it]?.combatSlot in setOf(CombatArtSlot.UNARMED, CombatArtSlot.WEAPON)
            },
            masteredBookMoves = old.masteredBookMoves.intersect(moves),
            formalMembership = if (membership?.sectId == "taiji" && membership.studyTier == null) {
                membership.copy(studyTier = taijiTier)
            } else membership,
            masteredSectMoves = old.masteredSectMoves.intersect(moves),
        )
    }

    private fun migrateStudyProgress(
        state: GameState, training: MartialTrainingState,
    ): Map<String, SavedPlatinumStudyProgress> {
        val old = state.martialTraining
        val migrated = buildMap {
            for ((id, points) in old.studyProgress) {
                if (id !in training.levels && id !in training.studiedArts) continue
                put(id, SavedPlatinumStudyProgress(points.toLong(), legacyStudyGoal(old.levelOf(id) + 1).toLong()))
            }
        }
        return migrated + state.platinum.studyProgress
    }

    private fun migrateHousework(state: GameState): PlatinumHouseworkState {
        val formal = state.platinum.housework
        val round = state.questRounds["granny_housework"] ?: return formal
        if (formal.round != 0L) return formal
        val assigned = if (round.stage == QuestStage.IN_PROGRESS) {
            when (round.objectiveId) {
                "sweep" -> PlatinumChore.SWEEP
                "fetch_water" -> PlatinumChore.WATER
                "chop_wood" -> PlatinumChore.FIREWOOD
                else -> null
            }
        } else null
        return PlatinumHouseworkState(assigned = assigned, round = round.number.toLong())
    }

    private fun migratePosition(position: WorldPosition, target: GameContent, removed: Set<String>): WorldPosition {
        val origin = if (position.sceneId == "seal_gate" && target.scenes.none { it.id == "seal_gate" }) {
            WorldPosition("old_pass", Tile(5, 1))
        } else position
        val scene = target.scenes.firstOrNull { it.id == origin.sceneId }
            ?: throw SerializationException("Missing legacy scene in platinum content: ${origin.sceneId}")
        val locations = target.locations.filter { it.sceneId == scene.id }.associateBy { it.id }
        val templates = target.pursuit?.candidateNpcIds.orEmpty().toSet()
        val occupied = target.npcs.asSequence()
            .filterNot { it.id in removed || it.id in templates || PlatinumFinale.opponentForBattle(it.id) != null }
            .mapNotNull { locations[it.locationId] }
            .map { it.objectTile ?: it.tile }.toSet()
        if (scene.isWalkable(origin.tile) && origin.tile !in occupied) return origin

        val entryExits = scene.exits.filter { it.onEntry }.mapTo(mutableSetOf()) { it.tile }
        val nearest = scene.tiles.asSequence().withIndex().flatMap { (y, row) ->
            row.indices.asSequence().map { x -> Tile(x, y) }
        }.filter { scene.isWalkable(it) && it !in occupied && it !in entryExits }
            .minWithOrNull(compareBy<Tile> {
                abs(it.x.toLong() - origin.tile.x) + abs(it.y.toLong() - origin.tile.y)
            }.thenBy { it.y }.thenBy { it.x })
            ?: throw SerializationException("No available position in platinum scene: ${scene.id}")
        return WorldPosition(scene.id, nearest)
    }
}
