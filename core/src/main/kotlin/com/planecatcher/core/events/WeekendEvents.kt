package com.planecatcher.core.events

import com.planecatcher.core.catalog.AircraftCatalog
import com.planecatcher.core.catalog.AircraftCategory
import com.planecatcher.core.progress.CatchRecord
import java.time.DayOfWeek
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.temporal.IsoFields
import java.time.temporal.TemporalAdjusters

/** R13: an in-app event: one weekend where one kind of aircraft earns double tier points. */
data class WeekendEvent(
    val id: String,
    val title: String,
    val description: String,
    val categories: Set<AircraftCategory>,
)

/**
 * R13: every Saturday and Sunday (local time) one aircraft family earns double tier points.
 * The theme rotates by ISO week, so the schedule is the same on every phone and needs no server,
 * and old catches always rescore the same.
 */
object WeekendEvents {
    val themes = listOf(
        WeekendEvent("widebody", "Widebody Weekend", "Double tier points for widebody airliners", setOf(AircraftCategory.WIDEBODY)),
        WeekendEvent("regional", "Regional Rally", "Double tier points for regional jets and turboprops", setOf(AircraftCategory.REGIONAL_JET, AircraftCategory.TURBOPROP)),
        WeekendEvent("bizjet", "Bizjet Bonanza", "Double tier points for business jets", setOf(AircraftCategory.BUSINESS_JET)),
        WeekendEvent("rotor", "Rotor Weekend", "Double tier points for helicopters", setOf(AircraftCategory.HELICOPTER)),
        WeekendEvent("military", "Military Muster", "Double tier points for military and special aircraft", setOf(AircraftCategory.MILITARY, AircraftCategory.SPECIAL)),
        WeekendEvent("light", "Light Aircraft Weekend", "Double tier points for light aircraft", setOf(AircraftCategory.GENERAL_AVIATION)),
        WeekendEvent("narrowbody", "Narrowbody Weekend", "Double tier points for narrowbody airliners", setOf(AircraftCategory.NARROWBODY)),
    )

    private fun isWeekend(date: LocalDate) = date.dayOfWeek == DayOfWeek.SATURDAY || date.dayOfWeek == DayOfWeek.SUNDAY

    /** The theme for the week containing [date], whether or not it's the weekend yet. */
    fun themeForWeek(date: LocalDate): WeekendEvent {
        val week = date.get(IsoFields.WEEK_OF_WEEK_BASED_YEAR)
        val year = date.get(IsoFields.WEEK_BASED_YEAR)
        return themes[Math.floorMod(year * 53 + week, themes.size)]
    }

    fun activeOn(date: LocalDate): WeekendEvent? = if (isWeekend(date)) themeForWeek(date) else null

    /** The next event weekend on or after [date]: its Saturday and theme (today's if it's already on). */
    fun next(date: LocalDate): Pair<LocalDate, WeekendEvent> {
        val saturday = when (date.dayOfWeek) {
            DayOfWeek.SATURDAY -> date
            DayOfWeek.SUNDAY -> date.minusDays(1)
            else -> date.with(TemporalAdjusters.next(DayOfWeek.SATURDAY))
        }
        return saturday to themeForWeek(saturday)
    }

    fun matches(event: WeekendEvent, typeCode: String?): Boolean =
        AircraftCatalog.lookup(typeCode)?.category?.let { it in event.categories } ?: false

    /** Extra points a catch earned from the event running when it was caught (0 if none or no match). */
    fun bonusFor(record: CatchRecord, zone: ZoneId): Int {
        val date = Instant.ofEpochMilli(record.caughtAt).atZone(zone).toLocalDate()
        val event = activeOn(date) ?: return 0
        return if (matches(event, record.typeCode)) record.tier.points else 0
    }
}
