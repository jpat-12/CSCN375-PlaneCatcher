package com.planecatcher.core.progress

import com.planecatcher.core.events.WeekendEvents
import com.planecatcher.core.rules.GameRules
import java.time.ZoneId

/** The points one catch earned, broken down so the app can show where they came from. */
data class CatchScore(
    /** R3: the tier's points. */
    val base: Int,
    /** R4: bonus for the first catch of this type, else 0. */
    val newTypeBonus: Int,
    /** R5: bonus when this catch hit a duplicate milestone, else 0. */
    val milestoneBonus: Int,
    /** R6: how many planes of this type you had caught, including this one. */
    val typeCount: Int,
    /** R13: extra points from the weekend event running when it was caught, else 0. */
    val eventBonus: Int = 0,
) {
    val total: Int get() = base + newTypeBonus + milestoneBonus + eventBonus
    val isNewType: Boolean get() = newTypeBonus > 0
}

/**
 * Scores the whole collection in catch order. Pure and deterministic: the same
 * catches always score the same, so nothing extra is stored and old catches are
 * rescored when the rules change.
 *
 * Planes with no known type code earn their tier points only (no type bonuses).
 */
object Scoring {

    /** Type key used for duplicate counting: the upper-cased ICAO type code. */
    fun typeKey(typeCode: String?): String? = typeCode?.trim()?.uppercase()?.takeIf { it.isNotEmpty() }

    /** Scores every catch, keyed by plane hex. */
    fun score(catches: List<CatchRecord>, zone: ZoneId = ZoneId.systemDefault()): Map<String, CatchScore> {
        val counts = mutableMapOf<String, Int>()
        val out = LinkedHashMap<String, CatchScore>()
        for (c in catches.sortedWith(compareBy<CatchRecord> { it.caughtAt }.thenBy { it.hex })) {
            out[c.hex] = next(c, counts, zone)
        }
        return out
    }

    /** Scores one new catch given how many of its type were caught before it. */
    fun scoreNext(record: CatchRecord, previousOfType: Int, zone: ZoneId = ZoneId.systemDefault()): CatchScore {
        val key = typeKey(record.typeCode)
        val counts = if (key != null) mutableMapOf(key to previousOfType) else mutableMapOf()
        return next(record, counts, zone)
    }

    private fun next(c: CatchRecord, counts: MutableMap<String, Int>, zone: ZoneId): CatchScore {
        val event = WeekendEvents.bonusFor(c, zone)
        val key = typeKey(c.typeCode)
            ?: return CatchScore(c.tier.points, 0, 0, 0, event)
        val n = (counts[key] ?: 0) + 1
        counts[key] = n
        return CatchScore(
            base = c.tier.points,
            newTypeBonus = if (n == 1) GameRules.NEW_TYPE_BONUS else 0,
            milestoneBonus = GameRules.DUPLICATE_MILESTONES[n] ?: 0,
            typeCount = n,
            eventBonus = event,
        )
    }

    /** R6: catches per type code. */
    fun typeCounts(catches: List<CatchRecord>): Map<String, Int> =
        catches.mapNotNull { typeKey(it.typeCode) }.groupingBy { it }.eachCount()

    /** R5: the next milestone above [count], as (catches needed in total, bonus), or null past the last. */
    fun nextMilestone(count: Int): Pair<Int, Int>? =
        GameRules.DUPLICATE_MILESTONES.entries.sortedBy { it.key }.firstOrNull { it.key > count }?.toPair()
}
