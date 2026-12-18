package com.baijin.game

import com.baijin.game.core.*
import com.baijin.game.core.content.ContentLoadResult
import com.baijin.game.core.content.ContentLoader
import java.io.File
import org.junit.Assert.*
import org.junit.Test

class PursuitBonusTest {
    private val content = (ContentLoader.load(javaClass.getResource("/content/sample.json")!!.readText())
        as ContentLoadResult.Loaded).content
    private val engine = GameEngine(content) { 44 }
    private val issuer = checkNotNull(content.pursuit).issuerNpcId
    private val tokens = content.sectTokenItems.values.toList()
    private val talk = GameAction.TalkToNpc(issuer, 431)
    private val start = changed(null, GameAction.Start(Gender.MALE, engine.creation.balancedAttributes)).state

    @Test fun oldAssignmentsAndLateFourthSealsKeepTheOriginalPayoutAndLoot() {
        val regular = assigned(3)
        val late = regular.copy(inventory = regular.inventory + (tokens[3] to 1))
        val old = SaveSnapshot.encode(late)
        assertFalse(old.contains("bonusCoins"))
        val restored = (SaveSnapshot.restore(old, engine) as ActionResult.Display).state
        val qualified = assigned(4)
        assertEquals(qualified.copy(pursuitRound = qualified.pursuitRound!!.copy(bonusCoins = 0)), restored)

        val withItem = findSeed(qualified, true)
        val withoutItem = findSeed(qualified, false)
        for (seed in listOf(withItem, withoutItem)) {
            val normal = win(restored, seed)
            val paid = win(qualified, seed)
            val normalReward = normal.sparring!!.result as SparringResult.Victory
            val reward = paid.sparring!!.result as SparringResult.Victory
            assertEquals(normalReward.copy(coinsGranted = 5010), reward)
            assertEquals(10, normalReward.coinsGranted)
            assertEquals(restored.coins + 10, normal.state.coins)
            assertEquals(qualified.coins + 5010, paid.state.coins)
            val round = checkNotNull(paid.state.pursuitRound)
            assertTrue(round.completed)
            assertEquals(qualified.experience + round.experience, paid.state.experience)
            assertEquals(qualified.potential + round.potential, paid.state.potential)
            assertEquals(qualified.inventory, paid.state.inventory)
            val original = claim(normal)
            val confirmed = claim(paid)
            assertEquals(original.inventory, confirmed.inventory)
            assertEquals(qualified.inventory + reward.loot, confirmed.inventory)
            assertEquals(paid.state.coins, confirmed.coins)
            val resumed = restore(confirmed)
            assertNull(resumed.sparring)
            assertEquals(confirmed.coins, resumed.state.coins)
            assertEquals(ActionResult.Blocked(ActionRequirement.SparringChanged),
                engine.dispatch(resumed.state, GameAction.ClaimSparringLoot(paid.sparring!!.boutId)))
            evidence(if (seed == withItem) "won" else "empty", paid.state, paid.sparring)
        }
        evidence("ready", ready(4))
        evidence("assigned", qualified)
        evidence("target", atTarget(qualified))
        evidence("legacy", restored)
    }

    @Test fun nextCycleCanPayAgainAndSameRoundCannotBeTurnedInTwice() {
        var state = assigned(6)
        repeat(2) { cycle ->
            val first = state.coins
            val lastTier = if (cycle == 0) 10..10 else 2..10
            for (tier in lastTier) {
                val round = checkNotNull(state.pursuitRound)
                assertEquals(tier, round.tier)
                val before = state.coins
                val won = win(state, 2)
                val claimed = claim(won)
                assertEquals(before + if (tier == 10) 5010 else 10, claimed.coins)
                val waiting = atIssuer(claimed).copy(gameTime = round.acceptedAt + 300,
                    character = state.character)
                assertTrue(engine.dispatch(waiting, talk) is ActionResult.Display)
                state = changed(waiting.copy(gameTime = round.acceptedAt + 301), talk).state
                assertEquals(claimed.coins, state.coins)
            }
            assertEquals(2, state.pursuitRound!!.tier)
            assertEquals(first + 5000 + lastTier.count() * 10, state.coins)
        }
    }

    @Test fun escapeAndDeathPreserveTheAssignmentWithoutPayingIt() {
        val state = assigned(4)
        val escaped = (0L..50L).asSequence().map { seed ->
            val atStart = begin(state, seed)
            val battle = atStart.sparring!!
            changed(atStart.state, GameAction.ActInBattle(battle.boutId, 1, CombatAction.Flee), battle)
        }.first { it.sparring == null }
        assertEquals(state.coins, escaped.state.coins)
        assertEquals(state.pursuitRound, escaped.state.pursuitRound)
        val weak = state.copy(character = state.character.copy(health = 1))
        var turn = begin(weak, 2)
        repeat(10) {
            if (turn.sparring?.result == null) turn = attack(turn) as ActionResult.Changed
        }
        val dead = restore(turn.state, turn.sparring)
        assertEquals(SparringResult.Death, dead.sparring!!.result)
        val recovered = changed(dead.state, GameAction.ReadBeforeSparring(dead.sparring!!.boutId), dead.sparring)
        assertEquals(state.coins, recovered.state.coins)
        assertEquals(state.pursuitRound, recovered.state.pursuitRound)
        assertEquals(5010, recovered.state.pursuitRound!!.totalCoins)
    }

    @Test fun overflowOrWrongCashReceiptCannotSettleTheRound() {
        val state = assigned(4)
        val won = win(state, 2)
        val pending = checkNotNull(won.sparring)
        val result = pending.result as SparringResult.Victory
        for (amount in listOf(0, 10, 5000, 10010)) {
            val bad = pending.copy(result = result.copy(coinsGranted = amount))
            assertEquals(ActionResult.Blocked(ActionRequirement.InvalidSparring),
                engine.restoreSavedGame(won.state, bad))
        }
        val limit = state.copy(coins = Int.MAX_VALUE - 5010)
        assertEquals(Int.MAX_VALUE, win(limit, 2).state.coins)
        val full = limit.copy(coins = limit.coins + 1)
        var turn = begin(full, 2)
        repeat(pending.fight.rounds.size - 1) { turn = attack(turn) as ActionResult.Changed }
        assertEquals(ActionResult.Blocked(ActionRequirement.RewardLimit), attack(turn))
        assertEquals(full.coins, turn.state.coins)
        assertEquals(full.pursuitRound, turn.state.pursuitRound)
        assertEquals(full.experience, turn.state.experience)
        assertEquals(full.potential, turn.state.potential)
        assertEquals(full.inventory, turn.state.inventory)
    }

    private fun ready(count: Int): GameState {
        val skills = setOf("basic_unarmed", "basic_sword", "basic_parry", "basic_lightness")
        val gear = mapOf(EquipmentSlot.WEAPON to "folded_ridge_sword", EquipmentSlot.BODY to "rattan_armour",
            EquipmentSlot.HEAD to "padded_cap", EquipmentSlot.HANDS to "tied_handguard", EquipmentSlot.FEET to "lined_boots")
        var state = atIssuer(start).copy(trialTurnedIn = true, publicTrialPrepared = true, publicTrialConfirmed = true,
            inventory = (tokens.take(count) + gear.values).associateWith { 1 }, equipped = gear,
            martialTraining = start.martialTraining.copy(levels = skills.associateWith { 4 }, studiedArts = skills),
            character = start.character.copy(health = 350, maxHealth = 350, effectiveMaxHealth = 350, maxInnerPower = 1000))
        repeat(9) {
            val assigned = changed(state, talk).state
            state = assigned.copy(gameTime = assigned.gameTime + 301,
                pursuitRound = assigned.pursuitRound!!.copy(completed = true))
        }
        return state
    }

    private fun assigned(count: Int) = changed(ready(count), talk).state

    private fun atIssuer(state: GameState): GameState {
        val id = content.npcs.single { it.id == issuer }.locationId
        val place = content.locations.single { it.id == id }
        return state.copy(position = WorldPosition(place.sceneId, place.tile))
    }

    private fun atTarget(state: GameState): GameState {
        val round = checkNotNull(state.pursuitRound)
        val place = content.locations.single { it.id == round.locationId }
        return state.copy(position = WorldPosition(place.sceneId, round.generatedTarget!!.spot.approach))
    }

    private fun changed(state: GameState?, action: GameAction, battle: SavedSparring? = null) =
        engine.dispatch(state, action, battle).let { check(it is ActionResult.Changed) { "$action returned $it" }; it }

    private fun restore(state: GameState, battle: SavedSparring? = null) =
        SaveSnapshot.restore(SaveSnapshot.encode(state, battle), engine) as ActionResult.Display

    private fun begin(state: GameState, seed: Long) = changed(atTarget(state),
        GameAction.BeginFormalBattle(state.pursuitRound!!.encounterId, seed))

    private fun attack(turn: ActionResult.Changed): ActionResult {
        val fight = checkNotNull(turn.sparring)
        return engine.dispatch(turn.state, GameAction.AttackSparring(fight.boutId, fight.fight.rounds.size + 1), fight)
    }

    private fun win(state: GameState, seed: Long): ActionResult.Changed {
        val started = begin(state, seed)
        val restored = restore(started.state, started.sparring)
        var turn = ActionResult.Changed(restored.state, restored.exploration, restored.sparring)
        repeat(50) {
            turn = attack(turn) as ActionResult.Changed
            if (turn.sparring?.result is SparringResult.Victory) return turn
            check(turn.sparring != null && turn.sparring?.result == null) { "Lost tier ${state.pursuitRound?.tier}, seed $seed" }
        }
        error("No result")
    }

    private fun findSeed(state: GameState, withItem: Boolean) = (0L..40L).first {
        (win(state, it).sparring!!.result as SparringResult.Victory).loot.isNotEmpty() == withItem
    }

    private fun claim(won: ActionResult.Changed): GameState {
        val result = restore(won.state, won.sparring)
        return changed(result.state, GameAction.ClaimSparringLoot(result.sparring!!.boutId), result.sparring).state
    }

    private fun evidence(name: String, state: GameState, battle: SavedSparring? = null) {
        System.getenv("BAIJIN_PURSUIT_EVIDENCE")?.let { File(it, "$name.json").writeText(SaveSnapshot.encode(state, battle)) }
    }
}
