package io.github.yukinoshelly.buptlife.feature.todo

import android.net.Uri
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.Assignment
import androidx.compose.material.icons.automirrored.rounded.FactCheck
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.AttachFile
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Code
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.Description
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.Image
import androidx.compose.material.icons.rounded.Menu
import androidx.compose.material.icons.rounded.MoreVert
import androidx.compose.material.icons.rounded.PictureAsPdf
import androidx.compose.material.icons.rounded.Poll
import androidx.compose.material.icons.rounded.Quiz
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Sync
import androidx.compose.material.icons.rounded.UploadFile
import androidx.compose.material.icons.rounded.Visibility
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Checkbox
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.foundation.layout.Box
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import io.github.yukinoshelly.buptlife.AppUiState
import io.github.yukinoshelly.buptlife.core.designsystem.component.BlCard
import io.github.yukinoshelly.buptlife.core.designsystem.component.BlChip
import io.github.yukinoshelly.buptlife.core.designsystem.component.BlSectionHeader
import io.github.yukinoshelly.buptlife.core.designsystem.component.ChipTone
import io.github.yukinoshelly.buptlife.core.designsystem.theme.BlThemeTokens
import io.github.yukinoshelly.buptlife.core.model.Activity
import io.github.yukinoshelly.buptlife.core.model.ActivityAttachment
import io.github.yukinoshelly.buptlife.core.model.ActivityType
import io.github.yukinoshelly.buptlife.core.model.CampusAccountKind
import io.github.yukinoshelly.buptlife.core.model.DeadlineBucket
import io.github.yukinoshelly.buptlife.core.model.SubmissionStage
import io.github.yukinoshelly.buptlife.core.model.SubmitStatus
import java.time.format.DateTimeFormatter

private val DT_FMT: DateTimeFormatter = DateTimeFormatter.ofPattern("MM-dd HH:mm")

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun TodoScreen(
    state: AppUiState,
    onOpenDrawer: () -> Unit,
    onRefreshUcloud: () -> Unit,
    onOpenActivity: (String) -> Unit,
    onOpenWorksPatrol: () -> Unit,
    onOpenUcloudCourses: () -> Unit,
    onToggleTodo: (String) -> Unit,
    onAddTodo: (String, String, Boolean) -> Unit,
) {
    var segment by remember { mutableIntStateOf(0) } // 0=全部 1=作业 2=考试 3=个人
    var expandBlocked by remember { mutableStateOf(false) }
    var expandDone by remember { mutableStateOf(false) }
    var showAddDialog by remember { mutableStateOf(false) }
    var menuExpanded by remember { mutableStateOf(false) }
    val segments = listOf("全部", "作业", "考试", "个人")

    val now = state.now
    val grouped = state.activities.groupBy { it.bucket(now) }
    val cs = MaterialTheme.colorScheme

    Scaffold(
        containerColor = cs.background,
        topBar = {
            TopAppBar(
                colors = TopAppBarDefaults.topAppBarColors(containerColor = cs.background),
                navigationIcon = {
                    IconButton(onClick = onOpenDrawer) {
                        Icon(Icons.Rounded.Menu, contentDescription = "打开校园账号侧边栏")
                    }
                },
                title = { Text("待办", fontWeight = FontWeight.Bold) },
                actions = {
                    IconButton(
                        onClick = if (state.isUcloudConnected) onRefreshUcloud else onOpenDrawer,
                        enabled = !state.isSyncing,
                    ) {
                        Icon(Icons.Rounded.Sync, contentDescription = "刷新教学云")
                    }
                    Box {
                        IconButton(onClick = { menuExpanded = true }) {
                            Icon(Icons.Rounded.MoreVert, contentDescription = "更多")
                        }
                        DropdownMenu(expanded = menuExpanded, onDismissRequest = { menuExpanded = false }) {
                            DropdownMenuItem(
                                text = { Text("全课作业巡检") },
                                onClick = {
                                    menuExpanded = false
                                    onOpenWorksPatrol()
                                },
                            )
                            DropdownMenuItem(
                                text = { Text("我的教学云课程") },
                                onClick = {
                                    menuExpanded = false
                                    onOpenUcloudCourses()
                                },
                            )
                        }
                    }
                },
            )
        },
        floatingActionButton = {
            FloatingActionButton(onClick = { showAddDialog = true }) {
                Icon(Icons.Rounded.Add, contentDescription = "新建本地待办")
            }
        },
    ) { innerPadding ->
        LazyColumn(
            modifier = Modifier.fillMaxSize().padding(innerPadding),
            contentPadding = PaddingValues(horizontal = 20.dp, vertical = 12.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            if (state.isSyncing) {
                item { LinearProgressIndicator(modifier = Modifier.fillMaxWidth()) }
            }
            item {
                SingleChoiceSegmentedButtonRow(modifier = Modifier.fillMaxWidth()) {
                    segments.forEachIndexed { idx, label ->
                        SegmentedButton(
                            selected = segment == idx,
                            onClick = { segment = idx },
                            shape = SegmentedButtonDefaults.itemShape(index = idx, count = segments.size),
                        ) { Text(label) }
                    }
                }
            }

            if (!state.isUcloudConnected && (segment == 0 || segment == 1)) {
                item {
                    BlCard(onClick = onOpenDrawer) {
                        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                            Column(Modifier.weight(1f)) {
                                Text("教学云未登录", style = MaterialTheme.typography.titleSmall)
                                Text("打开左侧边栏登录以同步作业与测验", style = MaterialTheme.typography.bodySmall, color = cs.onSurfaceVariant)
                            }
                            Text("去登录", style = MaterialTheme.typography.labelLarge, color = cs.primary)
                        }
                    }
                }
            }

            if (segment == 0 || segment == 1) {
                val urgent = grouped[DeadlineBucket.URGENT_24H].orEmpty()
                if (urgent.isNotEmpty()) {
                    item { BlSectionHeader("24 小时内紧急截止 (${urgent.size})") }
                    items(urgent, key = { it.id }) { ActivityCard(it, ChipTone.WARNING, "24h内", onOpenActivity) }
                }

                val overdueLate = grouped[DeadlineBucket.OVERDUE_LATE_ALLOWED].orEmpty()
                if (overdueLate.isNotEmpty()) {
                    item { BlSectionHeader("已逾期 · 允许补交 (${overdueLate.size})") }
                    items(overdueLate, key = { it.id }) { ActivityCard(it, ChipTone.ERROR, "可补交", onOpenActivity) }
                }

                val upcoming = grouped[DeadlineBucket.THIS_WEEK].orEmpty() + grouped[DeadlineBucket.LATER].orEmpty()
                if (upcoming.isNotEmpty()) {
                    item { BlSectionHeader("本周与后续 (${upcoming.size})") }
                    items(upcoming, key = { it.id }) { ActivityCard(it, ChipTone.INFO, it.type.label, onOpenActivity) }
                }

                val blocked = grouped[DeadlineBucket.OVERDUE_BLOCKED].orEmpty()
                if (blocked.isNotEmpty()) {
                    item {
                        TextButton(onClick = { expandBlocked = !expandBlocked }) {
                            Text("${if (expandBlocked) "▾" else "▸"} 已过期且不可补交 (${blocked.size}，不计入待办)")
                        }
                    }
                    if (expandBlocked) {
                        items(blocked, key = { it.id }) { ActivityCard(it, ChipTone.NEUTRAL, "不可补交", onOpenActivity) }
                    }
                }

                val completed = grouped[DeadlineBucket.COMPLETED].orEmpty()
                if (completed.isNotEmpty()) {
                    item {
                        TextButton(onClick = { expandDone = !expandDone }) {
                            Text("${if (expandDone) "▾" else "▸"} 已提交 / 已批改 (${completed.size})")
                        }
                    }
                    if (expandDone) {
                        items(completed, key = { it.id }) { ActivityCard(it, ChipTone.SUCCESS, it.status.label, onOpenActivity) }
                    }
                }

                if (state.activities.isEmpty()) {
                    item {
                        BlCard {
                            Text("暂无教学云作业或活动", style = MaterialTheme.typography.titleMedium)
                            Spacer(Modifier.height(4.dp))
                            Text(
                                if (state.isUcloudConnected) "点击上方刷新按钮同步未完成列表，或使用「全课巡检」扫描所有在修课程。"
                                else "登录教学云账号即可同步真实作业与测验。",
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    }
                }
            }

            if (segment == 0 || segment == 2) {
                item { BlSectionHeader("考试安排 (${state.exams.size})") }
                if (state.exams.isEmpty()) {
                    item {
                        BlCard(containerColor = MaterialTheme.colorScheme.surfaceContainerLow) {
                            Text("暂无考试安排（登录移动教务并同步后自动加载）", style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                    }
                } else {
                    items(state.exams, key = { it.id }) { exam ->
                        BlCard {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                            ) {
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(exam.courseName, style = MaterialTheme.typography.titleMedium)
                                    Text(
                                        "${exam.date ?: "日期待定"} ${exam.start ?: ""}–${exam.end ?: ""} · ${exam.location} · 座位 ${exam.seat}",
                                        style = MaterialTheme.typography.bodyMedium,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    )
                                }
                                BlChip(exam.type.ifBlank { "考试" }, ChipTone.WARNING)
                            }
                        }
                    }
                }
            }

            if (segment == 0 || segment == 3) {
                item { BlSectionHeader("我的本地待办与日程 (${state.todos.size})") }
                if (state.todos.isEmpty()) {
                    item {
                        BlCard(containerColor = MaterialTheme.colorScheme.surfaceContainerLow) {
                            Text("暂无本地待办，点击右下角「+」新建。", style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                    }
                } else {
                    items(state.todos, key = { it.id }) { todo ->
                        BlCard {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Checkbox(checked = todo.done, onCheckedChange = { onToggleTodo(todo.id) })
                                Spacer(Modifier.width(6.dp))
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = todo.title,
                                        style = MaterialTheme.typography.titleMedium,
                                        textDecoration = if (todo.done) TextDecoration.LineThrough else TextDecoration.None,
                                    )
                                    if (todo.note.isNotBlank()) {
                                        Text(todo.note, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                    }
                                }
                                BlChip(todo.origin.name, ChipTone.NEUTRAL)
                            }
                        }
                    }
                }
            }

            item { Spacer(Modifier.height(72.dp)) }
        }
    }

    if (showAddDialog) {
        var title by remember { mutableStateOf("") }
        var note by remember { mutableStateOf("") }
        var isEvent by remember { mutableStateOf(false) }
        AlertDialog(
            onDismissRequest = { showAddDialog = false },
            title = { Text("新建本地待办 / 日程") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(value = title, onValueChange = { title = it }, label = { Text("标题") }, singleLine = true)
                    OutlinedTextField(value = note, onValueChange = { note = it }, label = { Text("备注") })
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.SpaceBetween, modifier = Modifier.fillMaxWidth()) {
                        Text("作为今日时间段日程显示")
                        Switch(checked = isEvent, onCheckedChange = { isEvent = it })
                    }
                }
            },
            confirmButton = {
                TextButton(
                    enabled = title.isNotBlank(),
                    onClick = {
                        onAddTodo(title, note, isEvent)
                        showAddDialog = false
                    },
                ) { Text("保存") }
            },
            dismissButton = { TextButton(onClick = { showAddDialog = false }) { Text("取消") } },
        )
    }
}

@Composable
private fun ActivityCard(
    activity: Activity,
    tone: ChipTone,
    badge: String,
    onClick: (String) -> Unit,
) {
    val icon = when (activity.type) {
        ActivityType.HOMEWORK -> Icons.AutoMirrored.Rounded.Assignment
        ActivityType.QUIZ -> Icons.Rounded.Quiz
        ActivityType.SURVEY -> Icons.Rounded.Poll
        ActivityType.OTHER -> Icons.AutoMirrored.Rounded.Assignment
    }
    BlCard(onClick = { onClick(activity.id) }) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Icon(icon, contentDescription = activity.type.label, tint = MaterialTheme.colorScheme.primary)
            Spacer(Modifier.width(12.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(activity.title, style = MaterialTheme.typography.titleMedium, maxLines = 2, overflow = TextOverflow.Ellipsis)
                Spacer(Modifier.height(2.dp))
                Text(
                    "${activity.courseName.ifBlank { "未知课程" }}${if (activity.teachers.isNotBlank()) " · ${activity.teachers}" else ""}",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                activity.dueTime?.let {
                    Text(
                        "截止：${it.format(DT_FMT)}" + (activity.score?.let { s -> " · 评分 $s" } ?: ""),
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
            Spacer(Modifier.width(8.dp))
            BlChip(badge, tone)
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun WorksPatrolScreen(
    state: AppUiState,
    onBack: () -> Unit,
    onRunPatrol: () -> Unit,
    onOpenUcloudLogin: () -> Unit,
    onOpenActivity: (String) -> Unit,
) {
    var filter by remember { mutableStateOf("all") }
    var query by remember { mutableStateOf("") }
    val works = state.activities.filter { it.type == ActivityType.HOMEWORK }
        .filter { query.isBlank() || it.courseName.contains(query, ignoreCase = true) || it.title.contains(query, ignoreCase = true) }
    val submitted = works.filter { it.status == SubmitStatus.SUBMITTED || it.status == SubmitStatus.GRADED }
    val unsubmitted = works.filter { it.status == SubmitStatus.NOT_SUBMITTED }
    val failedCount = state.patrolResult?.failedCourses?.size ?: 0

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text("全课已交/未交巡检") },
                navigationIcon = { IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Rounded.ArrowBack, "返回") } },
                actions = {
                    IconButton(onClick = onRunPatrol, enabled = state.isUcloudConnected && !state.isLoadingPatrol) {
                        Icon(Icons.Rounded.Refresh, "立即执行全课巡检")
                    }
                },
            )
        },
    ) { innerPadding ->
        LazyColumn(
            modifier = Modifier.fillMaxSize().padding(innerPadding),
            contentPadding = PaddingValues(16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            if (state.isLoadingPatrol) {
                item { LinearProgressIndicator(modifier = Modifier.fillMaxWidth()) }
            }
            if (!state.isUcloudConnected) {
                item {
                    BlCard {
                        Text("请先登录教学云账号", style = MaterialTheme.typography.titleMedium)
                        Spacer(Modifier.height(8.dp))
                        Button(onClick = onOpenUcloudLogin) { Text("前往登录教学云") }
                    }
                }
            } else {
                item {
                    BlCard(containerColor = MaterialTheme.colorScheme.primaryContainer) {
                        Text(
                            "在修课程 ${state.patrolResult?.courseCount ?: state.ucloudCourses.size} 门（并发窗口=5）",
                            style = MaterialTheme.typography.titleMedium,
                            color = MaterialTheme.colorScheme.onPrimaryContainer,
                        )
                        Spacer(Modifier.height(4.dp))
                        Text(
                            "已提交 ${submitted.size} 份 · 未提交 ${unsubmitted.size} 份 · 失败 $failedCount 门",
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onPrimaryContainer,
                        )
                        Spacer(Modifier.height(10.dp))
                        Button(onClick = onRunPatrol, enabled = !state.isLoadingPatrol) {
                            Text(if (state.isLoadingPatrol) "正在全课扫描…" else "开始全课巡检")
                        }
                    }
                }
            }
            item {
                OutlinedTextField(
                    value = query,
                    onValueChange = { query = it },
                    label = { Text("按课程名或作业标题筛选") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )
            }
            item {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    FilterChip(selected = filter == "all", onClick = { filter = "all" }, label = { Text("全部") })
                    FilterChip(selected = filter == "submitted", onClick = { filter = "submitted" }, label = { Text("已提交 (${submitted.size})") })
                    FilterChip(selected = filter == "unsubmitted", onClick = { filter = "unsubmitted" }, label = { Text("未提交 (${unsubmitted.size})") })
                }
            }
            if (filter != "unsubmitted" && submitted.isNotEmpty()) {
                item { BlSectionHeader("已提交清单") }
                items(submitted, key = { "sub-${it.id}" }) { ActivityCard(it, ChipTone.SUCCESS, "已提交", onOpenActivity) }
            }
            if (filter != "submitted" && unsubmitted.isNotEmpty()) {
                item { BlSectionHeader("未提交清单") }
                items(unsubmitted, key = { "un-${it.id}" }) { ActivityCard(it, ChipTone.WARNING, "未提交", onOpenActivity) }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun UcloudCoursesScreen(
    state: AppUiState,
    onBack: () -> Unit,
    onSyncUcloud: () -> Unit,
    onOpenUcloudLogin: () -> Unit,
    onOpenActivity: (String) -> Unit,
) {
    var selectedSiteId by remember { mutableStateOf<String?>(null) }
    val filtered = state.activities.filter { selectedSiteId == null || it.siteId == selectedSiteId }
    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text("我的教学云课程") },
                navigationIcon = { IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Rounded.ArrowBack, "返回") } },
                actions = {
                    if (state.isUcloudConnected) {
                        IconButton(onClick = onSyncUcloud, enabled = !state.isSyncing) {
                            Icon(Icons.Rounded.Refresh, "同步课程")
                        }
                    }
                },
            )
        },
    ) { innerPadding ->
        LazyColumn(
            modifier = Modifier.fillMaxSize().padding(innerPadding),
            contentPadding = PaddingValues(16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            if (!state.isUcloudConnected && state.ucloudCourses.isEmpty()) {
                item {
                    BlCard {
                        Text("尚未登录教学云", style = MaterialTheme.typography.titleMedium)
                        Spacer(Modifier.height(8.dp))
                        Button(onClick = onOpenUcloudLogin) { Text("前往登录教学云") }
                    }
                }
            } else {
                item {
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        FilterChip(selected = selectedSiteId == null, onClick = { selectedSiteId = null }, label = { Text("全部课程 (${state.ucloudCourses.size})") })
                    }
                }
                items(state.ucloudCourses, key = { it.siteId }) { course ->
                    val count = state.activities.count { it.siteId == course.siteId }
                    val undone = state.activities.count { it.siteId == course.siteId && it.status == SubmitStatus.NOT_SUBMITTED }
                    BlCard(
                        containerColor = if (selectedSiteId == course.siteId) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.surfaceContainer,
                        onClick = { selectedSiteId = if (selectedSiteId == course.siteId) null else course.siteId },
                    ) {
                        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                            Column(Modifier.weight(1f)) {
                                Text(course.name, style = MaterialTheme.typography.titleMedium)
                                Text("教师：${course.teachers.ifBlank { "未知" }}", style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            }
                            BlChip(if (undone > 0) "未交 $undone / 共 $count" else "共 $count 项", if (undone > 0) ChipTone.WARNING else ChipTone.SUCCESS)
                        }
                    }
                }
                if (filtered.isNotEmpty()) {
                    item { BlSectionHeader("课程活动（作业 / 测验 / 问卷）") }
                    items(filtered, key = { it.id }) { act ->
                        ActivityCard(
                            activity = act,
                            tone = if (act.status == SubmitStatus.NOT_SUBMITTED) ChipTone.WARNING else ChipTone.SUCCESS,
                            badge = "${act.type.label} · ${act.status.label}",
                            onClick = onOpenActivity,
                        )
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ActivityDetailScreen(
    activity: Activity,
    state: AppUiState,
    onBack: () -> Unit,
    onRefreshDetail: (String) -> Unit,
    onStartSubmit: (String) -> Unit,
    onPreviewAttachment: (ActivityAttachment) -> Unit,
    onSaveAttachmentToDownloads: (ActivityAttachment) -> Unit,
    onDownloadAttachment: (ActivityAttachment, Uri) -> Unit,
) {
    var showRaw by remember { mutableStateOf(false) }
    var rawFilter by remember { mutableStateOf("") }
    var pendingSaveAttachment by remember { mutableStateOf<ActivityAttachment?>(null) }
    val (canSubmit, disabledReason) = activity.canSubmitInApp(state.now)

    val saveFileLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.CreateDocument("*/*"),
    ) { uri ->
        val att = pendingSaveAttachment
        pendingSaveAttachment = null
        if (uri != null && att != null) {
            onDownloadAttachment(att, uri)
        }
    }

    LaunchedEffect(activity.id) {
        if (state.isUcloudConnected && activity.type == ActivityType.HOMEWORK && activity.content.isBlank()) {
            onRefreshDetail(activity.id)
        }
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text("活动详情") },
                navigationIcon = { IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Rounded.ArrowBack, "返回") } },
                actions = {
                    IconButton(onClick = { onRefreshDetail(activity.id) }, enabled = state.isUcloudConnected && state.loadingActivityId == null) {
                        Icon(Icons.Rounded.Refresh, contentDescription = "刷新详情")
                    }
                    IconButton(onClick = { showRaw = !showRaw }) {
                        Icon(Icons.Rounded.Code, contentDescription = "查看原始平台字段 raw/fields")
                    }
                },
            )
        },
        bottomBar = {
            Column(modifier = Modifier.fillMaxWidth().padding(16.dp)) {
                if (canSubmit) {
                    Button(
                        onClick = { onStartSubmit(activity.id) },
                        modifier = Modifier.fillMaxWidth(),
                    ) { Text("去提交作业（进入安全提交流程）") }
                } else {
                    OutlinedButton(onClick = {}, enabled = false, modifier = Modifier.fillMaxWidth()) {
                        Text(disabledReason ?: "当前不可提交")
                    }
                }
            }
        },
    ) { innerPadding ->
        LazyColumn(
            modifier = Modifier.fillMaxSize().padding(innerPadding),
            contentPadding = PaddingValues(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            if (state.loadingActivityId == activity.id) {
                item { LinearProgressIndicator(modifier = Modifier.fillMaxWidth()) }
            }
            item {
                BlCard {
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        BlChip(if (activity.isGroupWork) "小组作业" else activity.type.label, ChipTone.INFO)
                        BlChip(activity.status.label, if (activity.status == SubmitStatus.NOT_SUBMITTED) ChipTone.WARNING else ChipTone.SUCCESS)
                        BlChip(if (activity.lateAllowed) "允许补交" else "不可补交", ChipTone.NEUTRAL)
                    }
                    Spacer(Modifier.height(10.dp))
                    Text(activity.title, style = MaterialTheme.typography.titleLarge)
                    Spacer(Modifier.height(4.dp))
                    Text(
                        listOf(activity.courseName, activity.chapterName, activity.teachers).filter { it.isNotBlank() }.joinToString(" · "),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    Spacer(Modifier.height(8.dp))
                    Text("截止时间：${activity.dueTime?.format(DT_FMT) ?: "未设置"}（北京时间）", style = MaterialTheme.typography.bodyMedium)
                    if (activity.totalNum > 0) {
                        Spacer(Modifier.height(8.dp))
                        Text("全班提交进度：${activity.submittedNum} / ${activity.totalNum}", style = MaterialTheme.typography.labelLarge)
                        Spacer(Modifier.height(4.dp))
                        LinearProgressIndicator(
                            progress = { (activity.submittedNum.toFloat() / activity.totalNum.toFloat()).coerceIn(0f, 1f) },
                            modifier = Modifier.fillMaxWidth(),
                        )
                    }
                    activity.score?.let {
                        Spacer(Modifier.height(8.dp))
                        Text("评分：$it" + (activity.comment?.let { c -> " · 评语：$c" } ?: ""), style = MaterialTheme.typography.titleMedium, color = BlThemeTokens.extendedColors.success)
                    }
                }
            }

            item {
                BlCard {
                    Text("作业要求", style = MaterialTheme.typography.titleMedium)
                    Spacer(Modifier.height(6.dp))
                    Text(
                        activity.content.ifBlank {
                            if (activity.type == ActivityType.HOMEWORK) {
                                "点击右上角刷新加载完整题目内容。"
                            } else {
                                "该项为${activity.type.label}，请在北邮教学云网页端查看并完成。"
                            }
                        },
                        style = MaterialTheme.typography.bodyLarge,
                    )
                }
            }

            if (activity.attachments.isNotEmpty()) {
                item { BlSectionHeader("题目附件 · 支持图片 / PDF / PPT / Word 预览与下载") }
                items(activity.attachments, key = { it.id }) { att ->
                    val ext = attachmentExtensionOf(att)
                    val kind = attachmentKindOf(att)
                    val attIcon = when (kind) {
                        AttachmentPreviewKind.IMAGE -> Icons.Rounded.Image
                        AttachmentPreviewKind.PDF -> Icons.Rounded.PictureAsPdf
                        AttachmentPreviewKind.OFFICE, AttachmentPreviewKind.TEXT -> Icons.Rounded.Description
                        AttachmentPreviewKind.OTHER -> Icons.Rounded.AttachFile
                    }
                    BlCard(onClick = { onPreviewAttachment(att) }) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Icon(attIcon, contentDescription = kind.label, tint = MaterialTheme.colorScheme.primary)
                            Spacer(Modifier.width(10.dp))
                            Column(Modifier.weight(1f)) {
                                Text(att.name, style = MaterialTheme.typography.titleSmall, maxLines = 2, overflow = TextOverflow.Ellipsis)
                                Spacer(Modifier.height(2.dp))
                                Text(
                                    listOf(
                                        ext.uppercase().ifBlank { kind.label },
                                        att.sizeLabel,
                                        "点击预览",
                                    ).filter { it.isNotBlank() }.joinToString(" · "),
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                            IconButton(onClick = { onPreviewAttachment(att) }) {
                                Icon(Icons.Rounded.Visibility, contentDescription = "预览附件", tint = MaterialTheme.colorScheme.primary)
                            }
                            IconButton(
                                onClick = {
                                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                                        onSaveAttachmentToDownloads(att)
                                    } else {
                                        pendingSaveAttachment = att
                                        saveFileLauncher.launch(att.name.ifBlank { "attachment.${ext.ifBlank { "bin" }}" })
                                    }
                                },
                            ) {
                                Icon(Icons.Rounded.Download, contentDescription = "下载保存到手机")
                            }
                        }
                    }
                }
            }

            if (showRaw) {
                item {
                    BlCard(containerColor = MaterialTheme.colorScheme.surfaceContainerHigh) {
                        Text("原始平台字段排错视图 (raw / fields)", style = MaterialTheme.typography.titleMedium)
                        Spacer(Modifier.height(6.dp))
                        OutlinedTextField(
                            value = rawFilter,
                            onValueChange = { rawFilter = it },
                            label = { Text("按字段名过滤（如 Status / Overtime）") },
                            singleLine = true,
                            modifier = Modifier.fillMaxWidth(),
                        )
                        Spacer(Modifier.height(8.dp))
                        activity.rawFields.entries
                            .filter { rawFilter.isBlank() || it.key.contains(rawFilter, ignoreCase = true) }
                            .sortedBy { it.key }
                            .forEach { (k, v) ->
                                Text("$k = $v", fontFamily = FontFamily.Monospace, style = MaterialTheme.typography.bodyMedium)
                            }
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ActivitySubmitScreen(
    activity: Activity,
    state: AppUiState,
    onBack: () -> Unit,
    onBeginDraft: (String) -> Unit,
    onUpdateContent: (String) -> Unit,
    onAttachFile: (Uri) -> Unit,
    onRemoveFile: (Int) -> Unit,
    onProceedConfirm: () -> Unit,
    onBackToDraft: () -> Unit,
    onConfirmSubmit: () -> Unit,
    onVerifyUnknown: () -> Unit,
) {
    LaunchedEffect(activity.id) {
        onBeginDraft(activity.id)
    }

    val filePicker = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument(),
    ) { uri -> if (uri != null) onAttachFile(uri) }

    val session = state.activeSubmission
    val stage = session?.stage ?: SubmissionStage.DRAFT
    val ucloudAcc = state.accounts.firstOrNull { it.kind == CampusAccountKind.UCLOUD }

    Scaffold(
        topBar = {
            TopAppBar(
                title = {
                    Text(
                        when (stage) {
                            SubmissionStage.DRAFT -> "提交作业 · 编辑草稿"
                            SubmissionStage.CONFIRMING -> "确认提交（不可跳过）"
                            SubmissionStage.UNKNOWN -> "提交状态待确认"
                            SubmissionStage.SUCCEEDED -> "提交已确认"
                            SubmissionStage.FAILED -> "提交未成功 · 可重试"
                            else -> "正在提交…"
                        },
                    )
                },
                navigationIcon = { IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Rounded.ArrowBack, "返回") } },
            )
        },
    ) { innerPadding ->
        LazyColumn(
            modifier = Modifier.fillMaxSize().padding(innerPadding),
            contentPadding = PaddingValues(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            if (state.isSubmitting) {
                item { LinearProgressIndicator(modifier = Modifier.fillMaxWidth()) }
            }

            when (stage) {
                SubmissionStage.DRAFT, SubmissionStage.FAILED -> {
                    session?.lastError?.let { err ->
                        item {
                            BlCard(containerColor = MaterialTheme.colorScheme.errorContainer) {
                                Text(err.userMessage, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onErrorContainer)
                            }
                        }
                    }
                    item {
                        BlCard {
                            Text(activity.title, style = MaterialTheme.typography.titleMedium)
                            Text("${activity.courseName} · 真实接口上传与提交", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                    }
                    item {
                        OutlinedTextField(
                            value = session?.content.orEmpty(),
                            onValueChange = onUpdateContent,
                            label = { Text("作业文字说明（可选）") },
                            minLines = 3,
                            modifier = Modifier.fillMaxWidth(),
                        )
                    }
                    item {
                        BlSectionHeader("附件清单（单文件 ≤ 100 MB · 已传自动复用 resourceId）")
                    }
                    val files = session?.files.orEmpty()
                    if (files.isEmpty()) {
                        item {
                            BlCard(containerColor = MaterialTheme.colorScheme.surfaceContainerLow) {
                                Text("尚未添加附件，请点击下方选择本机文件。", style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            }
                        }
                    } else {
                        itemsIndexed(files) { idx, att ->
                            BlCard {
                                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                                    Column(Modifier.weight(1f)) {
                                        Text(att.filename, style = MaterialTheme.typography.titleMedium)
                                        Text("${att.mimeType} · ${(att.bytes.size / 1024)} KB", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                    }
                                    BlChip(
                                        label = if (att.uploadedResourceId != null) "已上传·免重传" else "待上传",
                                        tone = if (att.uploadedResourceId != null) ChipTone.SUCCESS else ChipTone.NEUTRAL,
                                    )
                                    IconButton(onClick = { onRemoveFile(idx) }) {
                                        Icon(Icons.Rounded.DeleteOutline, "移除附件")
                                    }
                                }
                            }
                        }
                    }
                    item {
                        OutlinedButton(
                            onClick = { filePicker.launch(arrayOf("*/*")) },
                            modifier = Modifier.fillMaxWidth(),
                        ) {
                            Icon(Icons.Rounded.UploadFile, null, Modifier.size(18.dp))
                            Spacer(Modifier.width(6.dp))
                            Text("选择本机文件（SAF）")
                        }
                    }
                    item {
                        val hasContent = !session?.content.isNullOrBlank() || files.isNotEmpty()
                        Button(
                            onClick = onProceedConfirm,
                            enabled = hasContent && !state.isSubmitting,
                            modifier = Modifier.fillMaxWidth(),
                        ) {
                            Text("下一步：核对账号与清单")
                        }
                    }
                }

                SubmissionStage.CONFIRMING -> {
                    item {
                        BlCard(containerColor = MaterialTheme.colorScheme.primaryContainer) {
                            Text(
                                "提交账号：${ucloudAcc?.realName.orEmpty().ifBlank { "未知" }}（${ucloudAcc?.studentIdMasked.orEmpty()}）",
                                style = MaterialTheme.typography.titleMedium,
                                fontWeight = FontWeight.Bold,
                                color = MaterialTheme.colorScheme.onPrimaryContainer,
                            )
                            Spacer(Modifier.height(6.dp))
                            Text("作业：${activity.title}", style = MaterialTheme.typography.bodyLarge, color = MaterialTheme.colorScheme.onPrimaryContainer)
                            Text("课程：${activity.courseName}", style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onPrimaryContainer)
                            Text(
                                text = if (activity.isGroupWork) {
                                    "提交类型：小组作业${if (activity.groupId.isNotBlank()) "（小组 ${activity.groupId}）" else ""}"
                                } else {
                                    "提交类型：个人作业"
                                },
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onPrimaryContainer,
                            )
                            Text("附件数：${session?.files?.size ?: 0} 个（均已校验 ≤ 100 MB）", style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onPrimaryContainer)
                        }
                    }
                    item {
                        BlCard(containerColor = BlThemeTokens.extendedColors.warningContainer) {
                            Text(
                                "安全提示：确认后将向北邮教学云（apiucloud.bupt.edu.cn）发起真实上传与作业提交，能否重复修改取决于教师设置。",
                                style = MaterialTheme.typography.bodyMedium,
                                color = BlThemeTokens.extendedColors.onWarningContainer,
                            )
                        }
                    }
                    item {
                        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                            OutlinedButton(onClick = onBackToDraft, enabled = !state.isSubmitting, modifier = Modifier.weight(1f)) {
                                Text("返回修改")
                            }
                            Button(
                                onClick = onConfirmSubmit,
                                enabled = !state.isSubmitting,
                                modifier = Modifier.weight(1f),
                            ) { Text(if (state.isSubmitting) "提交中…" else "确认提交") }
                        }
                    }
                }

                SubmissionStage.UNKNOWN -> {
                    item {
                        BlCard(containerColor = BlThemeTokens.extendedColors.warningContainer) {
                            Text("提交请求超时，结果暂不明确", style = MaterialTheme.typography.titleMedium, color = BlThemeTokens.extendedColors.onWarningContainer)
                            Spacer(Modifier.height(6.dp))
                            Text(
                                "为避免重复提交，当前已暂停重试，请先向教学云查询本次作业的最新状态。",
                                style = MaterialTheme.typography.bodyMedium,
                                color = BlThemeTokens.extendedColors.onWarningContainer,
                            )
                        }
                    }
                    item {
                        Button(
                            onClick = onVerifyUnknown,
                            enabled = !state.isSubmitting,
                            modifier = Modifier.fillMaxWidth(),
                        ) { Text(if (state.isSubmitting) "正在回查…" else "回查教学云提交状态") }
                    }
                }

                SubmissionStage.SUCCEEDED -> {
                    item {
                        BlCard(containerColor = BlThemeTokens.extendedColors.successContainer) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Icon(Icons.Rounded.CheckCircle, null, tint = BlThemeTokens.extendedColors.success)
                                Spacer(Modifier.width(10.dp))
                                Text("作业已提交成功", style = MaterialTheme.typography.titleMedium, color = BlThemeTokens.extendedColors.onSuccessContainer)
                            }
                            Spacer(Modifier.height(6.dp))
                            Text("待办列表与全课巡检状态已同步更新。", style = MaterialTheme.typography.bodyMedium, color = BlThemeTokens.extendedColors.onSuccessContainer)
                        }
                    }
                    item {
                        Button(onClick = onBack, modifier = Modifier.fillMaxWidth()) { Text("完成并返回") }
                    }
                }

                else -> Unit
            }
        }
    }
}
