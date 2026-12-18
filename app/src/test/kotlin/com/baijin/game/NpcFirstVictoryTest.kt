package com.baijin.game

import com.baijin.game.core.*
import com.baijin.game.core.content.ContentLoadResult
import com.baijin.game.core.content.ContentLoader
import java.io.File
import org.junit.Assert.*
import org.junit.Test

class NpcFirstVictoryTest {
    private val content = (ContentLoader.load(javaClass.getResource("/content/sample.json")!!.readText())
        as ContentLoadResult.Loaded).content
    private val engine = GameEngine(content) { 44 }
    private val initial = change(null, GameAction.Start(Gender.MALE, engine.creation.balancedAttributes)).state
    private val tokens = content.sectTokenItems.values.toList()
    private val pawn = "pingan_ge_langtai"

    private data class Prize(
        val npc: String,
        val seals: Int,
        val coins: Int,
        val resale: Map<String, Int>,
        val seed: Long = 0,
    )

    private val prizes = listOf(
        Prize("unplaced_single_leg_bandit", 0, 10000, mapOf("plain_cloth_robe" to 5)),
        Prize("snow_leopard", 0, 10, mapOf("leopard_hide" to 3500)),
        Prize("pingan_flower_thief", 2, 10000, mapOf("night_garb" to 10124)),
        Prize("pingan_black_clad_bandit", 4, 30000, mapOf("black_robe" to 35000)),
    )
    private val personalTrials = listOf(
        Prize("shang_wang_weiyang", 4, 100, mapOf("steel_saber" to 420, "plain_cloth_robe" to 5), 18),
        Prize("yunv_li_qingzhao", 4, 100, mapOf("pear_blossom_whip" to 24124, "blue_silk_shirt" to 210), 2),
        Prize("wuzhi_yu_hongru", 4, 100, mapOf("steel_staff" to 3500, "plain_cloth_robe" to 5), 18),
        Prize("island_he_zhongyang", 4, 100, mapOf("steel_saber" to 420, "plain_cloth_robe" to 5), 18),
        Prize("qingxu_daozhang", 4, 100, mapOf("long_sword" to 420, "taoist_robe" to 210), 15),
        Prize("snow_bai_ruide", 4, 100, mapOf("white_silk_robe" to 280), 18),
    )

    @Test fun gatesCountDistinctClaimedTokensAndDoNotBlockOrdinaryChallenges() {
        val all = prizes + personalTrials
        assertEquals(all.map { it.npc }.toSet(), content.npcs.filter { it.firstVictory != null }.map { it.id }.toSet())
        for (p in all) {
            val npc = content.npcs.single { it.id == p.npc }
            val reward = checkNotNull(npc.firstVictory)
            assertEquals(p.seals, reward.minimumTokens)
            assertEquals(p in personalTrials, reward.personalTrial)
            if (reward.personalTrial) {
                val regular = content.formalBattles.single { it.id == npc.challengeEncounterId }
                val special = content.formalBattles.single { it.id == reward.encounterId }
                assertEquals(regular.opponent, special.opponent)
                assertTrue(content.sealTrials!!.trials.none { it.encounterId == special.id })
                val early = at(initial.copy(inventory = tokens.take(4).associateWith { 1 }), p.npc)
                assertFalse(special.id in inspect(early).exploration.formalBattleIds)
            }
            for (stage in -1..4) {
                val state = at(initial.copy(trialTurnedIn = stage >= 0,
                    inventory = tokens.take(stage.coerceAtLeast(0)).associateWith { 5 }), p.npc)
                val view = inspect(state).exploration
                val eligible = stage >= p.seals
                val separate = p.npc != "snow_leopard"
                assertEquals(eligible, view.npcFirstVictory!!.unlocked)
                assertEquals(separate, view.npcFirstVictory!!.separateChallenge)
                assertTrue(npc.challengeEncounterId in view.formalBattleIds)
                assertEquals(eligible || !separate, reward.encounterId in view.formalBattleIds)
                val play = engine.dispatch(state, GameAction.BeginFormalBattle(reward.encounterId))
                if (eligible || !separate) {
                    assertEquals(eligible, (play as ActionResult.Changed).sparring!!.awardsNpcFirstVictory)
                } else assertEquals(ActionResult.Blocked(ActionRequirement.SparringUnavailable), play)
            }
            val before = if (reward.personalTrial) equipped(at(prepared(), p.npc), 350)
                else strong(at(initial.copy(trialTurnedIn = p.npc != "snow_leopard",
                    inventory = tokens.associateWith { 1 }), p.npc))
            val ordinary = win(before, npc.challengeEncounterId, p.seed)
            assertEquals(before.wonEncounters, ordinary.state.wonEncounters)
            assertEquals(before.coins, ordinary.state.coins)
            assertTrue((ordinary.sparring!!.result as SparringResult.Victory).loot.isEmpty())
        }
    }

    @Test fun banditsAndLeopardPayOnce() = checkPrizes(prizes, 250, 98639)

    @Test fun personalTrialsPayOnceWithoutChangingTheSixSeals() = checkPrizes(personalTrials, 350, 30199)

    private fun checkPrizes(batch: List<Prize>, health: Int, total: Int) {
        var state = prepared()
        val startCoins = state.coins
        for (p in batch) {
            val here = equipped(at(state, p.npc), health)
            val id = inspect(here).exploration.npcFirstVictory!!.reward.encounterId
            evidence(p.npc, here)
            val won = win(here, id, p.seed)
            val battle = won.sparring!!
            val victory = battle.result as SparringResult.Victory
            assertEquals(p.coins, victory.coinsGranted)
            assertEquals(here.coins + p.coins, won.state.coins)
            assertEquals(here.experience, won.state.experience)
            assertEquals(here.potential, won.state.potential)
            assertEquals(here.wonEncounters + id, won.state.wonEncounters)
            val expectedLoot = p.resale.keys.associateWith { 1 }
            assertEquals(expectedLoot, victory.loot)
            assertEquals(here.inventory, won.state.inventory)
            evidence(p.npc + "_won", won.state, battle)
            val pending = inspect(won.state, battle)
            val claimAction = GameAction.ClaimSparringLoot(battle.boutId)
            val claimed = change(pending.state, claimAction, pending.sparring)
            assertTrue(claimed.exploration.npcFirstVictory!!.granted)
            assertEquals(here.inventory + expectedLoot, claimed.state.inventory)
            assertEquals(here.sealTrials, claimed.state.sealTrials)
            assertEquals(here.questRounds, claimed.state.questRounds)
            assertEquals(won.state.coins, claimed.state.coins)
            assertEquals(ActionResult.Blocked(ActionRequirement.SparringChanged), engine.dispatch(claimed.state, claimAction))
            var sold = at(claimed.state, pawn)
            for ((item, price) in p.resale) {
                val slot = content.items.single { it.id == item }.equipment!!.slot
                val worn = change(sold, GameAction.Equip(item)).state
                val sell = GameAction.SellItem(pawn, item)
                assertEquals(ActionResult.Blocked(ActionRequirement.ItemWorn), engine.dispatch(worn, sell))
                val removed = change(inspect(worn).state, GameAction.Unequip(slot, item)).state
                val before = removed.coins
                sold = change(removed, sell).state
                assertEquals(before + price, sold.coins)
            }
            val again = win(equipped(at(inspect(sold).state, p.npc), health), id, p.seed)
            assertEquals(sold.coins, again.state.coins)
            assertTrue((again.sparring!!.result as SparringResult.Victory).loot.isEmpty())
            state = claim(again)
        }
        assertEquals(total, state.coins - startCoins)
    }

    @Test fun duplicateClothesFromDifferentPeopleStackWithoutDuplicatingASaleOrGrant() {
        val people = (prizes + personalTrials).filter { "plain_cloth_robe" in it.resale }
        var state = prepared()
        for ((index, p) in people.withIndex()) {
            val here = strong(at(state, p.npc))
            val id = inspect(here).exploration.npcFirstVictory!!.reward.encounterId
            state = claim(win(here, id, p.seed))
            assertEquals(index + 1, state.inventory["plain_cloth_robe"])
        }
        assertEquals(4, people.size)
        assertEquals(people.size, state.wonEncounters.size)
        assertEquals(2, state.inventory["steel_saber"])
        val wearing = change(at(state, pawn), GameAction.Equip("plain_cloth_robe")).state
        val sale = GameAction.SellItem(pawn, "plain_cloth_robe")
        val sold = change(wearing, sale).state
        assertEquals(people.size - 1, sold.inventory["plain_cloth_robe"])
        assertEquals(wearing.coins + 5, sold.coins)
        assertEquals("plain_cloth_robe", sold.equipped[EquipmentSlot.BODY])
    }

    @Test fun olderSnowLeopardFightAndPendingResultKeepTheirOriginalSettlement() {
        val state = strong(at(initial.copy(trialTurnedIn = true), "snow_leopard"))
        val id = "snow_leopard_challenge"
        val battle = change(state, GameAction.BeginFormalBattle(id, 4)).sparring!!
        val old = SaveSnapshot.encode(state, battle.copy(awardsNpcFirstVictory = false))
        assertFalse(old.contains("awardsNpcFirstVictory"))
        val restored = SaveSnapshot.restore(old, engine) as ActionResult.Display
        val won = finish(restored.state, restored.sparring!!)
        assertEquals(state.coins, won.state.coins)
        assertFalse(id in won.state.wonEncounters)
        val unmarked = won.sparring!!.copy(result = SparringResult.Victory(mapOf("leopard_hide" to 1)))
        assertEquals(ActionResult.Blocked(ActionRequirement.InvalidSparring), engine.restoreSavedGame(won.state, unmarked))
        val next = claim(won)
        assertFalse("leopard_hide" in next.inventory)
        assertEquals(state.coins + 10, win(strong(next), id).state.coins)
    }

    @Test fun rejectsMismatchedReceiptsAndBlocksOverflowBeforeGrantingAnything() {
        val p = prizes.last()
        val state = strong(at(prepared(), p.npc))
        val id = inspect(state).exploration.npcFirstVictory!!.reward.encounterId
        val won = win(state, id)
        val pending = won.sparring!!
        val result = pending.result as SparringResult.Victory
        for (bad in listOf(result.copy(coinsGranted = 10), result.copy(loot = emptyMap()))) {
            assertEquals(ActionResult.Blocked(ActionRequirement.InvalidSparring),
                engine.restoreSavedGame(won.state, pending.copy(result = bad)))
        }
        assertEquals(ActionResult.Blocked(ActionRequirement.InvalidSparring),
            engine.restoreSavedGame(won.state.copy(wonEncounters = emptySet()), pending))
        for ((before, failure) in listOf(
            state.copy(coins = Int.MAX_VALUE) to ActionRequirement.RewardLimit,
            state.copy(inventory = state.inventory + (p.resale.keys.single() to Int.MAX_VALUE)) to ActionRequirement.InventoryFull,
        )) {
            val start = change(before, GameAction.BeginFormalBattle(id, 4))
            var current = start
            while (true) {
                val battle = current.sparring!!
                val next = attack(current.state, battle)
                if (next is ActionResult.Blocked) {
                    assertEquals(failure, next.requirement)
                    assertEquals(before.coins, current.state.coins)
                    assertFalse(id in current.state.wonEncounters)
                    break
                }
                current = next as ActionResult.Changed
                check(current.sparring?.result == null && battle.fight.rounds.size < 20)
            }
        }
    }

    @Test fun incompletePersonalTrialLootCannotBeRestoredOrPartiallyGranted() {
        val p = personalTrials.single { it.npc == "yunv_li_qingzhao" }
        val here = equipped(at(prepared(), p.npc), 350)
        val id = inspect(here).exploration.npcFirstVictory!!.reward.encounterId
        val won = win(here, id, p.seed)
        val pending = won.sparring!!
        val victory = pending.result as SparringResult.Victory
        for (item in p.resale.keys) {
            val missing = victory.copy(loot = victory.loot - item)
            assertEquals(ActionResult.Blocked(ActionRequirement.InvalidSparring),
                engine.restoreSavedGame(won.state, pending.copy(result = missing)))
        }
        val full = here.copy(inventory = here.inventory + ("blue_silk_shirt" to Int.MAX_VALUE))
        var turn = change(full, GameAction.BeginFormalBattle(id, p.seed))
        repeat(pending.fight.rounds.size - 1) {
            turn = attack(turn.state, turn.sparring!!) as ActionResult.Changed
        }
        assertEquals(ActionResult.Blocked(ActionRequirement.InventoryFull), attack(turn.state, turn.sparring!!))
        assertEquals(full.coins, turn.state.coins)
        assertEquals(full.inventory, turn.state.inventory)
        assertFalse(id in turn.state.wonEncounters)
    }

    @Test fun escapeAndReturningFromDeathDoNotSpendThePrize() {
        val p = prizes.last()
        val s = at(prepared(), p.npc)
        val id = inspect(s).exploration.npcFirstVictory!!.reward.encounterId
        val escaped = (0L..50).asSequence().map { seed ->
            val start = change(s, GameAction.BeginFormalBattle(id, seed))
            val battle = start.sparring!!
            change(start.state, GameAction.ActInBattle(battle.boutId, 1, CombatAction.Flee), battle)
        }.first { it.sparring == null }
        assertEquals(s.coins, escaped.state.coins)
        assertFalse(escaped.exploration.npcFirstVictory!!.granted)
        val weak = s.copy(character = s.character.copy(health = 1))
        val start = change(weak, GameAction.BeginFormalBattle(id, 4))
        val lost = finish(start.state, start.sparring!!)
        val dead = inspect(lost.state, lost.sparring)
        assertEquals(SparringResult.Death, dead.sparring!!.result)
        val returned = change(dead.state, GameAction.ReadBeforeSparring(dead.sparring!!.boutId), dead.sparring)
        assertEquals(weak.coins, returned.state.coins)
        assertFalse(returned.exploration.npcFirstVictory!!.granted)
        assertTrue(change(returned.state, GameAction.BeginFormalBattle(id)).sparring!!.awardsNpcFirstVictory)
    }

    // Synthetic midgame save with balanced attributes, the four-token shop outfit and full health.
    private fun equipped(s: GameState, health: Int): GameState {
        val outfit = mapOf(EquipmentSlot.WEAPON to "folded_ridge_sword", EquipmentSlot.HEAD to "padded_cap",
            EquipmentSlot.BODY to "rattan_armour", EquipmentSlot.HANDS to "tied_handguard", EquipmentSlot.FEET to "lined_boots")
        val basics = setOf("basic_sword", "basic_lightness", "basic_parry")
        return s.copy(character = s.character.copy(health = health, effectiveMaxHealth = health,
            maxHealth = health, maxInnerPower = (health - 100) * 4),
            inventory = s.inventory + outfit.values.associateWith { 1 }, equipped = outfit,
            martialTraining = s.martialTraining.copy(
                levels = s.martialTraining.levels + (basics + "dingfeng_sword").associateWith { 4 },
                appliedWeaponArts = mapOf(WeaponType.SWORD to "dingfeng_sword"), studiedArts = basics))
    }

    private fun prepared(): GameState {
        val master = "sample_master"
        val introduction = "sample_sect_introduction"
        val steps = listOf(
            GameAction.JoinSect(master, "qingheng"),
            GameAction.LearnMartialArt(master, "basic_unarmed", 1),
            GameAction.LearnMartialArt(master, "shouxian_palm", 1),
            GameAction.AcceptQuest(introduction, "confirm_trial", 0),
            GameAction.CompleteQuestObjective(introduction, "confirm_trial", 1),
            GameAction.TurnInQuest(introduction, 1),
        )
        return steps.fold(at(initial, master).copy(potential = 26)) { s, a -> change(s, a).state }
            .copy(trialTurnedIn = true, inventory = tokens.take(4).associateWith { 1 })
    }

    private fun strong(s: GameState) = s.copy(character = s.character.copy(
        attributes = s.character.attributes.copy(strength = 300), health = 100, effectiveMaxHealth = 100))

    private fun at(s: GameState, npc: String): GameState {
        val loc = content.locations.single { it.id == content.npcs.single { n -> n.id == npc }.locationId }
        return s.copy(position = WorldPosition(loc.sceneId, loc.tile))
    }

    private fun inspect(s: GameState, b: SavedSparring? = null) =
        SaveSnapshot.restore(SaveSnapshot.encode(s, b), engine) as ActionResult.Display

    private fun change(s: GameState?, a: GameAction, b: SavedSparring? = null) =
        engine.dispatch(s, a, b).let { check(it is ActionResult.Changed) { "$a returned $it" }; it }

    private fun win(s: GameState, id: String, seed: Long = 4): ActionResult.Changed {
        val start = change(s, GameAction.BeginFormalBattle(id, seed))
        val loaded = inspect(start.state, start.sparring)
        return finish(loaded.state, loaded.sparring!!)
    }

    private fun attack(state: GameState, battle: SavedSparring) =
        engine.dispatch(state, GameAction.AttackSparring(battle.boutId, battle.fight.rounds.size + 1), battle)

    private fun finish(s: GameState, fight: SavedSparring): ActionResult.Changed {
        var current = ActionResult.Changed(s, inspect(s, fight).exploration, fight)
        repeat(50) {
            current = attack(current.state, checkNotNull(current.sparring)) as ActionResult.Changed
            val next = checkNotNull(current.sparring) { "${fight.fight.encounterId} ended with ${current.state.lastSparring}" }
            if (next.result != null) return current
        }
        error("No battle result")
    }

    private fun claim(win: ActionResult.Changed): GameState {
        val saved = inspect(win.state, win.sparring)
        return change(saved.state, GameAction.ClaimSparringLoot(saved.sparring!!.boutId), saved.sparring).state
    }

    private fun evidence(name: String, s: GameState, b: SavedSparring? = null) {
        System.getenv("BAIJIN_FIRST_VICTORY_EVIDENCE")?.let { File(it, "$name.json").writeText(SaveSnapshot.encode(s, b)) }
    }
}
