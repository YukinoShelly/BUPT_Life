package io.github.yukinoshelly.buptlife

import android.app.Application
import android.content.ContentResolver
import android.content.ContentValues
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.provider.MediaStore
import android.provider.OpenableColumns
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import io.github.yukinoshelly.buptlife.core.campus.sync.SyncSource
import io.github.yukinoshelly.buptlife.core.campus.ucloud.PendingUploadFile
import io.github.yukinoshelly.buptlife.core.campus.ucloud.SubmissionSession
import io.github.yukinoshelly.buptlife.core.campus.ucloud.UcloudClient
import io.github.yukinoshelly.buptlife.core.campus.ucloud.WorksPatrolResult
import io.github.yukinoshelly.buptlife.core.common.CampusError
import io.github.yukinoshelly.buptlife.core.common.CampusResult
import io.github.yukinoshelly.buptlife.core.model.AccountStatus
import io.github.yukinoshelly.buptlife.core.model.AccountSummary
import io.github.yukinoshelly.buptlife.core.model.Activity
import io.github.yukinoshelly.buptlife.core.model.ActivityAttachment
import io.github.yukinoshelly.buptlife.core.model.ActivityType
import io.github.yukinoshelly.buptlife.core.model.AgendaBuilder
import io.github.yukinoshelly.buptlife.core.model.AppSettings
import io.github.yukinoshelly.buptlife.core.model.BuptBellSchedule
import io.github.yukinoshelly.buptlife.core.model.CampusAccountKind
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
import io.github.yukinoshelly.buptlife.core.model.SubmissionStage
import io.github.yukinoshelly.buptlife.core.model.SubmitStatus
import io.github.yukinoshelly.buptlife.core.model.SyncLogEntry
import io.github.yukinoshelly.buptlife.core.model.Term
import io.github.yukinoshelly.buptlife.core.model.ThemeMode
import io.github.yukinoshelly.buptlife.core.model.TodayAgenda
import io.github.yukinoshelly.buptlife.core.model.TodoItem
import io.github.yukinoshelly.buptlife.core.model.TodoKind
import io.github.yukinoshelly.buptlife.core.model.TodoOrigin
import io.github.yukinoshelly.buptlife.core.model.UcloudCourse
import io.github.yukinoshelly.buptlife.core.model.formatCents
import io.github.yukinoshelly.buptlife.data.CredentialVault
import io.github.yukinoshelly.buptlife.data.LocalAppStore
import io.github.yukinoshelly.buptlife.data.PersistedAppData
import io.github.yukinoshelly.buptlife.data.RealCampusRepository
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.ByteArrayOutputStream
import java.time.DayOfWeek
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.LocalTime
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.UUID

data class AppUiState(
    val now: LocalDateTime = LocalDateTime.now(RealCampusRepository.CAMPUS_ZONE),
    val term: Term = BuptBellSchedule.defaultTerm(LocalDate.now(RealCampusRepository.CAMPUS_ZONE)),
    val selectedWeek: Int = 1,
    val isDayTimetableView: Boolean = false,
    val courses: List<CourseWithMeetings> = emptyList(),
    val goingSites: List<GoingSite> = emptyList(),
    val ucloudCourses: List<UcloudCourse> = emptyList(),
    val activities: List<Activity> = emptyList(),
    val exams: List<Exam> = emptyList(),
    val grades: List<Grade> = emptyList(),
    val selectedGradeIds: Set<String> = emptySet(),
    val classrooms: Map<CampusId, List<ClassroomSlot>> = emptyMap(),
    val todos: List<TodoItem> = emptyList(),
    val ledgerEntries: List<LedgerEntry> = emptyList(),
    val monthlyBudgetCents: Long = 0L,
    val recurringExpenses: List<RecurringExpense> = emptyList(),
    val sportRecords: List<SportRecord> = emptyList(),
    val sportGoal: SportGoal = SportGoal(weeklyMinutes = 150, weeklySessions = 3),
    val accounts: List<AccountSummary> = emptyList(),
    val syncLogs: List<SyncLogEntry> = emptyList(),
    val settings: AppSettings = AppSettings(),
    val jwglLastSyncLabel: String = "未同步",
    val ucloudLastSyncLabel: String = "未同步",
    val isSyncing: Boolean = false,
    val isAuthBusy: Boolean = false,
    val isLoadingClassrooms: Boolean = false,
    val isLoadingPatrol: Boolean = false,
    val patrolResult: WorksPatrolResult? = null,
    val loadingActivityId: String? = null,
    val activeSubmission: SubmissionSession? = null,
    val isSubmitting: Boolean = false,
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
        get() {
            val ym = now.toLocalDate().withDayOfMonth(1)
            return ledgerEntries
                .filter { it.type == EntryType.EXPENSE && !it.date.isBefore(ym) }
                .sumOf { it.amountCents }
        }

    val monthIncomeCents: Long
        get() {
            val ym = now.toLocalDate().withDayOfMonth(1)
            return ledgerEntries
                .filter { it.type == EntryType.INCOME && !it.date.isBefore(ym) }
                .sumOf { it.amountCents }
        }

    val weeklySportMinutes: Int
        get() {
            val monday = now.toLocalDate().with(java.time.temporal.TemporalAdjusters.previousOrSame(DayOfWeek.MONDAY))
            return sportRecords.filter { !it.date.isBefore(monday) }.sumOf { it.minutes }
        }

    val isJwglConnected: Boolean
        get() = accounts.any { it.kind == CampusAccountKind.JWGL && it.status == AccountStatus.CONNECTED }

    val isUcloudConnected: Boolean
        get() = accounts.any { it.kind == CampusAccountKind.UCLOUD && it.status == AccountStatus.CONNECTED }

    val displayUserName: String
        get() {
            val ucloud = accounts.firstOrNull { it.kind == CampusAccountKind.UCLOUD && it.status == AccountStatus.CONNECTED }
            if (ucloud != null && ucloud.realName.isNotBlank()) return ucloud.realName
            val jwgl = accounts.firstOrNull { it.kind == CampusAccountKind.JWGL && it.status == AccountStatus.CONNECTED }
            if (jwgl != null && jwgl.realName.isNotBlank()) return jwgl.realName
            return "未登录校园账号"
        }

    val displayStudentSummary: String
        get() {
            val connected = accounts.filter { it.status == AccountStatus.CONNECTED }
            if (connected.isEmpty()) return "登录移动教务或教学云即可同步真实数据"
            val id = connected.firstNotNullOfOrNull { it.studentIdMasked.takeIf(String::isNotBlank) }.orEmpty()
            return if (id.isNotBlank()) "学号 $id · 凭据由 Android Keystore 加密保护" else "已登录 · 凭据由 Android Keystore 加密保护"
        }
}

class AppViewModel(application: Application) : AndroidViewModel(application) {
    private val vault = CredentialVault(application)
    private val store = LocalAppStore(application)
    private val repo = RealCampusRepository(vault)

    private val timeFmt = DateTimeFormatter.ofPattern("MM-dd HH:mm")

    private val _uiState = MutableStateFlow(buildInitialState())
    val uiState: StateFlow<AppUiState> = _uiState.asStateFlow()

    private fun buildInitialState(): AppUiState {
        val loaded = store.load()
        val now = LocalDateTime.now(RealCampusRepository.CAMPUS_ZONE)
        val settings = loaded.settings.copy(ocrTokenConfigured = vault.hasOcrToken())
        return AppUiState(
            now = now,
            term = loaded.term,
            selectedWeek = loaded.term.currentWeek.coerceIn(1, loaded.term.totalWeeks),
            courses = loaded.courses,
            goingSites = loaded.goingSites,
            ucloudCourses = loaded.ucloudCourses,
            activities = loaded.activities,
            exams = loaded.exams,
            grades = loaded.grades,
            selectedGradeIds = loaded.grades.map { it.id }.toSet(),
            classrooms = loaded.classrooms,
            todos = loaded.todos,
            ledgerEntries = loaded.ledgerEntries,
            monthlyBudgetCents = loaded.monthlyBudgetCents,
            recurringExpenses = loaded.recurringExpenses,
            sportRecords = loaded.sportRecords,
            sportGoal = loaded.sportGoal,
            accounts = buildAccountSummaries(loaded.jwglLastSyncLabel, loaded.ucloudLastSyncLabel),
            syncLogs = loaded.syncLogs,
            settings = settings,
            jwglLastSyncLabel = loaded.jwglLastSyncLabel,
            ucloudLastSyncLabel = loaded.ucloudLastSyncLabel,
        )
    }

    private fun buildAccountSummaries(jwglSync: String, ucloudSync: String): List<AccountSummary> {
        val jwgl = vault.readJwgl()
        val ucloud = vault.read()
        val ucloudQuota = repo.syncCoordinator.stateOf(SyncSource.UCLOUD_UNDONE)
        val today = LocalDate.now(RealCampusRepository.CAMPUS_ZONE)
        val usedToday = if (ucloudQuota.dayKey == today) ucloudQuota.dailyCount else 0
        val remaining = (6 - usedToday).coerceAtLeast(0)

        val jwglSummary = if (jwgl != null && jwgl.token.isNotBlank()) {
            AccountSummary(
                kind = CampusAccountKind.JWGL,
                status = AccountStatus.CONNECTED,
                studentIdMasked = BuptBellSchedule.maskStudentId(jwgl.userNo),
                realName = jwgl.name.ifBlank { jwgl.userNo },
                roleSummary = if (jwgl.password != null) "已启用 Keystore 自动续登" else "会话模式（过期需重新登录）",
                lastSyncLabel = jwglSync,
                quotaLabel = "自动更新间隔 12h",
            )
        } else {
            AccountSummary(
                kind = CampusAccountKind.JWGL,
                status = AccountStatus.LOGGED_OUT,
                studentIdMasked = "",
                realName = "未登录",
                roleSummary = "登录后可同步课表、考试、成绩与空教室",
                lastSyncLabel = jwglSync,
            )
        }

        val ucloudSummary = if (ucloud != null && ucloud.accessToken.isNotBlank()) {
            AccountSummary(
                kind = CampusAccountKind.UCLOUD,
                status = AccountStatus.CONNECTED,
                studentIdMasked = BuptBellSchedule.maskStudentId(ucloud.userName),
                realName = ucloud.realName.ifBlank { ucloud.userName },
                roleSummary = "角色 ${ucloud.roleId.ifBlank { "学生" }} · 自动刷新 Token",
                lastSyncLabel = ucloudSync,
                quotaLabel = "今日未完成列表额度 $remaining/6",
            )
        } else {
            AccountSummary(
                kind = CampusAccountKind.UCLOUD,
                status = AccountStatus.LOGGED_OUT,
                studentIdMasked = "",
                realName = "未登录",
                roleSummary = "扫码或统一认证登录后同步作业、正在上课与全课巡检",
                lastSyncLabel = ucloudSync,
            )
        }

        return listOf(jwglSummary, ucloudSummary)
    }

    private fun persistCurrentState() {
        val s = _uiState.value
        val snapshot = PersistedAppData(
            term = s.term,
            courses = s.courses,
            goingSites = s.goingSites,
            ucloudCourses = s.ucloudCourses,
            activities = s.activities,
            exams = s.exams,
            grades = s.grades,
            classrooms = s.classrooms,
            todos = s.todos,
            ledgerEntries = s.ledgerEntries,
            monthlyBudgetCents = s.monthlyBudgetCents,
            recurringExpenses = s.recurringExpenses,
            sportRecords = s.sportRecords,
            sportGoal = s.sportGoal,
            syncLogs = s.syncLogs,
            settings = s.settings,
            jwglLastSyncLabel = s.jwglLastSyncLabel,
            ucloudLastSyncLabel = s.ucloudLastSyncLabel,
        )
        viewModelScope.launch(Dispatchers.IO) {
            store.save(snapshot)
        }
    }

    private fun refreshClockAndAccounts() {
        _uiState.update {
            it.copy(
                now = LocalDateTime.now(RealCampusRepository.CAMPUS_ZONE),
                accounts = buildAccountSummaries(it.jwglLastSyncLabel, it.ucloudLastSyncLabel),
            )
        }
    }

    private fun appendSyncLog(sourceLabel: String, success: Boolean, summary: String) {
        val now = LocalDateTime.now(RealCampusRepository.CAMPUS_ZONE)
        val entry = SyncLogEntry(
            id = "log-${UUID.randomUUID().toString().take(8)}",
            sourceLabel = sourceLabel,
            timeLabel = now.format(timeFmt),
            success = success,
            summary = summary,
        )
        _uiState.update {
            it.copy(
                now = now,
                syncLogs = (listOf(entry) + it.syncLogs).take(20),
            )
        }
    }

    fun consumeSnackbar() {
        _uiState.update { it.copy(snackbarMessage = null) }
    }

    fun showMessage(msg: String) {
        _uiState.update { it.copy(snackbarMessage = msg) }
    }

    // ─── Settings ───────────────────────────────────────────────────────────

    fun setThemeMode(mode: ThemeMode) {
        _uiState.update { it.copy(settings = it.settings.copy(themeMode = mode)) }
        persistCurrentState()
    }

    fun setShowWeekend(show: Boolean) {
        _uiState.update { it.copy(settings = it.settings.copy(showWeekend = show)) }
        persistCurrentState()
    }

    fun setShowGhostCourses(show: Boolean) {
        _uiState.update { it.copy(settings = it.settings.copy(showGhostCourses = show)) }
        persistCurrentState()
    }

    fun setConnectionMode(mode: ConnectionMode, gatewayUrl: String) {
        if (mode == ConnectionMode.GATEWAY) {
            when (val check = repo.validateGatewayUrl(gatewayUrl.trim())) {
                is CampusResult.Err -> {
                    showMessage(check.error.userMessage)
                    return
                }
                is CampusResult.Ok -> Unit
            }
        }
        _uiState.update {
            it.copy(
                settings = it.settings.copy(connectionMode = mode, gatewayUrl = gatewayUrl.trim()),
                snackbarMessage = if (mode == ConnectionMode.DIRECT) "已切换为本地直连学校官方域名" else "已保存 HTTPS 自建网关配置",
            )
        }
        persistCurrentState()
    }

    fun setOcrConfig(enabled: Boolean, rawToken: String) {
        if (rawToken.isNotBlank()) {
            vault.writeOcrToken(rawToken)
        }
        _uiState.update {
            it.copy(
                settings = it.settings.copy(
                    ocrEnabled = enabled,
                    ocrTokenConfigured = vault.hasOcrToken(),
                ),
                snackbarMessage = if (enabled) "已开启 Byrdocs OCR 选项（Token 已加密保存）" else "已关闭 OCR 自动识别",
            )
        }
        persistCurrentState()
    }

    // ─── Real JWGL Login & Sync ─────────────────────────────────────────────

    fun loginJwgl(userNo: String, password: String, rememberPassword: Boolean, onSuccess: () -> Unit) {
        if (_uiState.value.isAuthBusy) return
        viewModelScope.launch {
            _uiState.update { it.copy(isAuthBusy = true) }
            when (val res = repo.loginJwgl(userNo, password, rememberPassword)) {
                is CampusResult.Ok -> {
                    val name = res.value.name.ifBlank { res.value.userNo }
                    appendSyncLog("移动教务 · 登录", true, "账号 $name 登录成功")
                    _uiState.update {
                        it.copy(
                            isAuthBusy = false,
                            accounts = buildAccountSummaries(it.jwglLastSyncLabel, it.ucloudLastSyncLabel),
                            snackbarMessage = "移动教务登录成功，正在同步课表与考试…",
                        )
                    }
                    persistCurrentState()
                    onSuccess()
                    syncJwgl(manual = true)
                }
                is CampusResult.Err -> {
                    appendSyncLog("移动教务 · 登录", false, res.error.userMessage)
                    _uiState.update {
                        it.copy(
                            isAuthBusy = false,
                            snackbarMessage = "教务登录失败：${res.error.userMessage}",
                        )
                    }
                    persistCurrentState()
                }
            }
        }
    }

    fun logoutJwgl() {
        repo.logoutJwgl()
        _uiState.update {
            it.copy(
                accounts = buildAccountSummaries(it.jwglLastSyncLabel, it.ucloudLastSyncLabel),
                snackbarMessage = "已退出移动教务账号（本地已同步课表仍保留）",
            )
        }
        persistCurrentState()
    }

    fun syncJwgl(manual: Boolean = true) {
        if (!_uiState.value.isJwglConnected) {
            showMessage("请先登录移动教务账号")
            return
        }
        viewModelScope.launch {
            _uiState.update { it.copy(isSyncing = true) }
            val existingCourses = _uiState.value.courses
            when (val res = repo.syncJwglAll(existingCourses, manual = manual)) {
                is CampusResult.Ok -> {
                    val p = res.value
                    val now = LocalDateTime.now(RealCampusRepository.CAMPUS_ZONE)
                    val syncStamp = now.format(timeFmt)
                    // Preserve local user courses + existing custom colors
                    val colorByCourseId = existingCourses.associate { it.course.id to it.course.colorIndex }
                    val localCourses = existingCourses.filter { it.course.source == Source.LOCAL }
                    val mergedCourses = if (p.snapshot != null) {
                        val jwglCourses = p.snapshot.courses.map { cwm ->
                            val savedColor = colorByCourseId[cwm.course.id]
                            if (savedColor != null) cwm.copy(course = cwm.course.copy(colorIndex = savedColor)) else cwm
                        }
                        jwglCourses + localCourses
                    } else {
                        existingCourses
                    }
                    val newTerm = p.term ?: _uiState.value.term
                    val newExams = p.exams ?: _uiState.value.exams
                    val newGrades = p.grades ?: _uiState.value.grades
                    val warnNote = if (p.warnings.isNotEmpty()) "（提示：${p.warnings.joinToString("；")}）" else ""
                    val summary = "课程 ${p.snapshot?.courses?.size ?: 0} 门 · 考试 ${newExams.size} 场 · 成绩 ${newGrades.size} 门$warnNote"

                    appendSyncLog("移动教务 · 全量同步", true, summary)
                    _uiState.update { state ->
                        state.copy(
                            now = now,
                            isSyncing = false,
                            term = newTerm,
                            selectedWeek = newTerm.currentWeek.coerceIn(1, newTerm.totalWeeks),
                            courses = mergedCourses,
                            exams = newExams,
                            grades = newGrades,
                            selectedGradeIds = newGrades.map { it.id }.toSet(),
                            jwglLastSyncLabel = syncStamp,
                            accounts = buildAccountSummaries(syncStamp, state.ucloudLastSyncLabel),
                            snackbarMessage = "教务同步完成：$summary",
                        )
                    }
                    persistCurrentState()
                }
                is CampusResult.Err -> {
                    appendSyncLog("移动教务 · 同步", false, res.error.userMessage)
                    _uiState.update {
                        it.copy(
                            isSyncing = false,
                            accounts = buildAccountSummaries(it.jwglLastSyncLabel, it.ucloudLastSyncLabel),
                            snackbarMessage = "教务同步失败：${res.error.userMessage}",
                        )
                    }
                    persistCurrentState()
                }
            }
        }
    }

    fun queryClassrooms(campusId: CampusId) {
        if (!_uiState.value.isJwglConnected) {
            showMessage("请先登录移动教务后再查询空教室")
            return
        }
        viewModelScope.launch {
            _uiState.update { it.copy(isLoadingClassrooms = true) }
            when (val res = repo.queryClassrooms(campusId)) {
                is CampusResult.Ok -> {
                    _uiState.update {
                        it.copy(
                            isLoadingClassrooms = false,
                            classrooms = it.classrooms + (campusId to res.value),
                            snackbarMessage = "${campusId.displayName}空教室已更新（${res.value.size} 个时段）",
                        )
                    }
                    persistCurrentState()
                }
                is CampusResult.Err -> {
                    _uiState.update {
                        it.copy(
                            isLoadingClassrooms = false,
                            snackbarMessage = "查询空教室失败：${res.error.userMessage}",
                        )
                    }
                }
            }
        }
    }

    // ─── Real UCloud Login, Sync, Patrol & R7 Submission ───────────────────

    fun signInUcloudWithTicket(ticket: String, onSuccess: () -> Unit) {
        if (_uiState.value.isAuthBusy) return
        viewModelScope.launch {
            _uiState.update { it.copy(isAuthBusy = true) }
            when (val res = repo.signInUcloudWithTicket(ticket)) {
                is CampusResult.Ok -> {
                    val s = res.value
                    appendSyncLog("教学云 · CAS 票据登录", true, "${s.realName.ifBlank { s.userName }} 登录成功")
                    _uiState.update {
                        it.copy(
                            isAuthBusy = false,
                            accounts = buildAccountSummaries(it.jwglLastSyncLabel, it.ucloudLastSyncLabel),
                            snackbarMessage = "教学云登录成功（${s.realName.ifBlank { s.userName }}），正在同步作业与课程…",
                        )
                    }
                    persistCurrentState()
                    onSuccess()
                    syncUcloud(manual = true)
                }
                is CampusResult.Err -> {
                    appendSyncLog("教学云 · CAS 票据登录", false, res.error.userMessage)
                    _uiState.update {
                        it.copy(
                            isAuthBusy = false,
                            snackbarMessage = "教学云票据换取失败：${res.error.userMessage}",
                        )
                    }
                    persistCurrentState()
                }
            }
        }
    }

    fun signInUcloudWithPassword(username: String, password: String, onSuccess: () -> Unit) {
        if (_uiState.value.isAuthBusy) return
        viewModelScope.launch {
            _uiState.update { it.copy(isAuthBusy = true) }
            when (val res = repo.signInUcloudWithPassword(username, password)) {
                is CampusResult.Ok -> {
                    val s = res.value
                    appendSyncLog("教学云 · 统一认证登录", true, "${s.realName.ifBlank { s.userName }} 登录成功")
                    _uiState.update {
                        it.copy(
                            isAuthBusy = false,
                            accounts = buildAccountSummaries(it.jwglLastSyncLabel, it.ucloudLastSyncLabel),
                            snackbarMessage = "教学云登录成功（${s.realName.ifBlank { s.userName }}），正在同步…",
                        )
                    }
                    persistCurrentState()
                    onSuccess()
                    syncUcloud(manual = true)
                }
                is CampusResult.Err -> {
                    appendSyncLog("教学云 · 统一认证登录", false, res.error.userMessage)
                    _uiState.update {
                        it.copy(
                            isAuthBusy = false,
                            snackbarMessage = res.error.userMessage,
                        )
                    }
                    persistCurrentState()
                }
            }
        }
    }

    fun logoutUcloud() {
        repo.logoutUcloud()
        _uiState.update {
            it.copy(
                goingSites = emptyList(),
                accounts = buildAccountSummaries(it.jwglLastSyncLabel, it.ucloudLastSyncLabel),
                snackbarMessage = "已退出教学云账号",
            )
        }
        persistCurrentState()
    }

    fun syncUcloud(manual: Boolean = true) {
        if (!_uiState.value.isUcloudConnected) {
            showMessage("请先登录教学云账号")
            return
        }
        viewModelScope.launch {
            _uiState.update { it.copy(isSyncing = true) }
            when (val res = repo.syncUcloudAll(manual = manual)) {
                is CampusResult.Ok -> {
                    val p = res.value
                    val now = LocalDateTime.now(RealCampusRepository.CAMPUS_ZONE)
                    val stamp = now.format(timeFmt)
                    // Reconcile undone list authoritatively:
                    // Keep previously-submitted/graded patrol history, while replacing the active NOT_SUBMITTED set
                    // with the fresh undoneList so items already submitted on web do not remain stuck as unsubmitted.
                    val existingById = _uiState.value.activities.associateBy { it.id }
                    val reconciled = LinkedHashMap<String, Activity>()
                    for (old in _uiState.value.activities) {
                        if (old.status == SubmitStatus.SUBMITTED || old.status == SubmitStatus.GRADED) {
                            reconciled[old.id] = old
                        }
                    }
                    for (act in p.undoneActivities) {
                        val old = existingById[act.id]
                        reconciled[act.id] = if (old != null) {
                            act.copy(
                                siteId = act.siteId.ifBlank { old.siteId },
                                courseName = act.courseName.ifBlank { old.courseName },
                                content = act.content.ifBlank { old.content },
                                attachments = act.attachments.ifEmpty { old.attachments },
                                rawFields = act.rawFields.ifEmpty { old.rawFields },
                                teachers = act.teachers.ifBlank { old.teachers },
                                chapterName = act.chapterName.ifBlank { old.chapterName },
                            )
                        } else act
                    }
                    val merged = reconciled.values.sortedWith(compareBy(nullsLast()) { it.dueTime })
                    val summary = "在修课程 ${p.courses.size} 门 · 未完成 ${p.undoneActivities.size} 项 · 正在上课 ${p.goingSites.size} 门"
                    appendSyncLog("教学云 · 同步未完成与课程", true, summary)
                    _uiState.update { state ->
                        state.copy(
                            now = now,
                            isSyncing = false,
                            ucloudCourses = if (p.courses.isNotEmpty()) p.courses else state.ucloudCourses,
                            goingSites = p.goingSites,
                            activities = merged,
                            ucloudLastSyncLabel = stamp,
                            accounts = buildAccountSummaries(state.jwglLastSyncLabel, stamp),
                            snackbarMessage = "教学云同步完成：$summary",
                        )
                    }
                    persistCurrentState()
                }
                is CampusResult.Err -> {
                    appendSyncLog("教学云 · 同步", false, res.error.userMessage)
                    _uiState.update {
                        it.copy(
                            isSyncing = false,
                            accounts = buildAccountSummaries(it.jwglLastSyncLabel, it.ucloudLastSyncLabel),
                            snackbarMessage = "教学云同步失败：${res.error.userMessage}",
                        )
                    }
                    persistCurrentState()
                }
            }
        }
    }

    fun syncAllConnected() {
        val jwgl = _uiState.value.isJwglConnected
        val ucloud = _uiState.value.isUcloudConnected
        if (!jwgl && !ucloud) {
            showMessage("尚未登录移动教务或教学云，请前往「我的」页面登录")
            return
        }
        if (jwgl) syncJwgl(manual = true)
        if (ucloud) syncUcloud(manual = true)
    }

    fun runWorksPatrol() {
        if (!_uiState.value.isUcloudConnected) {
            showMessage("请先登录教学云账号")
            return
        }
        if (_uiState.value.isLoadingPatrol) return
        viewModelScope.launch {
            _uiState.update { it.copy(isLoadingPatrol = true) }
            when (val res = repo.runWorksPatrol()) {
                is CampusResult.Ok -> {
                    val patrol = res.value
                    val byId = _uiState.value.activities.associateBy { it.id }.toMutableMap()
                    for (act in patrol.submitted + patrol.unsubmitted) {
                        val old = byId[act.id]
                        byId[act.id] = if (old != null) {
                            act.copy(
                                content = act.content.ifBlank { old.content },
                                attachments = act.attachments.ifEmpty { old.attachments },
                                rawFields = act.rawFields.ifEmpty { old.rawFields },
                            )
                        } else act
                    }
                    val summary = "扫描 ${patrol.courseCount} 门课程 · 已交 ${patrol.submitted.size} · 未交 ${patrol.unsubmitted.size} · 失败 ${patrol.failedCourses.size}"
                    appendSyncLog("教学云 · 全课作业巡检", patrol.failedCourses.isEmpty(), summary)
                    _uiState.update {
                        it.copy(
                            isLoadingPatrol = false,
                            patrolResult = patrol,
                            activities = byId.values.sortedWith(compareBy(nullsLast()) { a -> a.dueTime }),
                            snackbarMessage = summary,
                        )
                    }
                    persistCurrentState()
                }
                is CampusResult.Err -> {
                    appendSyncLog("教学云 · 全课作业巡检", false, res.error.userMessage)
                    _uiState.update {
                        it.copy(
                            isLoadingPatrol = false,
                            snackbarMessage = "全课巡检失败：${res.error.userMessage}",
                        )
                    }
                    persistCurrentState()
                }
            }
        }
    }

    fun refreshActivityDetail(activityId: String) {
        if (!_uiState.value.isUcloudConnected) return
        val existing = _uiState.value.activities.firstOrNull { it.id == activityId }
        // `/ykt-site/work/detail` is only for HOMEWORK; quizzes & surveys do not have a work detail endpoint
        if (existing != null && existing.type != ActivityType.HOMEWORK) {
            return
        }
        viewModelScope.launch {
            _uiState.update { it.copy(loadingActivityId = activityId) }
            when (val res = repo.loadActivityDetail(activityId)) {
                is CampusResult.Ok -> {
                    val fresh = res.value
                    _uiState.update { state ->
                        val exists = state.activities.any { it.id == activityId }
                        val updated = if (exists) {
                            state.activities.map { old ->
                                if (old.id == activityId) {
                                    fresh.copy(
                                        type = old.type,
                                        siteId = fresh.siteId.ifBlank { old.siteId },
                                        courseName = fresh.courseName.ifBlank { old.courseName },
                                        teachers = fresh.teachers.ifBlank { old.teachers },
                                        chapterName = fresh.chapterName.ifBlank { old.chapterName },
                                        title = fresh.title.ifBlank { old.title },
                                    )
                                } else old
                            }
                        } else state.activities + fresh
                        state.copy(loadingActivityId = null, activities = updated)
                    }
                    persistCurrentState()
                }
                is CampusResult.Err -> {
                    _uiState.update {
                        it.copy(
                            loadingActivityId = null,
                            snackbarMessage = "详情刷新失败：${res.error.userMessage}",
                        )
                    }
                }
            }
        }
    }

    suspend fun resolveAttachmentUrls(resourceId: String): CampusResult<Pair<String, String>> =
        repo.resolveAttachmentUrls(resourceId)

    suspend fun loadAttachmentBytes(attachment: ActivityAttachment): CampusResult<ByteArray> {
        var url = attachment.bestDownloadUrl
        if (url.isBlank()) {
            when (val r = repo.resolveAttachmentUrls(attachment.id)) {
                is CampusResult.Ok -> url = r.value.second.ifBlank { r.value.first }
                is CampusResult.Err -> return r
            }
        }
        if (url.isBlank()) {
            return CampusResult.Err(CampusError.Upstream(404, null, "该附件缺少可用的下载地址"))
        }
        return repo.downloadAttachment(url)
    }

    fun downloadAttachmentToUri(attachment: ActivityAttachment, targetUri: Uri) {
        val resolver = getApplication<Application>().contentResolver
        viewModelScope.launch {
            showMessage("正在下载「${attachment.name}」…")
            when (val res = loadAttachmentBytes(attachment)) {
                is CampusResult.Ok -> {
                    val saved = withContext(Dispatchers.IO) {
                        runCatching {
                            resolver.openOutputStream(targetUri)?.use { out ->
                                out.write(res.value)
                            }
                        }.isSuccess
                    }
                    showMessage(if (saved) "附件已保存（${formatByteSize(res.value.size.toLong())}）" else "保存附件到本地失败")
                }
                is CampusResult.Err -> {
                    showMessage("下载失败：${res.error.userMessage}")
                }
            }
        }
    }

    /** One-tap save original attachment directly into phone `Downloads/BUPTLife/` (API 29+ via MediaStore). */
    fun saveAttachmentToDownloads(attachment: ActivityAttachment) {
        val app = getApplication<Application>()
        val resolver = app.contentResolver
        viewModelScope.launch {
            showMessage("正在下载「${attachment.name}」…")
            when (val res = loadAttachmentBytes(attachment)) {
                is CampusResult.Ok -> {
                    val ext = attachment.ext.ifBlank { attachment.name.substringAfterLast('.', "") }
                    val safeName = attachment.name
                        .replace(Regex("""[\\/:*?"<>|]"""), "_")
                        .ifBlank { "${attachment.id}.${ext.ifBlank { "bin" }}" }
                    val mime = inferMimeFromName(safeName)
                    val savedOk = withContext(Dispatchers.IO) {
                        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                            runCatching {
                                val values = ContentValues().apply {
                                    put(MediaStore.Downloads.DISPLAY_NAME, safeName)
                                    put(MediaStore.Downloads.MIME_TYPE, mime)
                                    put(MediaStore.Downloads.RELATIVE_PATH, "${Environment.DIRECTORY_DOWNLOADS}/BUPTLife")
                                    put(MediaStore.Downloads.IS_PENDING, 1)
                                }
                                val uri = resolver.insert(MediaStore.Downloads.EXTERNAL_CONTENT_URI, values)
                                    ?: error("MediaStore insert failed")
                                resolver.openOutputStream(uri)?.use { out -> out.write(res.value) }
                                    ?: error("Cannot open MediaStore stream")
                                values.clear()
                                values.put(MediaStore.Downloads.IS_PENDING, 0)
                                resolver.update(uri, values, null, null)
                                true
                            }.getOrDefault(false)
                        } else {
                            false
                        }
                    }
                    showMessage(
                        if (savedOk) "已保存到手机下载目录：Downloads/BUPTLife/$safeName（${formatByteSize(res.value.size.toLong())}）"
                        else "直接保存失败，请点击「另存为」选择保存位置",
                    )
                }
                is CampusResult.Err -> showMessage("下载失败：${res.error.userMessage}")
            }
        }
    }

    private fun formatByteSize(bytes: Long): String = when {
        bytes < 1024L -> "$bytes B"
        bytes < 1024L * 1024L -> "${bytes / 1024L} KB"
        else -> String.format(java.util.Locale.ROOT, "%.1f MB", bytes.toDouble() / (1024.0 * 1024.0))
    }

    private fun inferMimeFromName(filename: String): String = when (filename.substringAfterLast('.', "").lowercase(java.util.Locale.ROOT)) {
        "pdf" -> "application/pdf"
        "doc" -> "application/msword"
        "docx" -> "application/vnd.openxmlformats-officedocument.wordprocessingml.document"
        "ppt" -> "application/vnd.ms-powerpoint"
        "pptx" -> "application/vnd.openxmlformats-officedocument.presentationml.presentation"
        "xls" -> "application/vnd.ms-excel"
        "xlsx" -> "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet"
        "png" -> "image/png"
        "jpg", "jpeg" -> "image/jpeg"
        "webp" -> "image/webp"
        "gif" -> "image/gif"
        "txt", "log" -> "text/plain"
        "md" -> "text/markdown"
        "csv" -> "text/csv"
        "json" -> "application/json"
        "zip" -> "application/zip"
        "rar" -> "application/vnd.rar"
        "7z" -> "application/x-7z-compressed"
        else -> "application/octet-stream"
    }

    // ─── R7 Real Submission Flow ────────────────────────────────────────────

    fun beginSubmissionDraft(assignmentId: String) {
        val accountId = vault.read()?.userId ?: ""
        val existing = _uiState.value.activeSubmission
        if (existing != null && existing.assignmentId == assignmentId && existing.accountId == accountId) {
            return
        }
        _uiState.update {
            it.copy(
                activeSubmission = SubmissionSession(
                    assignmentId = assignmentId,
                    accountId = accountId,
                    stage = SubmissionStage.DRAFT,
                ),
            )
        }
    }

    fun updateSubmissionContent(content: String) {
        _uiState.update { s ->
            s.copy(activeSubmission = s.activeSubmission?.copy(content = content, lastError = null))
        }
    }

    fun attachLocalFileFromUri(uri: Uri) {
        val resolver = getApplication<Application>().contentResolver
        viewModelScope.launch {
            val readResult = withContext(Dispatchers.IO) {
                readBoundedFromContentResolver(resolver, uri, UcloudClient.MAX_ATTACHMENT_BYTES)
            }
            when (readResult) {
                is CampusResult.Ok -> {
                    val file = readResult.value
                    _uiState.update { s ->
                        val cur = s.activeSubmission ?: return@update s
                        s.copy(
                            activeSubmission = cur.copy(files = cur.files + file, lastError = null),
                            snackbarMessage = "已添加本机附件「${file.filename}」（${file.bytes.size / 1024} KB）",
                        )
                    }
                }
                is CampusResult.Err -> showMessage(readResult.error.userMessage)
            }
        }
    }

    fun removeDraftFile(index: Int) {
        _uiState.update { s ->
            val cur = s.activeSubmission ?: return@update s
            if (index !in cur.files.indices) return@update s
            val next = cur.files.toMutableList().apply { removeAt(index) }
            s.copy(activeSubmission = cur.copy(files = next))
        }
    }

    fun proceedToSubmissionConfirm() {
        val cur = _uiState.value.activeSubmission ?: return
        when (val res = repo.submissionCoordinator.requestConfirmation(cur)) {
            is CampusResult.Ok -> _uiState.update { it.copy(activeSubmission = res.value) }
            is CampusResult.Err -> showMessage(res.error.userMessage)
        }
    }

    fun returnToSubmissionDraft() {
        _uiState.update { s ->
            val cur = s.activeSubmission ?: return@update s
            if (cur.stage == SubmissionStage.UNKNOWN) return@update s // R7 forbids skipping verify
            s.copy(activeSubmission = cur.copy(stage = SubmissionStage.DRAFT, lastError = null))
        }
    }

    fun confirmAndSubmitAssignment() {
        val cur = _uiState.value.activeSubmission ?: return
        if (_uiState.value.isSubmitting) return
        if (!_uiState.value.isUcloudConnected) {
            showMessage("请先登录教学云后再提交作业")
            return
        }
        viewModelScope.launch {
            _uiState.update { it.copy(isSubmitting = true) }
            val result = repo.submitAssignment(cur)
            val now = LocalDateTime.now(RealCampusRepository.CAMPUS_ZONE)
            when (result.stage) {
                SubmissionStage.SUCCEEDED -> {
                    appendSyncLog("教学云 · 作业提交", true, "作业 ${result.assignmentId} 提交成功（${result.files.size} 个附件）")
                    _uiState.update { state ->
                        state.copy(
                            isSubmitting = false,
                            activeSubmission = result,
                            activities = state.activities.map { a ->
                                if (a.id == result.assignmentId) {
                                    a.copy(status = SubmitStatus.SUBMITTED, submitTime = now)
                                } else a
                            },
                            snackbarMessage = "作业提交成功",
                        )
                    }
                    persistCurrentState()
                    refreshActivityDetail(result.assignmentId)
                }
                SubmissionStage.UNKNOWN -> {
                    appendSyncLog("教学云 · 作业提交状态待确认", false, "网络超时，等待回查提交结果")
                    _uiState.update {
                        it.copy(
                            isSubmitting = false,
                            activeSubmission = result,
                            snackbarMessage = "网络超时，请点击「回查提交状态」确认是否已成功提交",
                        )
                    }
                    persistCurrentState()
                }
                else -> {
                    val err = result.lastError?.userMessage ?: "提交失败"
                    appendSyncLog("教学云 · 作业提交", false, err)
                    _uiState.update {
                        it.copy(
                            isSubmitting = false,
                            activeSubmission = result,
                            snackbarMessage = "提交失败：$err",
                        )
                    }
                    persistCurrentState()
                }
            }
        }
    }

    fun verifyUnknownSubmission() {
        val cur = _uiState.value.activeSubmission ?: return
        if (_uiState.value.isSubmitting) return
        viewModelScope.launch {
            _uiState.update { it.copy(isSubmitting = true) }
            val verified = repo.verifyUnknownSubmission(cur)
            val now = LocalDateTime.now(RealCampusRepository.CAMPUS_ZONE)
            if (verified.stage == SubmissionStage.SUCCEEDED) {
                appendSyncLog("教学云 · 提交回查", true, "已核实作业 ${verified.assignmentId} 提交成功")
                _uiState.update { state ->
                    state.copy(
                        isSubmitting = false,
                        activeSubmission = verified,
                        activities = state.activities.map { a ->
                            if (a.id == verified.assignmentId) a.copy(status = SubmitStatus.SUBMITTED, submitTime = now) else a
                        },
                        snackbarMessage = "回查确认：作业已成功提交",
                    )
                }
                persistCurrentState()
            } else {
                val msg = verified.lastError?.userMessage ?: "回查未确认成功"
                appendSyncLog("教学云 · 提交回查", false, msg)
                _uiState.update {
                    it.copy(
                        isSubmitting = false,
                        activeSubmission = verified,
                        snackbarMessage = msg,
                    )
                }
                persistCurrentState()
            }
        }
    }

    private fun readBoundedFromContentResolver(
        resolver: ContentResolver,
        uri: Uri,
        maxBytes: Long,
    ): CampusResult<PendingUploadFile> {
        var displayName = "attachment.bin"
        resolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME, OpenableColumns.SIZE), null, null, null)?.use { c ->
            if (c.moveToFirst()) {
                val nameIdx = c.getColumnIndex(OpenableColumns.DISPLAY_NAME)
                if (nameIdx >= 0) displayName = c.getString(nameIdx)?.takeIf { it.isNotBlank() } ?: displayName
                val sizeIdx = c.getColumnIndex(OpenableColumns.SIZE)
                if (sizeIdx >= 0 && !c.isNull(sizeIdx)) {
                    val declared = c.getLong(sizeIdx)
                    if (declared > maxBytes) {
                        return CampusResult.Err(io.github.yukinoshelly.buptlife.core.common.CampusError.FileTooLarge(maxBytes))
                    }
                }
            }
        }
        val rawMime = resolver.getType(uri)
        val mime = if (rawMime.isNullOrBlank() || rawMime == "application/octet-stream") {
            inferMimeFromName(displayName)
        } else {
            rawMime
        }
        return try {
            val out = ByteArrayOutputStream()
            resolver.openInputStream(uri)?.use { stream ->
                val buf = ByteArray(8192)
                var total = 0L
                while (true) {
                    val n = stream.read(buf)
                    if (n == -1) break
                    total += n
                    if (total > maxBytes) {
                        return CampusResult.Err(io.github.yukinoshelly.buptlife.core.common.CampusError.FileTooLarge(maxBytes))
                    }
                    out.write(buf, 0, n)
                }
            } ?: return CampusResult.Err(io.github.yukinoshelly.buptlife.core.common.CampusError.Parse("file", "无法读取选中的文件"))
            CampusResult.Ok(PendingUploadFile(displayName, mime, out.toByteArray()))
        } catch (_: Exception) {
            CampusResult.Err(io.github.yukinoshelly.buptlife.core.common.CampusError.Parse("file", "读取本机文件失败"))
        }
    }

    // ─── Timetable, ICS Export, Todo, Ledger, CSV, Sport ────────────────────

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
        persistCurrentState()
    }

    fun addLocalCourse(name: String, teacher: String, room: String, day: DayOfWeek, startSec: Int, endSec: Int) {
        val id = "local-${UUID.randomUUID().toString().take(6)}"
        val sTime = BuptBellSchedule.sections.firstOrNull { it.section == startSec }?.start ?: LocalTime.of(18, 30)
        val eTime = BuptBellSchedule.sections.firstOrNull { it.section == endSec }?.end ?: LocalTime.of(20, 5)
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
        persistCurrentState()
    }

    fun exportTimetableIcsToUri(targetUri: Uri) {
        val s = _uiState.value
        if (s.courses.isEmpty()) {
            showMessage("当前课表为空，无法导出 .ics")
            return
        }
        when (val res = repo.exportTimetableIcs(s.term, s.courses)) {
            is CampusResult.Ok -> {
                val resolver = getApplication<Application>().contentResolver
                viewModelScope.launch(Dispatchers.IO) {
                    val ok = runCatching {
                        resolver.openOutputStream(targetUri)?.use { out ->
                            out.write(res.value.toByteArray(Charsets.UTF_8))
                        }
                    }.isSuccess
                    showMessage(if (ok) "课表 .ics 导出成功" else "写入 .ics 文件失败")
                }
            }
            is CampusResult.Err -> showMessage(res.error.userMessage)
        }
    }

    fun addTodo(title: String, note: String, isEvent: Boolean, start: LocalTime? = null, end: LocalTime? = null) {
        val now = LocalDateTime.now(RealCampusRepository.CAMPUS_ZONE)
        val item = TodoItem(
            id = "todo-${UUID.randomUUID().toString().take(6)}",
            title = title.trim(),
            note = note.trim(),
            kind = if (isEvent) TodoKind.EVENT else TodoKind.TASK,
            date = now.toLocalDate(),
            startTime = if (isEvent) start ?: LocalTime.of(19, 0) else null,
            endTime = if (isEvent) end ?: LocalTime.of(20, 0) else null,
            dueTime = if (!isEvent) now.plusHours(6) else null,
            origin = TodoOrigin.USER,
        )
        _uiState.update {
            it.copy(
                now = now,
                todos = listOf(item) + it.todos,
                snackbarMessage = "已添加「${item.title}」",
            )
        }
        persistCurrentState()
    }

    fun toggleTodoDone(todoId: String) {
        _uiState.update { state ->
            state.copy(todos = state.todos.map { if (it.id == todoId) it.copy(done = !it.done) else it })
        }
        persistCurrentState()
    }

    fun addStudyPlan(room: String, start: LocalTime, end: LocalTime) {
        val now = LocalDateTime.now(RealCampusRepository.CAMPUS_ZONE)
        val item = TodoItem(
            id = "study-${UUID.randomUUID().toString().take(6)}",
            title = "自习 · $room",
            note = "由空教室查询一键加入",
            kind = TodoKind.EVENT,
            date = now.toLocalDate(),
            startTime = start,
            endTime = end,
            origin = TodoOrigin.STUDY_PLAN,
        )
        _uiState.update {
            it.copy(
                now = now,
                todos = it.todos + item,
                snackbarMessage = "已将「自习 · $room」加入今日时间线",
            )
        }
        persistCurrentState()
    }

    fun addLedgerEntry(type: EntryType, category: String, amountCents: Long, note: String) {
        val now = LocalDateTime.now(RealCampusRepository.CAMPUS_ZONE)
        val nextId = (_uiState.value.ledgerEntries.maxOfOrNull { it.id } ?: 0L) + 1L
        val entry = LedgerEntry(nextId, type, category, amountCents, now.toLocalDate(), note.trim())
        _uiState.update {
            it.copy(
                now = now,
                ledgerEntries = listOf(entry) + it.ledgerEntries,
                snackbarMessage = "已记录 $category ${formatCents(amountCents)}",
            )
        }
        persistCurrentState()
    }

    fun deleteLedgerEntry(id: Long) {
        _uiState.update { state ->
            state.copy(
                ledgerEntries = state.ledgerEntries.filterNot { it.id == id },
                snackbarMessage = "已删除该条账目",
            )
        }
        persistCurrentState()
    }

    fun setMonthlyBudgetCents(cents: Long) {
        _uiState.update {
            it.copy(
                monthlyBudgetCents = cents.coerceAtLeast(0L),
                snackbarMessage = if (cents > 0L) "已设置月度预算 ${formatCents(cents)}" else "已清除月度预算",
            )
        }
        persistCurrentState()
    }

    fun addRecurringExpense(name: String, amountCents: Long, dayOfMonth: Int, category: String) {
        val rec = RecurringExpense(
            id = "rec-${UUID.randomUUID().toString().take(6)}",
            name = name.trim(),
            amountCents = amountCents,
            dayOfMonth = dayOfMonth.coerceIn(1, 31),
            category = category.ifBlank { "固定支出" },
            remind = true,
        )
        _uiState.update {
            it.copy(
                recurringExpenses = it.recurringExpenses + rec,
                snackbarMessage = "已添加固定支出「${rec.name}」",
            )
        }
        persistCurrentState()
    }

    fun deleteRecurringExpense(id: String) {
        _uiState.update { state ->
            state.copy(
                recurringExpenses = state.recurringExpenses.filterNot { it.id == id },
                snackbarMessage = "已删除固定支出",
            )
        }
        persistCurrentState()
    }

    fun importLedgerCsvFromUri(uri: Uri) {
        val resolver = getApplication<Application>().contentResolver
        viewModelScope.launch {
            val bytes = withContext(Dispatchers.IO) {
                runCatching { resolver.openInputStream(uri)?.use { it.readBytes() } }.getOrNull()
            }
            if (bytes == null) {
                showMessage("读取 CSV 文件失败")
                return@launch
            }
            val parsed = repo.importLedgerCsv(bytes)
            if (parsed.entries.isEmpty()) {
                showMessage("未解析到有效账目（跳过 ${parsed.skippedRows} 行）")
                return@launch
            }
            _uiState.update { state ->
                var nextId = (state.ledgerEntries.maxOfOrNull { it.id } ?: 0L) + 1L
                val reindexed = parsed.entries.map { it.copy(id = nextId++) }
                state.copy(
                    ledgerEntries = reindexed + state.ledgerEntries,
                    snackbarMessage = "已导入 ${reindexed.size} 笔账目（${parsed.detectedCharset}，跳过 ${parsed.skippedRows} 行）",
                )
            }
            persistCurrentState()
        }
    }

    fun exportLedgerCsvToUri(uri: Uri) {
        val entries = _uiState.value.ledgerEntries
        if (entries.isEmpty()) {
            showMessage("暂无账目可导出")
            return
        }
        val bytes = repo.exportLedgerCsv(entries)
        val resolver = getApplication<Application>().contentResolver
        viewModelScope.launch(Dispatchers.IO) {
            val ok = runCatching {
                resolver.openOutputStream(uri)?.use { it.write(bytes) }
            }.isSuccess
            showMessage(if (ok) "已导出 ${entries.size} 笔账目 CSV" else "写入 CSV 文件失败")
        }
    }

    fun addSportRecord(type: String, minutes: Int, note: String) {
        val now = LocalDateTime.now(RealCampusRepository.CAMPUS_ZONE)
        val rec = SportRecord(
            id = "sp-${UUID.randomUUID().toString().take(6)}",
            type = type.ifBlank { "跑步" },
            date = now.toLocalDate(),
            minutes = minutes.coerceIn(5, 300),
            distanceMeters = null,
            note = note.trim(),
        )
        _uiState.update {
            it.copy(
                now = now,
                sportRecords = listOf(rec) + it.sportRecords,
                snackbarMessage = "已记录运动：${rec.type} ${rec.minutes} 分钟",
            )
        }
        persistCurrentState()
    }

    fun updateSportGoal(weeklyMinutes: Int, weeklySessions: Int) {
        _uiState.update {
            it.copy(
                sportGoal = SportGoal(weeklyMinutes.coerceIn(10, 2000), weeklySessions.coerceIn(1, 21)),
                snackbarMessage = "已更新每周运动目标",
            )
        }
        persistCurrentState()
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

    fun refreshClock() = refreshClockAndAccounts()
}
