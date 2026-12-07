package io.github.yukinoshelly.buptlife.feature.timetable

import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.ChevronLeft
import androidx.compose.material.icons.rounded.ChevronRight
import androidx.compose.material.icons.rounded.Menu
import androidx.compose.material.icons.rounded.MoreVert
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import io.github.yukinoshelly.buptlife.AppUiState
import io.github.yukinoshelly.buptlife.R
import io.github.yukinoshelly.buptlife.core.designsystem.component.BlCard
import io.github.yukinoshelly.buptlife.core.designsystem.theme.BlThemeTokens
import io.github.yukinoshelly.buptlife.core.designsystem.theme.CoursePalette
import io.github.yukinoshelly.buptlife.core.model.BuptBellSchedule
import io.github.yukinoshelly.buptlife.core.model.Course
import io.github.yukinoshelly.buptlife.core.model.Meeting
import io.github.yukinoshelly.buptlife.core.model.Source
import java.time.DayOfWeek
import java.time.Duration
import java.time.format.DateTimeFormatter

private val HHMM_FMT: DateTimeFormatter = DateTimeFormatter.ofPattern("HH:mm")
private val MD_FMT: DateTimeFormatter = DateTimeFormatter.ofPattern("MM-dd")

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun TimetableScreen(
    state: AppUiState,
    onOpenDrawer: () -> Unit,
    onSelectWeek: (Int) -> Unit,
    onToggleView: () -> Unit,
    onUpdateCourseColor: (String, Int?) -> Unit,
    onAddLocalCourse: (String, String, String, DayOfWeek, Int, Int) -> Unit,
    onSyncJwgl: () -> Unit,
    onOpenAccountDrawer: () -> Unit,
    onExportIcs: (Uri) -> Unit,
    onOpenUcloudCourses: () -> Unit,
) {
    var selectedDetail by remember { mutableStateOf<Pair<Course, Meeting>?>(null) }
    var showAddDialog by remember { mutableStateOf(false) }
    var showWeekPicker by remember { mutableStateOf(false) }
    var menuExpanded by remember { mutableStateOf(false) }

    val icsExportLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.CreateDocument("text/calendar"),
    ) { uri -> if (uri != null) onExportIcs(uri) }

    val days = if (state.settings.showWeekend) {
        DayOfWeek.entries
    } else {
        listOf(DayOfWeek.MONDAY, DayOfWeek.TUESDAY, DayOfWeek.WEDNESDAY, DayOfWeek.THURSDAY, DayOfWeek.FRIDAY)
    }

    val weekMonday = state.term.startDate.plusWeeks((state.selectedWeek - 1).toLong())
    val weekSunday = weekMonday.plusDays(6)
    val weekSessionCount = state.courses
        .filter { !it.course.hidden }
        .sumOf { cwm -> cwm.meetings.count { state.selectedWeek in it.weeks } }
    val cs = MaterialTheme.colorScheme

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
                            text = if (state.isDayTimetableView) "全部课程" else "课程表",
                            style = MaterialTheme.typography.titleLarge,
                            fontWeight = FontWeight.Bold,
                        )
                        Text(
                            text = state.term.name,
                            style = MaterialTheme.typography.labelSmall,
                            color = cs.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                },
                actions = {
                    Box {
                        IconButton(onClick = { menuExpanded = true }) {
                            Icon(Icons.Rounded.MoreVert, contentDescription = "更多操作")
                        }
                        DropdownMenu(
                            expanded = menuExpanded,
                            onDismissRequest = { menuExpanded = false },
                        ) {
                            DropdownMenuItem(
                                text = { Text("从教务同步课表") },
                                onClick = {
                                    menuExpanded = false
                                    if (state.isJwglConnected) onSyncJwgl() else onOpenAccountDrawer()
                                },
                            )
                            DropdownMenuItem(
                                text = { Text(if (state.isDayTimetableView) "切回周网格视图" else "查看全部课程列表") },
                                onClick = {
                                    menuExpanded = false
                                    onToggleView()
                                },
                            )
                            DropdownMenuItem(
                                text = { Text("添加本地课程") },
                                onClick = {
                                    menuExpanded = false
                                    showAddDialog = true
                                },
                            )
                            DropdownMenuItem(
                                text = { Text("导出课表到日历 (.ics)") },
                                onClick = {
                                    menuExpanded = false
                                    icsExportLauncher.launch("bupt-timetable-${state.term.id}.ics")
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
    ) { innerPadding ->
        Column(modifier = Modifier.fillMaxSize().padding(innerPadding)) {
            if (state.isSyncing) {
                LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
            }

            if (state.courses.isEmpty()) {
                // Calm v1.3.3-style centered empty state
                Box(
                    modifier = Modifier.fillMaxSize().padding(horizontal = 32.dp),
                    contentAlignment = Alignment.Center,
                ) {
                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        Image(
                            painter = painterResource(id = R.drawable.ic_launcher_v133),
                            contentDescription = null,
                            contentScale = ContentScale.Fit,
                            modifier = Modifier.size(64.dp).clip(RoundedCornerShape(16.dp)),
                        )
                        Spacer(Modifier.height(18.dp))
                        Text("还没有课表", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.SemiBold)
                        Spacer(Modifier.height(6.dp))
                        Text(
                            "登录移动教务，直接读取本学期个人课表",
                            style = MaterialTheme.typography.bodyMedium,
                            color = cs.onSurfaceVariant,
                            textAlign = TextAlign.Center,
                        )
                        Spacer(Modifier.height(22.dp))
                        Button(
                            onClick = if (state.isJwglConnected) onSyncJwgl else onOpenAccountDrawer,
                            shape = RoundedCornerShape(24.dp),
                            contentPadding = PaddingValues(horizontal = 28.dp, vertical = 12.dp),
                        ) {
                            Text(if (state.isJwglConnected) "从教务同步课表" else "打开侧边栏登录教务")
                        }
                        Spacer(Modifier.height(8.dp))
                        TextButton(onClick = { showAddDialog = true }) {
                            Text("手动添加一门课程")
                        }
                    }
                }
            } else {
                // v1.3.3 Floating Pill Week Switcher
                Surface(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp, vertical = 6.dp),
                    shape = RoundedCornerShape(22.dp),
                    color = cs.surfaceContainer,
                    border = BorderStroke(1.dp, cs.outlineVariant),
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 6.dp, vertical = 6.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        IconButton(
                            onClick = { onSelectWeek((state.selectedWeek - 1).coerceAtLeast(1)) },
                            enabled = state.selectedWeek > 1,
                        ) {
                            Icon(Icons.Rounded.ChevronLeft, contentDescription = "上一周")
                        }
                        Column(
                            modifier = Modifier
                                .weight(1f)
                                .clip(RoundedCornerShape(12.dp))
                                .clickable { showWeekPicker = true }
                                .padding(vertical = 2.dp),
                            horizontalAlignment = Alignment.CenterHorizontally,
                        ) {
                            Text(
                                text = "第 ${state.selectedWeek} 周",
                                style = MaterialTheme.typography.titleMedium,
                                fontWeight = FontWeight.Bold,
                            )
                            Text(
                                text = "${weekMonday.format(MD_FMT)} ~ ${weekSunday.format(MD_FMT)} · " +
                                    if (weekSessionCount == 0) "本周无课" else "本周 $weekSessionCount 节",
                                style = MaterialTheme.typography.labelSmall,
                                color = cs.onSurfaceVariant,
                            )
                        }
                        if (state.selectedWeek != state.term.currentWeek) {
                            Surface(
                                modifier = Modifier
                                    .clip(RoundedCornerShape(16.dp))
                                    .clickable { onSelectWeek(state.term.currentWeek) },
                                shape = RoundedCornerShape(16.dp),
                                color = cs.primaryContainer,
                            ) {
                                Text(
                                    text = "今天",
                                    style = MaterialTheme.typography.labelMedium,
                                    color = cs.onPrimaryContainer,
                                    fontWeight = FontWeight.SemiBold,
                                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp),
                                )
                            }
                            Spacer(Modifier.width(2.dp))
                        }
                        IconButton(
                            onClick = { onSelectWeek((state.selectedWeek + 1).coerceAtMost(state.term.totalWeeks)) },
                            enabled = state.selectedWeek < state.term.totalWeeks,
                        ) {
                            Icon(Icons.Rounded.ChevronRight, contentDescription = "下一周")
                        }
                    }
                }

                Spacer(Modifier.height(4.dp))

                if (state.isDayTimetableView) {
                    CourseListView(
                        state = state,
                        days = days,
                        onClickCourse = { c, m -> selectedDetail = c to m },
                    )
                } else {
                    V133WeeklyGrid(
                        state = state,
                        days = days,
                        onClickCourse = { c, m -> selectedDetail = c to m },
                    )
                }
            }
        }
    }

    // Week picker sheet
    if (showWeekPicker) {
        ModalBottomSheet(onDismissRequest = { showWeekPicker = false }) {
            Column(modifier = Modifier.padding(horizontal = 20.dp, vertical = 8.dp)) {
                Text("选择教学周", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.SemiBold)
                Spacer(Modifier.height(12.dp))
                LazyVerticalGrid(
                    columns = GridCells.Fixed(5),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                    modifier = Modifier.height(220.dp),
                ) {
                    items((1..state.term.totalWeeks).toList()) { w ->
                        val isSelected = w == state.selectedWeek
                        val isCurrent = w == state.term.currentWeek
                        Surface(
                            modifier = Modifier
                                .clip(RoundedCornerShape(12.dp))
                                .clickable {
                                    onSelectWeek(w)
                                    showWeekPicker = false
                                },
                            shape = RoundedCornerShape(12.dp),
                            color = when {
                                isSelected -> cs.primary
                                isCurrent -> cs.primaryContainer
                                else -> cs.surfaceContainerHigh
                            },
                        ) {
                            Box(
                                modifier = Modifier.padding(vertical = 10.dp),
                                contentAlignment = Alignment.Center,
                            ) {
                                Text(
                                    text = if (isCurrent) "$w·今" else "$w",
                                    style = MaterialTheme.typography.labelLarge,
                                    color = when {
                                        isSelected -> cs.onPrimary
                                        isCurrent -> cs.onPrimaryContainer
                                        else -> cs.onSurface
                                    },
                                )
                            }
                        }
                    }
                }
                Spacer(Modifier.height(16.dp))
            }
        }
    }

    // Course detail sheet (clean v1.3.3 style)
    selectedDetail?.let { (course, meeting) ->
        val dayName = weekdayLabel(meeting.dayOfWeek)
        ModalBottomSheet(onDismissRequest = { selectedDetail = null }) {
            Column(modifier = Modifier.padding(horizontal = 24.dp, vertical = 8.dp)) {
                Text(course.name, style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Bold)
                Spacer(Modifier.height(14.dp))
                DetailRow("教室", meeting.location.ifBlank { "待定" })
                DetailRow("教师", course.teacher.ifBlank { "未知" })
                DetailRow(
                    "时间",
                    "$dayName 第${meeting.startSection}–${meeting.endSection}节（${meeting.startTime.format(HHMM_FMT)}–${meeting.endTime.format(HHMM_FMT)}）",
                )
                DetailRow("周次", formatWeekSummary(meeting.weeks))
                Spacer(Modifier.height(18.dp))
                Text("卡片配色", style = MaterialTheme.typography.labelLarge, color = cs.onSurfaceVariant)
                Spacer(Modifier.height(10.dp))
                val palette = if (BlThemeTokens.isDark) CoursePalette.dark else CoursePalette.light
                LazyRow(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    items(palette.indices.toList()) { idx ->
                        Box(
                            modifier = Modifier
                                .size(30.dp)
                                .clip(CircleShape)
                                .background(palette[idx].container)
                                .clickable {
                                    onUpdateCourseColor(course.id, idx)
                                    selectedDetail = null
                                },
                        )
                    }
                }
                Spacer(Modifier.height(18.dp))
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
                    TextButton(onClick = {
                        selectedDetail = null
                        onOpenUcloudCourses()
                    }) { Text("教学云课程") }
                    Spacer(Modifier.width(8.dp))
                    TextButton(onClick = { selectedDetail = null }) { Text("知道了") }
                }
                Spacer(Modifier.height(16.dp))
            }
        }
    }

    if (showAddDialog) {
        var name by remember { mutableStateOf("") }
        var teacher by remember { mutableStateOf("") }
        var room by remember { mutableStateOf("") }
        var dayIdx by remember { mutableIntStateOf(1) }
        var startSec by remember { mutableStateOf("1") }
        var endSec by remember { mutableStateOf("2") }
        val dayLabels = listOf("一", "二", "三", "四", "五", "六", "日")
        AlertDialog(
            onDismissRequest = { showAddDialog = false },
            title = { Text("添加本地课程") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    OutlinedTextField(value = name, onValueChange = { name = it }, label = { Text("课程名称") }, singleLine = true)
                    OutlinedTextField(value = teacher, onValueChange = { teacher = it }, label = { Text("教师") }, singleLine = true)
                    OutlinedTextField(value = room, onValueChange = { room = it }, label = { Text("教室") }, singleLine = true)
                    LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        items(dayLabels.indices.toList()) { i ->
                            FilterChip(
                                selected = dayIdx == i + 1,
                                onClick = { dayIdx = i + 1 },
                                label = { Text("周${dayLabels[i]}") },
                            )
                        }
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        OutlinedTextField(
                            value = startSec,
                            onValueChange = { startSec = it.filter(Char::isDigit) },
                            label = { Text("开始节(1-14)") },
                            singleLine = true,
                            modifier = Modifier.weight(1f),
                        )
                        OutlinedTextField(
                            value = endSec,
                            onValueChange = { endSec = it.filter(Char::isDigit) },
                            label = { Text("结束节(1-14)") },
                            singleLine = true,
                            modifier = Modifier.weight(1f),
                        )
                    }
                }
            },
            confirmButton = {
                val s = (startSec.toIntOrNull() ?: 1).coerceIn(1, 14)
                val e = (endSec.toIntOrNull() ?: s).coerceIn(s, 14)
                TextButton(
                    enabled = name.isNotBlank(),
                    onClick = {
                        onAddLocalCourse(name, teacher, room, DayOfWeek.of(dayIdx), s, e)
                        showAddDialog = false
                    },
                ) { Text("保存") }
            },
            dismissButton = { TextButton(onClick = { showAddDialog = false }) { Text("取消") } },
        )
    }
}

@Composable
private fun DetailRow(label: String, value: String) {
    Row(modifier = Modifier.padding(vertical = 4.dp)) {
        Text(
            text = "$label：",
            style = MaterialTheme.typography.bodyLarge,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.width(56.dp),
        )
        Text(
            text = value,
            style = MaterialTheme.typography.bodyLarge,
            color = MaterialTheme.colorScheme.onSurface,
        )
    }
}

private data class PlacedMeeting(
    val course: Course,
    val meeting: Meeting,
    val startSec: Int,
    val endSec: Int,
    val isActive: Boolean,
    val lane: Int = 0,
    val laneCount: Int = 1,
)

/**
 * Interval-graph lane layout for genuinely overlapping active classes on the same day.
 * Non-overlapping classes always get lane=0, laneCount=1 (100% column width).
 */
private fun layoutActiveMeetings(
    items: List<Pair<Course, Meeting>>,
    maxSection: Int,
): List<PlacedMeeting> {
    if (items.isEmpty()) return emptyList()
    val sorted = items.map { (c, m) ->
        val s = m.startSection.coerceIn(1, maxSection)
        val e = m.endSection.coerceIn(s, maxSection)
        Triple(c, m, s..e)
    }.sortedWith(compareBy<Triple<Course, Meeting, IntRange>> { it.third.first }.thenByDescending { it.third.last })

    // Split into connected overlap clusters
    val clusters = mutableListOf<MutableList<Triple<Course, Meeting, IntRange>>>()
    var currentCluster = mutableListOf<Triple<Course, Meeting, IntRange>>()
    var clusterEnd = -1
    for (item in sorted) {
        if (currentCluster.isEmpty() || item.third.first <= clusterEnd) {
            currentCluster += item
            clusterEnd = maxOf(clusterEnd, item.third.last)
        } else {
            clusters += currentCluster
            currentCluster = mutableListOf(item)
            clusterEnd = item.third.last
        }
    }
    if (currentCluster.isNotEmpty()) clusters += currentCluster

    val placed = mutableListOf<PlacedMeeting>()
    for (cluster in clusters) {
        val laneEnds = mutableListOf<Int>()
        val assigned = mutableListOf<Pair<Triple<Course, Meeting, IntRange>, Int>>()
        for (item in cluster) {
            var lane = laneEnds.indexOfFirst { it < item.third.first }
            if (lane == -1) {
                lane = laneEnds.size
                laneEnds += item.third.last
            } else {
                laneEnds[lane] = item.third.last
            }
            assigned += item to lane
        }
        val totalLanes = laneEnds.size.coerceAtLeast(1)
        for ((item, lane) in assigned) {
            placed += PlacedMeeting(
                course = item.first,
                meeting = item.second,
                startSec = item.third.first,
                endSec = item.third.last,
                isActive = true,
                lane = lane,
                laneCount = totalLanes,
            )
        }
    }
    return placed
}

/**
 * Authentic v1.3.3 / BUPT 14-section weekly timetable grid:
 * - All days fit cleanly across screen width (zero shared ScrollState bugs, pixel-aligned header)
 * - Sticky weekday header with today highlight dot
 * - Single verticalScroll locking the 44dp 1..14 time column with all day columns
 * - Exact per-course start/end positioning, deduplicated non-intrusive ghosts, and live red time line
 */
@Composable
private fun V133WeeklyGrid(
    state: AppUiState,
    days: List<DayOfWeek>,
    onClickCourse: (Course, Meeting) -> Unit,
) {
    val cs = MaterialTheme.colorScheme
    val dark = BlThemeTokens.isDark
    val sections = BuptBellSchedule.sections
    val weekStart = state.term.startDate.plusWeeks((state.selectedWeek - 1).toLong())
    val today = state.now.toLocalDate()
    val nowTime = state.now.toLocalTime()

    val timeColWidth = 44.dp
    val rowHeight = 62.dp
    val gridLineColor = cs.outlineVariant.copy(alpha = 0.72f)
    val todayTint = cs.primary.copy(alpha = if (dark) 0.12f else 0.06f)
    val vScroll = rememberScrollState()

    BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
        val dayWidth: Dp = ((maxWidth - timeColWidth) / days.size).coerceAtLeast(36.dp)
        val compact = dayWidth < 58.dp
        val nameFontSize = if (compact) 10.sp else 11.sp
        val nameLineHeight = if (compact) 12.sp else 14.sp
        val subFontSize = if (compact) 8.5.sp else 9.5.sp
        val subLineHeight = if (compact) 10.5.sp else 12.sp

        Column(modifier = Modifier.fillMaxSize()) {
            // Sticky Weekday Header (exact 1:1 width with body columns below)
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(cs.surfaceContainer)
                    .drawBehind {
                        drawLine(
                            color = gridLineColor,
                            start = Offset(0f, size.height),
                            end = Offset(size.width, size.height),
                            strokeWidth = 1.dp.toPx(),
                        )
                    },
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Box(
                    modifier = Modifier.width(timeColWidth).height(42.dp),
                    contentAlignment = Alignment.Center,
                ) {
                    Text(
                        text = "${weekStart.monthValue}月",
                        style = MaterialTheme.typography.labelSmall.copy(fontSize = 10.sp),
                        color = cs.onSurfaceVariant,
                    )
                }
                days.forEach { day ->
                    val date = weekStart.plusDays((day.value - 1).toLong())
                    val isToday = date == today
                    Column(
                        modifier = Modifier.width(dayWidth).height(42.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.Center,
                    ) {
                        Text(
                            text = weekdayLabel(day),
                            style = MaterialTheme.typography.labelMedium.copy(fontSize = if (compact) 11.sp else 12.sp),
                            fontWeight = if (isToday) FontWeight.Bold else FontWeight.Medium,
                            color = if (isToday) cs.primary else cs.onSurfaceVariant,
                        )
                        Spacer(Modifier.height(2.dp))
                        if (isToday) {
                            Box(
                                modifier = Modifier.size(5.dp).clip(CircleShape).background(cs.primary),
                            )
                        } else {
                            Text(
                                text = "${date.dayOfMonth}",
                                style = MaterialTheme.typography.labelSmall.copy(fontSize = 9.5.sp),
                                color = cs.onSurfaceVariant.copy(alpha = 0.72f),
                            )
                        }
                    }
                }
            }

            // Single Vertically Scrollable Body (Left 1..14 Time Column + Day Columns locked together)
            Row(
                modifier = Modifier
                    .fillMaxSize()
                    .verticalScroll(vScroll)
                    .background(cs.surfaceContainer),
            ) {
                // Left Time Column (1..14)
                Column(
                    modifier = Modifier
                        .width(timeColWidth)
                        .height(rowHeight * sections.size)
                        .background(cs.surfaceContainer)
                        .drawBehind {
                            drawLine(
                                color = gridLineColor,
                                start = Offset(size.width, 0f),
                                end = Offset(size.width, size.height),
                                strokeWidth = 0.75.dp.toPx(),
                            )
                        },
                ) {
                    sections.forEach { sec ->
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(rowHeight)
                                .drawBehind {
                                    drawLine(
                                        color = gridLineColor,
                                        start = Offset(0f, size.height),
                                        end = Offset(size.width, size.height),
                                        strokeWidth = 0.6.dp.toPx(),
                                    )
                                },
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.Center,
                        ) {
                            Text(
                                text = "${sec.section}",
                                style = MaterialTheme.typography.labelMedium,
                                fontWeight = FontWeight.SemiBold,
                                color = cs.onSurface,
                            )
                            Spacer(Modifier.height(2.dp))
                            Text(
                                text = sec.start.format(HHMM_FMT),
                                style = MaterialTheme.typography.labelSmall.copy(fontSize = 8.5.sp, lineHeight = 10.sp),
                                color = cs.onSurfaceVariant,
                            )
                            Text(
                                text = sec.end.format(HHMM_FMT),
                                style = MaterialTheme.typography.labelSmall.copy(fontSize = 8.5.sp, lineHeight = 10.sp),
                                color = cs.onSurfaceVariant.copy(alpha = 0.8f),
                            )
                        }
                    }
                }

                // Day Columns
                days.forEach { day ->
                    val date = weekStart.plusDays((day.value - 1).toLong())
                    val isToday = date == today

                    val allForDay = state.courses.filter { !it.course.hidden }.flatMap { cwm ->
                        cwm.meetings.filter { it.dayOfWeek == day }.map { cwm.course to it }
                    }
                    val activeRaw = allForDay.filter { state.selectedWeek in it.second.weeks }
                    val activePlaced = layoutActiveMeetings(activeRaw, sections.size)

                    // Deduplicate ghosts and never render a ghost where an active class already occupies those sections
                    val ghostsPlaced = if (state.settings.showGhostCourses) {
                        val seenGhostSlots = HashSet<String>()
                        allForDay
                            .filter { state.selectedWeek !in it.second.weeks }
                            .mapNotNull { (course, meeting) ->
                                val s = meeting.startSection.coerceIn(1, sections.size)
                                val e = meeting.endSection.coerceIn(s, sections.size)
                                val overlapsActive = activePlaced.any { a -> s <= a.endSec && e >= a.startSec }
                                if (overlapsActive || !seenGhostSlots.add("$s-$e")) {
                                    null
                                } else {
                                    PlacedMeeting(course, meeting, s, e, isActive = false)
                                }
                            }
                    } else emptyList()

                    Box(
                        modifier = Modifier
                            .width(dayWidth)
                            .height(rowHeight * sections.size)
                            .clipToBounds()
                            .background(if (isToday) todayTint else cs.surfaceContainer)
                            .drawBehind {
                                drawLine(
                                    color = gridLineColor,
                                    start = Offset(size.width, 0f),
                                    end = Offset(size.width, size.height),
                                    strokeWidth = 0.6.dp.toPx(),
                                )
                                val rowPx = rowHeight.toPx()
                                for (i in 1..sections.size) {
                                    val y = i * rowPx
                                    drawLine(
                                        color = gridLineColor,
                                        start = Offset(0f, y),
                                        end = Offset(size.width, y),
                                        strokeWidth = 0.6.dp.toPx(),
                                    )
                                }
                                if (isToday) {
                                    val yFraction = currentTimeRowOffset(nowTime, sections)
                                    if (yFraction != null) {
                                        val y = yFraction * rowPx
                                        drawLine(
                                            color = Color(0xFFD84339),
                                            start = Offset(0f, y),
                                            end = Offset(size.width, y),
                                            strokeWidth = 1.6.dp.toPx(),
                                        )
                                    }
                                }
                            },
                    ) {
                        // Draw ghosts first, active classes on top
                        (ghostsPlaced + activePlaced).forEach { item ->
                            val span = (item.endSec - item.startSec + 1).coerceAtLeast(1)
                            val blockTop = rowHeight * (item.startSec - 1) + 1.5.dp
                            val blockHeight = (rowHeight * span - 3.dp).coerceAtLeast(24.dp)
                            val laneWidth = (dayWidth - 3.dp) / item.laneCount
                            val laneLeft = 1.5.dp + laneWidth * item.lane
                            val pair = CoursePalette.pairFor(item.course.name, item.course.colorIndex, dark)

                            Surface(
                                modifier = Modifier
                                    .offset(x = laneLeft, y = blockTop)
                                    .width((laneWidth - if (item.laneCount > 1) 1.5.dp else 0.dp).coerceAtLeast(16.dp))
                                    .height(blockHeight)
                                    .clip(RoundedCornerShape(7.dp))
                                    .clickable { onClickCourse(item.course, item.meeting) },
                                shape = RoundedCornerShape(7.dp),
                                color = if (item.isActive) pair.container else pair.container.copy(alpha = 0.28f),
                                border = if (!item.isActive) BorderStroke(0.8.dp, pair.content.copy(alpha = 0.30f)) else null,
                            ) {
                                val textColor = if (item.isActive) pair.content else pair.content.copy(alpha = 0.50f)
                                Column(
                                    modifier = Modifier
                                        .fillMaxSize()
                                        .padding(horizontal = if (compact) 3.dp else 5.dp, vertical = 4.dp),
                                ) {
                                    Text(
                                        text = item.course.name,
                                        style = MaterialTheme.typography.labelSmall.copy(
                                            fontSize = nameFontSize,
                                            lineHeight = nameLineHeight,
                                        ),
                                        fontWeight = FontWeight.SemiBold,
                                        color = textColor,
                                        maxLines = if (span >= 3) 4 else if (span == 2) 3 else 2,
                                        overflow = TextOverflow.Ellipsis,
                                    )
                                    if (item.meeting.location.isNotBlank() && span >= 2) {
                                        Spacer(Modifier.height(2.dp))
                                        Text(
                                            text = item.meeting.location,
                                            style = MaterialTheme.typography.labelSmall.copy(
                                                fontSize = subFontSize,
                                                lineHeight = subLineHeight,
                                            ),
                                            color = textColor.copy(alpha = 0.86f),
                                            maxLines = 2,
                                            overflow = TextOverflow.Ellipsis,
                                        )
                                    }
                                    if (item.course.teacher.isNotBlank() && span >= 2) {
                                        Text(
                                            text = item.course.teacher,
                                            style = MaterialTheme.typography.labelSmall.copy(
                                                fontSize = subFontSize,
                                                lineHeight = subLineHeight,
                                            ),
                                            color = textColor.copy(alpha = 0.78f),
                                            maxLines = 1,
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
}

/**
 * Clean v1.3.3 all-courses list view (matching screenshot-list.png).
 */
@Composable
private fun CourseListView(
    state: AppUiState,
    days: List<DayOfWeek>,
    onClickCourse: (Course, Meeting) -> Unit,
) {
    val cs = MaterialTheme.colorScheme
    var showAllWeeks by remember { mutableStateOf(false) }
    val activeCount = days.sumOf { day ->
        state.courses.filter { !it.course.hidden }.sumOf { cwm ->
            cwm.meetings.count { it.dayOfWeek == day && (showAllWeeks || state.selectedWeek in it.weeks) }
        }
    }
    LazyColumn(
        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        item(key = "scope-toggle") {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                FilterChip(
                    selected = !showAllWeeks,
                    onClick = { showAllWeeks = false },
                    label = { Text("第 ${state.selectedWeek} 周课程") },
                )
                FilterChip(
                    selected = showAllWeeks,
                    onClick = { showAllWeeks = true },
                    label = { Text("全学期课程") },
                )
            }
        }
        if (activeCount == 0) {
            item(key = "empty-week") {
                BlCard {
                    Text(
                        text = if (showAllWeeks) "暂无课程安排" else "第 ${state.selectedWeek} 周暂无课程",
                        style = MaterialTheme.typography.titleMedium,
                    )
                    Spacer(Modifier.height(4.dp))
                    Text(
                        text = "可切换上方周次，或点击「全学期课程」查看所有周次。",
                        style = MaterialTheme.typography.bodyMedium,
                        color = cs.onSurfaceVariant,
                    )
                }
            }
        }
        days.forEach { day ->
            val itemsForDay = state.courses.filter { !it.course.hidden }.flatMap { cwm ->
                cwm.meetings
                    .filter { it.dayOfWeek == day && (showAllWeeks || state.selectedWeek in it.weeks) }
                    .map { cwm.course to it }
            }.sortedBy { it.second.startSection }
            if (itemsForDay.isNotEmpty()) {
                item(key = "hdr-$day") {
                    Text(
                        text = "${weekdayLabel(day)} · ${itemsForDay.size} 段",
                        style = MaterialTheme.typography.labelLarge,
                        color = cs.onSurfaceVariant,
                        modifier = Modifier.padding(start = 6.dp, top = 8.dp, bottom = 2.dp),
                    )
                }
                items(itemsForDay, key = { "${it.first.id}-${it.second.id}" }) { (course, meeting) ->
                    BlCard(onClick = { onClickCourse(course, meeting) }) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text(
                                text = "${meeting.startSection}–${meeting.endSection} 节",
                                style = MaterialTheme.typography.labelLarge,
                                fontWeight = FontWeight.Bold,
                                color = cs.primary,
                                modifier = Modifier.width(64.dp),
                            )
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = course.name,
                                    style = MaterialTheme.typography.titleMedium,
                                    fontWeight = FontWeight.SemiBold,
                                )
                                Spacer(Modifier.height(3.dp))
                                Text(
                                    text = listOf(
                                        meeting.location,
                                        course.teacher,
                                        formatWeekSummary(meeting.weeks),
                                    ).filter { it.isNotBlank() }.joinToString(" · "),
                                    style = MaterialTheme.typography.labelMedium,
                                    color = cs.onSurfaceVariant,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                            }
                        }
                    }
                }
            }
        }
        item { Spacer(Modifier.height(24.dp)) }
    }
}

private fun currentTimeRowOffset(
    now: java.time.LocalTime,
    sections: List<io.github.yukinoshelly.buptlife.core.model.SectionTime>,
): Float? {
    if (sections.isEmpty()) return null
    if (now.isBefore(sections.first().start) || now.isAfter(sections.last().end)) return null
    sections.forEachIndexed { idx, s ->
        if (!now.isBefore(s.start) && !now.isAfter(s.end)) {
            val total = Duration.between(s.start, s.end).toMinutes().coerceAtLeast(1)
            val elapsed = Duration.between(s.start, now).toMinutes().coerceIn(0, total)
            return idx + (elapsed.toFloat() / total.toFloat())
        }
        if (idx + 1 < sections.size && now.isAfter(s.end) && now.isBefore(sections[idx + 1].start)) {
            return idx + 1f
        }
    }
    return null
}

private fun weekdayLabel(day: DayOfWeek): String = when (day) {
    DayOfWeek.MONDAY -> "周一"
    DayOfWeek.TUESDAY -> "周二"
    DayOfWeek.WEDNESDAY -> "周三"
    DayOfWeek.THURSDAY -> "周四"
    DayOfWeek.FRIDAY -> "周五"
    DayOfWeek.SATURDAY -> "周六"
    DayOfWeek.SUNDAY -> "周日"
}

private fun formatWeekSummary(weeks: Set<Int>): String {
    if (weeks.isEmpty()) return ""
    val sorted = weeks.sorted()
    val ranges = mutableListOf<String>()
    var start = sorted.first()
    var prev = start
    for (i in 1 until sorted.size) {
        val cur = sorted[i]
        if (cur == prev + 1) {
            prev = cur
        } else {
            ranges += if (start == prev) "$start" else "$start-$prev"
            start = cur
            prev = cur
        }
    }
    ranges += if (start == prev) "$start" else "$start-$prev"
    return "${ranges.joinToString(",")}周"
}
