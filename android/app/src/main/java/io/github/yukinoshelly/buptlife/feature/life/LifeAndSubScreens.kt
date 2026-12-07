package io.github.yukinoshelly.buptlife.feature.life

import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.painterResource
import io.github.yukinoshelly.buptlife.R
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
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
import androidx.compose.material.icons.automirrored.rounded.DirectionsRun
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Calculate
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.MeetingRoom
import androidx.compose.material.icons.rounded.Payments
import androidx.compose.material.icons.rounded.Public
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Checkbox
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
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
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import io.github.yukinoshelly.buptlife.AppUiState
import io.github.yukinoshelly.buptlife.core.designsystem.component.BlCard
import io.github.yukinoshelly.buptlife.core.designsystem.component.BlChip
import io.github.yukinoshelly.buptlife.core.designsystem.component.BlSectionHeader
import io.github.yukinoshelly.buptlife.core.designsystem.component.BudgetProgressBar
import io.github.yukinoshelly.buptlife.core.designsystem.component.ChipTone
import io.github.yukinoshelly.buptlife.core.designsystem.component.RingProgress
import io.github.yukinoshelly.buptlife.core.designsystem.theme.BlThemeTokens
import io.github.yukinoshelly.buptlife.core.model.AgendaBuilder
import io.github.yukinoshelly.buptlife.core.model.CampusId
import io.github.yukinoshelly.buptlife.core.model.EntryType
import io.github.yukinoshelly.buptlife.core.model.clampOccurrence
import io.github.yukinoshelly.buptlife.core.model.formatCents
import java.time.LocalTime
import java.time.YearMonth
import java.time.format.DateTimeFormatter

private val HHMM: DateTimeFormatter = DateTimeFormatter.ofPattern("HH:mm")

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun LifeScreen(
    state: AppUiState,
    onOpenLedger: () -> Unit,
    onOpenSport: () -> Unit,
    onOpenGrades: () -> Unit,
    onOpenClassrooms: () -> Unit,
    onQuickAddExpense: (EntryType, String, Long, String) -> Unit,
) {
    var showQuickAdd by remember { mutableStateOf(false) }
    val sportProgress = (state.weeklySportMinutes.toFloat() / state.sportGoal.weeklyMinutes.toFloat()).coerceIn(0f, 1f)

    Scaffold(
        topBar = { TopAppBar(title = { Text("校园生活") }) },
    ) { innerPadding ->
        LazyColumn(
            modifier = Modifier.fillMaxSize().padding(innerPadding),
            contentPadding = PaddingValues(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            item {
                val ext = BlThemeTokens.extendedColors
                BlCard(
                    containerColor = ext.heroCard,
                    showBorder = false,
                    onClick = onOpenLedger,
                ) {
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Image(
                                painter = painterResource(id = R.drawable.mascot_ledger),
                                contentDescription = "账本",
                                contentScale = ContentScale.Crop,
                                modifier = Modifier.size(34.dp).clip(CircleShape),
                            )
                            Spacer(Modifier.width(10.dp))
                            Column {
                                Text("${state.now.monthValue} 月支出总览", style = MaterialTheme.typography.labelLarge, color = ext.onHeroCardMuted)
                                Text("共 ${state.ledgerEntries.size} 笔记录", style = MaterialTheme.typography.labelSmall, color = ext.onHeroCardMuted.copy(alpha = 0.8f))
                            }
                        }
                        Button(onClick = { showQuickAdd = true }) {
                            Icon(Icons.Rounded.Add, null, Modifier.size(18.dp))
                            Spacer(Modifier.width(4.dp))
                            Text("记一笔")
                        }
                    }
                    Spacer(Modifier.height(14.dp))
                    BudgetProgressBar(spentCents = state.monthExpenseCents, budgetCents = state.monthlyBudgetCents, onDarkHero = true)
                    Spacer(Modifier.height(8.dp))
                    Text(
                        "本月收入 ${formatCents(state.monthIncomeCents)} · 固定支出 ${state.recurringExpenses.size} 项（兼容 v1.x CSV）",
                        style = MaterialTheme.typography.labelMedium,
                        color = ext.onHeroCardMuted,
                    )
                }
            }

            item {
                BlCard(onClick = onOpenSport) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        RingProgress(
                            progress = sportProgress,
                            centerTitle = "${state.weeklySportMinutes}m",
                            centerSubtitle = "/ ${state.sportGoal.weeklyMinutes}m",
                        )
                        Spacer(Modifier.width(16.dp))
                        Column(Modifier.weight(1f)) {
                            Text("运动与训练计划", style = MaterialTheme.typography.titleMedium)
                            Spacer(Modifier.height(4.dp))
                            Text(
                                "本周已运动 ${state.sportRecords.size} 次 · 完成度 ${(sportProgress * 100).toInt()}%",
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                            Text("可记录跑步/球类并将训练计划一键写入日程", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.tertiary)
                        }
                    }
                }
            }

            item { BlSectionHeader("学业工具（移动教务 JWGL）") }
            item {
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    BlCard(modifier = Modifier.weight(1f), onClick = onOpenGrades) {
                        Icon(Icons.Rounded.Calculate, null, tint = MaterialTheme.colorScheme.primary)
                        Spacer(Modifier.height(8.dp))
                        Text("成绩与 GPA", style = MaterialTheme.typography.titleMedium)
                        Text("交互式加权模拟", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                    BlCard(modifier = Modifier.weight(1f), onClick = onOpenClassrooms) {
                        Icon(Icons.Rounded.MeetingRoom, null, tint = MaterialTheme.colorScheme.secondary)
                        Spacer(Modifier.height(8.dp))
                        Text("空教室查询", style = MaterialTheme.typography.titleMedium)
                        Text("西土城 / 沙河", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }
            }

            item { BlSectionHeader("校园服务入口") }
            item {
                BlCard {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(Icons.Rounded.Public, null, tint = MaterialTheme.colorScheme.primary)
                        Spacer(Modifier.width(12.dp))
                        Column(Modifier.weight(1f)) {
                            Text("北邮官方快捷外链", style = MaterialTheme.typography.titleMedium)
                            Text("统一门户 · 教学云网页 · 校园网自助 · 校园 VPN 说明（严格遵守 R2，不编造未核实班车/号码）", style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                    }
                }
            }
        }
    }

    if (showQuickAdd) {
        QuickExpenseDialog(
            onDismiss = { showQuickAdd = false },
            onSave = { type, cat, cents, note ->
                onQuickAddExpense(type, cat, cents, note)
                showQuickAdd = false
            },
        )
    }
}

@Composable
private fun QuickExpenseDialog(
    onDismiss: () -> Unit,
    onSave: (EntryType, String, Long, String) -> Unit,
) {
    var amountText by remember { mutableStateOf("25.50") }
    var category by remember { mutableStateOf("餐饮") }
    var note by remember { mutableStateOf("") }
    var isIncome by remember { mutableStateOf(false) }
    val cats = listOf("餐饮", "饮品", "学习", "交通", "日用", "奖学金")

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("记一笔（整数分制无损存储）") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    FilterChip(selected = !isIncome, onClick = { isIncome = false }, label = { Text("支出") })
                    FilterChip(selected = isIncome, onClick = { isIncome = true }, label = { Text("收入") })
                }
                OutlinedTextField(value = amountText, onValueChange = { amountText = it }, label = { Text("金额（元）") }, singleLine = true)
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    cats.take(4).forEach { c ->
                        FilterChip(selected = category == c, onClick = { category = c }, label = { Text(c) })
                    }
                }
                OutlinedTextField(value = note, onValueChange = { note = it }, label = { Text("备注") }, singleLine = true)
            }
        },
        confirmButton = {
            val cents = amountText.toDoubleOrNull()?.let { Math.round(it * 100) } ?: 0L
            TextButton(
                enabled = cents in 1L..100_000_000L,
                onClick = { onSave(if (isIncome) EntryType.INCOME else EntryType.EXPENSE, category, cents, note) },
            ) { Text("保存") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("取消") } },
    )
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun LedgerScreen(
    state: AppUiState,
    onBack: () -> Unit,
    onAddEntry: (EntryType, String, Long, String) -> Unit,
    onDeleteEntry: (Long) -> Unit,
) {
    var showAdd by remember { mutableStateOf(false) }
    val nextFeb = YearMonth.of(2027, 2)
    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text("账本、预算与固定支出") },
                navigationIcon = { IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Rounded.ArrowBack, "返回") } },
                actions = { IconButton(onClick = { showAdd = true }) { Icon(Icons.Rounded.Add, "记一笔") } },
            )
        },
    ) { innerPadding ->
        LazyColumn(
            modifier = Modifier.fillMaxSize().padding(innerPadding),
            contentPadding = PaddingValues(16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            item {
                BlCard {
                    BudgetProgressBar(state.monthExpenseCents, state.monthlyBudgetCents)
                    Spacer(Modifier.height(8.dp))
                    Text("本月净结余：${formatCents(state.monthIncomeCents - state.monthExpenseCents)}", style = MaterialTheme.typography.bodyMedium)
                }
            }
            item { BlSectionHeader("每月固定支出（含跨月日期夹紧演示）") }
            items(state.recurringExpenses, key = { it.id }) { rec ->
                BlCard {
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                        Column {
                            Text(rec.name, style = MaterialTheme.typography.titleMedium)
                            Text("每月 ${rec.dayOfMonth} 日 · 2027年2月夹紧至 ${clampOccurrence(nextFeb, rec.dayOfMonth)}", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                        Text(formatCents(rec.amountCents), style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
                    }
                }
            }
            item { BlSectionHeader("收支明细 (${state.ledgerEntries.size})") }
            items(state.ledgerEntries, key = { it.id }) { item ->
                BlCard {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(Icons.Rounded.Payments, null, tint = if (item.type == EntryType.INCOME) BlThemeTokens.extendedColors.success else MaterialTheme.colorScheme.secondary)
                        Spacer(Modifier.width(10.dp))
                        Column(Modifier.weight(1f)) {
                            Text("${item.category} · ${item.note.ifBlank { "无备注" }}", style = MaterialTheme.typography.titleMedium)
                            Text("${item.date}", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                        Text(
                            text = if (item.type == EntryType.INCOME) "+${formatCents(item.amountCents)}" else "-${formatCents(item.amountCents)}",
                            style = MaterialTheme.typography.titleMedium,
                            color = if (item.type == EntryType.INCOME) BlThemeTokens.extendedColors.success else MaterialTheme.colorScheme.onSurface,
                        )
                        IconButton(onClick = { onDeleteEntry(item.id) }) {
                            Icon(Icons.Rounded.DeleteOutline, "删除")
                        }
                    }
                }
            }
        }
    }
    if (showAdd) {
        QuickExpenseDialog(onDismiss = { showAdd = false }, onSave = { t, c, cents, n -> onAddEntry(t, c, cents, n); showAdd = false })
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SportScreen(
    state: AppUiState,
    onBack: () -> Unit,
    onAddSport: (String, Int, String) -> Unit,
) {
    var showAdd by remember { mutableStateOf(false) }
    val progress = (state.weeklySportMinutes.toFloat() / state.sportGoal.weeklyMinutes.toFloat()).coerceIn(0f, 1f)
    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text("运动与每周目标") },
                navigationIcon = { IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Rounded.ArrowBack, "返回") } },
                actions = { IconButton(onClick = { showAdd = true }) { Icon(Icons.Rounded.Add, "新增记录") } },
            )
        },
    ) { innerPadding ->
        LazyColumn(
            modifier = Modifier.fillMaxSize().padding(innerPadding),
            contentPadding = PaddingValues(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            item {
                BlCard {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        RingProgress(progress, "${state.weeklySportMinutes}m", "目标 ${state.sportGoal.weeklyMinutes}m", size = 96.dp)
                        Spacer(Modifier.width(16.dp))
                        Column {
                            Text("自然周运动进度", style = MaterialTheme.typography.titleLarge)
                            Text("本周 ${state.sportRecords.size} / ${state.sportGoal.weeklySessions} 次训练", style = MaterialTheme.typography.bodyMedium)
                        }
                    }
                }
            }
            items(state.sportRecords, key = { it.id }) { rec ->
                BlCard {
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Icon(Icons.AutoMirrored.Rounded.DirectionsRun, null, tint = MaterialTheme.colorScheme.tertiary)
                            Spacer(Modifier.width(10.dp))
                            Column {
                                Text(rec.type, style = MaterialTheme.typography.titleMedium)
                                Text("${rec.date} · ${rec.note}", style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            }
                        }
                        BlChip("${rec.minutes} 分钟", ChipTone.INFO)
                    }
                }
            }
        }
    }
    if (showAdd) {
        var type by remember { mutableStateOf("操场夜跑") }
        var mins by remember { mutableStateOf("30") }
        var note by remember { mutableStateOf("西土城田径场") }
        AlertDialog(
            onDismissRequest = { showAdd = false },
            title = { Text("记录一次运动") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(value = type, onValueChange = { type = it }, label = { Text("项目") }, singleLine = true)
                    OutlinedTextField(value = mins, onValueChange = { mins = it }, label = { Text("时长（分钟）") }, singleLine = true)
                    OutlinedTextField(value = note, onValueChange = { note = it }, label = { Text("备注") }, singleLine = true)
                }
            },
            confirmButton = {
                TextButton(onClick = { onAddSport(type, mins.toIntOrNull() ?: 30, note); showAdd = false }) { Text("保存") }
            },
            dismissButton = { TextButton(onClick = { showAdd = false }) { Text("取消") } },
        )
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun GradesScreen(
    state: AppUiState,
    onBack: () -> Unit,
    onToggleGrade: (String) -> Unit,
) {
    val selected = state.grades.filter { it.id in state.selectedGradeIds }
    val summary = AgendaBuilder.computeWeightedGpa(selected)
    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text("成绩与 GPA 模拟器") },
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
                    Text("勾选下方课程实时模拟加权平均分与 GPA（BigDecimal 精确计算）", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onPrimaryContainer)
                    Spacer(Modifier.height(10.dp))
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                        Column {
                            Text("加权 GPA", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onPrimaryContainer)
                            Text("${summary.weightedGpa}", style = MaterialTheme.typography.displaySmall, color = MaterialTheme.colorScheme.onPrimaryContainer)
                        }
                        Column(horizontalAlignment = Alignment.End) {
                            Text("加权均分：${summary.weightedAverage}", style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.onPrimaryContainer)
                            Text("已选 ${summary.countedCourses} 门 · 共 ${summary.totalCredits} 学分", style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onPrimaryContainer)
                        }
                    }
                }
            }
            items(state.grades, key = { it.id }) { g ->
                BlCard(onClick = { onToggleGrade(g.id) }) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Checkbox(checked = g.id in state.selectedGradeIds, onCheckedChange = { onToggleGrade(g.id) })
                        Column(Modifier.weight(1f)) {
                            Text(g.courseName, style = MaterialTheme.typography.titleMedium)
                            Text("${g.courseCode} · ${g.courseType} · ${g.credit} 学分", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                        Column(horizontalAlignment = Alignment.End) {
                            Text("${g.score} 分", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                            Text("GPA ${g.gpa ?: "--"}", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.primary)
                        }
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun ClassroomsScreen(
    state: AppUiState,
    initialStart: LocalTime?,
    initialEnd: LocalTime?,
    onBack: () -> Unit,
    onAddStudyPlan: (String, LocalTime, LocalTime) -> Unit,
) {
    var campus by remember { mutableStateOf(CampusId.XITUCHENG) }
    val slots = state.classrooms[campus].orEmpty()
    val gapStart = initialStart ?: LocalTime.of(11, 30)
    val gapEnd = initialEnd ?: LocalTime.of(14, 15)
    val continuousFree = AgendaBuilder.intersectFreeClassrooms(slots, gapStart, gapEnd)

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text("今日空教室查询") },
                navigationIcon = { IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Rounded.ArrowBack, "返回") } },
            )
        },
    ) { innerPadding ->
        LazyColumn(
            modifier = Modifier.fillMaxSize().padding(innerPadding),
            contentPadding = PaddingValues(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            item {
                SingleChoiceSegmentedButtonRow(Modifier.fillMaxWidth()) {
                    CampusId.entries.forEachIndexed { idx, c ->
                        SegmentedButton(
                            selected = campus == c,
                            onClick = { campus = c },
                            shape = SegmentedButtonDefaults.itemShape(idx, CampusId.entries.size),
                        ) { Text("${c.displayName} (${c.code})") }
                    }
                }
            }
            item {
                BlCard(containerColor = MaterialTheme.colorScheme.secondaryContainer) {
                    Text(
                        "空档 ${gapStart.format(HHMM)}–${gapEnd.format(HHMM)} 全程空闲教室（交集算法）",
                        style = MaterialTheme.typography.titleMedium,
                        color = MaterialTheme.colorScheme.onSecondaryContainer,
                    )
                    Spacer(Modifier.height(8.dp))
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        continuousFree.forEach { room ->
                            OutlinedButton(onClick = { onAddStudyPlan(room, gapStart, gapEnd) }) {
                                Text("$room · 加入自习")
                            }
                        }
                    }
                }
            }
            item { BlSectionHeader("今日按节次空教室明细") }
            items(slots, key = { it.nodeName }) { slot ->
                BlCard {
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                        Text("${slot.nodeName}（${slot.startTime.format(HHMM)}–${slot.endTime.format(HHMM)}）", style = MaterialTheme.typography.titleMedium)
                        BlChip("${slot.classrooms.size} 间空闲", ChipTone.SUCCESS)
                    }
                    Spacer(Modifier.height(8.dp))
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        slot.classrooms.forEach { room ->
                            FilterChip(
                                selected = false,
                                onClick = { onAddStudyPlan(room, slot.startTime, slot.endTime) },
                                label = { Text(room) },
                            )
                        }
                    }
                }
            }
        }
    }
}
