package io.github.yukinoshelly.buptlife

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.CalendarMonth
import androidx.compose.material.icons.rounded.Checklist
import androidx.compose.material.icons.rounded.Explore
import androidx.compose.material.icons.rounded.Today
import androidx.compose.material3.DrawerValue
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalNavigationDrawer
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationBarItemDefaults
import androidx.compose.material3.NavigationRail
import androidx.compose.material3.NavigationRailItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.rememberDrawerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import io.github.yukinoshelly.buptlife.core.designsystem.theme.BlTheme
import io.github.yukinoshelly.buptlife.feature.life.ClassroomsScreen
import io.github.yukinoshelly.buptlife.feature.life.GradesScreen
import io.github.yukinoshelly.buptlife.feature.life.LedgerScreen
import io.github.yukinoshelly.buptlife.feature.life.LifeScreen
import io.github.yukinoshelly.buptlife.feature.life.SportScreen
import io.github.yukinoshelly.buptlife.feature.me.AccountNavigationDrawerSheet
import io.github.yukinoshelly.buptlife.feature.me.GatewayConfigScreen
import io.github.yukinoshelly.buptlife.feature.me.PreferencesScreen
import io.github.yukinoshelly.buptlife.feature.me.SyncCenterScreen
import io.github.yukinoshelly.buptlife.feature.me.UcloudLoginScreen
import io.github.yukinoshelly.buptlife.feature.timetable.TimetableScreen
import io.github.yukinoshelly.buptlife.feature.today.TodayScreen
import io.github.yukinoshelly.buptlife.feature.todo.ActivityDetailScreen
import io.github.yukinoshelly.buptlife.feature.todo.ActivitySubmitScreen
import io.github.yukinoshelly.buptlife.feature.todo.AttachmentPreviewScreen
import io.github.yukinoshelly.buptlife.feature.todo.TodoScreen
import io.github.yukinoshelly.buptlife.feature.todo.UcloudCoursesScreen
import io.github.yukinoshelly.buptlife.feature.todo.WorksPatrolScreen
import kotlinx.coroutines.launch
import java.time.LocalTime

enum class MainTab(val label: String, val icon: ImageVector) {
    TODAY("今天", Icons.Rounded.Today),
    TIMETABLE("课表", Icons.Rounded.CalendarMonth),
    TODO("待办", Icons.Rounded.Checklist),
    LIFE("生活", Icons.Rounded.Explore),
}

sealed interface SubRoute {
    data class ActivityDetail(val id: String) : SubRoute
    data class ActivitySubmit(val id: String) : SubRoute
    data class AttachmentPreview(val activityId: String, val attachmentId: String) : SubRoute
    data object WorksPatrol : SubRoute
    data object UcloudCourses : SubRoute
    data object Ledger : SubRoute
    data object Sport : SubRoute
    data object Grades : SubRoute
    data class Classrooms(val start: LocalTime? = null, val end: LocalTime? = null) : SubRoute
    data object UcloudLogin : SubRoute
    data object GatewayConfig : SubRoute
    data object SyncCenter : SubRoute
    data object Preferences : SubRoute
}

@Composable
fun BuptLifeAppRoot(vm: AppViewModel = viewModel()) {
    val state by vm.uiState.collectAsStateWithLifecycle()
    val snackbarHostState = remember { SnackbarHostState() }
    var currentTab by remember { mutableStateOf(MainTab.TODAY) }
    val backStack = remember { mutableStateListOf<SubRoute>() }
    val drawerState = rememberDrawerState(initialValue = DrawerValue.Closed)
    val scope = rememberCoroutineScope()
    val openDrawer: () -> Unit = { scope.launch { drawerState.open() } }
    val closeDrawer: () -> Unit = { scope.launch { drawerState.close() } }

    LaunchedEffect(state.snackbarMessage) {
        val msg = state.snackbarMessage
        if (msg != null) {
            snackbarHostState.showSnackbar(msg)
            vm.consumeSnackbar()
        }
    }

    BlTheme(
        themeMode = state.settings.themeMode,
        dynamicColor = state.settings.dynamicColor,
    ) {
        val activeSub = backStack.lastOrNull()
        ModalNavigationDrawer(
            drawerState = drawerState,
            gesturesEnabled = activeSub == null,
            drawerContent = {
                AccountNavigationDrawerSheet(
                    state = state,
                    onCloseDrawer = closeDrawer,
                    onLoginJwgl = vm::loginJwgl,
                    onLogoutJwgl = vm::logoutJwgl,
                    onSyncJwgl = { vm.syncJwgl(manual = true) },
                    onOpenUcloudWebViewLogin = { backStack.add(SubRoute.UcloudLogin) },
                    onLoginUcloudPassword = vm::signInUcloudWithPassword,
                    onLogoutUcloud = vm::logoutUcloud,
                    onSyncUcloud = { vm.syncUcloud(manual = true) },
                    onSyncAll = vm::syncAllConnected,
                    onOpenSyncCenter = { backStack.add(SubRoute.SyncCenter) },
                    onOpenWorksPatrol = { backStack.add(SubRoute.WorksPatrol) },
                    onOpenClassrooms = { backStack.add(SubRoute.Classrooms()) },
                    onOpenGatewayConfig = { backStack.add(SubRoute.GatewayConfig) },
                    onOpenPreferences = { backStack.add(SubRoute.Preferences) },
                )
            },
        ) {
            BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
                val useRail = maxWidth >= 600.dp

                Scaffold(
                    containerColor = MaterialTheme.colorScheme.background,
                    snackbarHost = { SnackbarHost(snackbarHostState) },
                    bottomBar = {
                        if (!useRail && activeSub == null) {
                            NavigationBar(
                                containerColor = MaterialTheme.colorScheme.surfaceContainer,
                                tonalElevation = 0.dp,
                            ) {
                                MainTab.entries.forEach { tab ->
                                    NavigationBarItem(
                                        selected = currentTab == tab,
                                        onClick = {
                                            currentTab = tab
                                            vm.refreshClock()
                                        },
                                        icon = { Icon(tab.icon, contentDescription = tab.label) },
                                        label = { Text(tab.label) },
                                        colors = NavigationBarItemDefaults.colors(
                                            selectedIconColor = MaterialTheme.colorScheme.primary,
                                            selectedTextColor = MaterialTheme.colorScheme.primary,
                                            indicatorColor = MaterialTheme.colorScheme.primaryContainer,
                                        ),
                                    )
                                }
                            }
                        }
                    },
                ) { innerPadding ->
                    Row(modifier = Modifier.fillMaxSize().padding(innerPadding)) {
                        if (useRail && activeSub == null) {
                            NavigationRail(containerColor = MaterialTheme.colorScheme.surfaceContainer) {
                                MainTab.entries.forEach { tab ->
                                    NavigationRailItem(
                                        selected = currentTab == tab,
                                        onClick = {
                                            currentTab = tab
                                            vm.refreshClock()
                                        },
                                        icon = { Icon(tab.icon, contentDescription = tab.label) },
                                        label = { Text(tab.label) },
                                    )
                                }
                            }
                        }

                        Box(modifier = Modifier.weight(1f).fillMaxSize()) {
                            if (activeSub != null) {
                                val pop: () -> Unit = { if (backStack.isNotEmpty()) backStack.removeAt(backStack.lastIndex) }
                                when (activeSub) {
                                    is SubRoute.ActivityDetail -> {
                                        val act = state.activities.firstOrNull { it.id == activeSub.id }
                                        if (act != null) {
                                            ActivityDetailScreen(
                                                activity = act,
                                                state = state,
                                                onBack = pop,
                                                onRefreshDetail = vm::refreshActivityDetail,
                                                onStartSubmit = { backStack.add(SubRoute.ActivitySubmit(it)) },
                                                onPreviewAttachment = { att ->
                                                    backStack.add(SubRoute.AttachmentPreview(act.id, att.id))
                                                },
                                                onSaveAttachmentToDownloads = vm::saveAttachmentToDownloads,
                                                onDownloadAttachment = vm::downloadAttachmentToUri,
                                            )
                                        } else pop()
                                    }

                                    is SubRoute.AttachmentPreview -> {
                                        val att = state.activities
                                            .firstOrNull { it.id == activeSub.activityId }
                                            ?.attachments
                                            ?.firstOrNull { it.id == activeSub.attachmentId }
                                        if (att != null) {
                                            AttachmentPreviewScreen(
                                                attachment = att,
                                                onBack = pop,
                                                onLoadBytes = vm::loadAttachmentBytes,
                                                onResolveUrls = vm::resolveAttachmentUrls,
                                                onSaveToDownloads = vm::saveAttachmentToDownloads,
                                                onSaveToUri = vm::downloadAttachmentToUri,
                                                onShowMessage = vm::showMessage,
                                            )
                                        } else pop()
                                    }

                                    is SubRoute.ActivitySubmit -> {
                                        val act = state.activities.firstOrNull { it.id == activeSub.id }
                                        if (act != null) {
                                            ActivitySubmitScreen(
                                                activity = act,
                                                state = state,
                                                onBack = pop,
                                                onBeginDraft = vm::beginSubmissionDraft,
                                                onUpdateContent = vm::updateSubmissionContent,
                                                onAttachFile = vm::attachLocalFileFromUri,
                                                onRemoveFile = vm::removeDraftFile,
                                                onProceedConfirm = vm::proceedToSubmissionConfirm,
                                                onBackToDraft = vm::returnToSubmissionDraft,
                                                onConfirmSubmit = vm::confirmAndSubmitAssignment,
                                                onVerifyUnknown = vm::verifyUnknownSubmission,
                                            )
                                        } else pop()
                                    }

                                    SubRoute.WorksPatrol -> WorksPatrolScreen(
                                        state = state,
                                        onBack = pop,
                                        onRunPatrol = vm::runWorksPatrol,
                                        onOpenUcloudLogin = {
                                            pop()
                                            openDrawer()
                                        },
                                        onOpenActivity = { backStack.add(SubRoute.ActivityDetail(it)) },
                                    )

                                    SubRoute.UcloudCourses -> UcloudCoursesScreen(
                                        state = state,
                                        onBack = pop,
                                        onSyncUcloud = { vm.syncUcloud(manual = true) },
                                        onOpenUcloudLogin = {
                                            pop()
                                            openDrawer()
                                        },
                                        onOpenActivity = { backStack.add(SubRoute.ActivityDetail(it)) },
                                    )

                                    SubRoute.Ledger -> LedgerScreen(
                                        state = state,
                                        onBack = pop,
                                        onAddEntry = vm::addLedgerEntry,
                                        onDeleteEntry = vm::deleteLedgerEntry,
                                        onSetBudget = vm::setMonthlyBudgetCents,
                                        onAddRecurring = vm::addRecurringExpense,
                                        onDeleteRecurring = vm::deleteRecurringExpense,
                                        onImportCsv = vm::importLedgerCsvFromUri,
                                        onExportCsv = vm::exportLedgerCsvToUri,
                                    )

                                    SubRoute.Sport -> SportScreen(
                                        state = state,
                                        onBack = pop,
                                        onAddSport = vm::addSportRecord,
                                        onUpdateGoal = vm::updateSportGoal,
                                    )

                                    SubRoute.Grades -> GradesScreen(
                                        state = state,
                                        onBack = pop,
                                        onToggleGrade = vm::toggleGradeSelection,
                                        onSyncJwgl = { vm.syncJwgl(manual = true) },
                                        onOpenJwglLogin = {
                                            pop()
                                            openDrawer()
                                        },
                                    )

                                    is SubRoute.Classrooms -> ClassroomsScreen(
                                        state = state,
                                        initialStart = activeSub.start,
                                        initialEnd = activeSub.end,
                                        onBack = pop,
                                        onQueryCampus = vm::queryClassrooms,
                                        onOpenJwglLogin = {
                                            pop()
                                            openDrawer()
                                        },
                                        onAddStudyPlan = { room, s, e ->
                                            vm.addStudyPlan(room, s, e)
                                            pop()
                                        },
                                    )

                                    SubRoute.UcloudLogin -> UcloudLoginScreen(
                                        state = state,
                                        onBack = pop,
                                        onSaveOcr = vm::setOcrConfig,
                                        onTicketCaptured = { ticket ->
                                            vm.signInUcloudWithTicket(ticket, onSuccess = pop)
                                        },
                                        onPasswordLogin = { user, pwd ->
                                            vm.signInUcloudWithPassword(user, pwd, onSuccess = pop)
                                        },
                                    )

                                    SubRoute.GatewayConfig -> GatewayConfigScreen(
                                        state = state,
                                        onBack = pop,
                                        onSave = { mode, url ->
                                            vm.setConnectionMode(mode, url)
                                            pop()
                                        },
                                    )

                                    SubRoute.SyncCenter -> SyncCenterScreen(
                                        state = state,
                                        onBack = pop,
                                        onSyncAll = vm::syncAllConnected,
                                    )

                                    SubRoute.Preferences -> PreferencesScreen(
                                        state = state,
                                        onBack = pop,
                                        onSetThemeMode = vm::setThemeMode,
                                        onSetShowWeekend = vm::setShowWeekend,
                                        onSetShowGhostCourses = vm::setShowGhostCourses,
                                        onSaveOcr = vm::setOcrConfig,
                                    )
                                }
                            } else {
                                when (currentTab) {
                                    MainTab.TODAY -> TodayScreen(
                                        state = state,
                                        onOpenDrawer = openDrawer,
                                        onRefreshAll = vm::syncAllConnected,
                                        onOpenActivity = { backStack.add(SubRoute.ActivityDetail(it)) },
                                        onOpenTodoTab = { currentTab = MainTab.TODO },
                                        onOpenTimetableTab = { currentTab = MainTab.TIMETABLE },
                                        onOpenClassrooms = { s, e -> backStack.add(SubRoute.Classrooms(s, e)) },
                                        onOpenLedger = { backStack.add(SubRoute.Ledger) },
                                        onOpenUcloudCourses = { backStack.add(SubRoute.UcloudCourses) },
                                        onQuickAddTodo = { currentTab = MainTab.TODO },
                                    )

                                    MainTab.TIMETABLE -> TimetableScreen(
                                        state = state,
                                        onOpenDrawer = openDrawer,
                                        onSelectWeek = vm::selectWeek,
                                        onToggleView = vm::toggleTimetableView,
                                        onUpdateCourseColor = vm::updateCourseColor,
                                        onAddLocalCourse = vm::addLocalCourse,
                                        onSyncJwgl = { vm.syncJwgl(manual = true) },
                                        onOpenAccountDrawer = openDrawer,
                                        onExportIcs = vm::exportTimetableIcsToUri,
                                        onOpenUcloudCourses = { backStack.add(SubRoute.UcloudCourses) },
                                    )

                                    MainTab.TODO -> TodoScreen(
                                        state = state,
                                        onOpenDrawer = openDrawer,
                                        onRefreshUcloud = { vm.syncUcloud(manual = true) },
                                        onOpenActivity = { backStack.add(SubRoute.ActivityDetail(it)) },
                                        onOpenWorksPatrol = { backStack.add(SubRoute.WorksPatrol) },
                                        onOpenUcloudCourses = { backStack.add(SubRoute.UcloudCourses) },
                                        onToggleTodo = vm::toggleTodoDone,
                                        onAddTodo = { title, note, isEvent -> vm.addTodo(title, note, isEvent) },
                                    )

                                    MainTab.LIFE -> LifeScreen(
                                        state = state,
                                        onOpenDrawer = openDrawer,
                                        onOpenLedger = { backStack.add(SubRoute.Ledger) },
                                        onOpenSport = { backStack.add(SubRoute.Sport) },
                                        onOpenGrades = { backStack.add(SubRoute.Grades) },
                                        onOpenClassrooms = { backStack.add(SubRoute.Classrooms()) },
                                        onOpenWorksPatrol = { backStack.add(SubRoute.WorksPatrol) },
                                        onQuickAddExpense = vm::addLedgerEntry,
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}
