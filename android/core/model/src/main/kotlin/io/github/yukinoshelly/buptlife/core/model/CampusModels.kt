package io.github.yukinoshelly.buptlife.core.model

import java.math.BigDecimal
import java.time.DayOfWeek
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.LocalTime
import java.time.YearMonth

enum class ThemeMode { SYSTEM, LIGHT, DARK }
enum class ConnectionMode { DIRECT, GATEWAY }
enum class Source { JWGL, UCLOUD, LOCAL, IMPORT }
enum class CampusAccountKind { JWGL, UCLOUD }
enum class AccountStatus { CONNECTED, EXPIRED, LOGGED_OUT }
enum class CampusId(val code: String, val displayName: String) {
    XITUCHENG("01", "西土城校区"),
    SHAHE("04", "沙河校区"),
}

data class Term(
    val id: String,
    val name: String,
    val startDate: LocalDate,
    val totalWeeks: Int,
    val currentWeek: Int,
    val suggestedStartDate: LocalDate? = null,
)

data class SectionTime(
    val section: Int,
    val start: LocalTime,
    val end: LocalTime,
)

data class Course(
    val id: String,
    val name: String,
    val teacher: String,
    val source: Source,
    val colorIndex: Int? = null,
    val hidden: Boolean = false,
)

data class Meeting(
    val id: String,
    val courseId: String,
    val dayOfWeek: DayOfWeek,
    val startSection: Int,
    val endSection: Int,
    val startTime: LocalTime,
    val endTime: LocalTime,
    val weeks: Set<Int>,
    val location: String,
)

data class CourseWithMeetings(
    val course: Course,
    val meetings: List<Meeting>,
)

data class GoingSite(
    val siteId: String,
    val courseName: String,
    val teachers: String,
    val startTime: LocalTime,
    val endTime: LocalTime,
)

data class Exam(
    val id: String,
    val courseName: String,
    val date: LocalDate?,
    val start: LocalTime?,
    val end: LocalTime?,
    val location: String,
    val seat: String,
    val type: String,
    val remindMinutesBefore: Int = 60,
)

data class Grade(
    val id: String,
    val termId: String,
    val courseCode: String,
    val courseName: String,
    val credit: BigDecimal,
    val score: String,
    val numericScore: BigDecimal?,
    val gpa: BigDecimal?,
    val courseType: String,
)

data class ClassroomSlot(
    val nodeName: String,
    val startTime: LocalTime,
    val endTime: LocalTime,
    val classrooms: List<String>,
)

enum class ActivityType(val label: String) {
    HOMEWORK("作业"),
    QUIZ("测验"),
    SURVEY("问卷"),
    OTHER("活动"),
}

enum class SubmitStatus(val label: String) {
    NOT_SUBMITTED("未提交"),
    SUBMITTED("已提交"),
    GRADED("已批改"),
    UNKNOWN("待确认"),
}

enum class DeadlineBucket {
    URGENT_24H,
    OVERDUE_LATE_ALLOWED,
    THIS_WEEK,
    LATER,
    OVERDUE_BLOCKED,
    COMPLETED,
}

data class ActivityAttachment(
    val id: String,
    val name: String,
    val ext: String,
    val sizeLabel: String,
    val previewUrl: String,
    val downloadUrl: String = "",
) {
    val bestDownloadUrl: String get() = downloadUrl.ifBlank { previewUrl }
    val bestPreviewUrl: String get() = previewUrl.ifBlank { downloadUrl }
}

data class UcloudCourse(
    val siteId: String,
    val name: String,
    val teachers: String,
)

data class Activity(
    val id: String,
    val siteId: String,
    val courseName: String,
    val teachers: String,
    val chapterName: String,
    val title: String,
    val type: ActivityType,
    val beginTime: LocalDateTime?,
    val dueTime: LocalDateTime?,
    val status: SubmitStatus,
    val lateAllowed: Boolean,
    val isGroupWork: Boolean = false,
    val assignmentType: Int = 0,
    val groupId: String = "",
    val commitId: String = "",
    val content: String,
    val totalNum: Int = 0,
    val submittedNum: Int = 0,
    val submitTime: LocalDateTime? = null,
    val score: String? = null,
    val comment: String? = null,
    val attachments: List<ActivityAttachment> = emptyList(),
    val rawFields: Map<String, String> = emptyMap(),
) {
    fun canSubmitInApp(now: LocalDateTime): Pair<Boolean, String?> {
        if (type != ActivityType.HOMEWORK) return false to "测验与问卷请在教学云网页端完成"
        if (status == SubmitStatus.SUBMITTED || status == SubmitStatus.GRADED) return false to "该作业已提交"
        if (beginTime != null && now.isBefore(beginTime)) return false to "尚未到开始提交时间"
        if (dueTime != null && !now.isBefore(dueTime) && !lateAllowed) return false to "已截止且教师不允许补交"
        return true to null
    }

    fun bucket(now: LocalDateTime): DeadlineBucket {
        if (status == SubmitStatus.SUBMITTED || status == SubmitStatus.GRADED) return DeadlineBucket.COMPLETED
        val due = dueTime ?: return DeadlineBucket.LATER
        if (due.isBefore(now)) {
            return if (lateAllowed) DeadlineBucket.OVERDUE_LATE_ALLOWED else DeadlineBucket.OVERDUE_BLOCKED
        }
        if (!due.isAfter(now.plusHours(24))) return DeadlineBucket.URGENT_24H
        if (!due.isAfter(now.plusDays(7))) return DeadlineBucket.THIS_WEEK
        return DeadlineBucket.LATER
    }
}

enum class SubmissionStage {
    DRAFT,
    CONFIRMING,
    UPLOADING,
    SUBMITTING,
    SUCCEEDED,
    FAILED,
    UNKNOWN,
}

data class DraftAttachment(
    val localId: String,
    val displayName: String,
    val sourceLabel: String,
    val sizeBytes: Long,
    val uploadedResourceId: String? = null,
)

enum class TodoKind { EVENT, TASK }
enum class TodoOrigin { USER, EXAM, STUDY_PLAN, SPORT_PLAN }

data class TodoItem(
    val id: String,
    val title: String,
    val note: String = "",
    val kind: TodoKind,
    val date: LocalDate,
    val startTime: LocalTime? = null,
    val endTime: LocalTime? = null,
    val dueTime: LocalDateTime? = null,
    val done: Boolean = false,
    val origin: TodoOrigin = TodoOrigin.USER,
)

enum class EntryType { EXPENSE, INCOME }

data class LedgerEntry(
    val id: Long,
    val type: EntryType,
    val category: String,
    val amountCents: Long,
    val date: LocalDate,
    val note: String,
)

data class RecurringExpense(
    val id: String,
    val name: String,
    val amountCents: Long,
    val dayOfMonth: Int,
    val category: String,
    val remind: Boolean,
)

data class SportRecord(
    val id: String,
    val type: String,
    val date: LocalDate,
    val minutes: Int,
    val distanceMeters: Int?,
    val note: String,
)

data class SportGoal(
    val weeklyMinutes: Int,
    val weeklySessions: Int,
)

data class AccountSummary(
    val kind: CampusAccountKind,
    val status: AccountStatus,
    val studentIdMasked: String,
    val realName: String,
    val roleSummary: String,
    val lastSyncLabel: String,
    val quotaLabel: String? = null,
)

data class SyncLogEntry(
    val id: String,
    val sourceLabel: String,
    val timeLabel: String,
    val success: Boolean,
    val summary: String,
)

data class AppSettings(
    val themeMode: ThemeMode = ThemeMode.SYSTEM,
    val dynamicColor: Boolean = false,
    val showWeekend: Boolean = true,
    val showGhostCourses: Boolean = false,
    val connectionMode: ConnectionMode = ConnectionMode.DIRECT,
    val gatewayUrl: String = "",
    val ocrEnabled: Boolean = false,
    val ocrTokenConfigured: Boolean = false,
    val gradeNotifyShowScore: Boolean = false,
)

fun clampOccurrence(month: YearMonth, dayOfMonth: Int): LocalDate =
    month.atDay(dayOfMonth.coerceIn(1, month.lengthOfMonth()))

fun formatCents(cents: Long): String {
    val abs = kotlin.math.abs(cents)
    val yuan = abs / 100
    val fen = abs % 100
    val sign = if (cents < 0) "-" else ""
    return "$sign¥$yuan.${fen.toString().padStart(2, '0')}"
}

/**
 * Official BUPT 14-section daily bell schedule (matching v1.3.3) and clean empty-term helper.
 */
object BuptBellSchedule {
    val sections: List<SectionTime> = listOf(
        SectionTime(1, LocalTime.of(8, 0), LocalTime.of(8, 45)),
        SectionTime(2, LocalTime.of(8, 50), LocalTime.of(9, 35)),
        SectionTime(3, LocalTime.of(9, 50), LocalTime.of(10, 35)),
        SectionTime(4, LocalTime.of(10, 40), LocalTime.of(11, 25)),
        SectionTime(5, LocalTime.of(11, 30), LocalTime.of(12, 15)),
        SectionTime(6, LocalTime.of(13, 0), LocalTime.of(13, 45)),
        SectionTime(7, LocalTime.of(13, 50), LocalTime.of(14, 35)),
        SectionTime(8, LocalTime.of(14, 45), LocalTime.of(15, 30)),
        SectionTime(9, LocalTime.of(15, 40), LocalTime.of(16, 25)),
        SectionTime(10, LocalTime.of(16, 35), LocalTime.of(17, 20)),
        SectionTime(11, LocalTime.of(17, 25), LocalTime.of(18, 10)),
        SectionTime(12, LocalTime.of(18, 30), LocalTime.of(19, 15)),
        SectionTime(13, LocalTime.of(19, 20), LocalTime.of(20, 5)),
        SectionTime(14, LocalTime.of(20, 10), LocalTime.of(20, 55)),
    )

    fun inferSectionRange(start: LocalTime, end: LocalTime): Pair<Int, Int> {
        val startSec = sections.minByOrNull { kotlin.math.abs(java.time.Duration.between(it.start, start).toMinutes()) }?.section ?: 1
        val endSec = sections.minByOrNull { kotlin.math.abs(java.time.Duration.between(it.end, end).toMinutes()) }?.section ?: startSec
        return startSec to endSec.coerceAtLeast(startSec)
    }

    fun defaultTerm(today: LocalDate): Term {
        val monday = today.with(java.time.temporal.TemporalAdjusters.previousOrSame(DayOfWeek.MONDAY))
        val academicYear = if (today.monthValue >= 8) {
            "${today.year}-${today.year + 1}-1"
        } else {
            "${today.year - 1}-${today.year}-2"
        }
        return Term(
            id = academicYear,
            name = "北京邮电大学 · $academicYear",
            startDate = monday,
            totalWeeks = 18,
            currentWeek = 1,
            suggestedStartDate = null,
        )
    }

    fun maskStudentId(raw: String): String {
        val trimmed = raw.trim()
        if (trimmed.length <= 4) return trimmed
        return trimmed.take(4) + "****" + trimmed.takeLast(2)
    }
}
