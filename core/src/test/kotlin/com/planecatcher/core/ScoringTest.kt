package com.planecatcher.core

import com.planecatcher.core.model.Tier
import com.planecatcher.core.progress.CatchRecord
import com.planecatcher.core.progress.Progress
import com.planecatcher.core.progress.Scoring
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate
import java.time.ZoneOffset

/** R3, R4, R5, R6, R8. */
class ScoringTest {
    private fun rec(hex: String, type: String?, at: Long, tier: Tier = Tier.COMMON) = CatchRecord(hex, type, tier, at)

    @Test
    fun first_catch_of_a_type_earns_new_type_bonus() {
        val scores = Scoring.score(listOf(rec("a", "B738", 1), rec("b", "B738", 2), rec("c", "a320", 3)))
        assertEquals(35, scores.getValue("a").total)
        assertTrue(scores.getValue("a").isNewType)
        assertEquals(10, scores.getValue("b").total)
        assertFalse(scores.getValue("b").isNewType)
        assertEquals(2, scores.getValue("b").typeCount)
        assertEquals(35, scores.getValue("c").total)
    }

    @Test
    fun scoring_follows_catch_time_not_list_order() {
        val scores = Scoring.score(listOf(rec("late", "B738", 20), rec("early", "B738", 10)))
        assertTrue(scores.getValue("early").isNewType)
        assertFalse(scores.getValue("late").isNewType)
    }

    @Test
    fun tenth_of_a_type_earns_milestone() {
        val catches = (1..10).map { rec("h$it", "B738", it.toLong()) }
        val scores = Scoring.score(catches)
        assertEquals(0, scores.getValue("h9").milestoneBonus)
        assertEquals(100, scores.getValue("h10").milestoneBonus)
        assertEquals(10, scores.getValue("h10").typeCount)
        assertEquals(100, Scoring.scoreNext(rec("x", "b738", 99), previousOfType = 9).milestoneBonus)
    }

    @Test
    fun unknown_type_gets_tier_points_only() {
        val s = Scoring.score(listOf(rec("a", null, 1, Tier.EPIC), rec("b", " ", 2))).values.toList()
        assertEquals(listOf(75, 10), s.map { it.total })
    }

    @Test
    fun next_milestone() {
        assertEquals(10 to 100, Scoring.nextMilestone(3))
        assertEquals(25 to 250, Scoring.nextMilestone(10))
        assertNull(Scoring.nextMilestone(100))
    }

    @Test
    fun spending_lowers_available_points_but_not_level() {
        val today = LocalDate.of(2026, 11, 30)
        val at = today.atTime(12, 0).toInstant(ZoneOffset.UTC).toEpochMilli()
        val catches = (1..12).map { rec("h$it", "B738", at + it) }
        val free = Progress.summarize(catches, today, ZoneOffset.UTC)
        val spent = Progress.summarize(catches, today, ZoneOffset.UTC, spentPoints = 100)
        assertEquals(free.totalPoints, spent.totalPoints)
        assertEquals(free.level, spent.level)
        assertEquals(free.totalPoints - 100, spent.availablePoints)
        assertEquals(12, spent.typeCounts["B738"])
    }
}
