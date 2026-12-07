package io.github.yukinoshelly.buptlife.core.model

import java.math.BigDecimal
import java.math.RoundingMode
import java.time.Duration
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.LocalTime

sealed interface AgendaEntry {
    val startTime: LocalTime

    data class ClassItem(
        val course: Course,
        val meeting: Meeting,
        override val startTime: LocalTime,
        val endTime: LocalTime,
        val inProgress: Boolean,
    ) : AgendaEntry

    data class ExamItem(
        val exam: Exam,
        override val startTime: LocalTime,
        val endTime: LocalTime?,
    ) : AgendaEntry

    data class EventItem(
        val todo: TodoItem,
        override val startTime: LocalTime,
        val endTime: LocalTime,
    ) : AgendaEntry

    data class DeadlineItem(
        val activity: Activity,
        override val startTime: LocalTime,
    ) : AgendaEntry

    data class FreeGapItem(
        override val startTime: LocalTime,
        val endTime: LocalTime,
        val durationMinutes: Long,
    ) : AgendaEntry
}

data class ScheduleConflict(
    val firstTitle: String,
    val secondTitle: String,
    val overlapStart: LocalTime,
)

sealed interface NextClassState {
    data class InProgress(
        val course: Course,
        val meeting: Meeting,
        val minutesRemaining: Long,
        val progress: Float,
    ) : NextClassState

    data class Upcoming(
        val course: Course,
        val meeting: Meeting,
        val minutesUntilStart: Long,
    ) : NextClassState

    data class FinishedForToday(
        val tomorrowFirst: Pair<Course, Meeting>?,
    ) : NextClassState

    data object NoTimetable : NextClassState
}

data class TodayAgenda(
    val date: LocalDate,
    val week: Int,
    val goingNow: GoingSite?,
    val nextClass: NextClassState,
    val urgentActivities: List<Activity>,
    val timeline: List<AgendaEntry>,
    val conflicts: List<ScheduleConflict>,
    val upcomingExams: List<Exam>,
)

data class GpaSummary(
    val totalCredits: BigDecimal,
    val weightedAverage: BigDecimal,
    val weightedGpa: BigDecimal,
    val countedCourses: Int,
)

object AgendaBuilder {
    private val WINDOW_START: LocalTime = LocalTime.of(7, 30)
    private val WINDOW_END: LocalTime = LocalTime.of(22, 0)
    private const val MIN_GAP_MINUTES = 60L

    private data class TimedSlot(val start: LocalTime, val end: LocalTime, val title: String)

    fun build(
        now: LocalDateTime,
        term: Term,
        courses: List<CourseWithMeetings>,
        exams: List<Exam>,
        todos: List<TodoItem>,
        activities: List<Activity>,
        goingSites: List<GoingSite>,
    ): TodayAgenda {
        val today = now.toLocalDate()
        val currentTime = now.toLocalTime()
        val week = term.currentWeek
        val activeCourses = courses.filter { !it.course.hidden }

        val todayClasses = activeCourses.flatMap { cwm ->
            cwm.meetings
                .filter { it.dayOfWeek == today.dayOfWeek && week in it.weeks }
                .map { cwm.course to it }
        }.sortedBy { it.second.startTime }

        val nextClass = computeNextClass(today, currentTime, week, activeCourses, todayClasses)

        val entries = mutableListOf<AgendaEntry>()
        val occupied = mutableListOf<TimedSlot>()

        todayClasses.forEach { (course, meeting) ->
            val inProgress = !currentTime.isBefore(meeting.startTime) && currentTime.isBefore(meeting.endTime)
            entries += AgendaEntry.ClassItem(course, meeting, meeting.startTime, meeting.endTime, inProgress)
            occupied += TimedSlot(meeting.startTime, meeting.endTime, course.name)
        }

        exams.filter { it.date == today && it.start != null }.forEach { exam ->
            val start = exam.start!!
            entries += AgendaEntry.ExamItem(exam, start, exam.end)
            if (exam.end != null && exam.end.isAfter(start)) {
                occupied += TimedSlot(start, exam.end, "${exam.courseName}（考试）")
            }
        }

        todos.filter { !it.done && it.date == today && it.kind == TodoKind.EVENT && it.startTime != null && it.endTime != null }
            .forEach { todo ->
                val s = todo.startTime!!
                val e = todo.endTime!!
                if (e.isAfter(s)) {
                    entries += AgendaEntry.EventItem(todo, s, e)
                    occupied += TimedSlot(s, e, todo.title)
                }
            }

        activities.filter {
            it.status == SubmitStatus.NOT_SUBMITTED &&
                it.dueTime?.toLocalDate() == today
        }.forEach { act ->
            entries += AgendaEntry.DeadlineItem(act, act.dueTime!!.toLocalTime())
        }

        val conflicts = detectConflicts(occupied)
        val gaps = findFreeGaps(occupied)
        entries += gaps

        val urgent = activities
            .filter { it.bucket(now) == DeadlineBucket.URGENT_24H || it.bucket(now) == DeadlineBucket.OVERDUE_LATE_ALLOWED }
            .sortedBy { it.dueTime }

        val upcomingExams = exams
            .filter { it.date != null && !it.date.isBefore(today) && !it.date.isAfter(today.plusDays(14)) }
            .sortedBy { it.date }

        return TodayAgenda(
            date = today,
            week = week,
            goingNow = goingSites.firstOrNull(),
            nextClass = nextClass,
            urgentActivities = urgent,
            timeline = entries.sortedBy { it.startTime },
            conflicts = conflicts,
            upcomingExams = upcomingExams,
        )
    }

    private fun computeNextClass(
        today: LocalDate,
        now: LocalTime,
        week: Int,
        allCourses: List<CourseWithMeetings>,
        todayClasses: List<Pair<Course, Meeting>>,
    ): NextClassState {
        if (allCourses.isEmpty()) return NextClassState.NoTimetable
        val ongoing = todayClasses.firstOrNull { (_, m) -> !now.isBefore(m.startTime) && now.isBefore(m.endTime) }
        if (ongoing != null) {
            val total = Duration.between(ongoing.second.startTime, ongoing.second.endTime).toMinutes().coerceAtLeast(1)
            val elapsed = Duration.between(ongoing.second.startTime, now).toMinutes().coerceIn(0, total)
            return NextClassState.InProgress(
                course = ongoing.first,
                meeting = ongoing.second,
                minutesRemaining = (total - elapsed).coerceAtLeast(1),
                progress = elapsed.toFloat() / total.toFloat(),
            )
        }
        val next = todayClasses.firstOrNull { (_, m) -> m.startTime.isAfter(now) }
        if (next != null) {
            return NextClassState.Upcoming(
                course = next.first,
                meeting = next.second,
                minutesUntilStart = Duration.between(now, next.second.startTime).toMinutes().coerceAtLeast(1),
            )
        }
        val tomorrow = today.plusDays(1)
        val tomorrowWeek = if (tomorrow.dayOfWeek == java.time.DayOfWeek.MONDAY) week + 1 else week
        val tomorrowFirst = allCourses.flatMap { cwm ->
            cwm.meetings
                .filter { it.dayOfWeek == tomorrow.dayOfWeek && tomorrowWeek in it.weeks }
                .map { cwm.course to it }
        }.minByOrNull { it.second.startTime }
        return NextClassState.FinishedForToday(tomorrowFirst)
    }

    private fun detectConflicts(slots: List<TimedSlot>): List<ScheduleConflict> {
        val sorted = slots.sortedBy { it.start }
        val result = mutableListOf<ScheduleConflict>()
        for (i in sorted.indices) {
            for (j in i + 1 until sorted.size) {
                val a = sorted[i]
                val b = sorted[j]
                if (!b.start.isBefore(a.end)) break
                if (a.start.isBefore(b.end) && b.start.isBefore(a.end)) {
                    result += ScheduleConflict(a.title, b.title, maxOf(a.start, b.start))
                }
            }
        }
        return result
    }

    private fun findFreeGaps(slots: List<TimedSlot>): List<AgendaEntry.FreeGapItem> {
        val sorted = slots.filter { it.end.isAfter(it.start) }.sortedBy { it.start }
        val gaps = mutableListOf<AgendaEntry.FreeGapItem>()
        var cursor = WINDOW_START
        for (slot in sorted) {
            if (!cursor.isBefore(WINDOW_END) || !slot.start.isBefore(WINDOW_END)) break
            if (!slot.end.isAfter(cursor)) continue
            if (slot.start.isAfter(cursor)) {
                val mins = Duration.between(cursor, slot.start).toMinutes()
                if (mins >= MIN_GAP_MINUTES) {
                    gaps += AgendaEntry.FreeGapItem(cursor, slot.start, mins)
                }
            }
            if (slot.end.isAfter(cursor)) cursor = slot.end
        }
        if (WINDOW_END.isAfter(cursor)) {
            val mins = Duration.between(cursor, WINDOW_END).toMinutes()
            if (mins >= MIN_GAP_MINUTES) {
                gaps += AgendaEntry.FreeGapItem(cursor, WINDOW_END, mins)
            }
        }
        return gaps
    }

    fun intersectFreeClassrooms(
        slots: List<ClassroomSlot>,
        gapStart: LocalTime,
        gapEnd: LocalTime,
    ): List<String> {
        val overlapping = slots.filter { it.startTime.isBefore(gapEnd) && gapStart.isBefore(it.endTime) }
        if (overlapping.isEmpty()) return emptyList()
        return overlapping
            .map { it.classrooms.toSet() }
            .reduce { acc, set -> acc intersect set }
            .sorted()
    }

    fun computeWeightedGpa(selectedGrades: List<Grade>): GpaSummary {
        var totalCredits = BigDecimal.ZERO
        var scoreSum = BigDecimal.ZERO
        var gpaSum = BigDecimal.ZERO
        var gpaCredits = BigDecimal.ZERO
        var count = 0
        for (grade in selectedGrades) {
            val score = grade.numericScore ?: continue
            totalCredits = totalCredits.add(grade.credit)
            scoreSum = scoreSum.add(grade.credit.multiply(score))
            if (grade.gpa != null) {
                gpaCredits = gpaCredits.add(grade.credit)
                gpaSum = gpaSum.add(grade.credit.multiply(grade.gpa))
            }
            count++
        }
        val avg = if (totalCredits > BigDecimal.ZERO) {
            scoreSum.divide(totalCredits, 2, RoundingMode.HALF_UP)
        } else {
            BigDecimal.ZERO
        }
        val gpa = if (gpaCredits > BigDecimal.ZERO) {
            gpaSum.divide(gpaCredits, 3, RoundingMode.HALF_UP)
        } else {
            BigDecimal.ZERO
        }
        return GpaSummary(totalCredits, avg, gpa, count)
    }
}
