package com.baijin.game.core

import com.baijin.game.core.content.FormalDefenseLevels
import com.baijin.game.core.content.PursuitSpot
import com.baijin.game.core.content.SparringDefenseDefinition
import kotlin.random.Random
import kotlinx.serialization.json.Json
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class PlatinumNpcActionsTest {
    private fun loaded(number: Int) = checkNotNull(PlatinumNpcProfiles.byOriginalNumber(number)).loadForBattle()

    private fun fighter(lines: List<String>) = SparringFighter(
        strength = 20, agility = 20, luck = 50, health = 1000, maxHealth = 1000, effectiveMaxHealth = 1000,
        innerPower = 0, maxInnerPower = 0, attack = UnarmedAttack(56, 0, 0),
        defense = SparringDefenseDefinition(0, formalLevels = FormalDefenseLevels(30, 30)),
        attackLines = lines, platinumAttackLevel = 30,
    )

    private fun fight(lines: List<String>) = SparringState(
        "test", "test", "清虚道长", player = fighter(listOf("第一拳", "第二拳")),
        opponent = fighter(lines), damageVariance = 0, nextRoundSeed = 12, formal = true,
    )

    private fun SparringState.roll(vararg values: Int): SparringState {
        val rolls = values.iterator()
        return settleRound(42) { range -> rolls.nextInt().also { check(it in range) } }
            .also { assertFalse(rolls.hasNext()) }
    }

    @Test
    fun allFixedProfilesUseTheEquippedSlotAndEachEligibleActionCanBeDrawn() {
        val profiles = PlatinumNpcProfiles.all.map { it.loadForBattle() }
        assertEquals(127, profiles.size)
        assertEquals(67, profiles.count { !it.profile.isFinale && it.attackArtNumber > 6 })
        assertEquals(listOf(29, 30, 39), profiles.filter { it.profile.isFinale }.map { it.attackArtNumber })
        assertEquals(mapOf(1 to 41, 2 to 8, 3 to 6, 5 to 1, 6 to 1),
            profiles.filter { it.attackArtNumber <= 6 }.groupingBy { it.attackArtNumber }.eachCount())
        for (npc in profiles) {
            val profile = npc.profile
            val slot = profile.appliedSkillBytes[if (npc.weapon == null) 0 else 1]
            if (slot >= 128) assertEquals(profile.name, slot - 128, npc.attackArtNumber)
            val lines = npc.platinumAttackLines()
            assertTrue(lines.isNotEmpty())
            val bout = fight(lines).copy(opponentName = profile.name)
            for (index in lines.indices) {
                val strike = bout.roll(99, 15, index, 99).rounds.single().strikes.last()
                assertEquals("nc2000_${npc.attackArtNumber}_${index + 1}", strike.moveId)
                assertTrue(strike.text, profile.name in strike.text)
                assertFalse(strike.text, '$' in strike.text || "nc2000_" in strike.text)
            }
        }
    }

    @Test
    fun skillThresholdsUseTheLearnedLevelAndStopAtTheFirstLockedRow() {
        assertEquals(6, loaded(39).platinumAttackLines().size) // 八卦刀 60
        assertEquals(6, loaded(120).platinumAttackLines().size) // 雪山剑法 90, row 7 requires 95
        assertEquals(8, PlatinumNpcActions.lines(38, 95, 35, 30).size)
        assertEquals(20, loaded(102).platinumAttackLines().size)
        assertEquals(20, loaded(127).platinumAttackLines().size)
        assertEquals(8, loaded(111).platinumAttackLines().size)
        assertEquals(8, loaded(128).platinumAttackLines().size)
        val tianjin = loaded(92)
        assertEquals(0, tianjin.attackArtLevel)
        assertEquals(5, tianjin.platinumAttackLines().size)
        val qi = loaded(79)
        assertEquals(21, qi.attackArtNumber)
        assertEquals(6, qi.platinumAttackLines().size)
        val footwork = fight(qi.platinumAttackLines()).copy(opponentName = "齐林天")
            .roll(99, 0, 2, 99).rounds.single().strikes.last()
        assertTrue(footwork.text.startsWith("齐林天使一招「梅妻鹤子」，脚下倒踩梅花桩一下绕到你身后。"))
    }

    @Test
    fun dynamicTargetsUseTheirLockedSectWeaponArtAndScaledLevel() {
        val target = PlatinumPursuitRound(1, "李兰", 1, "test", PursuitSpot(Tile(1, 1), Tile(1, 2)), 0, 80)
        val source = PursuitSourceStats(0, 0, 0, 0, 20, 20, 20, 20, 10, 50, 500, 100, 100, listOf(25))
        val profiles = (0..99).map { seed ->
            checkNotNull(PlatinumPursuit.profile(target, source, { PlatinumGoods.byOriginalNumber(it)!!.damageOrArmor!! },
                Random(seed)))
        }.associateBy { it.sect }
        assertEquals(PursuitSect.entries.toSet(), profiles.keys)
        val expected = mapOf(
            PursuitSect.BAGUA to "回身劈山刀", PursuitSect.FLOWER to "山花烂漫",
            PursuitSect.RED_LOTUS to "披风带雨", PursuitSect.IGA to "合气斩",
            PursuitSect.TAIJI to "宿鸟投林", PursuitSect.SNOW to "老梅迎客",
        )
        for ((sect, npc) in profiles) {
            val lines = npc.platinumAttackLines()
            val strike = fight(lines).copy(opponentName = target.name).roll(99, 0, 0, 99)
                .rounds.single().strikes.last()
            assertTrue(strike.text, expected.getValue(sect) in strike.text)
            if (sect == PursuitSect.TAIJI) {
                assertEquals(3, lines.size)
                assertTrue("铁剑" in strike.text)
            }
        }
    }

    @Test
    fun aSingleDrawControlsTheNarrationAccuracyAndBothPowerBonuses() {
        val battle = fight(loaded(102).platinumAttackLines())
        // Both sides have effective level 30. -5 AP gives 74% and +15 AP gives 76%.
        val miss = battle.roll(99, 2, 0, 74).rounds.single().strikes.last()
        assertEquals(StrikeOutcome.DODGED, miss.outcome)
        assertTrue(miss.text.startsWith("清虚道长右脚向前一步，左膝提起，长剑向前上方划出一招「宿鸟投林」，刺向你的胸口。"))
        val hit = battle.roll(99, 2, 19, 75, 99, 0, 9999).rounds.single().strikes.last()
        assertEquals(StrikeOutcome.HIT, hit.outcome)
        assertTrue("拨云瞻日" in hit.text)
        assertEquals(56 + 25 * 155 / 100 + 20, hit.damage)
        val needle = fight(loaded(127).platinumAttackLines()).copy(opponentName = "东方求败")
            .roll(99, 2, 0, 99).rounds.single().strikes.last()
        assertTrue("绣花针" in needle.text)
        val fist = fight(loaded(111).platinumAttackLines()).copy(opponentName = "白瑞德")
            .roll(99, 0, 7, 0, 99, 0, 9999).rounds.single().strikes.last()
        assertTrue("冰封地彻" in fist.text)
        assertEquals(56 + 20 * 250 / 100, fist.damage)
    }

    @Test
    fun theLastActionModifiesTheNextDefenseAndSurvivesReloadEvenAfterAMiss() {
        val first = fight(loaded(102).platinumAttackLines()).roll(99, 0, 19, 99)
        val saved = Json.decodeFromString<SparringState>(Json.encodeToString(first))
        assertEquals(first.attack(2), saved.attack(2))
        // 拨云瞻日 gives -15 DP and -15 PP. The next attack has 76% hit and 1% parry.
        val next = saved.roll(75, 1, 0, 9999, 0, 0, 99)
        val player = next.rounds.last().strikes.first()
        assertEquals(StrikeOutcome.HIT, player.outcome)
        assertTrue(player.text.startsWith("你第二拳。"))
        // 宿鸟投林 replaces those modifiers with zero.
        val third = next.roll(75, 0, 0, 99)
        assertEquals(StrikeOutcome.DODGED, third.rounds.last().strikes.first().outcome)
        assertEquals(StrikeOutcome.PARRIED, next.roll(74, 1, 0, 0, 99).rounds.last().strikes.first().outcome)
    }

    @Test
    fun legacyProseKeepsItsRotationAndRollSequence() {
        val previous = fight(listOf("挥剑", "抬剑")).roll(99, 0, 99, 0, 9999)
        val restored = Json.decodeFromString<SparringState>(Json.encodeToString(previous))
        val hit = restored.rounds.single().strikes.last()
        assertEquals(56, hit.damage)
        assertNull(hit.moveId)
        assertTrue(hit.text.startsWith("清虚道长挥剑。"))
        assertTrue(restored.roll(99, 99).rounds.last().strikes.last().text.startsWith("清虚道长抬剑。"))
    }
}
