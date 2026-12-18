package com.baijin.game.core

import com.baijin.game.core.content.ExitDefinition
import com.baijin.game.core.content.GameContent
import com.baijin.game.core.content.ItemDefinition
import com.baijin.game.core.content.LocationDefinition
import com.baijin.game.core.content.SceneDefinition
import com.baijin.game.core.content.SectStudyTier
import com.baijin.game.core.content.loadBundledSample
import kotlinx.serialization.SerializationException
import kotlinx.serialization.json.Json
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test

class PlatinumLegacyConversionTest {
    private val legacy = loadBundledSample()
    private val target = legacy.copy(
        contentVersion = 6,
        items = legacy.items + listOf(
            ItemDefinition("triangular_slab", "三角石板"),
            ItemDefinition("fishing_rod", "钓杆", equipment = EquipmentDefinition(EquipmentSlot.HANDS)),
            ItemDefinition("fish_creel", "鱼篓"),
            ItemDefinition("common_carp", "鲤鱼"),
            ItemDefinition("presbyopia_glasses", "老花镜", equipment = EquipmentDefinition(EquipmentSlot.HEAD)),
        ),
    )
    private val engine = GameEngine(legacy) { 44 }
    private val hero = (engine.dispatch(null, GameAction.Start(Gender.FEMALE, engine.creation.balancedAttributes))
        as ActionResult.Changed).state

    @Test
    fun convertsTheSavedStocksAndEquipReferencesWithoutChangingRewardsOrHistory() {
        val before = hero.copy(
            inventory = mapOf(
                "bamboo_rod" to 2, "woven_creel" to 2, "crucian_carp" to 29, "reading_glasses" to 2,
                "cloth_wristguard" to 1, "roadwork_stone" to 1, "faded_pages" to 1, "pattern_step_manual" to 1,
                "joined_blade_manual" to 1, "willow_sword" to 1, "stone_sect_token" to 2, "qingheng_sect_token" to 1,
            ),
            equipped = mapOf(EquipmentSlot.HEAD to "reading_glasses", EquipmentSlot.HANDS to "cloth_wristguard"),
            questRounds = mapOf(
                "granny_housework" to QuestRound(7, "fetch_water", QuestStage.IN_PROGRESS),
                "training_message" to QuestRound(1, "confirm_arrangement", QuestStage.TURNED_IN),
            ),
            coins = 271,
            potential = 43,
            experience = 3_900_000,
            story = StoryState(
                reputation = -300,
                deaths = mapOf(
                    "town_monk" to "town_monk_death", "town_constable" to "challenge_constable_killed",
                    "sample_master" to "challenge_master_killed",
                ),
            ),
            affinities = mapOf("sample_master" to 15, "pingan_butcher" to -9),
            wonEncounters = setOf("town_monk_challenge", "seal_gate_trial"),
            gameTime = 50,
            finale = FinaleProgress(GateChoice.SEAL_NAMES, Ending.GATE_ARCHIVE, 48),
        )
        val archive = Json.encodeToString(before)
        val converted = PlatinumLegacyConversion.convert(Json.decodeFromString(archive), target)
        assertEquals(
            mapOf("fishing_rod" to 2, "fish_creel" to 2, "common_carp" to 29, "presbyopia_glasses" to 2,
                "cloth_wristguard" to 1, "roadwork_stone" to 1, "faded_pages" to 1, "pattern_step_manual" to 1,
                "joined_blade_manual" to 1, "willow_sword" to 1, "triangular_slab" to 3),
            converted.inventory,
        )
        assertEquals(mapOf(EquipmentSlot.HEAD to "presbyopia_glasses", EquipmentSlot.HANDS to "cloth_wristguard"), converted.equipped)
        assertEquals(setOf(SealStoneSect.BAGUA, SealStoneSect.HONGLIAN), converted.sealTrials.registeredSects)
        assertEquals(PlatinumHouseworkState(assigned = PlatinumChore.WATER, round = 7), converted.platinum.housework)
        assertEquals(setOf(FishingBook.BRIDGE, FishingBook.KILN), converted.platinum.fishing.claimedBooks)
        assertEquals(setOf(FishingExtra.WILLOW_SWORD), converted.platinum.fishing.discoveries)
        assertEquals(setOf("town_monk", "town_constable"), converted.platinum.removed)
        assertEquals(128, converted.platinum.morality)
        assertEquals(before.copy(contentVersion = 6, inventory = converted.inventory, equipped = converted.equipped,
            sealTrials = converted.sealTrials, platinum = converted.platinum), converted)
        assertEquals(converted, PlatinumLegacyConversion.convert(Json.decodeFromString(archive), target))
        val restored = Json.decodeFromString<GameState>(Json.encodeToString(converted))
        assertSame(restored, PlatinumLegacyConversion.convert(restored, target))
        assertEquals(converted, restored)
    }

    @Test
    fun carriesExactStudyFractionsAndHighLevelsWhileArchivingOldSchoolArts() {
        val oldTraining = MartialTrainingState(
            sectId = "qingheng",
            levels = mapOf(
                "sample_basic_staff" to 260, "basic_saber" to 100, "literacy" to 205,
                "shouxian_palm" to 8, "sample_training_staff" to 1, "tiger_fist" to 20,
            ),
            studyProgress = mapOf("sample_basic_staff" to 31, "basic_saber" to 5_400, "basic_lightness" to 19),
            studiedArts = setOf("sample_basic_staff", "basic_saber", "literacy", "basic_lightness"),
            appliedUnarmedArtId = "shouxian_palm",
            appliedStaffArtId = "sample_training_staff",
            appliedParryArtId = "tiger_fist",
        )
        val migrated = PlatinumLegacyConversion.convert(hero.copy(martialTraining = oldTraining), target)
        val active = migrated.martialTraining
        assertNull(active.sectId)
        assertNull(active.formalMembership)
        assertNull(active.appliedUnarmedArtId)
        assertNull(active.appliedStaffArtId)
        assertEquals("tiger_fist", active.appliedParryArtId)
        assertEquals(260, active.levelOf("sample_basic_staff"))
        assertEquals(205, active.levelOf("literacy"))
        assertEquals(0, active.levelOf("basic_staff"))
        assertFalse("basic_staff" in migrated.platinum.studyProgress)
        assertFalse("shouxian_palm" in active.levels)
        assertTrue(active.studyProgress.isEmpty())
        assertEquals(SavedPlatinumStudyProgress(5_400, 16_200), migrated.platinum.studyProgress["basic_saber"])
        assertEquals(SavedPlatinumStudyProgress(31, legacyStudyGoal(261).toLong()),
            migrated.platinum.studyProgress["sample_basic_staff"])
        assertEquals(SavedPlatinumStudyProgress(19, legacyStudyGoal(1).toLong()), migrated.platinum.studyProgress["basic_lightness"])
        assertEquals(oldTraining, migrated.platinum.legacyTraining)
    }

    @Test
    fun onlyPassedTaijiExamsEstablishOldTierAndHouseworkCreditIsNotPaidAgain() {
        val atEntry = hero.copy(martialTraining = MartialTrainingState(formalMembership = FormalSectMembership("taiji")))
        val passed = QuestRound(1, "win_exam", QuestStage.TURNED_IN)
        val inProgress = passed.copy(stage = QuestStage.IN_PROGRESS)
        val ready = passed.copy(stage = QuestStage.READY)
        val cases = listOf(
            Triple(ready, inProgress, SectStudyTier.ENTRY),
            Triple(passed, ready, SectStudyTier.ADVANCED),
            Triple(passed, passed, SectStudyTier.CORE),
        )
        for ((advanced, core, tier) in cases) {
            val questRounds = mapOf(
                "taiji_advanced_exam" to advanced, "taiji_core_exam" to core,
                "granny_housework" to QuestRound(7, "chop_wood", QuestStage.TURNED_IN),
            )
            val old = atEntry.copy(questRounds = questRounds)
            val migrated = PlatinumLegacyConversion.convert(old, target)
            assertEquals(FormalSectMembership("taiji", tier), migrated.martialTraining.formalMembership)
            assertEquals(PlatinumHouseworkState(round = 7), migrated.platinum.housework)
            assertEquals(questRounds, migrated.questRounds)
            assertEquals(old.coins, migrated.coins)
            assertEquals(old.potential, migrated.potential)
            assertEquals(old.experience, migrated.experience)
        }
    }

    @Test
    fun movesOccupiedOldTileToClosestNonExitTileAndIgnoresRemovedNpc() {
        val origin = Tile(2, 2)
        val exit = ExitDefinition("entry_exit", "出口", Tile(2, 1), Direction.NORTH, Tile(2, 0), onEntry = true)
        val scene = SceneDefinition("west_orchard", "果园", List(5) { "....." }, listOf(exit))
        val place = LocationDefinition("pingan_ruffian_post", "流氓", scene.id, Tile(1, 2), objectTile = origin)
        val added = legacy.npcs.first().copy(id = "pingan_ruffian", locationId = place.id)
        val relocated = target.copy(scenes = target.scenes.filterNot { it.id == scene.id } + scene,
            locations = listOf(place), npcs = listOf(added))
        val old = hero.copy(position = WorldPosition(scene.id, origin))

        assertEquals(WorldPosition(scene.id, Tile(1, 2)), PlatinumLegacyConversion.convert(old, relocated).position)
        val afterDeath = old.copy(story = StoryState(deaths = mapOf(added.id to "death")))
        assertEquals(old.position, PlatinumLegacyConversion.convert(afterDeath, relocated).position)
    }

    @Test
    fun retiredSealGateResumesAtOldPassAndFinaleUsesTheNewInteractionTile() {
        val place = LocationDefinition(PlatinumFinale.LOCATION_ID, "时空的尽头", "world_time_end",
            Tile(24, 9), objectTile = Tile(24, 8))
        val formal = target.copy(
            locations = target.locations.filterNot { it.sceneId == "seal_gate" } + place,
            scenes = target.scenes.filterNot { it.id == "seal_gate" },
            finale = null,
        )
        val old = hero.copy(position = WorldPosition("seal_gate", Tile(4, 3)),
            inventory = legacy.sectTokenItems.values.associateWith { 1 })
        val migrated = PlatinumLegacyConversion.convert(old, formal)
        assertEquals(WorldPosition("old_pass", Tile(5, 1)), migrated.position)
        assertFalse(PlatinumFinale.isAtEntrance(migrated, formal))
        assertNull(PlatinumFinale.opponentAt(migrated, formal))
        val arrived = migrated.copy(position = WorldPosition(place.sceneId, place.tile))
        assertTrue(PlatinumFinale.isAtEntrance(arrived, formal))
        assertEquals(FinaleOpponent.WOSHISHUI, PlatinumFinale.opponentAt(arrived, formal))
        assertNull(PlatinumFinale.opponentAt(arrived.copy(position = WorldPosition(place.sceneId, Tile(24, 10))), formal))
    }

    @Test
    fun refusesToLoseAnOwnedItemWhenTheTargetDoesNotDefineIt() {
        val before = hero.copy(inventory = mapOf("roadwork_stone" to 1))
        val incomplete = target.copy(items = target.items.filterNot { it.id == "roadwork_stone" })
        assertThrows(SerializationException::class.java) { PlatinumLegacyConversion.convert(before, incomplete) }
        assertEquals(mapOf("roadwork_stone" to 1), before.inventory)
    }

    @Test
    fun rejectsUnsupportedSourceAndTargetContentVersions() {
        assertThrows(SerializationException::class.java) { PlatinumLegacyConversion.convert(hero, legacy) }
        assertThrows(SerializationException::class.java) {
            PlatinumLegacyConversion.convert(hero.copy(contentVersion = 4), target)
        }
    }
}
