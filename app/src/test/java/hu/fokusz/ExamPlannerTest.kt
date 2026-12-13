package hu.fokusz

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import java.time.LocalDate

class ExamPlannerTest {
    private val today = LocalDate.of(2026, 12, 14)

    @Test fun recognisesHungarianExamWords() {
        assertEquals(120, ExamPlanner.totalMinutes("Matek dolgozat"))
        assertEquals(180, ExamPlanner.totalMinutes("Töri témazáró"))
        assertEquals(120, ExamPlanner.totalMinutes("Fizika beadandó leadása"))
        assertEquals(60, ExamPlanner.totalMinutes("Német szódolgozat"))
        assertEquals(120, ExamPlanner.totalMinutes("Kémia ZH"))
        assertNull(ExamPlanner.totalMinutes("Edzés"))
        assertNull(ExamPlanner.totalMinutes("Fogorvos"))
    }

    @Test fun spreadsWorkOverRemainingDays() {
        val plan = ExamPlanner.plan(listOf("Matek dolgozat" to today.plusDays(4)), today)
        assertEquals(1, plan.size)
        assertEquals(30, plan[0].dailyMinutes) // 120 perc / 4 nap
    }

    @Test fun clampsToSensibleRange() {
        val tomorrow = ExamPlanner.plan(listOf("Témazáró" to today.plusDays(1)), today)
        assertEquals(90, tomorrow[0].dailyMinutes)
        val far = ExamPlanner.plan(listOf("Felelés" to today.plusDays(14)), today)
        assertEquals(15, far[0].dailyMinutes)
        val sameDay = ExamPlanner.plan(listOf("Dolgozat" to today), today)
        assertEquals(15, sameDay[0].dailyMinutes)
    }

    @Test fun ignoresPastAndFarEvents() {
        val plan = ExamPlanner.plan(listOf("Dolgozat" to today.minusDays(1), "Dolgozat" to today.plusDays(30)), today)
        assertEquals(0, plan.size)
    }
}
