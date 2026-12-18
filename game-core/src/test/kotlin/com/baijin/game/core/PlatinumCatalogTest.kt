package com.baijin.game.core

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class PlatinumCatalogTest {
    @Test
    fun allFixedProfilesHaveUniqueStableIdsAndKeepTheirOriginalSlots() {
        val profiles = PlatinumNpcProfiles.all
        assertEquals((1..124).toList() + listOf(126, 127, 128), profiles.map { it.originalNumber })
        assertEquals(127, profiles.map { it.id }.toSet().size)
        assertEquals(116, profiles.count { it.version5Morality != null })
        assertEquals(115, profiles.count { it.version5Morality != null && it.version5Morality != it.morality })
        assertEquals(4, profiles.count { it.oldName != null })
        assertEquals(4, PlatinumNpcProfiles.retiredVersion5Ids.size)
        assertEquals(118, profiles.count { it.visitRequiredExperience != null })
        assertEquals(18, profiles.count { "N18" in it.downstreamTasks })
        assertEquals(3, profiles.count { it.isFinale && it.originalPosition == null })
        assertTrue(profiles.all { it.goods.size == 5 && it.appliedSkillBytes.size == 5 && it.downstreamTasks.isNotEmpty() })
        assertTrue(profiles.none { it.id in PlatinumNpcProfiles.retiredVersion5Ids })
        assertTrue(profiles.filterNot { it.isFinale }.all { it.originalPosition != null })
        assertNull(PlatinumNpcProfiles.byOriginalNumber(125))
        assertEquals(listOf(20, 26, 31, 35, 71, 72, 76, 77, 78, 103, 105, 112, 124),
            profiles.filter { !it.isFinale && it.goods[1]?.equipped != true }.map { it.originalNumber })
        assertEquals(listOf(48, 59, 81, 95, 102, 111),
            profiles.filter { profile -> profile.firstFourGoods.any { it.originalNumber == 77 } }.map { it.originalNumber })
    }

    @Test
    fun identityAndUnmodifiedCombatDataAreAvailableToConsumers() {
        val town = checkNotNull(PlatinumNpcProfiles.byStableId("town_monk"))
        val finale = checkNotNull(PlatinumNpcProfiles.byStableId("finale_daode_monk"))
        assertEquals(town.name, finale.name)
        assertEquals(12, town.originalNumber)
        assertEquals(128, finale.originalNumber)
        assertEquals(5, town.morality)
        assertEquals(0, finale.morality)
        assertEquals(2_500, finale.combat.maxHealth)
        assertNull(finale.version5EncounterId)

        val teacher = checkNotNull(PlatinumNpcProfiles.byOriginalNumber(44))
        assertEquals(27, teacher.attributes.strength)
        assertEquals(26, teacher.attributes.dexterity)
        assertEquals(110, teacher.skills.single { it.symbol == "BASIC_BARE_KF" }.level)
        assertEquals(110, teacher.skills.single { it.symbol == "BASIC_DODGE_KF" }.level)
        val student = checkNotNull(PlatinumNpcProfiles.byOriginalNumber(28))
        assertEquals(10, student.ageDecade)
        assertEquals(listOf(42), student.visibleEquipment.map { it.originalNumber })
        assertEquals(listOf(42, 72), student.firstFourGoods.map { it.originalNumber })
        assertEquals("张屠夫", PlatinumNpcProfiles.byStableId("pingan_butcher")?.oldName)
        assertEquals("胡屠户", PlatinumNpcProfiles.byStableId("pingan_butcher")?.name)
    }

    @Test
    fun allCommissionRowsHaveSourcesAndResolveAcrossTheTwoCatalogs() {
        assertEquals((1..81).toList(), PlatinumGoods.all.map { it.originalNumber })
        assertEquals(81, PlatinumGoods.all.map { it.id }.toSet().size)
        val commissions = PlatinumGoods.commissionsInOriginalOrder
        assertEquals((1..76).toList(), commissions.map { it.originalNumber }.sorted())
        assertEquals(52, commissions.last().originalNumber)
        assertTrue(commissions.all { it.sources.any { source -> source.kind != PlatinumGoodSourceKind.FINALE_PROFILE } })

        for (profile in PlatinumNpcProfiles.all) {
            for (good in profile.goods.filterNotNull()) {
                assertNotNull(PlatinumGoods.byOriginalNumber(good.originalNumber))
            }
            for (number in profile.shopGoodsNumbers) {
                assertTrue(PlatinumGoodSource(PlatinumGoodSourceKind.PURCHASE, profile.originalNumber) in good(number).sources)
            }
        }
        val merchants = PlatinumNpcProfiles.all.filter { it.shopGoodsNumbers.isNotEmpty() }
        assertEquals(12, merchants.size)
        assertEquals(23, merchants.sumOf { it.shopGoodsNumbers.size })
        assertEquals(listOf(22, 17, 13, 21, 11, 44), PlatinumNpcProfiles.byOriginalNumber(19)?.shopGoodsNumbers)
        assertEquals(listOf(50, 600, 700, 600, 1_000), listOf(13, 17, 21, 11, 44).map { good(it).faceValue })
        assertEquals(listOf(48, 59, 81, 95, 102, 111), good(77).sources.map { it.npcNumber })
        assertTrue(good(79).sources.all { it.kind == PlatinumGoodSourceKind.FINALE_PROFILE })
    }

    @Test
    fun equipmentEffectsAndPawnValuesFollowTheRecordedRules() {
        assertEquals(5, good(42).damageOrArmor)
        for (number in listOf(41, 46, 48, 49)) {
            val flower = good(number)
            assertEquals(EquipmentSlot.HEAD, flower.equipmentSlot)
            assertEquals(listOf(0, 0, 0, 0), flower.equipmentModifiers)
            assertTrue(flower.occupiesSlotPerUnit)
        }
        assertEquals(EquipmentSlot.HANDS, good(73).equipmentSlot)
        assertTrue(good(73).occupiesSlotPerUnit)
        assertFalse(good(76).occupiesSlotPerUnit)
        assertEquals(PlatinumGoodEffect(PlatinumGoodEffectKind.FOOD_AND_WATER, amount = 180, water = 200), good(3).effect)
        assertEquals(4, good(8).effect?.woundDivisor)
        assertEquals(2, good(9).effect?.woundDivisor)
        assertEquals(5, good(10).effect?.amount)
        assertEquals(14_464, good(53).faceValue)
        assertEquals(10_124, good(53).pawnValue)
        assertEquals(listOf(1050, 350, 105, 105, 70, 0, 0), listOf(54, 68, 69, 70, 71, 19, 81).map { good(it).pawnValue })
        assertNull(good(77).pawnValue)
        assertEquals(good(40).id, PlatinumGoods.version5ReplacementItemIds["reading_glasses"])
    }

    private fun good(number: Int) = checkNotNull(PlatinumGoods.byOriginalNumber(number))
}
