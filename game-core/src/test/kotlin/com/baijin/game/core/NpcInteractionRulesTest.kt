package com.baijin.game.core

import com.baijin.game.core.content.loadBundledSample
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class NpcInteractionRulesTest {
    private val content = loadBundledSample()
    private val engine = GameEngine(content)
    private val state = (engine.dispatch(null, GameAction.Start(Gender.MALE, engine.creation.balancedAttributes))
        as ActionResult.Changed).state

    @Test
    fun armorSlotGatesAllBonusesExceptWeaponDamage() {
        val raw = NpcCombatAttributes(strength = 27, agility = 26, damage = 10, armor = 5)
        assertEquals(
            NpcCombatAttributes(27, 26, 24, 5),
            raw.load(weaponDamage = 14, armorProtection = null, basicUnarmed = 110, basicLightness = 110),
        )
        assertEquals(
            NpcCombatAttributes(38, 37, 24, 15),
            raw.load(weaponDamage = 14, armorProtection = 10, basicUnarmed = 110, basicLightness = 110),
        )
        assertEquals(NpcCombatAttributes(27, 37, 10, 5), raw.load(null, 0, null, 110))
        assertEquals(NpcCombatAttributes(38, 26, 10, 5), raw.load(null, 0, 110, null))
        assertEquals(NpcCombatAttributes(27, 26, 10, 5), raw)
    }

    @Test
    fun npcReviewUsesByteOverflowAgeDecadesAndEffectiveSkill() {
        val raw = NpcCombatAttributes(251, 250, 254, 255)
        assertEquals(NpcCombatAttributes(5, 4, 1, 1), raw.load(3, 2, 100, 100))
        assertEquals(listOf(10, 20, 30, 30), listOf(14, 25, 34, 36).map(::npcAgeDecade))
        assertEquals(0, npcEffectiveSkill(null, 100))
        assertEquals(40, npcEffectiveSkill(81, null))
        assertEquals(41, npcEffectiveSkill(81, 1))
        assertEquals(0, NpcCombatAttributes(17, 0, 0, 0).attackRatingIndex(0x100))
        assertEquals(2, NpcCombatAttributes(28, 0, 12, 0).attackRatingIndex(1))
        assertEquals(1, NpcCombatAttributes(38, 0, 0, 0).attackRatingIndex(1))
        assertEquals(2, NpcCombatAttributes(38, 0, 0, 0).attackRatingIndex(4))
        assertEquals(5, raw.attackRatingIndex(255))
        assertEquals(3, npcMartialRatingIndex(40, 21, 9))
    }

    @Test
    fun aConsumedIssuerOrVisitBranchPreventsFurtherDialogueProcessing() {
        val issuer = NpcConversation(state, "当前委托处理中。")
        assertEquals(issuer, resolveNpcConversation(
            state, 2, { issuer }, { error("Issuer consumed the conversation") },
            emptyList(), emptyList(), { error("Issuer cannot offer a personal trade") },
        ))

        val visited = NpcConversation(state.copy(coins = 11), "劳你走这一趟。")
        assertEquals(visited, resolveNpcConversation(
            state, 2, { null }, { visited },
            listOf("自家闲谈"), emptyList(), { error("The visit consumed the conversation") },
        ))
    }

    @Test
    fun personalTalkKeepsItsLineWhenThereIsNoExchangeOffer() {
        val item = ExchangeItem(content.items.first(), quantity = 2, available = 2)
        val available = ExchangeView(listOf(item), item, block = null)
        val personal = listOf("自家闲谈之一", "自家闲谈之二")
        fun talk(exchange: ExchangeView?) =
            resolveNpcConversation(state, 24, { null }, { null }, personal, emptyList(), { exchange })

        val offered = talk(available)
        val refused = talk(null)
        assertTrue(offered.text in personal)
        assertEquals(offered.text, refused.text)
        assertEquals(available, offered.exchange)
        assertNull(refused.exchange)
        assertEquals(state, refused.state)

        val generic = resolveNpcConversation(
            state, 24, { null }, { null }, emptyList(), listOf("随口应了一句。"),
            { error("Generic talk cannot offer a personal trade") },
        )
        assertEquals(NpcConversation(state, "随口应了一句。"), generic)
    }

    @Test
    fun battleOutcomeUsesSignedNpcMorality() {
        for (npc in listOf(-1, 0, 1)) {
            assertFalse(npcSparesDefeatedPlayer(127, npc))
            assertEquals(npc > 0, npcSparesDefeatedPlayer(128, npc))
        }
        assertEquals(
            listOf(127, 127, 124, 131, 128, 122),
            listOf(127, 128).flatMap { player ->
                listOf(-3, 0, 3).map { npc -> playerMoralityAfterNpcKill(player, npc) }
            },
        )
        assertEquals(255, playerMoralityAfterNpcKill(250, -128))
        assertEquals(0, playerMoralityAfterNpcKill(128, 127))
    }

    @Test
    fun orderedLootContinuesAfterFullSlotsAndSkipsRegisteredStone() {
        val before = state.copy(coins = 5, inventory = mapOf("stack" to 1))
        val paid = requireNotNull(settleNpcLoot(
            before, 100, listOf("oversize", "stone", null, "stack", "fifth"),
            beforeItem = { next, item -> next.takeUnless { item == "stone" } },
            tryAddOne = { next, item ->
                assertEquals(105, next.coins)
                next.inventory[item]?.let { count -> next.copy(inventory = next.inventory + (item to count + 1)) }
            },
        ))
        assertEquals(listOf(NpcLootAttempt("oversize", false), NpcLootAttempt("stack", true)), paid.attempts)
        assertEquals(105, paid.state.coins)
        assertEquals(mapOf("stack" to 2), paid.state.inventory)
        assertEquals(mapOf("stack" to 1), before.inventory)
    }

    @Test
    fun aFirstStoneCanBeRegisteredEvenWhenItDoesNotEnterTheBag() {
        val before = state.copy(coins = 0)
        val settlement = requireNotNull(settleNpcLoot(
            before, 100, listOf(null, "stone", "stack"),
            beforeItem = { next, item ->
                if (item == "stone") next.copy(wonEncounters = setOf("test_registration")) else next
            },
            tryAddOne = { next, item ->
                assertTrue("test_registration" in next.wonEncounters)
                next.takeIf { item == "stack" }?.copy(inventory = mapOf("stack" to 1))
            },
        ))
        assertEquals(listOf(NpcLootAttempt("stone", false), NpcLootAttempt("stack", true)), settlement.attempts)
        assertEquals(setOf("test_registration"), settlement.state.wonEncounters)
        assertTrue(before.wonEncounters.isEmpty())
        assertNull(settleNpcLoot(
            before.copy(coins = Int.MAX_VALUE), 1, listOf("stack"),
            { _, _ -> error("No items processed when the money cannot be added") },
            { _, _ -> error("No item acquired") },
        ))
    }
}
