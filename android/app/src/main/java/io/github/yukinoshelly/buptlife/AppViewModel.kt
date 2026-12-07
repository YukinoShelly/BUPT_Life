package io.github.yukinoshelly.buptlife

import androidx.lifecycle.ViewModel
import io.github.yukinoshelly.buptlife.core.model.AccountSummary
import io.github.yukinoshelly.buptlife.core.model.Activity
import io.github.yukinoshelly.buptlife.core.model.AgendaBuilder
import io.github.yukinoshelly.buptlife.core.model.AppSettings
import io.github.yukinoshelly.buptlife.core.model.CampusAccountKind
import io.github.yukinoshelly.buptlife.core.model.CampusId
import io.github.yukinoshelly.buptlife.core.model.ClassroomSlot
import io.github.yukinoshelly.buptlife.core.model.ConnectionMode
import io.github.yukinoshelly.buptlife.core.model.Course
import io.github.yukinoshelly.buptlife.core.model.CourseWithMeetings
import io.github.yukinoshelly.buptlife.core.model.DraftAttachment
import io.github.yukinoshelly.buptlife.core.model.EntryType
import io.github.yukinoshelly.buptlife.core.model.Exam
import io.github.yukinoshelly.buptlife.core.model.GoingSite
import io.github.yukinoshelly.buptlife.core.model.Grade
import io.github.yukinoshelly.buptlife.core.model.LedgerEntry
import io.github.yukinoshelly.buptlife.core.model.Meeting
import io.github.yukinoshelly.buptlife.core.model.MockCampusSeed
import io.github.yukinoshelly.buptlife.core.model.RecurringExpense
import io.github.yukinoshelly.buptlife.core.model.Source
import io.github.yukinoshelly.buptlife.core.model.SportGoal
import io.github.yukinoshelly.buptlife.core.model.SportRecord
import io.github.yukinoshelly.buptlife.core.model.SubmitStatus
import io.github.yukinoshelly.buptlife.core.model.SyncLogEntry
import io.github.yukinoshelly.buptlife.core.model.Term
import io.github.yukinoshelly.buptlife.core.model.ThemeMode
import io.github.yukinoshelly.buptlife.core.model.TodayAgenda
import io.github.yukinoshelly.buptlife.core.model.TodoItem
import io.github.yukinoshelly.buptlife.core.model.TodoKind
import io.github.yukinoshelly.buptlife.core.model.TodoOrigin
import io.github.yukinoshelly.buptlife.core.model.UcloudCourse
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import java.time.DayOfWeek
import java.time.LocalDateTime
import java.time.LocalTime
import java.util.UUID

data class AppUiState(
    val now: LocalDateTime = MockCampusSeed.referenceNow,
    val term: Term = MockCampusSeed.term,
    val selectedWeek: Int = MockCampusSeed.term.currentWeek,
    val isDayTimetableView: Boolean = false,
    val courses: List<CourseWithMeetings> = MockCampusSeed.courses,
    val goingSites: List<GoingSite> = MockCampusSeed.goingSites,
    val ucloudCourses: List<UcloudCourse> = MockCampusSeed.ucloudCourses,
    val activities: List<Activity> = MockCampusSeed.activities,
    val exams: List<Exam> = MockCampusSeed.exams,
    val grades: List<Grade> = MockCampusSeed.grades,
    val selectedGradeIds: Set<String> = MockCampusSeed.grades.map { it.id }.toSet(),
    val classrooms: Map<CampusId, List<ClassroomSlot>> = MockCampusSeed.classroomsByCampus,
    val todos: List<TodoItem> = MockCampusSeed.todos,
    val ledgerEntries: List<LedgerEntry> = MockCampusSeed.ledgerEntries,
    val monthlyBudgetCents: Long = 200_000L,
    val recurringExpenses: List<RecurringExpense> = MockCampusSeed.recurringExpenses,
    val sportRecords: List<SportRecord> = MockCampusSeed.sportRecords,
    val sportGoal: SportGoal = MockCampusSeed.sportGoal,
    val accounts: List<AccountSummary> = MockCampusSeed.accounts,
    val syncLogs: List<SyncLogEntry> = MockCampusSeed.syncLogs,
    val settings: AppSettings = AppSettings(),
    val draftsByActivity: Map<String, List<DraftAttachment>> = emptyMap(),
    val snackbarMessage: String? = null,
) {
    val todayAgenda: TodayAgenda
        get() = AgendaBuilder.build(
            now = now,
            term = term,
            courses = courses,
            exams = exams,
            todos = todos,
            activities = activities,
            goingSites = goingSites,
        )

    val monthExpenseCents: Long
        get() = ledgerEntries.filter { it.type == EntryType.EXPENSE }.sumOf { it.amountCents }

    val monthIncomeCents: Long
        get() = ledgerEntries.filter { it.type == EntryType.INCOME }.sumOf { it.amountCents }

    val weeklySportMinutes: Int
        get() = sportRecords.sumOf { it.minutes }
}

class AppViewModel : ViewModel() {
    private val _uiState = MutableStateFlow(AppUiState())
    val uiState: StateFlow<AppUiState> = _uiState.asStateFlow()

    fun consumeSnackbar() {
        _uiState.update { it.copy(snackbarMessage = null) }
    }

    fun showMessage(msg: String) {
        _uiState.update { it.copy(snackbarMessage = msg) }
    }

    fun setThemeMode(mode: ThemeMode) {
        _uiState.update { it.copy(settings = it.settings.copy(themeMode = mode)) }
    }

    fun setDynamicColor(enabled: Boolean) {
        _uiState.update { it.copy(settings = it.settings.copy(dynamicColor = enabled)) }
    }

    fun setShowWeekend(show: Boolean) {
        _uiState.update { it.copy(settings = it.settings.copy(showWeekend = show)) }
    }

    fun setShowGhostCourses(show: Boolean) {
        _uiState.update { it.copy(settings = it.settings.copy(showGhostCourses = show)) }
    }

    fun setConnectionMode(mode: ConnectionMode, gatewayUrl: String) {
        _uiState.update {
            it.copy(
                settings = it.settings.copy(connectionMode = mode, gatewayUrl = gatewayUrl),
                snackbarMessage = if (mode == ConnectionMode.DIRECT) "已切换为本地优先直连模式" else "已保存自建网关配置",
            )
        }
    }

    fun setOcrConfig(enabled: Boolean, tokenEntered: Boolean) {
        _uiState.update {
            it.copy(
                settings = it.settings.copy(
                    ocrEnabled = enabled,
                    ocrTokenConfigured = it.settings.ocrTokenConfigured || tokenEntered,
                ),
                snackbarMessage = if (enabled) "已开启 Byrdocs OCR 自动识别（凭据仅存本机）" else "已关闭 OCR，遇到验证码将交由人工识别",
            )
        }
    }

    fun selectWeek(week: Int) {
        _uiState.update { it.copy(selectedWeek = week.coerceIn(1, it.term.totalWeeks)) }
    }

    fun toggleTimetableView() {
        _uiState.update { it.copy(isDayTimetableView = !it.isDayTimetableView) }
    }

    fun updateCourseColor(courseId: String, colorIndex: Int?) {
        _uiState.update { state ->
            state.copy(
                courses = state.courses.map { cwm ->
                    if (cwm.course.id == courseId) cwm.copy(course = cwm.course.copy(colorIndex = colorIndex)) else cwm
                },
                snackbarMessage = "已更新课程配色",
            )
        }
    }

    fun addLocalCourse(name: String, teacher: String, room: String, day: DayOfWeek, startSec: Int, endSec: Int) {
        val id = "local-${UUID.randomUUID().toString().take(6)}"
        val sTime = MockCampusSeed.sections.firstOrNull { it.section == startSec }?.start ?: LocalTime.of(18, 30)
        val eTime = MockCampusSeed.sections.firstOrNull { it.section == endSec }?.end ?: LocalTime.of(20, 5)
        val newCourse = CourseWithMeetings(
            course = Course(id, name.trim(), teacher.ifBlank { "自定义" }, Source.LOCAL),
            meetings = listOf(
                Meeting("m-$id", id, day, startSec, endSec, sTime, eTime, (1.._uiState.value.term.totalWeeks).toSet(), room.ifBlank { "待定" }),
            ),
        )
        _uiState.update {
            it.copy(
                courses = it.courses + newCourse,
                snackbarMessage = "已添加本地课程「${newCourse.course.name}」",
            )
        }
    }

    fun addTodo(title: String, note: String, isEvent: Boolean, start: LocalTime? = null, end: LocalTime? = null) {
        val item = TodoItem(
            id = "todo-${UUID.randomUUID().toString().take(6)}",
            title = title.trim(),
            note = note.trim(),
            kind = if (isEvent) TodoKind.EVENT else TodoKind.TASK,
            date = _uiState.value.now.toLocalDate(),
            startTime = if (isEvent) start ?: LocalTime.of(19, 0) else null,
            endTime = if (isEvent) end ?: LocalTime.of(20, 0) else null,
            dueTime = if (!isEvent) _uiState.value.now.plusHours(6) else null,
            origin = TodoOrigin.USER,
        )
        _uiState.update {
            it.copy(
                todos = listOf(item) + it.todos,
                snackbarMessage = "已添加「${item.title}」",
            )
        }
    }

    fun toggleTodoDone(todoId: String) {
        _uiState.update { state ->
            state.copy(
                todos = state.todos.map { if (it.id == todoId) it.copy(done = !it.done) else it },
            )
        }
    }

    fun addStudyPlan(room: String, start: LocalTime, end: LocalTime) {
        val item = TodoItem(
            id = "study-${UUID.randomUUID().toString().take(6)}",
            title = "自习 · $room",
            note = "由空教室查询一键加入",
            kind = TodoKind.EVENT,
            date = _uiState.value.now.toLocalDate(),
            startTime = start,
            endTime = end,
            origin = TodoOrigin.STUDY_PLAN,
        )
        _uiState.update {
            it.copy(
                todos = it.todos + item,
                snackbarMessage = "已将「自习 · $room」加入今日时间线",
            )
        }
    }

    fun markActivitySubmitted(activityId: String, attachmentCount: Int) {
        _uiState.update { state ->
            state.copy(
                activities = state.activities.map { act ->
                    if (act.id == activityId) {
                        act.copy(
                            status = SubmitStatus.SUBMITTED,
                            submitTime = state.now,
                            submittedNum = (act.submittedNum + 1).coerceAtMost(act.totalNum.coerceAtLeast(act.submittedNum + 1)),
                        )
                    } else act
                },
                syncLogs = listOf(
                    SyncLogEntry(
                        id = "log-${UUID.randomUUID().toString().take(6)}",
                        sourceLabel = "教学云 · 作业提交与回查",
                        timeLabel = "刚刚",
                        success = true,
                        summary = "作业 $activityId 提交成功（${attachmentCount} 个附件），submit-view 核验通过",
                    ),
                ) + state.syncLogs,
                snackbarMessage = "提交已确认落库，已同步更新待办与全课巡检状态",
            )
        }
    }

    fun addLedgerEntry(type: EntryType, category: String, amountCents: Long, note: String) {
        val nextId = (_uiState.value.ledgerEntries.maxOfOrNull { it.id } ?: 0L) + 1L
        val entry = LedgerEntry(nextId, type, category, amountCents, _uiState.value.now.toLocalDate(), note.trim())
        _uiState.update {
            it.copy(
                ledgerEntries = listOf(entry) + it.ledgerEntries,
                snackbarMessage = "已记录 $category ${io.github.yukinoshelly.buptlife.core.model.formatCents(amountCents)}",
            )
        }
    }

    fun deleteLedgerEntry(id: Long) {
        _uiState.update { state ->
            state.copy(
                ledgerEntries = state.ledgerEntries.filterNot { it.id == id },
                snackbarMessage = "已删除该条账目",
            )
        }
    }

    fun addSportRecord(type: String, minutes: Int, note: String) {
        val rec = SportRecord(
            id = "sp-${UUID.randomUUID().toString().take(6)}",
            type = type.ifBlank { "跑步" },
            date = _uiState.value.now.toLocalDate(),
            minutes = minutes.coerceIn(5, 300),
            distanceMeters = null,
            note = note.trim(),
        )
        _uiState.update {
            it.copy(
                sportRecords = listOf(rec) + it.sportRecords,
                snackbarMessage = "已记录运动：${rec.type} ${rec.minutes} 分钟",
            )
        }
    }

    fun toggleGradeSelection(gradeId: String) {
        _uiState.update { state ->
            val next = if (gradeId in state.selectedGradeIds) {
                state.selectedGradeIds - gradeId
            } else {
                state.selectedGradeIds + gradeId
            }
            state.copy(selectedGradeIds = next)
        }
    }

    fun triggerMockSync(kind: CampusAccountKind? = null) {
        val label = when (kind) {
            CampusAccountKind.JWGL -> "移动教务 · 前台同步"
            CampusAccountKind.UCLOUD -> "教学云 · 刷新未完成与正在上课"
            null -> "全源前台同步（教务 + 教学云）"
        }
        val log = SyncLogEntry(
            id = "sync-${UUID.randomUUID().toString().take(6)}",
            sourceLabel = label,
            timeLabel = "刚刚",
            success = true,
            summary = "演示夹具校验通过，本地快照零污染更新",
        )
        _uiState.update {
            it.copy(
                syncLogs = listOf(log) + it.syncLogs.take(19),
                snackbarMessage = "$label 完成",
            )
        }
    }
}
