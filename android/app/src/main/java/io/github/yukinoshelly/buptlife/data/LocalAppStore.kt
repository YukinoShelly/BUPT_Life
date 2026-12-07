package io.github.yukinoshelly.buptlife.data

import android.content.Context
import io.github.yukinoshelly.buptlife.core.model.Activity
import io.github.yukinoshelly.buptlife.core.model.ActivityAttachment
import io.github.yukinoshelly.buptlife.core.model.ActivityType
import io.github.yukinoshelly.buptlife.core.model.AppSettings
import io.github.yukinoshelly.buptlife.core.model.BuptBellSchedule
import io.github.yukinoshelly.buptlife.core.model.CampusId
import io.github.yukinoshelly.buptlife.core.model.ClassroomSlot
import io.github.yukinoshelly.buptlife.core.model.ConnectionMode
import io.github.yukinoshelly.buptlife.core.model.Course
import io.github.yukinoshelly.buptlife.core.model.CourseWithMeetings
import io.github.yukinoshelly.buptlife.core.model.EntryType
import io.github.yukinoshelly.buptlife.core.model.Exam
import io.github.yukinoshelly.buptlife.core.model.GoingSite
import io.github.yukinoshelly.buptlife.core.model.Grade
import io.github.yukinoshelly.buptlife.core.model.LedgerEntry
import io.github.yukinoshelly.buptlife.core.model.Meeting
import io.github.yukinoshelly.buptlife.core.model.RecurringExpense
import io.github.yukinoshelly.buptlife.core.model.Source
import io.github.yukinoshelly.buptlife.core.model.SportGoal
import io.github.yukinoshelly.buptlife.core.model.SportRecord
import io.github.yukinoshelly.buptlife.core.model.SubmitStatus
import io.github.yukinoshelly.buptlife.core.model.SyncLogEntry
import io.github.yukinoshelly.buptlife.core.model.Term
import io.github.yukinoshelly.buptlife.core.model.ThemeMode
import io.github.yukinoshelly.buptlife.core.model.TodoItem
import io.github.yukinoshelly.buptlife.core.model.TodoKind
import io.github.yukinoshelly.buptlife.core.model.TodoOrigin
import io.github.yukinoshelly.buptlife.core.model.UcloudCourse
import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import java.io.File
import java.math.BigDecimal
import java.time.DayOfWeek
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.LocalTime
import java.time.ZoneId

data class PersistedAppData(
    val term: Term,
    val courses: List<CourseWithMeetings> = emptyList(),
    val goingSites: List<GoingSite> = emptyList(),
    val ucloudCourses: List<UcloudCourse> = emptyList(),
    val activities: List<Activity> = emptyList(),
    val exams: List<Exam> = emptyList(),
    val grades: List<Grade> = emptyList(),
    val classrooms: Map<CampusId, List<ClassroomSlot>> = emptyMap(),
    val todos: List<TodoItem> = emptyList(),
    val ledgerEntries: List<LedgerEntry> = emptyList(),
    val monthlyBudgetCents: Long = 0L,
    val recurringExpenses: List<RecurringExpense> = emptyList(),
    val sportRecords: List<SportRecord> = emptyList(),
    val sportGoal: SportGoal = SportGoal(weeklyMinutes = 150, weeklySessions = 3),
    val syncLogs: List<SyncLogEntry> = emptyList(),
    val settings: AppSettings = AppSettings(),
    val jwglLastSyncLabel: String = "未同步",
    val ucloudLastSyncLabel: String = "未同步",
)

@Serializable
private data class TermDto(
    val id: String,
    val name: String,
    val startDate: String,
    val totalWeeks: Int,
    val currentWeek: Int,
    val suggestedStartDate: String? = null,
)

@Serializable
private data class CourseDto(
    val id: String,
    val name: String,
    val teacher: String,
    val source: String,
    val colorIndex: Int? = null,
    val hidden: Boolean = false,
)

@Serializable
private data class MeetingDto(
    val id: String,
    val courseId: String,
    val dayOfWeek: Int,
    val startSection: Int,
    val endSection: Int,
    val startTime: String,
    val endTime: String,
    val weeks: List<Int>,
    val location: String,
)

@Serializable
private data class CourseWithMeetingsDto(val course: CourseDto, val meetings: List<MeetingDto>)

@Serializable
private data class GoingSiteDto(
    val siteId: String,
    val courseName: String,
    val teachers: String,
    val startTime: String,
    val endTime: String,
)

@Serializable
private data class UcloudCourseDto(val siteId: String, val name: String, val teachers: String)

@Serializable
private data class AttachmentDto(
    val id: String,
    val name: String,
    val ext: String,
    val sizeLabel: String,
    val previewUrl: String,
    val downloadUrl: String = "",
)

@Serializable
private data class ActivityDto(
    val id: String,
    val siteId: String,
    val courseName: String,
    val teachers: String,
    val chapterName: String,
    val title: String,
    val type: String,
    val beginTime: String? = null,
    val dueTime: String? = null,
    val status: String,
    val lateAllowed: Boolean,
    val isGroupWork: Boolean = false,
    val assignmentType: Int = 0,
    val groupId: String = "",
    val commitId: String = "",
    val content: String,
    val totalNum: Int = 0,
    val submittedNum: Int = 0,
    val submitTime: String? = null,
    val score: String? = null,
    val comment: String? = null,
    val attachments: List<AttachmentDto> = emptyList(),
    val rawFields: Map<String, String> = emptyMap(),
)

@Serializable
private data class ExamDto(
    val id: String,
    val courseName: String,
    val date: String? = null,
    val start: String? = null,
    val end: String? = null,
    val location: String,
    val seat: String,
    val type: String,
    val remindMinutesBefore: Int = 60,
)

@Serializable
private data class GradeDto(
    val id: String,
    val termId: String,
    val courseCode: String,
    val courseName: String,
    val credit: String,
    val score: String,
    val numericScore: String? = null,
    val gpa: String? = null,
    val courseType: String,
)

@Serializable
private data class ClassroomSlotDto(
    val nodeName: String,
    val startTime: String,
    val endTime: String,
    val classrooms: List<String>,
)

@Serializable
private data class TodoDto(
    val id: String,
    val title: String,
    val note: String = "",
    val kind: String,
    val date: String,
    val startTime: String? = null,
    val endTime: String? = null,
    val dueTime: String? = null,
    val done: Boolean = false,
    val origin: String = "USER",
)

@Serializable
private data class LedgerEntryDto(
    val id: Long,
    val type: String,
    val category: String,
    val amountCents: Long,
    val date: String,
    val note: String,
)

@Serializable
private data class RecurringExpenseDto(
    val id: String,
    val name: String,
    val amountCents: Long,
    val dayOfMonth: Int,
    val category: String,
    val remind: Boolean,
)

@Serializable
private data class SportRecordDto(
    val id: String,
    val type: String,
    val date: String,
    val minutes: Int,
    val distanceMeters: Int? = null,
    val note: String,
)

@Serializable
private data class SportGoalDto(val weeklyMinutes: Int, val weeklySessions: Int)

@Serializable
private data class SyncLogDto(
    val id: String,
    val sourceLabel: String,
    val timeLabel: String,
    val success: Boolean,
    val summary: String,
)

@Serializable
private data class SettingsDto(
    val settingsVersion: Int = 1,
    val themeMode: String = "SYSTEM",
    val dynamicColor: Boolean = false,
    val showWeekend: Boolean = true,
    val showGhostCourses: Boolean = false,
    val connectionMode: String = "DIRECT",
    val gatewayUrl: String = "",
    val ocrEnabled: Boolean = false,
    val ocrTokenConfigured: Boolean = false,
    val gradeNotifyShowScore: Boolean = false,
)

@Serializable
private data class AppSnapshotDto(
    val term: TermDto? = null,
    val courses: List<CourseWithMeetingsDto> = emptyList(),
    val goingSites: List<GoingSiteDto> = emptyList(),
    val ucloudCourses: List<UcloudCourseDto> = emptyList(),
    val activities: List<ActivityDto> = emptyList(),
    val exams: List<ExamDto> = emptyList(),
    val grades: List<GradeDto> = emptyList(),
    val classrooms: Map<String, List<ClassroomSlotDto>> = emptyMap(),
    val todos: List<TodoDto> = emptyList(),
    val ledgerEntries: List<LedgerEntryDto> = emptyList(),
    val monthlyBudgetCents: Long = 0L,
    val recurringExpenses: List<RecurringExpenseDto> = emptyList(),
    val sportRecords: List<SportRecordDto> = emptyList(),
    val sportGoal: SportGoalDto = SportGoalDto(150, 3),
    val syncLogs: List<SyncLogDto> = emptyList(),
    val settings: SettingsDto = SettingsDto(),
    val jwglLastSyncLabel: String = "未同步",
    val ucloudLastSyncLabel: String = "未同步",
)

/**
 * Atomic JSON file persistence for user & synced data. Starts completely empty on fresh install.
 */
class LocalAppStore(context: Context) {
    private val file = File(context.applicationContext.filesDir, "bupt_life_state_v2.json")
    private val tmpFile = File(context.applicationContext.filesDir, "bupt_life_state_v2.json.tmp")
    private val json = Json { ignoreUnknownKeys = true; encodeDefaults = true }
    private val lock = Any()

    fun load(): PersistedAppData = synchronized(lock) {
        val today = LocalDate.now(ZoneId.of("Asia/Shanghai"))
        if (!file.exists()) {
            return PersistedAppData(term = BuptBellSchedule.defaultTerm(today))
        }
        val dto = runCatching {
            json.decodeFromString<AppSnapshotDto>(file.readText(Charsets.UTF_8))
        }.getOrNull() ?: return PersistedAppData(term = BuptBellSchedule.defaultTerm(today))

        val term = dto.term?.let { t ->
            runCatching {
                val start = LocalDate.parse(t.startDate)
                val computedWeek = computeCurrentWeek(start, today, t.totalWeeks, t.currentWeek)
                Term(
                    id = t.id,
                    name = t.name,
                    startDate = start,
                    totalWeeks = t.totalWeeks.coerceIn(1, 30),
                    currentWeek = computedWeek,
                    suggestedStartDate = t.suggestedStartDate?.let { LocalDate.parse(it) },
                )
            }.getOrNull()
        } ?: BuptBellSchedule.defaultTerm(today)

        PersistedAppData(
            term = term,
            courses = dto.courses.mapNotNull { cwm ->
                runCatching {
                    CourseWithMeetings(
                        course = Course(
                            id = cwm.course.id,
                            name = cwm.course.name,
                            teacher = cwm.course.teacher,
                            source = runCatching { Source.valueOf(cwm.course.source) }.getOrDefault(Source.LOCAL),
                            colorIndex = cwm.course.colorIndex,
                            hidden = cwm.course.hidden,
                        ),
                        meetings = cwm.meetings.map { m ->
                            Meeting(
                                id = m.id,
                                courseId = m.courseId,
                                dayOfWeek = DayOfWeek.of(m.dayOfWeek.coerceIn(1, 7)),
                                startSection = m.startSection,
                                endSection = m.endSection,
                                startTime = LocalTime.parse(m.startTime),
                                endTime = LocalTime.parse(m.endTime),
                                weeks = m.weeks.toSet(),
                                location = m.location,
                            )
                        },
                    )
                }.getOrNull()
            },
            goingSites = dto.goingSites.mapNotNull { g ->
                runCatching {
                    GoingSite(g.siteId, g.courseName, g.teachers, LocalTime.parse(g.startTime), LocalTime.parse(g.endTime))
                }.getOrNull()
            },
            ucloudCourses = dto.ucloudCourses.map { UcloudCourse(it.siteId, it.name, it.teachers) },
            activities = dto.activities.mapNotNull { a ->
                runCatching {
                    Activity(
                        id = a.id,
                        siteId = a.siteId,
                        courseName = a.courseName,
                        teachers = a.teachers,
                        chapterName = a.chapterName,
                        title = a.title,
                        type = runCatching { ActivityType.valueOf(a.type) }.getOrDefault(ActivityType.OTHER),
                        beginTime = a.beginTime?.let { LocalDateTime.parse(it) },
                        dueTime = a.dueTime?.let { LocalDateTime.parse(it) },
                        status = runCatching { SubmitStatus.valueOf(a.status) }.getOrDefault(SubmitStatus.NOT_SUBMITTED),
                        lateAllowed = a.lateAllowed,
                        isGroupWork = a.isGroupWork && a.assignmentType == 1,
                        assignmentType = a.assignmentType,
                        groupId = a.groupId,
                        commitId = a.commitId,
                        content = a.content,
                        totalNum = a.totalNum,
                        submittedNum = a.submittedNum,
                        submitTime = a.submitTime?.let { LocalDateTime.parse(it) },
                        score = a.score,
                        comment = a.comment,
                        attachments = a.attachments.map { ActivityAttachment(it.id, it.name, it.ext, it.sizeLabel, it.previewUrl, it.downloadUrl) },
                        rawFields = a.rawFields,
                    )
                }.getOrNull()
            },
            exams = dto.exams.mapNotNull { e ->
                runCatching {
                    Exam(
                        id = e.id,
                        courseName = e.courseName,
                        date = e.date?.let { LocalDate.parse(it) },
                        start = e.start?.let { LocalTime.parse(it) },
                        end = e.end?.let { LocalTime.parse(it) },
                        location = e.location,
                        seat = e.seat,
                        type = e.type,
                        remindMinutesBefore = e.remindMinutesBefore,
                    )
                }.getOrNull()
            },
            grades = dto.grades.mapNotNull { g ->
                runCatching {
                    Grade(
                        id = g.id,
                        termId = g.termId,
                        courseCode = g.courseCode,
                        courseName = g.courseName,
                        credit = BigDecimal(g.credit),
                        score = g.score,
                        numericScore = g.numericScore?.let { BigDecimal(it) },
                        gpa = g.gpa?.let { BigDecimal(it) },
                        courseType = g.courseType,
                    )
                }.getOrNull()
            },
            classrooms = dto.classrooms.entries.mapNotNull { (k, v) ->
                val cid = runCatching { CampusId.valueOf(k) }.getOrNull() ?: return@mapNotNull null
                val slots = v.mapNotNull { s ->
                    runCatching {
                        ClassroomSlot(s.nodeName, LocalTime.parse(s.startTime), LocalTime.parse(s.endTime), s.classrooms)
                    }.getOrNull()
                }
                cid to slots
            }.toMap(),
            todos = dto.todos.mapNotNull { t ->
                runCatching {
                    TodoItem(
                        id = t.id,
                        title = t.title,
                        note = t.note,
                        kind = runCatching { TodoKind.valueOf(t.kind) }.getOrDefault(TodoKind.TASK),
                        date = LocalDate.parse(t.date),
                        startTime = t.startTime?.let { LocalTime.parse(it) },
                        endTime = t.endTime?.let { LocalTime.parse(it) },
                        dueTime = t.dueTime?.let { LocalDateTime.parse(it) },
                        done = t.done,
                        origin = runCatching { TodoOrigin.valueOf(t.origin) }.getOrDefault(TodoOrigin.USER),
                    )
                }.getOrNull()
            },
            ledgerEntries = dto.ledgerEntries.mapNotNull { l ->
                runCatching {
                    LedgerEntry(
                        id = l.id,
                        type = runCatching { EntryType.valueOf(l.type) }.getOrDefault(EntryType.EXPENSE),
                        category = l.category,
                        amountCents = l.amountCents,
                        date = LocalDate.parse(l.date),
                        note = l.note,
                    )
                }.getOrNull()
            },
            monthlyBudgetCents = dto.monthlyBudgetCents,
            recurringExpenses = dto.recurringExpenses.map {
                RecurringExpense(it.id, it.name, it.amountCents, it.dayOfMonth, it.category, it.remind)
            },
            sportRecords = dto.sportRecords.mapNotNull { s ->
                runCatching {
                    SportRecord(s.id, s.type, LocalDate.parse(s.date), s.minutes, s.distanceMeters, s.note)
                }.getOrNull()
            },
            sportGoal = SportGoal(dto.sportGoal.weeklyMinutes.coerceAtLeast(10), dto.sportGoal.weeklySessions.coerceAtLeast(1)),
            syncLogs = dto.syncLogs.map { SyncLogEntry(it.id, it.sourceLabel, it.timeLabel, it.success, it.summary) },
            settings = AppSettings(
                themeMode = runCatching { ThemeMode.valueOf(dto.settings.themeMode) }.getOrDefault(ThemeMode.SYSTEM),
                dynamicColor = dto.settings.dynamicColor,
                showWeekend = dto.settings.showWeekend,
                // Migrate legacy v1 snapshots (where showGhostCourses defaulted to true) to v1.3.3's strict weekly view
                showGhostCourses = if (dto.settings.settingsVersion < 2) false else dto.settings.showGhostCourses,
                connectionMode = runCatching { ConnectionMode.valueOf(dto.settings.connectionMode) }.getOrDefault(ConnectionMode.DIRECT),
                gatewayUrl = dto.settings.gatewayUrl,
                ocrEnabled = dto.settings.ocrEnabled,
                ocrTokenConfigured = dto.settings.ocrTokenConfigured,
                gradeNotifyShowScore = dto.settings.gradeNotifyShowScore,
            ),
            jwglLastSyncLabel = dto.jwglLastSyncLabel,
            ucloudLastSyncLabel = dto.ucloudLastSyncLabel,
        )
    }

    fun save(data: PersistedAppData) = synchronized(lock) {
        val dto = AppSnapshotDto(
            term = TermDto(
                id = data.term.id,
                name = data.term.name,
                startDate = data.term.startDate.toString(),
                totalWeeks = data.term.totalWeeks,
                currentWeek = data.term.currentWeek,
                suggestedStartDate = data.term.suggestedStartDate?.toString(),
            ),
            courses = data.courses.map { cwm ->
                CourseWithMeetingsDto(
                    course = CourseDto(
                        id = cwm.course.id,
                        name = cwm.course.name,
                        teacher = cwm.course.teacher,
                        source = cwm.course.source.name,
                        colorIndex = cwm.course.colorIndex,
                        hidden = cwm.course.hidden,
                    ),
                    meetings = cwm.meetings.map { m ->
                        MeetingDto(
                            id = m.id,
                            courseId = m.courseId,
                            dayOfWeek = m.dayOfWeek.value,
                            startSection = m.startSection,
                            endSection = m.endSection,
                            startTime = m.startTime.toString(),
                            endTime = m.endTime.toString(),
                            weeks = m.weeks.sorted(),
                            location = m.location,
                        )
                    },
                )
            },
            goingSites = data.goingSites.map {
                GoingSiteDto(it.siteId, it.courseName, it.teachers, it.startTime.toString(), it.endTime.toString())
            },
            ucloudCourses = data.ucloudCourses.map { UcloudCourseDto(it.siteId, it.name, it.teachers) },
            activities = data.activities.map { a ->
                ActivityDto(
                    id = a.id,
                    siteId = a.siteId,
                    courseName = a.courseName,
                    teachers = a.teachers,
                    chapterName = a.chapterName,
                    title = a.title,
                    type = a.type.name,
                    beginTime = a.beginTime?.toString(),
                    dueTime = a.dueTime?.toString(),
                    status = a.status.name,
                    lateAllowed = a.lateAllowed,
                    isGroupWork = a.isGroupWork,
                    assignmentType = a.assignmentType,
                    groupId = a.groupId,
                    commitId = a.commitId,
                    content = a.content,
                    totalNum = a.totalNum,
                    submittedNum = a.submittedNum,
                    submitTime = a.submitTime?.toString(),
                    score = a.score,
                    comment = a.comment,
                    attachments = a.attachments.map { AttachmentDto(it.id, it.name, it.ext, it.sizeLabel, it.previewUrl, it.downloadUrl) },
                    rawFields = a.rawFields,
                )
            },
            exams = data.exams.map { e ->
                ExamDto(
                    id = e.id,
                    courseName = e.courseName,
                    date = e.date?.toString(),
                    start = e.start?.toString(),
                    end = e.end?.toString(),
                    location = e.location,
                    seat = e.seat,
                    type = e.type,
                    remindMinutesBefore = e.remindMinutesBefore,
                )
            },
            grades = data.grades.map { g ->
                GradeDto(
                    id = g.id,
                    termId = g.termId,
                    courseCode = g.courseCode,
                    courseName = g.courseName,
                    credit = g.credit.toPlainString(),
                    score = g.score,
                    numericScore = g.numericScore?.toPlainString(),
                    gpa = g.gpa?.toPlainString(),
                    courseType = g.courseType,
                )
            },
            classrooms = data.classrooms.entries.associate { (k, v) ->
                k.name to v.map { ClassroomSlotDto(it.nodeName, it.startTime.toString(), it.endTime.toString(), it.classrooms) }
            },
            todos = data.todos.map { t ->
                TodoDto(
                    id = t.id,
                    title = t.title,
                    note = t.note,
                    kind = t.kind.name,
                    date = t.date.toString(),
                    startTime = t.startTime?.toString(),
                    endTime = t.endTime?.toString(),
                    dueTime = t.dueTime?.toString(),
                    done = t.done,
                    origin = t.origin.name,
                )
            },
            ledgerEntries = data.ledgerEntries.map { l ->
                LedgerEntryDto(l.id, l.type.name, l.category, l.amountCents, l.date.toString(), l.note)
            },
            monthlyBudgetCents = data.monthlyBudgetCents,
            recurringExpenses = data.recurringExpenses.map {
                RecurringExpenseDto(it.id, it.name, it.amountCents, it.dayOfMonth, it.category, it.remind)
            },
            sportRecords = data.sportRecords.map { s ->
                SportRecordDto(s.id, s.type, s.date.toString(), s.minutes, s.distanceMeters, s.note)
            },
            sportGoal = SportGoalDto(data.sportGoal.weeklyMinutes, data.sportGoal.weeklySessions),
            syncLogs = data.syncLogs.take(20).map { SyncLogDto(it.id, it.sourceLabel, it.timeLabel, it.success, it.summary) },
            settings = SettingsDto(
                settingsVersion = 2,
                themeMode = data.settings.themeMode.name,
                dynamicColor = data.settings.dynamicColor,
                showWeekend = data.settings.showWeekend,
                showGhostCourses = data.settings.showGhostCourses,
                connectionMode = data.settings.connectionMode.name,
                gatewayUrl = data.settings.gatewayUrl,
                ocrEnabled = data.settings.ocrEnabled,
                ocrTokenConfigured = data.settings.ocrTokenConfigured,
                gradeNotifyShowScore = data.settings.gradeNotifyShowScore,
            ),
            jwglLastSyncLabel = data.jwglLastSyncLabel,
            ucloudLastSyncLabel = data.ucloudLastSyncLabel,
        )
        runCatching {
            tmpFile.writeText(json.encodeToString(dto), Charsets.UTF_8)
            if (file.exists()) file.delete()
            if (!tmpFile.renameTo(file)) {
                file.writeText(tmpFile.readText(Charsets.UTF_8), Charsets.UTF_8)
                tmpFile.delete()
            }
        }
    }

    private fun computeCurrentWeek(startDate: LocalDate, today: LocalDate, totalWeeks: Int, fallback: Int): Int {
        if (today.isBefore(startDate)) return 1
        val days = java.time.temporal.ChronoUnit.DAYS.between(startDate, today)
        val week = (days / 7L).toInt() + 1
        return week.coerceIn(1, totalWeeks.coerceAtLeast(1)).takeIf { week <= totalWeeks + 4 } ?: fallback.coerceIn(1, totalWeeks.coerceAtLeast(1))
    }
}
