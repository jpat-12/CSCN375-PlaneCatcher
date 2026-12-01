package com.planecatcher.core

import com.planecatcher.core.model.Tier
import com.planecatcher.core.progress.CatchRecord
import com.planecatcher.core.progress.Stats
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import java.time.LocalDate
import java.time.ZoneOffset

/** R18: stats screen numbers. */
class StatsTest {
    private val zone = ZoneOffset.UTC
    private val today = LocalDate.of(2026, 12, 1)

    private fun rec(hex: String, type: String?, tier: Tier, daysAgo: Long, hour: Int, alt: Int?, dist: Double) =
        CatchRecord(hex, type, tier, today.minusDays(daysAgo).atTime(hour, 0).toInstant(zone).toEpochMilli(), null, alt, dist)

    @Test
    fun empty_collection() {
        val s = Stats.compute(emptyList(), today, zone)
        assertEquals(0, s.totalCatches)
        assertEquals(Stats.CHART_DAYS, s.recentDays.size)
        assertNull(s.rarest)
        assertNull(s.highest)
        assertNull(s.farthest)
        assertNull(s.bestDay)
        assertNull(s.busiestHour)
    }

    @Test
    fun records_and_counts() {
        val catches = listOf(
            rec("a", "B738", Tier.COMMON, 0, 9, 30_000, 2.0),
            rec("b", "B738", Tier.COMMON, 0, 9, 12_000, 8.5),
            rec("c", "A320", Tier.EPIC, 2, 15, 38_000, 4.0),
            rec("d", "C17", Tier.EPIC, 1, 9, null, 1.0),
            rec("e", null, Tier.RARE, 20, 22, 5_000, 3.0),
        )
        val s = Stats.compute(catches, today, zone)
        assertEquals(5, s.totalCatches)
        assertEquals(3, s.distinctTypes)
        assertEquals(4, s.daysActive)
        assertEquals(today, s.recentDays.last().date)
        assertEquals(2, s.recentDays.last().count)
        assertEquals(1, s.recentDays[Stats.CHART_DAYS - 2].count)
        assertEquals(2, s.tierCounts[Tier.EPIC])
        assertEquals("c", s.rarest?.hex) // first EPIC caught
        assertEquals("B738", s.topTypes.first().typeCode)
        assertEquals(2, s.topTypes.first().count)
        assertEquals("c", s.highest?.hex)
        assertEquals("b", s.farthest?.hex)
        assertEquals(today, s.bestDay?.date)
        assertEquals(9, s.busiestHour)
    }
}

/** R21: a hint removes two wrong answers and never the right one. */
class QuizHintTest {
    @Test
    fun hint_keeps_the_correct_answer() {
        val q = com.planecatcher.core.quiz.QuizQuestion("k", "Q?", listOf("a", "b", "c", "d"), correctIndex = 2)
        repeat(50) { seed ->
            val hidden = q.hintRemovals(kotlin.random.Random(seed))
            assertEquals(com.planecatcher.core.rules.GameRules.QUIZ_HINT_REMOVES, hidden.size)
            org.junit.Assert.assertFalse(2 in hidden)
        }
    }
}
