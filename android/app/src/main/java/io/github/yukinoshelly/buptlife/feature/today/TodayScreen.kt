package io.github.yukinoshelly.buptlife.feature.today

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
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
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.Assignment
import androidx.compose.material.icons.automirrored.rounded.EventNote
import androidx.compose.material.icons.rounded.AddTask
import androidx.compose.material.icons.rounded.ChevronRight
import androidx.compose.material.icons.rounded.MeetingRoom
import androidx.compose.material.icons.rounded.Menu
import androidx.compose.material.icons.rounded.Payments
import androidx.compose.material.icons.rounded.Poll
import androidx.compose.material.icons.rounded.Quiz
import androidx.compose.material.icons.rounded.School
import androidx.compose.material.icons.rounded.Sync
import androidx.compose.material.icons.rounded.WarningAmber
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import io.github.yukinoshelly.buptlife.AppUiState
import io.github.yukinoshelly.buptlife.core.designsystem.component.BlCard
import io.github.yukinoshelly.buptlife.core.designsystem.component.BlChip
import io.github.yukinoshelly.buptlife.core.designsystem.component.BlSectionHeader
import io.github.yukinoshelly.buptlife.core.designsystem.component.ChipTone
import io.github.yukinoshelly.buptlife.core.designsystem.component.GoingNowBanner
import io.github.yukinoshelly.buptlife.core.designsystem.component.NextClassCard
import io.github.yukinoshelly.buptlife.core.designsystem.theme.BlThemeTokens
import io.github.yukinoshelly.buptlife.core.model.Activity
import io.github.yukinoshelly.buptlife.core.model.ActivityType
import io.github.yukinoshelly.buptlife.core.model.AgendaEntry
import io.github.yukinoshelly.buptlife.core.model.DeadlineBucket
import java.time.DayOfWeek
import java.time.Duration
import java.time.LocalTime
import java.time.format.DateTimeFormatter
import java.time.temporal.ChronoUnit

private val TIME_FMT: DateTimeFormatter = DateTimeFormatter.ofPattern("HH:mm")

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun TodayScreen(
    state: AppUiState,
    onOpenDrawer: () -> Unit,
    onRefreshAll: () -> Unit,
    onOpenActivity: (String) -> Unit,
    onOpenTodoTab: () -> Unit,
    onOpenTimetableTab: () -> Unit,
    onOpenClassrooms: (LocalTime?, LocalTime?) -> Unit,
    onOpenLedger: () -> Unit,
    onOpenUcloudCourses: () -> Unit,
    onQuickAddTodo: () -> Unit,
) {
    val agenda = state.todayAgenda
    val cs = MaterialTheme.colorScheme
    val weekdayCn = when (agenda.date.dayOfWeek) {
        DayOfWeek.MONDAY -> "周一"
        DayOfWeek.TUESDAY -> "周二"
        DayOfWeek.WEDNESDAY -> "周三"
        DayOfWeek.THURSDAY -> "周四"
        DayOfWeek.FRIDAY -> "周五"
        DayOfWeek.SATURDAY -> "周六"
        DayOfWeek.SUNDAY -> "周日"
    }

    Scaffold(
        containerColor = cs.background,
        topBar = {
            TopAppBar(
                colors = TopAppBarDefaults.topAppBarColors(containerColor = cs.background),
                navigationIcon = {
                    IconButton(onClick = onOpenDrawer) {
                        Icon(Icons.Rounded.Menu, contentDescription = "打开账号侧边栏")
                    }
                },
                title = {
                    Column {
                        Text(
                            text = "${agenda.date.monthValue}月${agenda.date.dayOfMonth}日 $weekdayCn",
                            style = MaterialTheme.typography.titleLarge,
                            fontWeight = FontWeight.Bold,
                        )
                        Text(
                            text = "第 ${agenda.week} 周",
                            style = MaterialTheme.typography.labelSmall,
                            color = cs.onSurfaceVariant,
                        )
                    }
                },
                actions = {
                    IconButton(
                        onClick = if (state.isJwglConnected || state.isUcloudConnected) onRefreshAll else onOpenDrawer,
                        enabled = !state.isSyncing,
                    ) {
                        Icon(Icons.Rounded.Sync, contentDescription = "同步")
                    }
                },
            )
        },
    ) { innerPadding ->
        LazyColumn(
            modifier = Modifier.fillMaxSize().padding(innerPadding),
            contentPadding = PaddingValues(horizontal = 20.dp, vertical = 12.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            if (state.isSyncing) {
                item { LinearProgressIndicator(modifier = Modifier.fillMaxWidth()) }
            }

            agenda.goingNow?.let { site ->
                item { GoingNowBanner(site = site, onClick = onOpenUcloudCourses) }
            }

            item {
                NextClassCard(
                    state = agenda.nextClass,
                    onClickCourse = { onOpenTimetableTab() },
                    onImportOrSync = if (state.isJwglConnected) onRefreshAll else onOpenDrawer,
                )
            }

            // Clean 4-column airy quick action strip
            item {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    QuickActionTile("记一笔", Icons.Rounded.Payments, Modifier.weight(1f), onOpenLedger)
                    QuickActionTile("新待办", Icons.Rounded.AddTask, Modifier.weight(1f), onQuickAddTodo)
                    QuickActionTile("空教室", Icons.Rounded.MeetingRoom, Modifier.weight(1f)) { onOpenClassrooms(null, null) }
                    QuickActionTile("教学云", Icons.Rounded.School, Modifier.weight(1f), onOpenUcloudCourses)
                }
            }

            if (agenda.conflicts.isNotEmpty()) {
                item {
                    BlCard(containerColor = cs.errorContainer, showBorder = false) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Icon(Icons.Rounded.WarningAmber, null, tint = cs.onErrorContainer, modifier = Modifier.size(20.dp))
                            Spacer(Modifier.width(8.dp))
                            Text(
                                text = "发现 ${agenda.conflicts.size} 处日程冲突",
                                style = MaterialTheme.typography.titleSmall,
                                color = cs.onErrorContainer,
                            )
                        }
                        Spacer(Modifier.height(6.dp))
                        agenda.conflicts.forEach { c ->
                            Text(
                                text = "• ${c.firstTitle} 与 ${c.secondTitle}（${c.overlapStart.format(TIME_FMT)}）",
                                style = MaterialTheme.typography.bodySmall,
                                color = cs.onErrorContainer,
                            )
                        }
                    }
                }
            }

            if (agenda.urgentActivities.isNotEmpty()) {
                item {
                    BlSectionHeader(
                        title = "紧急截止",
                        actionLabel = "查看全部",
                        onActionClick = onOpenTodoTab,
                    )
                }
                items(agenda.urgentActivities.take(3), key = { it.id }) { act ->
                    UrgentActivityRow(
                        activity = act,
                        now = state.now,
                        onClick = { onOpenActivity(act.id) },
                    )
                }
            }

            item { BlSectionHeader(title = "今日日程") }

            if (agenda.timeline.isEmpty()) {
                item {
                    BlCard {
                        Text("今天没有安排", style = MaterialTheme.typography.titleMedium)
                        Spacer(Modifier.height(4.dp))
                        Text(
                            if (state.isJwglConnected) "可点击上方「新待办」添加个人日程"
                            else "从左上角打开侧边栏登录移动教务与教学云",
                            style = MaterialTheme.typography.bodyMedium,
                            color = cs.onSurfaceVariant,
                        )
                    }
                }
            } else {
                items(agenda.timeline) { entry ->
                    TimelineEntryCard(
                        entry = entry,
                        onClickActivity = onOpenActivity,
                        onFindClassroomForGap = { start, end -> onOpenClassrooms(start, end) },
                    )
                }
            }

            if (agenda.upcomingExams.isNotEmpty()) {
                item { BlSectionHeader(title = "近期考试") }
                items(agenda.upcomingExams, key = { it.id }) { exam ->
                    val days = exam.date?.let { ChronoUnit.DAYS.between(agenda.date, it) } ?: 0
                    BlCard {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(exam.courseName, style = MaterialTheme.typography.titleMedium)
                                Spacer(Modifier.height(2.dp))
                                Text(
                                    "${exam.date} ${exam.start?.format(TIME_FMT) ?: ""} · ${exam.location}",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = cs.onSurfaceVariant,
                                )
                            }
                            BlChip(
                                label = if (days == 0L) "今天" else "${days} 天后",
                                tone = if (days <= 5L) ChipTone.ERROR else ChipTone.WARNING,
                            )
                        }
                    }
                }
            }

            item { Spacer(Modifier.height(12.dp)) }
        }
    }
}

@Composable
private fun QuickActionTile(
    label: String,
    icon: ImageVector,
    modifier: Modifier = Modifier,
    onClick: () -> Unit,
) {
    val cs = MaterialTheme.colorScheme
    Surface(
        modifier = modifier
            .clip(RoundedCornerShape(16.dp))
            .clickable(onClick = onClick),
        shape = RoundedCornerShape(16.dp),
        color = cs.surfaceContainer,
        border = androidx.compose.foundation.BorderStroke(1.dp, cs.outlineVariant),
    ) {
        Column(
            modifier = Modifier.padding(vertical = 14.dp, horizontal = 4.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            Icon(icon, contentDescription = label, tint = cs.primary, modifier = Modifier.size(22.dp))
            Text(label, style = MaterialTheme.typography.labelMedium, color = cs.onSurface, maxLines = 1)
        }
    }
}

@Composable
private fun UrgentActivityRow(
    activity: Activity,
    now: java.time.LocalDateTime,
    onClick: () -> Unit,
) {
    val icon = when (activity.type) {
        ActivityType.HOMEWORK -> Icons.AutoMirrored.Rounded.Assignment
        ActivityType.QUIZ -> Icons.Rounded.Quiz
        ActivityType.SURVEY -> Icons.Rounded.Poll
        ActivityType.OTHER -> Icons.AutoMirrored.Rounded.EventNote
    }
    val bucket = activity.bucket(now)
    val badge = when {
        bucket == DeadlineBucket.OVERDUE_LATE_ALLOWED -> "可补交" to ChipTone.ERROR
        activity.dueTime != null -> {
            val hours = Duration.between(now, activity.dueTime).toHours().coerceAtLeast(1)
            "${hours}h 内" to ChipTone.WARNING
        }
        else -> "即将截止" to ChipTone.WARNING
    }
    BlCard(onClick = onClick) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Icon(icon, null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(20.dp))
            Spacer(Modifier.width(12.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(activity.title, style = MaterialTheme.typography.titleSmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
                if (activity.courseName.isNotBlank()) {
                    Spacer(Modifier.height(2.dp))
                    Text(activity.courseName, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1)
                }
            }
            Spacer(Modifier.width(8.dp))
            BlChip(label = badge.first, tone = badge.second)
        }
    }
}

@Composable
private fun TimelineEntryCard(
    entry: AgendaEntry,
    onClickActivity: (String) -> Unit,
    onFindClassroomForGap: (LocalTime, LocalTime) -> Unit,
) {
    val cs = MaterialTheme.colorScheme
    val ext = BlThemeTokens.extendedColors
    val dotColor = when (entry) {
        is AgendaEntry.ClassItem -> cs.primary
        is AgendaEntry.ExamItem -> cs.error
        is AgendaEntry.EventItem -> cs.secondary
        is AgendaEntry.DeadlineItem -> ext.warning
        is AgendaEntry.FreeGapItem -> cs.outline
    }
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            text = entry.startTime.format(TIME_FMT),
            style = MaterialTheme.typography.labelMedium,
            color = cs.onSurfaceVariant,
            modifier = Modifier.width(46.dp),
        )
        Box(modifier = Modifier.size(8.dp).clip(CircleShape).background(dotColor))
        Spacer(Modifier.width(12.dp))
        when (entry) {
            is AgendaEntry.ClassItem -> {
                BlCard(
                    modifier = Modifier.weight(1f),
                    containerColor = if (entry.inProgress) cs.primaryContainer.copy(alpha = 0.55f) else cs.surfaceContainer,
                ) {
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(entry.course.name, style = MaterialTheme.typography.titleMedium)
                            Spacer(Modifier.height(2.dp))
                            Text(
                                "${entry.startTime.format(TIME_FMT)}–${entry.endTime.format(TIME_FMT)} · ${entry.meeting.location}",
                                style = MaterialTheme.typography.bodySmall,
                                color = cs.onSurfaceVariant,
                            )
                        }
                        if (entry.inProgress) BlChip("进行中", ChipTone.SUCCESS)
                    }
                }
            }

            is AgendaEntry.EventItem -> {
                BlCard(modifier = Modifier.weight(1f)) {
                    Text(entry.todo.title, style = MaterialTheme.typography.titleMedium)
                    Spacer(Modifier.height(2.dp))
                    Text(
                        "${entry.startTime.format(TIME_FMT)}–${entry.endTime.format(TIME_FMT)}",
                        style = MaterialTheme.typography.bodySmall,
                        color = cs.onSurfaceVariant,
                    )
                }
            }

            is AgendaEntry.ExamItem -> {
                BlCard(modifier = Modifier.weight(1f), containerColor = cs.errorContainer, showBorder = false) {
                    Text("考试 · ${entry.exam.courseName}", style = MaterialTheme.typography.titleMedium, color = cs.onErrorContainer)
                    Text("${entry.exam.location} · 座位 ${entry.exam.seat}", style = MaterialTheme.typography.bodySmall, color = cs.onErrorContainer)
                }
            }

            is AgendaEntry.DeadlineItem -> {
                BlCard(
                    modifier = Modifier.weight(1f),
                    containerColor = ext.warningContainer.copy(alpha = 0.65f),
                    showBorder = false,
                    onClick = { onClickActivity(entry.activity.id) },
                ) {
                    Text(entry.activity.title, style = MaterialTheme.typography.titleSmall, color = ext.onWarningContainer, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    Text("${entry.activity.courseName} · ${entry.startTime.format(TIME_FMT)} 截止", style = MaterialTheme.typography.bodySmall, color = ext.onWarningContainer)
                }
            }

            is AgendaEntry.FreeGapItem -> {
                Surface(
                    modifier = Modifier
                        .weight(1f)
                        .clip(RoundedCornerShape(14.dp))
                        .clickable { onFindClassroomForGap(entry.startTime, entry.endTime) },
                    shape = RoundedCornerShape(14.dp),
                    color = cs.surfaceContainerLow,
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween,
                    ) {
                        Text(
                            "空档 ${entry.durationMinutes} 分钟 · 找自习教室",
                            style = MaterialTheme.typography.labelMedium,
                            color = cs.primary,
                        )
                        Icon(Icons.Rounded.ChevronRight, null, tint = cs.primary, modifier = Modifier.size(18.dp))
                    }
                }
            }
        }
    }
}
