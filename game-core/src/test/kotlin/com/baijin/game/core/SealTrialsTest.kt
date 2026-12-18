package com.baijin.game.core

import com.baijin.game.core.content.loadBundledSample
import kotlinx.serialization.json.Json
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class SealTrialsTest {
    private val content = loadBundledSample()
    private val rules = checkNotNull(content.sealTrials)
    private val engine = GameEngine(content) { 44 }
    private val player = (engine.dispatch(null, GameAction.Start(Gender.MALE, engine.creation.balancedAttributes)) as ActionResult.Changed).state
    private val hostLocation = content.npcs.single { it.id == rules.hostNpcId }.locationId

    @Test
    fun firstWinsGrantTokensOnlyAtConfirmationAndVerifyKeepsAllSix() {
        assertEquals(ActionResult.Blocked(ActionRequirement.ExplorationTrialRequired),
            engine.dispatch(at(player, hostLocation), GameAction.OpenSealTrials))
        var state = changed(at(player.copy(trialTurnedIn = true), hostLocation), GameAction.OpenSealTrials).state
        assertNull(state.martialTraining.sectId)
        val unmarked = rules.trials.first().encounterId
        assertEquals(ActionResult.Blocked(ActionRequirement.SparringUnavailable),
            engine.dispatch(state, GameAction.BeginFormalBattle(unmarked)))

        for (entry in rules.trials.sortedBy { it.minimumTokens }) {
            val token = content.sectTokenItems.getValue(entry.tokenKey)
            state = changed(at(state, entry.clueLocationId), GameAction.ActAtSealSite(SealActivity.NOTE_CLUE)).state
            assertTrue(entry.encounterId in state.sealTrials.clues)
            var result = changed(strong(at(state, hostLocation)), GameAction.BeginFormalBattle(entry.encounterId, 4))
            repeat(8) {
                val battle = checkNotNull(result.sparring)
                if (battle.result == null) result = changed(result.state,
                    GameAction.ActInBattle(battle.boutId, battle.fight.rounds.size + 1, CombatAction.Attack()), battle)
            }
            val pending = checkNotNull(result.sparring)
            assertEquals(1, (pending.result as SparringResult.Victory).loot[token])
            assertFalse(token in result.state.inventory)
            val restored = engine.restoreSavedGame(result.state,
                Json.decodeFromString<SavedSparring>(Json.encodeToString(SavedSparring.serializer(), pending))) as ActionResult.Display
            state = changed(restored.state, GameAction.ClaimSparringLoot(pending.boutId), restored.sparring).state
            assertEquals(1, state.inventory[token])
            assertEquals(ActionResult.Blocked(ActionRequirement.SparringChanged),
                engine.dispatch(state, GameAction.ClaimSparringLoot(pending.boutId)))
        }
        val verified = changed(at(state, rules.sealLocationId), GameAction.ActAtSealSite(SealActivity.VERIFY)).state
        assertTrue(verified.sealTrials.verified)
        assertEquals(state.inventory, verified.inventory)
        assertTrue(engine.restoreSavedGame(verified) is ActionResult.Display)
    }

    @Test
    fun clueAndSealThresholdsCountDistinctConfirmedTokens() {
        val state = changed(at(player.copy(trialTurnedIn = true), hostLocation), GameAction.OpenSealTrials).state
        val resolve = SealTrials(content)
        val clue = GameAction.ActAtSealSite(SealActivity.NOTE_CLUE)
        val verify = GameAction.ActAtSealSite(SealActivity.VERIFY)
        assertEquals(ActionResult.Blocked(ActionRequirement.QuestLocation), engine.dispatch(state, verify))
        val twoNeeded = rules.trials.first { it.minimumTokens == 2 }
        val fourNeeded = rules.trials.first { it.minimumTokens == 4 }
        val tokenIds = content.sectTokenItems.values.toList()
        val sameToken = state.copy(inventory = mapOf(tokenIds.first() to 4))
        assertEquals(ActionResult.Blocked(ActionRequirement.ExplorationTokensRequired(1, 2)),
            engine.dispatch(at(sameToken, twoNeeded.clueLocationId), clue))
        val two = state.copy(inventory = tokenIds.take(2).associateWith { 1 })
        assertEquals(ActionResult.Blocked(ActionRequirement.ExplorationTokensRequired(2, 4)),
            engine.dispatch(at(two, fourNeeded.clueLocationId), clue))
        val missing = engine.dispatch(at(two, rules.sealLocationId), verify) as ActionResult.Blocked
        assertEquals(4, (missing.requirement as ActionRequirement.SealTokensMissing).names.size)
        assertTrue(resolve.requiredLoot(two, rules.trials.first().encounterId).isEmpty())
    }

    @Test
    fun bothOpeningSchoolsCanCollectAllSixWithLegalPhasedShopGear() {
        val opening = checkNotNull(content.openingTraining)
        val staff = checkNotNull(opening.staff)
        val intro = content.quests.single { it.id == staff.questId }
        val initialOrder = listOf("qingheng", "duchuan", "stone", "pines", "herbs", "gate")
        for (school in opening.sects) {
            val isSword = school.id == "qingheng"
            val weaponArt = if (isSword) "basic_sword" else "basic_saber"
            val special = if (isSword) "dingfeng_sword" else null
            val weapon = if (isSword) WeaponType.SWORD else WeaponType.SABER
            val levels = mapOf("basic_unarmed" to 1, school.unarmedArtId to 1, staff.basicArtId to 1, staff.appliedArtId to 1,
                weaponArt to 4, "basic_lightness" to 4, "basic_parry" to 4) + (special?.let { mapOf(it to 4) }.orEmpty())
            var state = player.copy(coins = 570, trialTurnedIn = true,
                questRounds = mapOf(intro.id to QuestRound(1, intro.objectives.last().id, QuestStage.TURNED_IN)),
                martialTraining = MartialTrainingState(sectId = school.id, levels = levels,
                    appliedUnarmedArtId = school.unarmedArtId, appliedStaffArtId = staff.appliedArtId,
                    appliedWeaponArts = special?.let { mapOf(weapon to it) }.orEmpty(),
                    studiedArts = setOf(weaponArt, "basic_lightness", "basic_parry")))
            val haul = content.quests.single { it.id == "haul_stone" }
            val supplier = content.npcs.single { it.id == haul.giverNpcId }
            val receiver = content.npcs.single { it.id == haul.turnInNpcId }
            val loaded = changed(walkTo(state, supplier.locationId), GameAction.AcceptQuest(haul.id, haul.objectives.single().id, 0))
            state = changed(walkTo(loaded.state, receiver.locationId), GameAction.TurnInQuest(haul.id, 1)).state
            state = buyAndEquip(state, listOf("padded_cap", "layered_coat", "tied_handguard", "tied_leather_boots",
                if (isSword) "short_edge_sword" else "light_short_saber"))
            state = changed(walkTo(state, hostLocation), GameAction.OpenSealTrials).state
            val heavyBoots = seller("heavy_boots")
            val armour = seller("rattan_armour")
            assertEquals(ActionResult.Blocked(ActionRequirement.ShopProgressRequired(com.baijin.game.core.content.ShopUnlock.TWO_TOKENS)),
                engine.dispatch(at(state, armour.locationId), GameAction.BuyItem(armour.id, "rattan_armour")))
            for ((index, who) in initialOrder.withIndex()) {
                if (index == 2) {
                    state = buyAndEquip(state, listOf("rattan_armour", "lined_boots") + if (isSword) emptyList() else listOf("broad_chopping_saber"))
                    assertEquals(ActionResult.Blocked(ActionRequirement.ShopProgressRequired(com.baijin.game.core.content.ShopUnlock.FOUR_TOKENS)),
                        engine.dispatch(at(state, heavyBoots.locationId), GameAction.BuyItem(heavyBoots.id, "heavy_boots")))
                }
                if (index == 4) state = buyAndEquip(state, listOf("plated_helm", "heavy_boots", "studded_wristguard") +
                    if (isSword) listOf("folded_ridge_sword") else emptyList())
                val entry = rules.trials.single { it.tokenKey == who }
                val token = content.sectTokenItems.getValue(who)
                state = changed(walkTo(state, entry.clueLocationId), GameAction.ActAtSealSite(SealActivity.NOTE_CLUE)).state
                // Load the phase's fully recovered character before the match. Health and injuries in the bout use actual combat.
                val healthy = state.character.copy(health = state.character.maxHealth, effectiveMaxHealth = state.character.maxHealth)
                var result = changed(walkTo(state.copy(character = healthy), hostLocation), GameAction.BeginFormalBattle(entry.encounterId, 4))
                repeat(30) {
                    val battle = checkNotNull(result.sparring) { "${school.id} lost ${entry.encounterId}" }
                    if (battle.result == null) {
                        result = changed(result.state, GameAction.ActInBattle(battle.boutId,
                            battle.fight.rounds.size + 1, CombatAction.Attack()), battle)
                    }
                }
                val won = checkNotNull(result.sparring)
                assertTrue("${school.id} did not win ${entry.encounterId}", won.result is SparringResult.Victory)
                assertFalse(token in result.state.inventory)
                val restored = engine.restoreSavedGame(result.state, won) as ActionResult.Display
                state = changed(restored.state, GameAction.ClaimSparringLoot(won.boutId), restored.sparring).state
                assertEquals(1, state.inventory[token])
                assertEquals(index + 1, content.sectTokenItems.values.count { it in state.inventory })
            }
            val verified = changed(walkTo(state, rules.sealLocationId), GameAction.ActAtSealSite(SealActivity.VERIFY)).state
            assertTrue((engine.restoreSavedGame(verified) as ActionResult.Display).state.sealTrials.verified)
        }
    }

    private fun seller(item: String): com.baijin.game.core.content.NpcDefinition {
        val shop = content.shops.single { shop -> shop.stock.any { it.itemId == item && it.buyPrice != null } }
        return content.npcs.single { it.id == shop.npcId }
    }

    private fun buyAndEquip(initial: GameState, items: List<String>): GameState = items.fold(initial) { state, item ->
        val merchant = seller(item)
        val bought = changed(walkTo(state, merchant.locationId), GameAction.BuyItem(merchant.id, item)).state
        changed(bought, GameAction.Equip(item)).state
    }

    private fun walkTo(initial: GameState, id: String): GameState {
        val target = at(initial, id).position
        val visited = mutableSetOf(initial.position)
        val queue = ArrayDeque(listOf(initial))
        while (queue.isNotEmpty()) {
            val state = queue.removeFirst()
            if (state.position == target) return state
            for (direction in Direction.entries) {
                val step = engine.dispatch(state, GameAction.Move(direction)) as? ActionResult.Changed ?: continue
                if (visited.add(step.state.position)) queue.addLast(step.state)
            }
        }
        error("$id is unreachable from ${initial.position}")
    }

    private fun strong(state: GameState) = state.copy(character = state.character.copy(
        attributes = state.character.attributes.copy(strength = 135),
    ))

    private fun at(state: GameState, locationId: String): GameState {
        val place = content.locations.single { it.id == locationId }
        return state.copy(position = WorldPosition(place.sceneId, place.tile))
    }

    private fun changed(state: GameState, action: GameAction, battle: SavedSparring? = null): ActionResult.Changed {
        val result = engine.dispatch(state, action, battle)
        check(result is ActionResult.Changed) { "$action: $result" }
        return result
    }
}
