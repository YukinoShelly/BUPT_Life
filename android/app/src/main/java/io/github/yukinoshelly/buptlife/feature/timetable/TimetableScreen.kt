package io.github.yukinoshelly.buptlife.feature.timetable

import androidx.compose.foundation.BorderStroke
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
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.CalendarViewDay
import androidx.compose.material.icons.rounded.GridView
import androidx.compose.material.icons.rounded.Today
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import io.github.yukinoshelly.buptlife.AppUiState
import io.github.yukinoshelly.buptlife.core.designsystem.component.BlCard
import io.github.yukinoshelly.buptlife.core.designsystem.component.BlChip
import io.github.yukinoshelly.buptlife.core.designsystem.component.ChipTone
import io.github.yukinoshelly.buptlife.core.designsystem.theme.BlThemeTokens
import io.github.yukinoshelly.buptlife.core.designsystem.theme.CoursePalette
import io.github.yukinoshelly.buptlife.core.model.Course
import io.github.yukinoshelly.buptlife.core.model.Meeting
import io.github.yukinoshelly.buptlife.core.model.MockCampusSeed
import io.github.yukinoshelly.buptlife.core.model.Source
import java.time.DayOfWeek
import java.time.format.DateTimeFormatter

private val SECTION_FMT: DateTimeFormatter = DateTimeFormatter.ofPattern("HH:mm")

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun TimetableScreen(
    state: AppUiState,
    onSelectWeek: (Int) -> Unit,
    onToggleView: () -> Unit,
    onUpdateCourseColor: (String, Int?) -> Unit,
    onAddLocalCourse: (String, String, String, DayOfWeek, Int, Int) -> Unit,
    onOpenUcloudCourses: () -> Unit,
) {
    var selectedDetail by remember { mutableStateOf<Pair<Course, Meeting>?>(null) }
    var showAddDialog by remember { mutableStateOf(false) }

    val days = if (state.settings.showWeekend) {
        DayOfWeek.entries
    } else {
        listOf(DayOfWeek.MONDAY, DayOfWeek.TUESDAY, DayOfWeek.WEDNESDAY, DayOfWeek.THURSDAY, DayOfWeek.FRIDAY)
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = {
                    Column {
                        Text("第 ${state.selectedWeek} 周", style = MaterialTheme.typography.titleLarge)
                        Text(
                            if (state.selectedWeek == state.term.currentWeek) "本周 · ${state.term.name}" else "非本周预览",
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                },
                actions = {
                    IconButton(onClick = { onSelectWeek(state.term.currentWeek) }) {
                        Icon(Icons.Rounded.Today, contentDescription = "回到本周")
                    }
                    IconButton(onClick = onToggleView) {
                        Icon(
                            if (state.isDayTimetableView) Icons.Rounded.GridView else Icons.Rounded.CalendarViewDay,
                            contentDescription = "切换周/日视图",
                        )
                    }
                    IconButton(onClick = { showAddDialog = true }) {
                        Icon(Icons.Rounded.Add, contentDescription = "新建本地课程")
                    }
                },
            )
        },
    ) { innerPadding ->
        Column(modifier = Modifier.fillMaxSize().padding(innerPadding)) {
            LazyRow(
                contentPadding = PaddingValues(horizontal = 12.dp, vertical = 4.dp),
                horizontalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                items((1..state.term.totalWeeks).toList()) { week ->
                    FilterChip(
                        selected = week == state.selectedWeek,
                        onClick = { onSelectWeek(week) },
                        label = {
                            Text(if (week == state.term.currentWeek) "第${week}周·今" else "第${week}周")
                        },
                    )
                }
            }

            if (state.isDayTimetableView) {
                DayTimetableList(
                    state = state,
                    days = days,
                    onClickCourse = { c, m -> selectedDetail = c to m },
                )
            } else {
                WeekTimetableGrid(
                    state = state,
                    days = days,
                    onClickCourse = { c, m -> selectedDetail = c to m },
                )
            }
        }
    }

    selectedDetail?.let { (course, meeting) ->
        ModalBottomSheet(onDismissRequest = { selectedDetail = null }) {
            Column(modifier = Modifier.padding(horizontal = 20.dp, vertical = 8.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(course.name, style = MaterialTheme.typography.headlineSmall, modifier = Modifier.weight(1f))
                    BlChip(
                        label = if (course.source == Source.LOCAL) "本地课程" else "移动教务",
                        tone = if (course.source == Source.LOCAL) ChipTone.INFO else ChipTone.SUCCESS,
                    )
                }
                Spacer(Modifier.height(8.dp))
                Text("教师：${course.teacher}", style = MaterialTheme.typography.bodyLarge)
                Text("教室：${meeting.location}", style = MaterialTheme.typography.bodyLarge)
                Text(
                    "时间：第${meeting.startSection}–${meeting.endSection}节（${meeting.startTime.format(SECTION_FMT)}–${meeting.endTime.format(SECTION_FMT)}）",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Text(
                    "周次：${meeting.weeks.minOrNull()}–${meeting.weeks.maxOrNull()} 周（共 ${meeting.weeks.size} 周）",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Spacer(Modifier.height(14.dp))
                Text("自定义课程颜色（12 色 WCAG AA）", style = MaterialTheme.typography.labelLarge)
                Spacer(Modifier.height(8.dp))
                val palette = if (BlThemeTokens.isDark) CoursePalette.dark else CoursePalette.light
                LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    items(palette.indices.toList()) { idx ->
                        Box(
                            modifier = Modifier
                                .size(32.dp)
                                .clip(CircleShape)
                                .background(palette[idx].container)
                                .clickable {
                                    onUpdateCourseColor(course.id, idx)
                                    selectedDetail = null
                                },
                        )
                    }
                }
                Spacer(Modifier.height(14.dp))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.End,
                ) {
                    TextButton(onClick = {
                        selectedDetail = null
                        onOpenUcloudCourses()
                    }) {
                        Text("查看教学云课程")
                    }
                    TextButton(onClick = { selectedDetail = null }) {
                        Text("关闭")
                    }
                }
                Spacer(Modifier.height(18.dp))
            }
        }
    }

    if (showAddDialog) {
        var name by remember { mutableStateOf("") }
        var teacher by remember { mutableStateOf("") }
        var room by remember { mutableStateOf("") }
        AlertDialog(
            onDismissRequest = { showAddDialog = false },
            title = { Text("新建本地课程（同步不覆盖）") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(value = name, onValueChange = { name = it }, label = { Text("课程名称") }, singleLine = true)
                    OutlinedTextField(value = teacher, onValueChange = { teacher = it }, label = { Text("教师 / 备注") }, singleLine = true)
                    OutlinedTextField(value = room, onValueChange = { room = it }, label = { Text("教室地点") }, singleLine = true)
                    Text("默认添加至周二晚 10–11 节（18:30–20:05）", style = MaterialTheme.typography.labelMedium)
                }
            },
            confirmButton = {
                TextButton(
                    enabled = name.isNotBlank(),
                    onClick = {
                        onAddLocalCourse(name, teacher, room, DayOfWeek.TUESDAY, 10, 11)
                        showAddDialog = false
                    },
                ) { Text("保存") }
            },
            dismissButton = {
                TextButton(onClick = { showAddDialog = false }) { Text("取消") }
            },
        )
    }
}

@Composable
private fun WeekTimetableGrid(
    state: AppUiState,
    days: List<DayOfWeek>,
    onClickCourse: (Course, Meeting) -> Unit,
) {
    val cs = MaterialTheme.colorScheme
    val dark = BlThemeTokens.isDark
    val weekStart = state.term.startDate.plusWeeks((state.selectedWeek - 1).toLong())
    val today = state.now.toLocalDate()
    val sectionHeight = 56.dp

    // Sticky weekday header
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .background(cs.surfaceContainerLow)
            .padding(vertical = 6.dp),
    ) {
        Spacer(Modifier.width(34.dp))
        days.forEach { day ->
            val date = weekStart.plusDays((day.value - 1).toLong())
            val isToday = date == today
            val dayLabel = when (day) {
                DayOfWeek.MONDAY -> "一"
                DayOfWeek.TUESDAY -> "二"
                DayOfWeek.WEDNESDAY -> "三"
                DayOfWeek.THURSDAY -> "四"
                DayOfWeek.FRIDAY -> "五"
                DayOfWeek.SATURDAY -> "六"
                DayOfWeek.SUNDAY -> "日"
            }
            Column(
                modifier = Modifier
                    .weight(1f)
                    .clip(RoundedCornerShape(8.dp))
                    .background(if (isToday) cs.primaryContainer else cs.surfaceContainerLow)
                    .padding(vertical = 2.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                Text(
                    text = dayLabel,
                    style = MaterialTheme.typography.labelMedium,
                    fontWeight = if (isToday) FontWeight.Bold else FontWeight.Medium,
                    color = if (isToday) cs.onPrimaryContainer else cs.onSurface,
                )
                Text(
                    text = "${date.monthValue}/${date.dayOfMonth}",
                    style = MaterialTheme.typography.labelSmall,
                    color = if (isToday) cs.onPrimaryContainer else cs.onSurfaceVariant,
                )
            }
        }
    }

    val scroll = rememberScrollState()
    Row(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(scroll)
            .padding(bottom = 16.dp),
    ) {
        // Section time column
        Column(modifier = Modifier.width(34.dp)) {
            MockCampusSeed.sections.forEach { sec ->
                Box(
                    modifier = Modifier.height(sectionHeight).fillMaxWidth(),
                    contentAlignment = Alignment.Center,
                ) {
                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        Text("${sec.section}", style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.SemiBold)
                        Text(
                            sec.start.format(SECTION_FMT),
                            style = MaterialTheme.typography.labelSmall,
                            color = cs.onSurfaceVariant,
                        )
                    }
                }
            }
        }

        // Day columns
        days.forEach { day ->
            val date = weekStart.plusDays((day.value - 1).toLong())
            val isToday = date == today
            val dayMeetings = state.courses.filter { !it.course.hidden }.flatMap { cwm ->
                cwm.meetings
                    .filter { it.dayOfWeek == day }
                    .filter { state.selectedWeek in it.weeks || state.settings.showGhostCourses }
                    .map { cwm.course to it }
            }
            val groupedBySlot = dayMeetings.groupBy { it.second.startSection }

            Box(
                modifier = Modifier
                    .weight(1f)
                    .height(sectionHeight * MockCampusSeed.sections.size)
                    .background(if (isToday) cs.primaryContainer.copy(alpha = 0.22f) else cs.surface),
            ) {
                // Grid lines
                Column {
                    repeat(MockCampusSeed.sections.size) {
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(sectionHeight)
                                .padding(bottom = 0.5.dp),
                        ) {
                            Box(
                                modifier = Modifier
                                    .align(Alignment.BottomCenter)
                                    .fillMaxWidth()
                                    .height(0.5.dp)
                                    .background(cs.outlineVariant.copy(alpha = 0.45f)),
                            )
                        }
                    }
                }

                groupedBySlot.forEach { (startSection, itemsInSlot) ->
                    val maxSpan = itemsInSlot.maxOf { (it.second.endSection - it.second.startSection + 1).coerceAtLeast(1) }
                    val topOffset = sectionHeight * (startSection - 1)
                    Row(
                        modifier = Modifier
                            .padding(top = topOffset + 2.dp, start = 1.5.dp, end = 1.5.dp)
                            .fillMaxWidth()
                            .height(sectionHeight * maxSpan - 4.dp),
                        horizontalArrangement = Arrangement.spacedBy(2.dp),
                    ) {
                        itemsInSlot.forEach { (course, meeting) ->
                            val isActive = state.selectedWeek in meeting.weeks
                            val pair = CoursePalette.pairFor(course.name, course.colorIndex, dark)
                            Surface(
                                modifier = Modifier
                                    .weight(1f)
                                    .fillMaxSize()
                                    .clip(RoundedCornerShape(8.dp))
                                    .clickable { onClickCourse(course, meeting) },
                                shape = RoundedCornerShape(8.dp),
                                color = if (isActive) pair.container else cs.surfaceContainerLowest,
                                border = if (!isActive) BorderStroke(1.dp, cs.outlineVariant) else null,
                            ) {
                                Column(
                                    modifier = Modifier.padding(4.dp),
                                    verticalArrangement = Arrangement.SpaceBetween,
                                ) {
                                    Text(
                                        text = if (isActive) course.name else "[非本周]${course.name}",
                                        style = MaterialTheme.typography.labelSmall,
                                        fontWeight = FontWeight.SemiBold,
                                        color = if (isActive) pair.content else cs.onSurfaceVariant,
                                        maxLines = 3,
                                        overflow = TextOverflow.Ellipsis,
                                    )
                                    Text(
                                        text = "@${meeting.location}",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = if (isActive) pair.content.copy(alpha = 0.85f) else cs.onSurfaceVariant,
                                        maxLines = 2,
                                        overflow = TextOverflow.Ellipsis,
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

@Composable
private fun DayTimetableList(
    state: AppUiState,
    days: List<DayOfWeek>,
    onClickCourse: (Course, Meeting) -> Unit,
) {
    LazyColumn(
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        days.forEach { day ->
            val itemsForDay = state.courses.filter { !it.course.hidden }.flatMap { cwm ->
                cwm.meetings
                    .filter { it.dayOfWeek == day && state.selectedWeek in it.weeks }
                    .map { cwm.course to it }
            }.sortedBy { it.second.startSection }
            if (itemsForDay.isNotEmpty()) {
                item {
                    Text(
                        text = day.name,
                        style = MaterialTheme.typography.labelLarge,
                        color = MaterialTheme.colorScheme.primary,
                    )
                }
                items(itemsForDay) { (course, meeting) ->
                    BlCard(onClick = { onClickCourse(course, meeting) }) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                        ) {
                            Text(course.name, style = MaterialTheme.typography.titleMedium)
                            Text(
                                "${meeting.startTime.format(SECTION_FMT)}–${meeting.endTime.format(SECTION_FMT)}",
                                style = MaterialTheme.typography.labelLarge,
                                textAlign = TextAlign.End,
                            )
                        }
                        Spacer(Modifier.height(4.dp))
                        Text(
                            "${meeting.location} · ${course.teacher} · 第${meeting.startSection}–${meeting.endSection}节",
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
            }
        }
    }
}
