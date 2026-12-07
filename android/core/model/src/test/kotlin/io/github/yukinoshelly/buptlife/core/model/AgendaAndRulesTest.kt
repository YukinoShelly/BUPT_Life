package io.github.yukinoshelly.buptlife.core.model

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.math.BigDecimal
import java.time.LocalDate
import java.time.LocalTime
import java.time.YearMonth

class AgendaAndRulesTest {
    @Test
    fun buildAgendaIncludesGoingSiteAndFreeGapsWithoutFalseConflicts() {
        val agenda = AgendaBuilder.build(
            now = MockCampusSeed.referenceNow,
            term = MockCampusSeed.term,
            courses = MockCampusSeed.courses,
            exams = MockCampusSeed.exams,
            todos = MockCampusSeed.todos,
            activities = MockCampusSeed.activities,
            goingSites = MockCampusSeed.goingSites,
        )
        assertEquals("计算机网络", agenda.goingNow?.courseName)
        assertTrue(agenda.nextClass is NextClassState.InProgress)
        assertTrue(agenda.conflicts.isEmpty())
        val gaps = agenda.timeline.filterIsInstance<AgendaEntry.FreeGapItem>()
        assertTrue("Expected at least one >=60m daytime free gap", gaps.isNotEmpty())
        assertTrue(gaps.all { it.durationMinutes >= 60L })
    }

    @Test
    fun freeClassroomIntersectionFindsRoomsFreeAcrossContinuousSlots() {
        val rooms = AgendaBuilder.intersectFreeClassrooms(
            slots = MockCampusSeed.classroomsByCampus[CampusId.XITUCHENG]!!,
            gapStart = LocalTime.of(11, 30),
            gapEnd = LocalTime.of(16, 0),
        )
        assertEquals(listOf("教3-102", "教3-305"), rooms)
    }

    @Test
    fun weightedGpaCalculatorUsesExactBigDecimalMath() {
        val summary = AgendaBuilder.computeWeightedGpa(MockCampusSeed.grades)
        assertEquals(5, summary.countedCourses)
        assertEquals(BigDecimal("14.5"), summary.totalCredits)
        assertTrue(summary.weightedAverage > BigDecimal("90"))
        assertTrue(summary.weightedGpa > BigDecimal("3.7"))
    }

    @Test
    fun activityBucketSeparatesUrgentAndBlockedExpired() {
        val now = MockCampusSeed.referenceNow
        val urgent = MockCampusSeed.activities.filter { it.bucket(now) == DeadlineBucket.URGENT_24H }
        val blocked = MockCampusSeed.activities.filter { it.bucket(now) == DeadlineBucket.OVERDUE_BLOCKED }
        assertEquals(2, urgent.size)
        assertEquals(1, blocked.size)
        assertFalse(blocked.first().canSubmitInApp(now).first)
    }

    @Test
    fun crossMonthClampingHandlesFebruary() {
        assertEquals(LocalDate.of(2027, 2, 28), clampOccurrence(YearMonth.of(2027, 2), 31))
        assertEquals(LocalDate.of(2028, 2, 29), clampOccurrence(YearMonth.of(2028, 2), 31))
    }
}
