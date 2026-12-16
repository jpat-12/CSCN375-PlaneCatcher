package com.planecatcher.core.sim

import com.planecatcher.core.model.Aircraft
import com.planecatcher.core.model.GeoPoint
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin

/**
 * R16: scripted planes for usability tests (summary section 4), so every session is repeatable indoors.
 *
 * Each plane flies a straight line through the catch area on a loop, so testers see planes arrive,
 * cross the radar and leave (including mid-quiz). Positions depend only on the centre and the clock.
 * Every [CYCLE_MS] there is a short quiet spell with no planes, for the "empty sky" task.
 */
object SimulatedTraffic {
    const val CYCLE_MS = 12 * 60_000L
    /** The last part of each cycle has no planes. */
    const val QUIET_MS = 90_000L
    /** Hex addresses start with this so test catches are easy to spot. */
    const val HEX_PREFIX = "5e"

    private data class Script(
        val id: Int,
        val callsign: String,
        val registration: String,
        val typeCode: String,
        val headingDeg: Double,
        /** Closest pass from the centre, miles (negative passes on the other side). */
        val offsetMiles: Double,
        val altitudeFt: Int,
        val speedKt: Double,
        /** Where in the cycle (0..1) the plane is overhead. */
        val phase: Double,
        val military: Boolean = false,
    )

    private val scripts = listOf(
        Script(1, "SIM101", "N101SM", "B738", 45.0, 1.5, 9_000, 280.0, 0.15),
        Script(2, "SIM202", "N202SM", "A320", 300.0, -3.0, 14_000, 320.0, 0.30),
        Script(3, "SIM303", "N303SM", "CRJ9", 180.0, 4.0, 7_000, 250.0, 0.45),
        Script(4, "SIM404", "N404SM", "C680", 90.0, -2.0, 21_000, 380.0, 0.55),
        Script(5, "SIM505", "N505SM", "B77W", 250.0, 6.0, 33_000, 470.0, 0.65),
        Script(6, "SIM606", "N606SM", "A388", 20.0, 0.5, 18_000, 300.0, 0.75),
        Script(7, "RCH707", "07-7007", "C17", 135.0, -5.0, 12_000, 300.0, 0.85, military = true),
    )

    fun aircraftNear(center: GeoPoint, nowMs: Long): List<Aircraft> {
        val t = Math.floorMod(nowMs, CYCLE_MS)
        if (t >= CYCLE_MS - QUIET_MS) return emptyList()
        return scripts.map { s ->
            // Signed miles travelled since the overhead point (negative = still approaching).
            val dtSec = (t - s.phase * CYCLE_MS) / 1000.0
            val along = s.speedKt * 1.15078 / 3600.0 * dtSec
            val h = s.headingDeg * PI / 180.0
            // Track direction (north = +y, east = +x) and its perpendicular for the pass offset.
            val east = sin(h) * along + cos(h) * s.offsetMiles
            val north = cos(h) * along - sin(h) * s.offsetMiles
            val lat = center.lat + north / 69.0
            val lon = center.lon + east / (69.0 * cos(center.lat * PI / 180.0))
            Aircraft(
                hex = HEX_PREFIX + s.id.toString().padStart(4, '0'),
                callsign = s.callsign,
                registration = s.registration,
                typeCode = s.typeCode,
                lat = lat,
                lon = lon,
                altitudeFt = s.altitudeFt,
                speedKt = s.speedKt,
                headingDeg = s.headingDeg,
                isMilitary = s.military,
            )
        }
    }
}
