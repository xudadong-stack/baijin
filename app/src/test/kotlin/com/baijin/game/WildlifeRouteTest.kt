package com.baijin.game

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class WildlifeRouteTest {
    @Test fun animalRetreatsTowardTheFartherEndpointAtLimitedSpeed() {
        val route = WildlifeRoute(.4f)
        route.advance(0f, .05f, 0f, .3f, 1.2f, wary = true, routeLength = 1f)
        assertEquals(.48f, route.progress, .001f)
        assertTrue(route.forward)
        repeat(20) {
            route.advance(it * .05f, .05f, 0f, .3f, 1.2f, wary = true, routeLength = 1f)
        }
        assertEquals(1f, route.progress, .001f)
        route.advance(2f, .05f, 0f, 1.2f, .3f, wary = true, routeLength = 1f)
        assertEquals(.92f, route.progress, .001f)
        assertTrue(!route.forward)
    }

    @Test fun routeStaysOnItsSegmentWhenThePlayerLeavesOrAnimationStops() {
        val route = WildlifeRoute(1f)
        route.advance(2f, 0f, 0f, 4f, 5f, wary = true, routeLength = .26f)
        assertEquals(1f, route.progress, .001f)
        repeat(400) { frame ->
            val before = route.progress
            route.advance(frame * .05f, .05f, 0f, 4f, 5f, wary = true, routeLength = .26f)
            assertTrue(route.progress in 0f..1f)
            assertTrue(kotlin.math.abs(route.progress - before) <= .47f * .05f / .26f + .001f)
        }
    }
}
