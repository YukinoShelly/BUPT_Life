package io.github.yukinoshelly.buptlife.feature.today

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.painterResource
import io.github.yukinoshelly.buptlife.R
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
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.Assignment
import androidx.compose.material.icons.automirrored.rounded.EventNote
import androidx.compose.material.icons.rounded.AddTask
import androidx.compose.material.icons.rounded.ChevronRight
import androidx.compose.material.icons.rounded.MeetingRoom
import androidx.compose.material.icons.rounded.Payments
import androidx.compose.material.icons.rounded.Poll
import androidx.compose.material.icons.rounded.Quiz
import androidx.compose.material.icons.rounded.Sync
import androidx.compose.material.icons.rounded.WarningAmber
import androidx.compose.material3.AssistChip
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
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
    onOpenSyncCenter: () -> Unit,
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
        topBar = {
            TopAppBar(
                title = {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Image(
                            painter = painterResource(id = R.drawable.mascot_avatar),
                            contentDescription = "BUPT生活",
                            contentScale = ContentScale.Crop,
                            modifier = Modifier.size(36.dp).clip(CircleShape),
                        )
                        Spacer(Modifier.width(10.dp))
                        Column {
                            Text(
                                text = "${agenda.date.monthValue}月${agenda.date.dayOfMonth}日 $weekdayCn",
                                style = MaterialTheme.typography.titleLarge,
                            )
                            Text(
                                text = "第 ${agenda.week} 周 · ${state.term.name}",
                                style = MaterialTheme.typography.labelMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    }
                },
                actions = {
                    IconButton(onClick = onRefreshAll) {
                        Icon(Icons.Rounded.Sync, contentDescription = "前台刷新全部校园源")
                    }
                    Surface(
                        modifier = Modifier
                            .padding(end = 12.dp)
                            .clip(RoundedCornerShape(20.dp))
                            .clickable(onClick = onOpenSyncCenter),
                        color = BlThemeTokens.extendedColors.successContainer,
                    ) {
                        Text(
                            text = "已同步",
                            style = MaterialTheme.typography.labelMedium,
                            color = BlThemeTokens.extendedColors.onSuccessContainer,
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp),
                        )
                    }
                },
            )
        },
    ) { innerPadding ->
        LazyColumn(
            modifier = Modifier.fillMaxSize().padding(innerPadding),
            contentPadding = PaddingValues(horizontal = 16.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            agenda.goingNow?.let { site ->
                item {
                    GoingNowBanner(site = site, onClick = onOpenUcloudCourses)
                }
            }

            item {
                NextClassCard(
                    state = agenda.nextClass,
                    onClickCourse = { onOpenTimetableTab() },
                    onImportOrSync = onOpenTimetableTab,
                )
            }

            if (agenda.conflicts.isNotEmpty()) {
                item {
                    BlCard(containerColor = MaterialTheme.colorScheme.errorContainer) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Icon(
                                Icons.Rounded.WarningAmber,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.onErrorContainer,
                            )
                            Spacer(Modifier.width(8.dp))
                            Text(
                                text = "发现 ${agenda.conflicts.size} 处日程冲突",
                                style = MaterialTheme.typography.titleMedium,
                                color = MaterialTheme.colorScheme.onErrorContainer,
                            )
                        }
                        Spacer(Modifier.height(6.dp))
                        agenda.conflicts.forEach { c ->
                            Text(
                                text = "• ${c.firstTitle} 与 ${c.secondTitle}（${c.overlapStart.format(TIME_FMT)}）",
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onErrorContainer,
                            )
                        }
                    }
                }
            }

            item {
                LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    item {
                        AssistChip(
                            onClick = onOpenLedger,
                            label = { Text("记一笔") },
                            leadingIcon = { Icon(Icons.Rounded.Payments, null, Modifier.size(18.dp)) },
                        )
                    }
                    item {
                        AssistChip(
                            onClick = onQuickAddTodo,
                            label = { Text("新建待办") },
                            leadingIcon = { Icon(Icons.Rounded.AddTask, null, Modifier.size(18.dp)) },
                        )
                    }
                    item {
                        AssistChip(
                            onClick = { onOpenClassrooms(null, null) },
                            label = { Text("查空教室") },
                            leadingIcon = { Icon(Icons.Rounded.MeetingRoom, null, Modifier.size(18.dp)) },
                        )
                    }
                    item {
                        AssistChip(
                            onClick = onOpenUcloudCourses,
                            label = { Text("教学云课程") },
                            leadingIcon = { Icon(Icons.AutoMirrored.Rounded.Assignment, null, Modifier.size(18.dp)) },
                        )
                    }
                }
            }

            if (agenda.urgentActivities.isNotEmpty()) {
                item {
                    BlSectionHeader(
                        title = "24 小时内紧急待办 (${agenda.urgentActivities.size})",
                        actionLabel = "全部待办",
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

            item {
                BlSectionHeader(title = "今日时间线")
            }

            items(agenda.timeline) { entry ->
                TimelineEntryCard(
                    entry = entry,
                    onClickActivity = onOpenActivity,
                    onFindClassroomForGap = { start, end -> onOpenClassrooms(start, end) },
                )
            }

            if (agenda.upcomingExams.isNotEmpty()) {
                item {
                    BlSectionHeader(title = "近期考试倒计时")
                }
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
                                Text(
                                    "${exam.date} ${exam.start?.format(TIME_FMT) ?: ""} · ${exam.location} · 座位 ${exam.seat}",
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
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

            item { Spacer(Modifier.height(16.dp)) }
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
        bucket == DeadlineBucket.OVERDUE_LATE_ALLOWED -> "已逾期·可补交" to ChipTone.ERROR
        activity.dueTime != null -> {
            val hours = Duration.between(now, activity.dueTime).toHours().coerceAtLeast(1)
            "还剩 ${hours} 小时" to ChipTone.WARNING
        }
        else -> "即将截止" to ChipTone.WARNING
    }
    BlCard(onClick = onClick) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Icon(
                icon,
                contentDescription = activity.type.label,
                tint = MaterialTheme.colorScheme.primary,
                modifier = Modifier.size(22.dp),
            )
            Spacer(Modifier.width(12.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = activity.title,
                    style = MaterialTheme.typography.titleMedium,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Text(
                    text = "${activity.courseName} · ${activity.teachers}",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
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
            style = MaterialTheme.typography.labelLarge,
            color = cs.onSurfaceVariant,
            modifier = Modifier.width(48.dp),
        )
        Box(
            modifier = Modifier
                .size(10.dp)
                .clip(CircleShape)
                .background(dotColor),
        )
        Spacer(Modifier.width(10.dp))
        when (entry) {
            is AgendaEntry.ClassItem -> {
                BlCard(
                    modifier = Modifier.weight(1f),
                    containerColor = if (entry.inProgress) cs.primaryContainer.copy(alpha = 0.55f) else cs.surfaceContainer,
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(entry.course.name, style = MaterialTheme.typography.titleMedium)
                            Text(
                                "${entry.startTime.format(TIME_FMT)}–${entry.endTime.format(TIME_FMT)} · ${entry.meeting.location} · ${entry.course.teacher}",
                                style = MaterialTheme.typography.bodyMedium,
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
                    Text(
                        "${entry.startTime.format(TIME_FMT)}–${entry.endTime.format(TIME_FMT)} · ${entry.todo.note.ifBlank { "本地日程" }}",
                        style = MaterialTheme.typography.bodyMedium,
                        color = cs.onSurfaceVariant,
                    )
                }
            }

            is AgendaEntry.ExamItem -> {
                BlCard(modifier = Modifier.weight(1f), containerColor = cs.errorContainer) {
                    Text("考试 · ${entry.exam.courseName}", style = MaterialTheme.typography.titleMedium, color = cs.onErrorContainer)
                    Text("${entry.exam.location} · 座位 ${entry.exam.seat}", style = MaterialTheme.typography.bodyMedium, color = cs.onErrorContainer)
                }
            }

            is AgendaEntry.DeadlineItem -> {
                BlCard(
                    modifier = Modifier.weight(1f),
                    containerColor = ext.warningContainer.copy(alpha = 0.65f),
                    onClick = { onClickActivity(entry.activity.id) },
                ) {
                    Text(
                        "截止 · ${entry.activity.title}",
                        style = MaterialTheme.typography.titleMedium,
                        color = ext.onWarningContainer,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Text(
                        "${entry.activity.courseName} · ${entry.startTime.format(TIME_FMT)} 截止",
                        style = MaterialTheme.typography.bodyMedium,
                        color = ext.onWarningContainer.copy(alpha = 0.85f),
                    )
                }
            }

            is AgendaEntry.FreeGapItem -> {
                Surface(
                    modifier = Modifier
                        .weight(1f)
                        .clip(MaterialTheme.shapes.medium)
                        .clickable { onFindClassroomForGap(entry.startTime, entry.endTime) },
                    shape = MaterialTheme.shapes.medium,
                    color = cs.surfaceContainerLow,
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween,
                    ) {
                        Column {
                            Text(
                                "课间空档 · ${entry.startTime.format(TIME_FMT)}–${entry.endTime.format(TIME_FMT)} (${entry.durationMinutes} 分钟)",
                                style = MaterialTheme.typography.bodyMedium,
                                fontWeight = FontWeight.Medium,
                                color = cs.primary,
                            )
                            Text(
                                "点击查看该时段全程空闲教室并加入自习",
                                style = MaterialTheme.typography.labelMedium,
                                color = cs.onSurfaceVariant,
                            )
                        }
                        Icon(Icons.Rounded.ChevronRight, contentDescription = null, tint = cs.primary)
                    }
                }
            }
        }
    }
}
