package com.baijin.game.core

import com.baijin.game.core.content.StudyDefinition
import kotlinx.serialization.Serializable

internal const val XIAOYAO_SECT_ID = "xiaoyao"

enum class OriginalBookRefusal { NOT_HELD, LITERACY, SECT }
enum class SunflowerShelfRefusal { FEMALE, DISPOSITION, AGE, GLASSES, FULL }

internal data class OriginalBookOpening(
    val state: GameState,
    val refusal: OriginalBookRefusal? = null,
    val askAboutRitual: Boolean = false,
)

internal data class SunflowerShelfResult(val state: GameState, val refusal: SunflowerShelfRefusal? = null)

internal class PlatinumOriginalBooks(private val study: StudyDefinition) {
    private val config = checkNotNull(study.platinum)
    private val books = config.originalBooks.associateBy { it.itemId }

    fun ownsOriginal(state: GameState, itemId: String): Boolean =
        itemId in books && (state.inventory[itemId] ?: 0) > 0

    fun open(state: GameState, itemId: String): OriginalBookOpening {
        if (!ownsOriginal(state, itemId)) return OriginalBookOpening(state, OriginalBookRefusal.NOT_HELD)
        if (needsRitual(state, itemId)) return OriginalBookOpening(state, askAboutRitual = true)
        if (!state.martialTraining.hasStudyRecord(study.literacyArtId)) {
            return OriginalBookOpening(state, OriginalBookRefusal.LITERACY)
        }
        val training = state.martialTraining
        val current = training.formalMembership?.sectId
        if (current != null && current != XIAOYAO_SECT_ID) return OriginalBookOpening(state, OriginalBookRefusal.SECT)
        if (current == XIAOYAO_SECT_ID) return OriginalBookOpening(state)
        return OriginalBookOpening(state.copy(
            martialTraining = training.copy(formalMembership = FormalSectMembership(XIAOYAO_SECT_ID)),
        ))
    }

    fun needsRitual(state: GameState, itemId: String): Boolean =
        itemId == config.sunflowerShelf.itemId && ownsOriginal(state, itemId) && !state.cultivation.sunflowerRitualCompleted

    /** The two questions belong to one open interaction. A cancellation persists nothing. */
    fun confirmRitual(state: GameState, itemId: String, firstYes: Boolean, secondYes: Boolean): GameState {
        if (!firstYes || !secondYes || !needsRitual(state, itemId)) return state
        return state.copy(cultivation = state.cultivation.copy(sunflowerRitualCompleted = true))
    }

    fun courses(state: GameState, itemId: String): Map<String, Int> {
        if (state.martialTraining.formalMembership?.sectId != XIAOYAO_SECT_ID ||
            !state.martialTraining.hasStudyRecord(study.literacyArtId) ||
            !ownsOriginal(state, itemId) || needsRitual(state, itemId)
        ) return emptyMap()
        return books.getValue(itemId).courses
    }

    fun shelfAt(locationId: String?): Boolean = locationId == config.sunflowerShelf.locationId

    fun takeFromShelf(
        state: GameState,
        locationId: String?,
        disposition: Int,
        age: Long,
        occupiesSlotPerUnit: (String) -> Boolean,
    ): SunflowerShelfResult? {
        if (!shelfAt(locationId)) return null
        val shelf = config.sunflowerShelf
        val refusal = when {
            state.originalGenderValue == 1 -> SunflowerShelfRefusal.FEMALE
            disposition >= 128 -> SunflowerShelfRefusal.DISPOSITION
            age >= 18 -> SunflowerShelfRefusal.AGE
            shelf.glassesId !in state.equipped.values -> SunflowerShelfRefusal.GLASSES
            !BagCapacity.receive(state.inventory, shelf.itemId, 1, occupiesSlotPerUnit).canAcceptAll -> SunflowerShelfRefusal.FULL
            else -> null
        }
        if (refusal != null) return SunflowerShelfResult(state, refusal)
        val inventory = state.inventory + (shelf.itemId to ((state.inventory[shelf.itemId] ?: 0) + 1))
        return SunflowerShelfResult(state.copy(inventory = inventory))
    }
}

internal val GameState.originalGenderValue: Int
    get() = when {
        cultivation.sunflowerRitualCompleted -> 2
        character.gender == Gender.FEMALE -> 1
        else -> 0
    }

internal fun MartialTrainingState.hasStudyRecord(artId: String): Boolean =
    artId in levels || artId in studiedArts || artId in studyProgress

@Serializable
data class LanghuanVisit(val returnPosition: WorldPosition, val returnFacing: Direction)

internal class LanghuanStudy(private val study: StudyDefinition) {
    fun accessible(state: GameState) = state.martialTraining.formalMembership?.sectId == XIAOYAO_SECT_ID

    fun enter(state: GameState, destination: WorldPosition): Pair<GameState, LanghuanVisit>? =
        if (accessible(state) && state.position.sceneId != destination.sceneId) {
            state.copy(position = destination, interactingNpcId = null) to LanghuanVisit(state.position, state.facing)
        } else null

    fun leave(state: GameState, visit: LanghuanVisit, sceneId: String): GameState? =
        state.takeIf { it.position.sceneId == sceneId }?.copy(
            position = visit.returnPosition, facing = visit.returnFacing, interactingNpcId = null,
        )

    fun chapterLimit(state: GameState, artId: String, tier: Int): Int? {
        val literacy = state.martialTraining.levelOf(study.literacyArtId)
        val minimum = LITERACY.getOrNull(tier - 1) ?: return null
        return (tier * 100).takeIf { accessible(state) && literacy >= minimum && artId in checkNotNull(study.platinum).langhuanArts }
    }

    private companion object {
        val LITERACY = listOf(20, 80, 150)
    }
}

object BloodDrain {
    const val ART_ID = "blood_drain"

    /** Apply once per ordinary hit, before checking whether either fighter was defeated. */
    fun restored(level: Int, damage: Int, currentHealth: Int, effectiveMaxHealth: Int): Int {
        if (level <= 0 || damage <= 0 || currentHealth >= effectiveMaxHealth) return 0
        return minOf(level * damage.toLong() / 100, effectiveMaxHealth.toLong() - currentHealth).toInt()
    }
}
