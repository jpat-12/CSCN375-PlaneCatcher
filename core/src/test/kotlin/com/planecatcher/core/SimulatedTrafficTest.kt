package com.planecatcher.core

import com.planecatcher.core.geo.Geo
import com.planecatcher.core.model.GeoPoint
import com.planecatcher.core.rules.GameRules
import com.planecatcher.core.sim.SimulatedTraffic
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** R16 */
class SimulatedTrafficTest {
    private val center = GeoPoint(33.64, -84.43)

    @Test
    fun planes_cross_the_catch_area_and_some_are_in_range() {
        val cycle = SimulatedTraffic.CYCLE_MS
        // Over a cycle, every scripted plane is in range at some point.
        val everInRange = mutableSetOf<String>()
        var t = 0L
        while (t < cycle - SimulatedTraffic.QUIET_MS) {
            SimulatedTraffic.aircraftNear(center, t)
                .filter { Geo.distanceMiles(center, it.position) <= GameRules.CATCH_RANGE_MILES }
                .forEach { everInRange += it.hex }
            t += 5_000L
        }
        assertEquals(7, everInRange.size)
        assertTrue(everInRange.all { it.startsWith(SimulatedTraffic.HEX_PREFIX) })
    }

    @Test
    fun quiet_spell_has_no_planes() {
        val t = SimulatedTraffic.CYCLE_MS - SimulatedTraffic.QUIET_MS / 2
        assertTrue(SimulatedTraffic.aircraftNear(center, t).isEmpty())
    }
}
