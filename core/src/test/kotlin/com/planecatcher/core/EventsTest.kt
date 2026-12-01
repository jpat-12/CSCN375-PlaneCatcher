package com.planecatcher.core

import com.planecatcher.core.events.Airshows
import com.planecatcher.core.events.WeekendEvents
import com.planecatcher.core.model.GeoPoint
import com.planecatcher.core.model.Tier
import com.planecatcher.core.progress.CatchRecord
import com.planecatcher.core.progress.Scoring
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.DayOfWeek
import java.time.LocalDate
import java.time.ZoneOffset

/** R13 */
class EventsTest {
    private val zone = ZoneOffset.UTC
    private val saturday = LocalDate.of(2026, 12, 5)

    @Test
    fun events_run_only_at_weekends() {
        assertEquals(DayOfWeek.SATURDAY, saturday.dayOfWeek)
        assertNotNull(WeekendEvents.activeOn(saturday))
        assertNotNull(WeekendEvents.activeOn(saturday.plusDays(1)))
        assertNull(WeekendEvents.activeOn(saturday.minusDays(1)))
        assertEquals(saturday, WeekendEvents.next(saturday.minusDays(3)).first)
        assertEquals(saturday, WeekendEvents.next(saturday.plusDays(1)).first)
    }

    @Test
    fun matching_catch_gets_double_tier_points_at_the_weekend_only() {
        val event = WeekendEvents.activeOn(saturday)!!
        val type = when (event.id) {
            "widebody" -> "B772"; "regional" -> "CRJ9"; "bizjet" -> "C680"; "rotor" -> "EC35"
            "military" -> "C17"; "light" -> "C172"; else -> "B738"
        }
        fun at(d: LocalDate) = CatchRecord("h${d.dayOfMonth}", type, Tier.RARE, d.atTime(12, 0).toInstant(zone).toEpochMilli())
        val weekend = Scoring.scoreNext(at(saturday), 0, zone)
        assertEquals(Tier.RARE.points, weekend.eventBonus)
        assertEquals(0, Scoring.scoreNext(at(saturday.minusDays(2)), 0, zone).eventBonus)
    }

    @Test
    fun themes_rotate() {
        val ids = (0 until 7).map { WeekendEvents.themeForWeek(saturday.plusWeeks(it.toLong())).id }.toSet()
        assertEquals(WeekendEvents.themes.size, ids.size)
    }

    @Test
    fun airshows_nearby_are_soonest_first() {
        val norfolk = GeoPoint(36.85, -76.29)
        val list = Airshows.nearby(norfolk, LocalDate.of(2026, 12, 1), maxMiles = 300.0)
        assertTrue(list.any { it.show.name.contains("Oceana") })
        assertTrue(list.zipWithNext().all { (a, b) -> a.nextMonthStart <= b.nextMonthStart })
        assertTrue(list.all { it.distanceMiles <= 300.0 && it.nextMonthStart.year == 2027 })
    }
}
