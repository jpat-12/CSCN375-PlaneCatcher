package com.planecatcher.core.progress

import com.planecatcher.core.model.Tier
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId

/** R18: a day on the catches-per-day chart. */
data class DayCount(val date: LocalDate, val count: Int)

/** R18: how many of one aircraft type have been caught. */
data class TypeCount(val typeCode: String, val count: Int)

/** R18: everything on the stats screen, derived from the collection like the rest of progress. */
data class CatchStats(
    val totalCatches: Int,
    val distinctTypes: Int,
    val daysActive: Int,
    /** The last [Stats.CHART_DAYS] days, oldest first, including days with no catches. */
    val recentDays: List<DayCount>,
    val tierCounts: Map<Tier, Int>,
    /** Highest tier caught; the first one caught wins a tie. */
    val rarest: CatchRecord?,
    val topTypes: List<TypeCount>,
    val highest: CatchRecord?,
    val farthest: CatchRecord?,
    val bestDay: DayCount?,
    /** Hour of day (0-23) with the most catches, or null with no catches. */
    val busiestHour: Int?,
)

object Stats {
    const val CHART_DAYS = 14
    const val TOP_TYPES = 5

    fun compute(catches: List<CatchRecord>, today: LocalDate, zone: ZoneId): CatchStats {
        val byDay = catches.groupingBy { Progress.dateOf(it.caughtAt, zone) }.eachCount()
        val recent = (CHART_DAYS - 1 downTo 0).map { back ->
            val d = today.minusDays(back.toLong())
            DayCount(d, byDay[d] ?: 0)
        }
        val ordered = catches.sortedBy { it.caughtAt }
        return CatchStats(
            totalCatches = catches.size,
            distinctTypes = catches.mapNotNull { it.typeCode }.toSet().size,
            daysActive = byDay.size,
            recentDays = recent,
            tierCounts = Tier.entries.associateWith { t -> catches.count { it.tier == t } },
            rarest = ordered.maxByOrNull { it.tier.ordinal }?.let { top -> ordered.first { it.tier == top.tier } },
            topTypes = catches.mapNotNull { it.typeCode }
                .groupingBy { it }.eachCount()
                .entries.sortedWith(compareByDescending<Map.Entry<String, Int>> { it.value }.thenBy { it.key })
                .take(TOP_TYPES)
                .map { TypeCount(it.key, it.value) },
            highest = catches.filter { it.altitudeFt != null }.maxByOrNull { it.altitudeFt!! },
            farthest = catches.maxByOrNull { it.distanceMiles }?.takeIf { it.distanceMiles > 0.0 },
            bestDay = byDay.entries
                .sortedWith(compareByDescending<Map.Entry<LocalDate, Int>> { it.value }.thenByDescending { it.key })
                .firstOrNull()?.let { DayCount(it.key, it.value) },
            busiestHour = catches
                .groupingBy { Instant.ofEpochMilli(it.caughtAt).atZone(zone).hour }.eachCount()
                .entries.sortedWith(compareByDescending<Map.Entry<Int, Int>> { it.value }.thenBy { it.key })
                .firstOrNull()?.key,
        )
    }
}
