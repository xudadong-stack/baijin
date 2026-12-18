package com.baijin.game

import com.baijin.game.core.ActionResult
import com.baijin.game.core.ActionRequirement
import com.baijin.game.core.Attributes
import com.baijin.game.core.GameEngine
import com.baijin.game.core.GameState
import com.baijin.game.core.HistoricalSparringSource
import com.baijin.game.core.SavedSparring
import kotlinx.serialization.Serializable
import kotlinx.serialization.SerializationException
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.intOrNull

internal class UnsupportedSaveVersion(val version: Int) : Exception()

internal object SaveSnapshot {
    private const val CURRENT_VERSION = 14
    private const val ARCHIVE_VERSION = 13
    private const val LEGACY_CONTENT_VERSION = 1

    private val legacyLocations = mapOf(
        "sample_town_start" to "town_start",
        "sample_granny_gate" to "town_granny_gate",
        "sample_training_shed" to "town_training_shed",
    )

    @Serializable
    private data class Snapshot(val schemaVersion: Int, val state: GameState, val sparring: SavedSparring? = null)

    @Serializable
    private data class ExplorationSnapshot(val schemaVersion: Int, val state: GameState)

    @Serializable
    private data class SnapshotV1(
        val schemaVersion: Int,
        val locationId: String,
        val contentVersion: Int = LEGACY_CONTENT_VERSION,
    )

    @Serializable
    private data class SnapshotV2(val schemaVersion: Int, val state: LegacyLocation)

    @Serializable
    private data class LegacyLocation(val contentVersion: Int, val locationId: String)

    data class Inspection(val result: ActionResult, val historicalRecovery: ActionResult.Display? = null)

    fun encode(state: GameState, sparring: SavedSparring? = null): String =
        Json.encodeToString(Snapshot(if (state.contentVersion >= 6) CURRENT_VERSION else ARCHIVE_VERSION, state, sparring))

    fun restore(json: String, engine: GameEngine): ActionResult = inspect(json, engine).result

    fun inspect(json: String, engine: GameEngine, legacy: GameEngine? = null): Inspection {
        val raw = Json.parseToJsonElement(json) as? JsonObject
            ?: throw SerializationException("Expected a save object")
        val version = (raw["schemaVersion"] as? JsonPrimitive)
            ?.takeUnless { it.isString }
            ?.intOrNull
            ?: throw SerializationException("Expected an integer schemaVersion")

        // Decode old fights with their original encounter, rules and reward definitions.
        // An archived fight becomes eligible for conversion only after returning to exploration.
        if (legacy != null && version in 1..ARCHIVE_VERSION) {
            val old = inspect(json, legacy)
            fun convert(result: ActionResult): ActionResult {
                if (result !is ActionResult.Display || result.sparring != null) return result
                return engine.fromArchivedExploration(result.state)
            }
            return Inspection(convert(old.result), old.historicalRecovery?.let { convert(it) as? ActionResult.Display })
        }
        if (version == CURRENT_VERSION && engine.contentVersion < 6) throw UnsupportedSaveVersion(version)
        val snapshot = if (version in 3..12) upgradeSupplies(raw) else raw
        return when (version) {
            1 -> Json.decodeFromJsonElement(SnapshotV1.serializer(), snapshot).let { legacy ->
                Inspection(restoreLegacy(engine, legacy.contentVersion, legacy.locationId))
            }
            2 -> Json.decodeFromJsonElement(SnapshotV2.serializer(), snapshot).state.let { legacy ->
                Inspection(restoreLegacy(engine, legacy.contentVersion, legacy.locationId))
            }
            3, 4 -> Json.decodeFromJsonElement(ExplorationSnapshot.serializer(), snapshot).let { legacy ->
                Inspection(engine.restoreVersionOne(legacy.state))
            }
            5, 6, 7 -> Json.decodeFromJsonElement(ExplorationSnapshot.serializer(), snapshot).let { legacy ->
                Inspection(engine.restoreSavedGame(legacy.state))
            }
            8, 9, 10, 11, 12, ARCHIVE_VERSION, CURRENT_VERSION ->
                restoreBattleSnapshot(Json.decodeFromJsonElement(Snapshot.serializer(), snapshot), engine)
            else -> throw UnsupportedSaveVersion(version)
        }
    }

    /** V3–12 stored depletion. Translate the active state and its rollback point before validating the fight. */
    private fun upgradeSupplies(snapshot: JsonObject): JsonObject {
        fun JsonObject.transform(key: String, change: (JsonObject) -> JsonObject): JsonObject {
            val child = this[key] as? JsonObject ?: return this
            return JsonObject(this + (key to change(child)))
        }

        fun migrate(state: JsonObject): JsonObject {
            if ("food" in state || "water" in state) throw SerializationException("Mixed supply formats")
            val raw = (state["character"] as? JsonObject)?.get("attributes")
                ?: throw SerializationException("Missing character attributes")
            val innate = Json.decodeFromJsonElement(Attributes.serializer(), raw)
            fun remaining(key: String, oldLimit: Int, capacity: Int): JsonPrimitive {
                val spent = (state[key] as? JsonPrimitive)?.takeUnless { it.isString }?.intOrNull
                    ?.takeIf { it in 0..oldLimit } ?: throw SerializationException("Invalid legacy $key")
                return JsonPrimitive(((oldLimit - spent) * capacity + oldLimit / 2) / oldLimit)
            }
            return JsonObject(state - "hunger" - "thirst" + mapOf(
                "food" to remaining("hunger", 12, innate.foodCapacity),
                "water" to remaining("thirst", 10, innate.waterCapacity),
            ))
        }
        return snapshot.transform("state", ::migrate).transform("sparring") { battle ->
            battle.transform("fight") { fight -> fight.transform("explorationAtStart", ::migrate) }
        }
    }

    private fun restoreBattleSnapshot(snapshot: Snapshot, engine: GameEngine): Inspection {
        val battle = snapshot.sparring
        val archivedOpening = battle?.takeIf {
            snapshot.schemaVersion == 9 && snapshot.state.contentVersion == 3 && it.fight.encounterId == "opening_sparring"
        }
        if (archivedOpening != null &&
            (archivedOpening.fight.formal || archivedOpening.fight.opponentId != "town_sparring_partner")
        ) {
            return Inspection(ActionResult.Blocked(ActionRequirement.InvalidSparring))
        }
        val identifiedBattle = archivedOpening?.copy(historicalSource = HistoricalSparringSource.V9_CONTENT_3_OPENING) ?: battle
        val result = engine.restoreSavedGame(snapshot.state, identifiedBattle)
        val recovery = if (identifiedBattle != null &&
            (archivedOpening != null || (snapshot.schemaVersion in 12..CURRENT_VERSION && snapshot.state.contentVersion == 5)) &&
            result == ActionResult.Blocked(ActionRequirement.InvalidSparring)
        ) engine.recoverBlockedHistoricalSparring(snapshot.state, identifiedBattle) else null
        return Inspection(result, recovery)
    }

    private fun restoreLegacy(engine: GameEngine, contentVersion: Int, locationId: String): ActionResult =
        engine.restoreLegacyLocation(contentVersion, legacyLocations[locationId] ?: locationId)
}
