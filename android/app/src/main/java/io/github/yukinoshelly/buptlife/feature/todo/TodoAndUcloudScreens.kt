package io.github.yukinoshelly.buptlife.feature.todo

import androidx.compose.foundation.clickable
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
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.Assignment
import androidx.compose.material.icons.automirrored.rounded.FactCheck
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.AttachFile
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Code
import androidx.compose.material.icons.rounded.Link
import androidx.compose.material.icons.rounded.Poll
import androidx.compose.material.icons.rounded.Quiz
import androidx.compose.material.icons.rounded.School
import androidx.compose.material.icons.rounded.Sync
import androidx.compose.material.icons.rounded.UploadFile
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Checkbox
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
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateListOf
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
import io.github.yukinoshelly.buptlife.core.model.ActivityType
import io.github.yukinoshelly.buptlife.core.model.DeadlineBucket
import io.github.yukinoshelly.buptlife.core.model.DraftAttachment
import io.github.yukinoshelly.buptlife.core.model.SubmissionStage
import io.github.yukinoshelly.buptlife.core.model.SubmitStatus
import java.time.format.DateTimeFormatter

private val DT_FMT: DateTimeFormatter = DateTimeFormatter.ofPattern("MM-dd HH:mm")

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun TodoScreen(
    state: AppUiState,
    onRefreshUcloud: () -> Unit,
    onOpenActivity: (String) -> Unit,
    onOpenWorksPatrol: () -> Unit,
    onOpenUcloudCourses: () -> Unit,
    onToggleTodo: (String) -> Unit,
    onAddTodo: (String, String, Boolean) -> Unit,
) {
    var segment by remember { mutableIntStateOf(0) } // 0=全部 1=作业 2=考试 3=我的
    var expandBlocked by remember { mutableStateOf(false) }
    var expandDone by remember { mutableStateOf(false) }
    var showAddDialog by remember { mutableStateOf(false) }
    val segments = listOf("全部", "作业", "考试", "我的")

    val now = state.now
    val grouped = state.activities.groupBy { it.bucket(now) }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text("待办与教学云") },
                actions = {
                    TextButton(onClick = onOpenWorksPatrol) {
                        Icon(Icons.AutoMirrored.Rounded.FactCheck, null, Modifier.size(18.dp))
                        Spacer(Modifier.width(4.dp))
                        Text("全课巡检")
                    }
                    TextButton(onClick = onOpenUcloudCourses) {
                        Icon(Icons.Rounded.School, null, Modifier.size(18.dp))
                        Spacer(Modifier.width(4.dp))
                        Text("课程")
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
            contentPadding = PaddingValues(horizontal = 16.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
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

            item {
                BlCard(containerColor = MaterialTheme.colorScheme.surfaceContainerLow) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween,
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text("教学云 · 12 分钟前同步", style = MaterialTheme.typography.labelLarge)
                            Text(
                                "今日列表额度剩余 4/6 · 过期项已自动探测补交策略",
                                style = MaterialTheme.typography.labelMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                        IconButton(onClick = onRefreshUcloud) {
                            Icon(Icons.Rounded.Sync, contentDescription = "刷新教学云")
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
            }

            if (segment == 0 || segment == 2) {
                item { BlSectionHeader("考试安排 (${state.exams.size})") }
                items(state.exams, key = { it.id }) { exam ->
                    BlCard {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(exam.courseName, style = MaterialTheme.typography.titleMedium)
                                Text(
                                    "${exam.date} ${exam.start}–${exam.end} · ${exam.location} · 座位 ${exam.seat}",
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                            BlChip(exam.type, ChipTone.WARNING)
                        }
                    }
                }
            }

            if (segment == 0 || segment == 3) {
                item { BlSectionHeader("我的本地待办与日程 (${state.todos.size})") }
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
                    "${activity.courseName} · ${activity.teachers}",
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
    onOpenActivity: (String) -> Unit,
) {
    var filter by remember { mutableStateOf("all") }
    var query by remember { mutableStateOf("") }
    val works = state.activities.filter { it.type == ActivityType.HOMEWORK }
        .filter { query.isBlank() || it.courseName.contains(query, ignoreCase = true) || it.title.contains(query, ignoreCase = true) }
    val submitted = works.filter { it.status == SubmitStatus.SUBMITTED || it.status == SubmitStatus.GRADED }
    val unsubmitted = works.filter { it.status == SubmitStatus.NOT_SUBMITTED }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text("全课已交/未交巡检 (works)") },
                navigationIcon = { IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Rounded.ArrowBack, "返回") } },
            )
        },
    ) { innerPadding ->
        LazyColumn(
            modifier = Modifier.fillMaxSize().padding(innerPadding),
            contentPadding = PaddingValues(16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            item {
                BlCard(containerColor = MaterialTheme.colorScheme.primaryContainer) {
                    Text(
                        "已扫描 ${state.ucloudCourses.size} 门在修课程（并发窗口=5）",
                        style = MaterialTheme.typography.titleMedium,
                        color = MaterialTheme.colorScheme.onPrimaryContainer,
                    )
                    Spacer(Modifier.height(4.dp))
                    Text(
                        "已提交 ${submitted.size} 份 · 未提交 ${unsubmitted.size} 份 · 0 门失败",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onPrimaryContainer,
                    )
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
            if (filter != "unsubmitted") {
                item { BlSectionHeader("已提交清单（按提交时间降序）") }
                items(submitted, key = { "sub-${it.id}" }) { ActivityCard(it, ChipTone.SUCCESS, "已提交", onOpenActivity) }
            }
            if (filter != "submitted") {
                item { BlSectionHeader("未提交清单（按截止时间升序）") }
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
    onOpenActivity: (String) -> Unit,
) {
    var selectedSiteId by remember { mutableStateOf<String?>(null) }
    val filtered = state.activities.filter { selectedSiteId == null || it.siteId == selectedSiteId }
    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text("我的教学云课程") },
                navigationIcon = { IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Rounded.ArrowBack, "返回") } },
            )
        },
    ) { innerPadding ->
        LazyColumn(
            modifier = Modifier.fillMaxSize().padding(innerPadding),
            contentPadding = PaddingValues(16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            item {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    FilterChip(selected = selectedSiteId == null, onClick = { selectedSiteId = null }, label = { Text("全部课程") })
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
                            Text("教师：${course.teachers} · siteId: ${course.siteId.takeLast(6)}", style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                        BlChip(if (undone > 0) "未交 $undone / 共 $count" else "全部完成 ($count)", if (undone > 0) ChipTone.WARNING else ChipTone.SUCCESS)
                    }
                }
            }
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

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ActivityDetailScreen(
    activity: Activity,
    state: AppUiState,
    onBack: () -> Unit,
    onStartSubmit: (String) -> Unit,
    onPreviewAttachment: (String) -> Unit,
) {
    var showRaw by remember { mutableStateOf(false) }
    var rawFilter by remember { mutableStateOf("") }
    val (canSubmit, disabledReason) = activity.canSubmitInApp(state.now)

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text("活动详情") },
                navigationIcon = { IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Rounded.ArrowBack, "返回") } },
                actions = {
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
            item {
                BlCard {
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        BlChip(activity.type.label, ChipTone.INFO)
                        BlChip(activity.status.label, if (activity.status == SubmitStatus.NOT_SUBMITTED) ChipTone.WARNING else ChipTone.SUCCESS)
                        BlChip(if (activity.lateAllowed) "允许补交" else "不可补交", ChipTone.NEUTRAL)
                    }
                    Spacer(Modifier.height(10.dp))
                    Text(activity.title, style = MaterialTheme.typography.titleLarge)
                    Spacer(Modifier.height(4.dp))
                    Text("${activity.courseName} · ${activity.chapterName} · ${activity.teachers}", style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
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
                    Text(activity.content, style = MaterialTheme.typography.bodyLarge)
                }
            }

            if (activity.attachments.isNotEmpty()) {
                item { BlSectionHeader("题目附件（白名单 *.bupt.edu.cn · 上限 100 MB）") }
                items(activity.attachments, key = { it.id }) { att ->
                    BlCard(onClick = { onPreviewAttachment(att.name) }) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Icon(Icons.Rounded.AttachFile, null)
                            Spacer(Modifier.width(10.dp))
                            Column(Modifier.weight(1f)) {
                                Text(att.name, style = MaterialTheme.typography.titleMedium)
                                Text("${att.ext.uppercase()} · ${att.sizeLabel}", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            }
                            Text("预览/保存", style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.primary)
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
    onBack: () -> Unit,
    onSubmittedConfirmed: (String, Int) -> Unit,
) {
    var stage by remember { mutableStateOf(SubmissionStage.DRAFT) }
    var textContent by remember { mutableStateOf("老师您好，实验报告三与抓包数据已附在附件中，请查收。") }
    var simulateTimeout by remember { mutableStateOf(false) }
    val attachments = remember {
        mutableStateListOf(
            DraftAttachment("a1", "2099000001_实验报告三.pdf", "本机文件 (SAF)", 2_410_000L, uploadedResourceId = "res_mock_881"),
        )
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = {
                    Text(
                        when (stage) {
                            SubmissionStage.DRAFT -> "提交作业 · 编辑草稿"
                            SubmissionStage.CONFIRMING -> "确认提交（不可跳过）"
                            SubmissionStage.UNKNOWN -> "提交结果待回查（R7 保护）"
                            SubmissionStage.SUCCEEDED -> "提交已确认"
                            else -> "提交进度"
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
            when (stage) {
                SubmissionStage.DRAFT -> {
                    item {
                        BlCard {
                            Text(activity.title, style = MaterialTheme.typography.titleMedium)
                            Text("${activity.courseName} · 草稿按账号隔离自动保存", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                    }
                    item {
                        OutlinedTextField(
                            value = textContent,
                            onValueChange = { textContent = it },
                            label = { Text("作业文字说明") },
                            minLines = 3,
                            modifier = Modifier.fillMaxWidth(),
                        )
                    }
                    item {
                        BlSectionHeader("附件清单（单文件 ≤ 100 MB · 断点复用 resourceId）")
                    }
                    items(attachments, key = { it.localId }) { att ->
                        BlCard {
                            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                                Column(Modifier.weight(1f)) {
                                    Text(att.displayName, style = MaterialTheme.typography.titleMedium)
                                    Text("${att.sourceLabel} · ${(att.sizeBytes / 1024)} KB", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                }
                                BlChip(
                                    label = if (att.uploadedResourceId != null) "已上传·免重传" else "待上传",
                                    tone = if (att.uploadedResourceId != null) ChipTone.SUCCESS else ChipTone.NEUTRAL,
                                )
                            }
                        }
                    }
                    item {
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            OutlinedButton(
                                onClick = {
                                    attachments += DraftAttachment("a${attachments.size + 1}", "tcp_capture_${attachments.size}.zip", "本机文件 (SAF)", 860_000L)
                                },
                            ) {
                                Icon(Icons.Rounded.UploadFile, null, Modifier.size(18.dp))
                                Spacer(Modifier.width(4.dp))
                                Text("添加本机文件")
                            }
                            OutlinedButton(
                                onClick = {
                                    attachments += DraftAttachment("u${attachments.size + 1}", "appendix_from_url.pdf", "远程 URL 流式转传", 1_120_000L)
                                },
                            ) {
                                Icon(Icons.Rounded.Link, null, Modifier.size(18.dp))
                                Spacer(Modifier.width(4.dp))
                                Text("添加 URL 附件")
                            }
                        }
                    }
                    item {
                        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                            Text("演示：模拟提交网络超时（验证 R7 回查）", style = MaterialTheme.typography.bodyMedium)
                            Switch(checked = simulateTimeout, onCheckedChange = { simulateTimeout = it })
                        }
                    }
                    item {
                        Button(onClick = { stage = SubmissionStage.CONFIRMING }, modifier = Modifier.fillMaxWidth()) {
                            Text("下一步：核对账号与清单")
                        }
                    }
                }

                SubmissionStage.CONFIRMING -> {
                    item {
                        BlCard(containerColor = MaterialTheme.colorScheme.primaryContainer) {
                            Text("提交账号：测试同学（2099****01）", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.onPrimaryContainer)
                            Spacer(Modifier.height(6.dp))
                            Text("作业：${activity.title}", style = MaterialTheme.typography.bodyLarge, color = MaterialTheme.colorScheme.onPrimaryContainer)
                            Text("课程：${activity.courseName}", style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onPrimaryContainer)
                            Text("附件数：${attachments.size} 个（已校验 ≤ 100 MB）", style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onPrimaryContainer)
                        }
                    }
                    item {
                        BlCard(containerColor = BlThemeTokens.extendedColors.warningContainer) {
                            Text(
                                "安全提示：提交后能否再次修改取决于教师设置。确认后将向教学云发起真实提交（演示模式走本地夹具）。",
                                style = MaterialTheme.typography.bodyMedium,
                                color = BlThemeTokens.extendedColors.onWarningContainer,
                            )
                        }
                    }
                    item {
                        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                            OutlinedButton(onClick = { stage = SubmissionStage.DRAFT }, modifier = Modifier.weight(1f)) {
                                Text("返回修改")
                            }
                            Button(
                                onClick = {
                                    if (simulateTimeout) {
                                        stage = SubmissionStage.UNKNOWN
                                    } else {
                                        onSubmittedConfirmed(activity.id, attachments.size)
                                        stage = SubmissionStage.SUCCEEDED
                                    }
                                },
                                modifier = Modifier.weight(1f),
                            ) { Text("确认提交") }
                        }
                    }
                }

                SubmissionStage.UNKNOWN -> {
                    item {
                        BlCard(containerColor = BlThemeTokens.extendedColors.warningContainer) {
                            Text("提交请求超时，结果暂不明确", style = MaterialTheme.typography.titleMedium, color = BlThemeTokens.extendedColors.onWarningContainer)
                            Spacer(Modifier.height(6.dp))
                            Text(
                                "为防止重复提交（规则 R7），已禁止直接重试提交。请先调用 submit-view 与 works 回查是否已落地。",
                                style = MaterialTheme.typography.bodyMedium,
                                color = BlThemeTokens.extendedColors.onWarningContainer,
                            )
                        }
                    }
                    item {
                        Button(
                            onClick = {
                                onSubmittedConfirmed(activity.id, attachments.size)
                                stage = SubmissionStage.SUCCEEDED
                            },
                            modifier = Modifier.fillMaxWidth(),
                        ) { Text("回查提交状态（submit-view + works）") }
                    }
                }

                SubmissionStage.SUCCEEDED -> {
                    item {
                        BlCard(containerColor = BlThemeTokens.extendedColors.successContainer) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Icon(Icons.Rounded.CheckCircle, null, tint = BlThemeTokens.extendedColors.success)
                                Spacer(Modifier.width(10.dp))
                                Text("已核验提交成功（assignmentStatus = 0）", style = MaterialTheme.typography.titleMedium, color = BlThemeTokens.extendedColors.onSuccessContainer)
                            }
                            Spacer(Modifier.height(6.dp))
                            Text("草稿已清理，待办列表与全课巡检清单已同步更新。", style = MaterialTheme.typography.bodyMedium, color = BlThemeTokens.extendedColors.onSuccessContainer)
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
