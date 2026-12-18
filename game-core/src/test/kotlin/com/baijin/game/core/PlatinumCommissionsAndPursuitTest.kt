package com.baijin.game.core

import com.baijin.game.core.content.PursuitSpot
import kotlinx.serialization.json.Json
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class PlatinumCommissionsAndPursuitTest {
    private val commissions = PlatinumCommissions(batchItemIds, BatchTestBag(),
        PlatinumCommissionCatalog.people.toMap(), PlatinumCommissionCatalog.goods.toMap())
    private val allPeople = (1..124).toSet()
    private val hero = batchHero(coins = 0)
    private val spots = mapOf("town" to listOf(PursuitSpot(Tile(3, 3), Tile(3, 4))))

    @Test
    fun allChoresCanBeDrawnWithoutScreeningHealthAndExperienceGatesEvenReminders() {
        for ((index, chore) in PlatinumChore.entries.withIndex()) {
            val (work, assigned) = PlatinumHousework.dispatch(PlatinumHouseworkState(), 4_999, 25, BatchDraws(index))
            assertEquals(HouseworkDispatch.ASSIGNED, assigned)
            assertEquals(chore, work.assigned)
            assertEquals(work to HouseworkDispatch.REMINDER, PlatinumHousework.dispatch(work, 4_999, 25, BatchDraws()))
            assertEquals(work to HouseworkDispatch.RETIRED, PlatinumHousework.dispatch(work, 5_000, 25, BatchDraws()))
            val wrong = PlatinumChore.entries[(index + 1) % PlatinumChore.entries.size]
            val hurt = batchHero(health = chore.healthCost - 1, coins = 0)
            assertEquals(HouseworkTransition(hurt, work) to HouseworkContact.UNRELATED,
                PlatinumHousework.touch(hurt, work, wrong))
            val (cleared, failed) = PlatinumHousework.touch(hurt, work, chore)
            assertEquals(HouseworkContact.INSUFFICIENT_HEALTH, failed)
            assertEquals(hurt, cleared.state)
            assertNull(cleared.work.assigned)
            assertNull(cleared.work.working)
        }
    }

    @Test
    fun choreAtExactHealthCanFinishAfterReloadWithoutPayingOrPayoutTwice() {
        for (chore in PlatinumChore.entries) {
            val exact = batchHero(health = chore.healthCost, coins = 0).copy(experience = 5_000)
            val (started, status) = PlatinumHousework.touch(exact, PlatinumHouseworkState(assigned = chore, round = 4), chore)
            assertEquals(HouseworkContact.STARTED, status)
            assertEquals(0, started.state.character.health)
            assertNull(started.work.assigned)
            var saved = Json.decodeFromString<PlatinumHouseworkState>(Json.encodeToString(started.work))
            var worker = started.state
            for (index in chore.steps.indices) {
                val next = checkNotNull(PlatinumHousework.advance(worker, saved, saved))
                assertNull(PlatinumHousework.advance(next.state, next.work, saved))
                worker = next.state
                saved = next.work
            }
            assertEquals(0, worker.character.health)
            assertEquals(50, worker.coins)
            assertEquals(10, worker.potential)
            assertEquals(5_020, worker.experience)
            assertEquals(exact.gameTime, worker.gameTime)
            val shop = PlatinumTrade(batchItemIds, emptyMap(), BatchTestBag())
            val bun = shop.buy(worker, 35, 35, 2) as PlatinumTradeResult.Completed
            assertEquals(30, bun.state.coins)
            assertEquals(1, bun.state.inventory[batchItem(2)])
        }
    }

    private fun issuer(
        npc: Int, progress: PlatinumCommissionState = PlatinumCommissionState(), morality: Int = 128,
        second: Long = 100, player: GameState = hero, present: Set<Int> = allPeople, vararg draws: Int,
    ) = commissions.issuerTalk(player, progress, npc, morality, second, 17, present, 20, BatchDraws(*draws))

    @Test
    fun originalTablesSortAndExcludeTheLastIndexWhenExperienceCoversFullTable() {
        val people = PlatinumCommissionCatalog.people
        val goods = PlatinumCommissionCatalog.goods
        val comparator = compareBy<Pair<Int, Int>> { it.second }.thenBy { it.first }
        assertEquals(118, people.size)
        assertEquals(76, goods.size)
        assertEquals(people.sortedWith(comparator), people)
        assertEquals(goods.sortedWith(comparator), goods)
        assertEquals((1..124).toSet() - setOf(3, 6, 10, 25, 26, 31), people.map { it.first }.toSet())
        assertEquals((1..76).toSet(), goods.map { it.first }.toSet())
        assertEquals(102, people.last().first)
        assertEquals(52, goods.last().first)
        val strong = hero.copy(experience = 2_000_000)
        val personDraw = BatchDraws(116, 0, 0)
        val itemDraw = BatchDraws(74, 0, 0)
        val person = commissions.issuerTalk(strong, PlatinumCommissionState(), 6, 128, 500,
            19, allPeople, 20, personDraw)
        val item = commissions.issuerTalk(strong, PlatinumCommissionState(), 10, 128, 500,
            19, allPeople, 20, itemDraw)
        assertEquals(listOf(117, 50, 20), personDraw.bounds)
        assertEquals(listOf(75, 50, 20), itemDraw.bounds)
        assertEquals(people[116].first, person.slot?.target)
        assertEquals(goods[74].first, item.slot?.target)
        assertEquals(118, person.slot?.tableSize)
        assertEquals(76, item.slot?.tableSize)
        assertEquals(19L, person.slot?.storedSecond)
    }

    @Test
    fun lowExperienceStillGetsFirstTargetAndNoPeopleMeansNoAssignment() {
        assertEquals(2, issuer(6, draws = intArrayOf(0, 0)).slot?.target)
        assertEquals(1, issuer(10, draws = intArrayOf(0, 0)).slot?.target)
        val one = issuer(6, present = setOf(102), draws = intArrayOf(0, 0))
        assertEquals(102, one.slot?.target)
        assertEquals(1, one.slot?.tableSize)
        assertEquals(CommissionReply.NO_TARGET, issuer(6, present = emptySet()).reply)
    }

    @Test
    fun visitBeforeDepartureSurvivesButDepartureBeforeTalkLeavesRoundActive() {
        val active = issuer(6, draws = intArrayOf(0, 0)).progress
        assertNull(commissions.visitTalk(active, null))
        assertEquals(CommissionReply.REMINDER, issuer(6, active, present = allPeople - 2).reply)
        val asked = checkNotNull(commissions.visitTalk(active, 2))
        assertEquals(PlatinumCommissionStage.ACHIEVED, asked.visit.stage)
        assertEquals(17L, asked.visit.storedSecond)
        val reported = issuer(6, asked, second = 123, present = allPeople - 2)
        assertTrue(reported.consumed)
        assertEquals(CommissionReply.REPORTED, reported.reply)
        assertEquals(PlatinumCommissionStage.AWAITING_REWARD, reported.progress.visit.stage)
        assertEquals(123L, reported.progress.visit.storedSecond)
        assertEquals(CommissionReply.COLLECT_REWARD_FIRST, issuer(10, reported.progress).reply)
        assertEquals(CommissionReply.WRONG_MORALITY, issuer(26, reported.progress, morality = 128).reply)
        assertEquals(CommissionReply.COLLECT_REWARD_FIRST, issuer(26, reported.progress, morality = 127).reply)
    }

    @Test
    fun canHandInTheLastCopyOfEachOriginalBookAndRopeCanBeFoundAgain() {
        for (number in 68..71) {
            val slot = PlatinumCommissionSlot(PlatinumCommissionStage.ACTIVE, number, 1, 76, 17, 26)
            val progress = PlatinumCommissionState(find = slot)
            assertEquals(CommissionReply.REMINDER, issuer(10, progress).reply)
            val holdingBook = hero.copy(inventory = mapOf(batchItem(number) to 1))
            val offer = issuer(10, progress, player = holdingBook)
            assertEquals(CommissionReply.OFFER_ITEM, offer.reply)
            assertNull(commissions.confirmItem(holdingBook, progress, null, slot, 100))
            val handed = checkNotNull(commissions.confirmItem(holdingBook, progress, 10, slot, 100))
            assertEquals(emptyMap<String, Int>(), handed.state.inventory)
            assertEquals(0, handed.state.experience)
            assertEquals(PlatinumCommissionStage.AWAITING_REWARD, handed.progress.find.stage)
            assertNull(commissions.confirmItem(handed.state, handed.progress, 10, slot, 100))
        }

        assertNull(commissions.searchMat(hero, false))
        val found = checkNotNull(commissions.searchMat(hero, true))
        assertNull(commissions.searchMat(found, true))
        assertNotNull(commissions.searchMat(found.consumeOne(batchItem(19)), true))
    }

    @Test
    fun claimUsesAllThreeTimeValuesAndClearsOnlyAwaitingFlags() {
        val progress = PlatinumCommissionState(
            visit = PlatinumCommissionSlot(PlatinumCommissionStage.AWAITING_REWARD, 2, 1, 118, 0, 26),
            find = PlatinumCommissionSlot(PlatinumCommissionStage.ACTIVE, 2, 2, 76, 1, 11),
            kill = PlatinumCommissionSlot(PlatinumCommissionStage.EMPTY, 2, 1, 118, 2, 3),
        )
        assertNull(commissions.collectReward(hero, progress, null, 1200, BatchDraws()))
        val draws = BatchDraws(69)
        val at1199 = checkNotNull(commissions.collectReward(hero, progress, 31, 1199, draws))
        assertEquals(listOf(100), draws.bounds)
        assertEquals(120, at1199.experienceGranted)
        val at1200 = checkNotNull(commissions.collectReward(hero, progress, 31, 1200, BatchDraws(70)))
        assertEquals(60, at1200.potentialGranted)
        val at1201 = checkNotNull(commissions.collectReward(hero, progress, 31, 1201, BatchDraws(70)))
        assertEquals(21, at1201.potentialGranted)
        assertEquals(progress.visit.copy(stage = PlatinumCommissionStage.EMPTY), at1201.progress.visit)
        assertEquals(progress.find, at1201.progress.find)
        assertEquals(progress.kill, at1201.progress.kill)
        assertNull(commissions.collectReward(at1201.state, at1201.progress, 31, 1201, BatchDraws()))
    }

    @Test
    fun claimIncludesAchievedSlotAndClearsAllWaitingSlotsInOneTransition() {
        val pending = PlatinumCommissionSlot(PlatinumCommissionStage.AWAITING_REWARD, 2, 1, 118, 10, 5)
        val achieved = pending.copy(stage = PlatinumCommissionStage.ACHIEVED)
        val progress = PlatinumCommissionState(pending, pending, achieved)
        val paid = checkNotNull(commissions.collectReward(hero, progress, 31, 1210, BatchDraws(70)))
        val loaded = Json.decodeFromString<PlatinumCommissionState>(Json.encodeToString(paid.progress))
        assertEquals(22, paid.state.potential)
        assertEquals(PlatinumCommissionStage.EMPTY, loaded.visit.stage)
        assertEquals(PlatinumCommissionStage.EMPTY, loaded.find.stage)
        assertEquals(PlatinumCommissionStage.ACHIEVED, loaded.kill.stage)
        assertEquals(5, loaded.find.base)
    }

    private fun issue(
        round: PlatinumPursuitRound? = null, morality: Int = 128, second: Long = 100, vararg draws: Int,
    ) = PlatinumPursuit.dispatch(round, 3, morality, second, spots, BatchDraws(*draws))

    @Test
    fun pursuitNeedsMoralityAndReplacesOnlyInConstableDialogue() {
        assertEquals(PlatinumPursuitReply.REFUSED, issue(morality = 127).reply)
        val initial = checkNotNull(issue(draws = intArrayOf(0, 0, 0, 4, 79)).round)
        assertEquals(1, initial.tier)
        assertEquals("赵梅", initial.name)
        assertEquals(1, initial.gender)
        assertEquals(159, initial.experience)
        assertEquals(39, initial.potential)
        assertEquals(initial, Json.decodeFromString<PlatinumPursuitRound>(Json.encodeToString(initial)))
        val higher = initial.copy(tier = 2, experience = 160)
        assertEquals(PlatinumPursuitReply.REPEAT_TARGET, issue(higher, second = 1_299).reply)
        assertEquals(higher, issue(higher, morality = 127, second = 1_300).round)
        assertEquals(higher, PlatinumPursuit.activeTarget(higher))
        assertEquals(PlatinumNotice(NoticeSubject.PURSUIT_TARGET, higher.name), PlatinumPursuit.notice(128, "行客", higher))
        assertEquals(PlatinumNotice(NoticeSubject.PLAYER, "行客"), PlatinumPursuit.notice(127, "行客", higher))
        val replaced = checkNotNull(issue(higher, second = 1_300, draws = intArrayOf(0, 0, 7, 0, 0)).round)
        assertEquals(1, replaced.tier)
        assertEquals("王英", replaced.name)
        assertEquals(0, replaced.gender)
        assertEquals(1_300L, replaced.acceptedSecond)
    }

    @Test
    fun afterAKillThreeHundredSecondsStillWaitAndTierTenCyclesToTwo() {
        val first = checkNotNull(issue(draws = intArrayOf(0, 0, 0, 0, 0)).round)
        val complete = first.copy(completed = true)
        assertNull(PlatinumPursuit.activeTarget(complete))
        assertEquals(NoticeSubject.NONE, PlatinumPursuit.notice(128, "白金", complete).subject)
        assertEquals(PlatinumPursuitReply.COOLDOWN, issue(complete, second = 400).reply)
        for (tier in 1..10) {
            val arrived = complete.copy(tier = tier, experience = 80 * tier)
            val later = issue(arrived, second = 401, draws = intArrayOf(0, 0, 0, 0, 0))
            assertEquals((tier % 10 + 1).coerceAtLeast(2), later.round?.tier)
        }
    }

    @Test
    fun tierProfileScalesOnlyThreeValuesAndWrapsLearnedSkillBytesBeforeAndAfterScale() {
        val first = checkNotNull(issue(draws = intArrayOf(0, 0, 0, 0, 0)).round)
        val source = PursuitSourceStats(1, 2, 3, 4, 20, 21, 22, 23, 2, 50, 101, 101, 101, listOf(0))
        for (tier in 1..10) {
            val round = first.copy(tier = tier, experience = 80 * tier)
            val profile = checkNotNull(PlatinumPursuit.profile(round, source, { 25 }, BatchDraws(0)))
            val scaled = 101 * (75 + tier * 5) / 100
            assertEquals(source.copy(damage = 28, experience = scaled, maxHealth = scaled,
                maxInnerPower = scaled, learnedLevels = emptyList()), profile.stats)
            assertEquals(scaled, profile.health)
            assertEquals(scaled, profile.effectiveMaxHealth)
            assertEquals(scaled, profile.innerPower)
            assertEquals(scaled / 40, profile.addForce)
            assertEquals(125, profile.number)
            assertEquals(34, profile.age)
            assertEquals(30, profile.ageBand)
            assertEquals(0, profile.morality)
        }
        val last = first.copy(tier = 10, experience = 800)
        val cases = listOf(listOf(204) to 255, listOf(205) to 0, listOf(255) to 62,
            listOf(256) to 0, listOf(300) to 55, listOf(250, 300) to 56, emptyList<Int>() to 0)
        for ((levels, expected) in cases) {
            val profile = checkNotNull(PlatinumPursuit.profile(last, source.copy(learnedLevels = levels), { 25 }, BatchDraws(0)))
            assertEquals(13, profile.skills.size)
            assertEquals(setOf(expected), profile.skills.values.toSet())
        }
        listOf(11, 22, 21, 11, 35, 35).forEachIndexed { index, weapon ->
            val profile = checkNotNull(PlatinumPursuit.profile(last, source, { 1 }, BatchDraws(index)))
            assertEquals(weapon, profile.weaponNumber)
            assertEquals(10, profile.lootCoins)
            assertEquals(5, profile.applications.size)
            assertEquals(profile.applications[1], profile.applications[4])
        }
    }

    @Test
    fun verifiedKillRoutesOnlyMatchingPursuitToPayoutAndMatchingCommissionToBothCounters() {
        val round = checkNotNull(issue(draws = intArrayOf(0, 0, 0, 0, 0)).round)
        val slot = PlatinumCommissionSlot(PlatinumCommissionStage.ACTIVE, 2, 1, 118, 0, 2)
        val progress = PlatinumCommissionState(kill = slot)
        val counts = PlatinumKillCounts(255, 255, 255)
        val ordinary = PlatinumPursuit.killEffects(progress, round, counts, 4, null)
        assertEquals(PlatinumKillCounts(0, 255, 255), ordinary.counts)
        assertEquals(progress, ordinary.commissions)
        val matching = PlatinumPursuit.killEffects(progress, round, counts, 2, null)
        assertEquals(PlatinumKillCounts(0, 0, 255), matching.counts)
        assertEquals(PlatinumCommissionStage.ACHIEVED, matching.commissions.kill.stage)
        assertEquals(CommissionReply.WRONG_MORALITY, issuer(26, matching.commissions, morality = 128).reply)
        assertEquals(CommissionReply.REPORTED, issuer(26, matching.commissions, morality = 127).reply)
        assertFalse(checkNotNull(ordinary.round).completed)
        assertEquals(0, PlatinumPursuit.killEffects(progress, round, counts, 125, null).experience)
        val pursuit = PlatinumPursuit.killEffects(progress, round, counts, 125, round)
        assertEquals(counts, pursuit.counts)
        assertEquals(80, pursuit.experience)
        assertEquals(20, pursuit.potential)
        assertTrue(checkNotNull(pursuit.round).completed)
        assertEquals(0, PlatinumPursuit.killEffects(progress, pursuit.round, counts, 125, round).experience)
    }
}
