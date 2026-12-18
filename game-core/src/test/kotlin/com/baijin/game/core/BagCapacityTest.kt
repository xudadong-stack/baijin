package com.baijin.game.core

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class BagCapacityTest {
    private val gear = setOf("weapon", "wristguard")
    private val nineteen = (1..19).associate { "stack_$it" to 2 }

    @Test
    fun acceptsOnlyAsManyIndividualGearPiecesAsFreeSlotsYetStacksInAFullBag() {
        val result = BagCapacity.receive(nineteen, "weapon", 2, gear::contains)
        assertEquals(BagCapacity.Receipt(2, 1), result)
        assertFalse(result.canAcceptAll)
        val full = nineteen + ("weapon" to 1)
        assertEquals(20L, BagCapacity.occupied(full, gear::contains))
        assertEquals(0, BagCapacity.receive(full, "weapon", 1, gear::contains).accepted)
        assertEquals(0, BagCapacity.receive(full, "new_stack", 1, gear::contains).accepted)
        assertTrue(BagCapacity.receive(full, "stack_1", 12, gear::contains).canAcceptAll)
        assertEquals(0, BagCapacity.receive(full + ("weapon" to 3), "new_stack", 1, gear::contains).accepted)
        assertEquals(12, BagCapacity.receive(full + ("weapon" to 3), "stack_1", 12, gear::contains).accepted)
    }

    @Test
    fun equippedAndUnrecoveredPiecesStillCountAsHeldAndOnlyTheSpareIsAvailable() {
        assertEquals(1, BagCapacity.available(held = 3, equipped = 1, unrecovered = 1))
        assertEquals(0, BagCapacity.available(held = 1, equipped = 1))
        assertEquals(3L, BagCapacity.occupied(mapOf("wristguard" to 3), gear::contains))
        val full = nineteen + ("material" to 2)
        assertEquals(0, BagCapacity.receive(full + ("material" to 1), "wristguard", 1, gear::contains).accepted)
        assertEquals(1, BagCapacity.receive(full - "material", "wristguard", 1, gear::contains).accepted)
    }
}
