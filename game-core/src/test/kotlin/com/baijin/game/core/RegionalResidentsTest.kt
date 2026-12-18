package com.baijin.game.core

import com.baijin.game.core.content.PursuitSpot
import com.baijin.game.core.content.SceneDefinition
import com.baijin.game.core.content.loadBundledSample
import com.baijin.game.core.content.spots
import kotlinx.serialization.json.Json
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test

class RegionalResidentsTest {
    private val content = loadBundledSample()
    private val engine = GameEngine(content) { 44 }
    private val player = (engine.dispatch(null, GameAction.Start(Gender.FEMALE, engine.creation.balancedAttributes))
        as ActionResult.Changed).state

    @Test
    fun everyReachableSideOfEachResidentOpensThatPersonsInteractionWithoutMoving() {
        val locations = content.locations.associateBy { it.id }
        val residents = content.npcs.filterNot {
            it.id in content.pursuit?.candidateNpcIds.orEmpty() || it.id == content.herbDispute?.carrierId
        }
        for ((sceneId, group) in residents.groupBy { locations.getValue(it.locationId).sceneId }) {
            val reached = reachableFromEntrances(content.scenes.single { it.id == sceneId })
            for (npc in group) {
                val place = locations.getValue(npc.locationId)
                val occupied = checkNotNull(place.objectTile)
                assertTrue(npc.id, place.tile in reached)
                for (direction in Direction.entries) {
                    val state = reached[occupied.step(direction.opposite)] ?: continue
                    val label = "${npc.id} from ${state.position}"
                    assertEquals(label, ActionResult.Blocked(ActionRequirement.PathBlocked),
                        engine.dispatch(state, GameAction.Move(direction)))
                    val contact = engine.dispatch(state, GameAction.InspectNpc(npc.id)) as ActionResult.Display
                    assertEquals(label, state, contact.state.copy(interactingNpcId = null))
                    assertEquals(label, npc.id, contact.exploration.dialogue?.npc?.id)
                    assertEquals(label, npc.id, contact.exploration.npcChallenge?.npcId)
                }
            }
        }
    }

    @Test
    fun sharedTileSelectsEitherNeighborAndRestoresTheChosenOpponent() {
        val atDesk = player.copy(position = WorldPosition("town_hall", Tile(3, 7)))
        val scholar = "town_scholar"
        val officer = "pingan_search_officer"
        val first = engine.dispatch(atDesk, GameAction.InspectNpc(scholar)) as ActionResult.Display
        val other = engine.dispatch(first.state, GameAction.InspectNpc(officer)) as ActionResult.Display
        assertEquals(scholar, first.exploration.dialogue?.npc?.id)
        assertEquals(officer, other.exploration.dialogue?.npc?.id)
        assertEquals(ActionResult.Blocked(ActionRequirement.QuestLocation),
            engine.dispatch(other.state, GameAction.TalkToNpc(scholar)))
        val speech = engine.dispatch(other.state, GameAction.TalkToNpc(officer)) as ActionResult.Display
        assertEquals(officer, speech.exploration.dialogue?.npc?.id)
        val fight = GameAction.BeginFormalBattle(checkNotNull(other.exploration.npcChallenge).id)
        val started = engine.dispatch(other.state, fight) as ActionResult.Changed
        val saved = checkNotNull(started.sparring)
        assertEquals(officer, saved.fight.opponentId)
        val restored = engine.restoreSavedGame(
            Json.decodeFromString<GameState>(Json.encodeToString(GameState.serializer(), started.state)),
            Json.decodeFromString<SavedSparring>(Json.encodeToString(SavedSparring.serializer(), saved)),
        ) as ActionResult.Display
        assertEquals(officer, restored.sparring?.fight?.opponentId)
        assertEquals(officer, restored.exploration.dialogue?.npc?.id)
        val away = engine.dispatch(other.state, GameAction.Move(Direction.EAST)) as ActionResult.Changed
        assertEquals(null, away.state.interactingNpcId)
        for (id in listOf(scholar, officer, "pingan_porter")) {
            assertEquals(ActionResult.Blocked(ActionRequirement.QuestLocation),
                engine.dispatch(away.state, GameAction.InspectNpc(id)))
        }
    }

    @Test
    fun messageCanBeAcceptedConfirmedAndReportedFromAlternateSides() {
        val quest = "training_message"
        val objective = "confirm_arrangement"
        fun approach(state: GameState, tile: Tile, id: String) =
            (engine.dispatch(state.copy(position = WorldPosition("training_yard", tile)),
                GameAction.InspectNpc(id)) as ActionResult.Display).state
        val west = approach(player, Tile(1, 3), "sample_master")
        val accepted = engine.dispatch(west, GameAction.AcceptQuest(quest, objective, 0)) as ActionResult.Changed
        val north = approach(accepted.state, Tile(8, 4), "town_sparring_partner")
        val reply = engine.dispatch(north, GameAction.CompleteQuestObjective(quest, objective, 1)) as ActionResult.Changed
        val south = approach(reply.state, Tile(2, 4), "sample_master")
        val paid = engine.dispatch(south, GameAction.TurnInQuest(quest, 1)) as ActionResult.Changed
        assertEquals(QuestStage.TURNED_IN, paid.state.questRounds[quest]?.stage)
    }

    @Test
    fun residentsAreReachableAndKeepTheirOwnDialogueAndBattle() {
        val locations = content.locations.associateBy { it.id }
        val scenes = content.scenes.associateBy { it.id }
        val items = content.items.associateBy { it.id }
        val residents = content.npcs.filter { it.localTopic != null }
        assertTrue(residents.size >= 96)

        for ((sceneId, group) in residents.groupBy { locations.getValue(it.locationId).sceneId }) {
            val reached = reachableFromEntrances(scenes.getValue(sceneId))
            for (npc in group) {
                val location = locations.getValue(npc.locationId)
                val occupied = checkNotNull(location.objectTile)
                val atNpc = checkNotNull(reached[location.tile]) { "Cannot reach ${npc.id} in $sceneId" }
                val direction = Direction.entries.single { location.tile.step(it) == occupied }
                assertEquals(npc.id, ActionResult.Blocked(ActionRequirement.PathBlocked),
                    engine.dispatch(atNpc, GameAction.Move(direction)))

                val speech = engine.dispatch(atNpc, GameAction.TalkToNpc(npc.id, seed = 44)) as ActionResult.Display
                assertEquals(npc, speech.exploration.dialogue?.npc)
                assertNotNull(speech.exploration.dialogue?.opening as? NpcOpening.SmallTalk)
                val marker = speech.exploration.npcMarkers.single { it.id == npc.id }
                assertEquals(occupied, marker.tile)
                assertEquals(location.tile, marker.serviceTile)
                val encounter = checkNotNull(speech.exploration.npcChallenge)
                assertEquals(npc.challengeEncounterId, encounter.id)
                assertEquals(npc.id, encounter.npcId)
                val action = GameAction.BeginFormalBattle(encounter.id, seed = 44)
                val started = engine.dispatch(atNpc, action)
                if (encounter.demonstration != null) {
                    assertFalse(encounter.id in speech.exploration.formalBattleIds)
                    assertTrue(started is ActionResult.Blocked)
                } else {
                    val battle = checkNotNull((started as ActionResult.Changed).sparring)
                    assertEquals(npc.id, battle.fight.opponentId)
                    val gear = encounter.opponent.equipmentIds.map { checkNotNull(items.getValue(it).equipment) }
                    assertEquals(gear.firstOrNull { it.slot == EquipmentSlot.WEAPON }?.weaponType,
                        battle.fight.opponent.weaponType)
                    val base = content.formalBattles.single { it.id == encounter.id }.opponent.defense
                    assertEquals(base.protection + gear.sumOf { it.stats.protection }, battle.fight.opponent.defense.protection)
                    assertTrue(engine.restoreSavedGame(started.state, battle) is ActionResult.Display)
                }
            }
        }
    }

    @Test
    fun streetResidentsLeaveTheOldPursuitSpotsAvailableForSavedRounds() {
        val pursuit = checkNotNull(content.pursuit)
        val legacy = content.npcs.filter { it.id in pursuit.candidateNpcIds }.map { it.locationId }.toSet()
        val sites = pursuit.spawnAreas.associate { area -> area.locationId to area.spots(content, legacy) }
        val original = mapOf(
            "spot_field" to listOf(PursuitSpot(Tile(5, 8), Tile(4, 8)), PursuitSpot(Tile(1, 7), Tile(2, 7))),
            "spot_north" to listOf(
                PursuitSpot(Tile(14, 3), Tile(15, 3)), PursuitSpot(Tile(18, 2), Tile(17, 2)),
                PursuitSpot(Tile(13, 6), Tile(12, 6)), PursuitSpot(Tile(13, 6), Tile(13, 5)),
                PursuitSpot(Tile(12, 5), Tile(13, 5)), PursuitSpot(Tile(12, 5), Tile(12, 6)),
            ),
        )
        original.forEach { (id, spots) -> assertTrue(id, sites.getValue(id).containsAll(spots)) }
    }

    @Test
    fun marketAndFieldResidentsCanBeReachedFromTownWithoutTakingANewExit() {
        val groups = mapOf(
            "market_east" to setOf("小商贩", "西门广", "张屠夫", "采花大盗", "黑衣大盗", "官兵"),
            "fields_town" to setOf("挑夫", "独脚大盗"),
        )
        val cases = setOf("采花大盗", "黑衣大盗", "独脚大盗")
        for ((entry, names) in groups) {
            val scene = content.scenes.single { s -> s.exits.any { it.id == entry } }
            val reached = reachableFromEntrances(scene, entry)
            assertTrue(scene.exits.all { it.returnTile in reached })
            for (name in names) {
                val npc = content.npcs.single { it.name == name }
                val location = content.locations.single { it.id == npc.locationId }
                assertEquals(scene.id, location.sceneId)
                assertTrue(name, location.tile in reached)
                assertEquals(name in cases, checkNotNull(npc.localTopic).beforeChallenge)
                val battle = content.formalBattles.single { it.id == npc.challengeEncounterId }
                assertEquals(npc.id, battle.npcId)
                assertFalse(battle.opponent.equipmentIds.isEmpty())
                assertFalse(npc.id in checkNotNull(content.pursuit).candidateNpcIds)
            }
        }
    }

    @Test
    fun aSavedChallengeAgainstShangJianmingContinuesUpstairs() {
        val npc = content.npcs.single { it.id == "shang_shang_jianming" }
        val previousPost = WorldPosition("world_shang", Tile(27, 20))
        val previousContent = content.copy(locations = content.locations.map {
            if (it.id == npc.locationId) it.copy(sceneId = previousPost.sceneId, tile = previousPost.tile,
                objectTile = Tile(28, 20)) else it
        })
        val previousEngine = GameEngine(previousContent) { 44 }
        val beforeChallenge = player.copy(position = previousPost)
        val previousBattle = previousEngine.dispatch(beforeChallenge, GameAction.BeginFormalBattle(npc.challengeEncounterId, 44))
            as ActionResult.Changed
        val restored = engine.restoreSavedGame(previousBattle.state, previousBattle.sparring) as ActionResult.Display
        val upstairs = WorldPosition("shang_upper_hall", Tile(7, 3))
        assertEquals(previousBattle.state.copy(position = upstairs), restored.state)
        val active = checkNotNull(restored.sparring)
        val old = checkNotNull(previousBattle.sparring)
        assertEquals(old.copy(fight = old.fight.copy(explorationAtStart = beforeChallenge.copy(position = upstairs))), active)
        val firstRound = GameAction.ActInBattle(active.boutId, 1, CombatAction.Attack())
        assertTrue(engine.dispatch(restored.state, firstRound, active) is ActionResult.Changed)
    }

    private fun reachableFromEntrances(scene: SceneDefinition, entry: String? = null): Map<Tile, GameState> {
        val entries = scene.exits.filter { entry == null || it.id == entry }
        val visited = entries.map { it.returnTile }.distinct().associateWith { tile ->
            player.copy(position = WorldPosition(scene.id, tile))
        }.toMutableMap()
        val pending = ArrayDeque(visited.values)
        while (pending.isNotEmpty()) {
            val here = pending.removeFirst()
            for (direction in Direction.entries) {
                if (here.position.tile.step(direction) in visited) continue
                val move = engine.dispatch(here, GameAction.Move(direction)) as? ActionResult.Changed ?: continue
                val at = move.state.position
                if (at.sceneId == scene.id && visited.putIfAbsent(at.tile, move.state) == null) pending.addLast(move.state)
            }
        }
        return visited
    }
}
