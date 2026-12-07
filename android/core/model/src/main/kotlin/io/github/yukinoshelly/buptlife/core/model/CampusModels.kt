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
)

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
        if (isGroupWork) return false to "小组作业请在教学云网页端提交"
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
    val showGhostCourses: Boolean = true,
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
