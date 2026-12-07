package io.github.yukinoshelly.buptlife.feature.life

import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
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
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.DirectionsRun
import androidx.compose.material.icons.automirrored.rounded.FactCheck
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Calculate
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.FileDownload
import androidx.compose.material.icons.rounded.FileUpload
import androidx.compose.material.icons.rounded.MeetingRoom
import androidx.compose.material.icons.rounded.Menu
import androidx.compose.material.icons.rounded.Payments
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Schedule
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Checkbox
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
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
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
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
import io.github.yukinoshelly.buptlife.core.designsystem.component.BudgetProgressBar
import io.github.yukinoshelly.buptlife.core.designsystem.component.ChipTone
import io.github.yukinoshelly.buptlife.core.designsystem.component.RingProgress
import io.github.yukinoshelly.buptlife.core.designsystem.theme.BlThemeTokens
import io.github.yukinoshelly.buptlife.core.model.AgendaBuilder
import io.github.yukinoshelly.buptlife.core.model.CampusId
import io.github.yukinoshelly.buptlife.core.model.ClassroomSlot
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
    onOpenDrawer: () -> Unit,
    onOpenLedger: () -> Unit,
    onOpenSport: () -> Unit,
    onOpenGrades: () -> Unit,
    onOpenClassrooms: () -> Unit,
    onOpenWorksPatrol: () -> Unit,
    onQuickAddExpense: (EntryType, String, Long, String) -> Unit,
) {
    var showQuickAdd by remember { mutableStateOf(false) }
    val cs = MaterialTheme.colorScheme
    val ext = BlThemeTokens.extendedColors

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
                title = { Text("校园生活", fontWeight = FontWeight.Bold) },
            )
        },
    ) { innerPadding ->
        LazyColumn(
            modifier = Modifier.fillMaxSize().padding(innerPadding),
            contentPadding = PaddingValues(horizontal = 20.dp, vertical = 12.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            // v1.3.3 daily-ledger inspired spacious dark espresso hero card
            item {
                Surface(
                    onClick = onOpenLedger,
                    shape = RoundedCornerShape(24.dp),
                    color = ext.heroCard,
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Column(modifier = Modifier.padding(20.dp)) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Text(
                                "${state.now.monthValue} 月支出",
                                style = MaterialTheme.typography.labelLarge,
                                color = ext.onHeroCardMuted,
                            )
                            Surface(
                                shape = RoundedCornerShape(14.dp),
                                color = ext.onHeroCard.copy(alpha = 0.12f),
                            ) {
                                Text(
                                    "${state.ledgerEntries.size} 笔",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = ext.onHeroCard,
                                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp),
                                )
                            }
                        }
                        Spacer(Modifier.height(10.dp))
                        Text(
                            text = formatCents(state.monthExpenseCents),
                            style = MaterialTheme.typography.displaySmall,
                            fontWeight = FontWeight.Bold,
                            color = ext.onHeroCard,
                        )
                        if (state.monthlyBudgetCents > 0L) {
                            Spacer(Modifier.height(14.dp))
                            BudgetProgressBar(
                                spentCents = state.monthExpenseCents,
                                budgetCents = state.monthlyBudgetCents,
                                onDarkHero = true,
                            )
                        }
                        Spacer(Modifier.height(16.dp))
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Text(
                                "本月收入 ${formatCents(state.monthIncomeCents)}",
                                style = MaterialTheme.typography.bodySmall,
                                color = ext.onHeroCardMuted,
                            )
                            Button(
                                onClick = { showQuickAdd = true },
                                shape = RoundedCornerShape(20.dp),
                                contentPadding = PaddingValues(horizontal = 16.dp, vertical = 8.dp),
                            ) {
                                Icon(Icons.Rounded.Add, null, Modifier.size(16.dp))
                                Spacer(Modifier.width(4.dp))
                                Text("记一笔")
                            }
                        }
                    }
                }
            }

            item { BlSectionHeader("常用功能") }

            item {
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    LifeGridTile(
                        title = "运动记录",
                        subtitle = "本周 ${state.weeklySportMinutes} / ${state.sportGoal.weeklyMinutes} 分钟",
                        icon = Icons.AutoMirrored.Rounded.DirectionsRun,
                        modifier = Modifier.weight(1f),
                        onClick = onOpenSport,
                    )
                    LifeGridTile(
                        title = "空教室查询",
                        subtitle = "西土城 / 沙河",
                        icon = Icons.Rounded.MeetingRoom,
                        modifier = Modifier.weight(1f),
                        onClick = onOpenClassrooms,
                    )
                }
            }

            item {
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    LifeGridTile(
                        title = "成绩与 GPA",
                        subtitle = if (state.grades.isEmpty()) "教务同步后查看" else "已同步 ${state.grades.size} 门",
                        icon = Icons.Rounded.Calculate,
                        modifier = Modifier.weight(1f),
                        onClick = onOpenGrades,
                    )
                    LifeGridTile(
                        title = "全课作业巡检",
                        subtitle = "按课程核查已交/未交",
                        icon = Icons.AutoMirrored.Rounded.FactCheck,
                        modifier = Modifier.weight(1f),
                        onClick = onOpenWorksPatrol,
                    )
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
private fun LifeGridTile(
    title: String,
    subtitle: String,
    icon: ImageVector,
    modifier: Modifier = Modifier,
    onClick: () -> Unit,
) {
    BlCard(modifier = modifier, onClick = onClick) {
        Icon(icon, null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(24.dp))
        Spacer(Modifier.height(12.dp))
        Text(title, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
        Spacer(Modifier.height(2.dp))
        Text(subtitle, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

@Composable
private fun QuickExpenseDialog(
    onDismiss: () -> Unit,
    onSave: (EntryType, String, Long, String) -> Unit,
) {
    var amountText by remember { mutableStateOf("") }
    var category by remember { mutableStateOf("餐饮") }
    var note by remember { mutableStateOf("") }
    var isIncome by remember { mutableStateOf(false) }
    val cats = listOf("餐饮", "饮品", "学习", "交通")

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("记一笔") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    FilterChip(selected = !isIncome, onClick = { isIncome = false }, label = { Text("支出") })
                    FilterChip(selected = isIncome, onClick = { isIncome = true }, label = { Text("收入") })
                }
                OutlinedTextField(value = amountText, onValueChange = { amountText = it }, label = { Text("金额（元）") }, singleLine = true)
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    cats.forEach { c ->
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
    onSetBudget: (Long) -> Unit,
    onAddRecurring: (String, Long, Int, String) -> Unit,
    onDeleteRecurring: (String) -> Unit,
    onImportCsv: (Uri) -> Unit,
    onExportCsv: (Uri) -> Unit,
) {
    var showAdd by remember { mutableStateOf(false) }
    var showBudgetDialog by remember { mutableStateOf(false) }
    var showRecurringDialog by remember { mutableStateOf(false) }
    val nextMonth = YearMonth.from(state.now.toLocalDate()).plusMonths(1)

    val csvImportLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument(),
    ) { uri -> if (uri != null) onImportCsv(uri) }

    val csvExportLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.CreateDocument("text/csv"),
    ) { uri -> if (uri != null) onExportCsv(uri) }

    Scaffold(
        containerColor = MaterialTheme.colorScheme.background,
        topBar = {
            TopAppBar(
                colors = TopAppBarDefaults.topAppBarColors(containerColor = MaterialTheme.colorScheme.background),
                title = { Text("账本与预算") },
                navigationIcon = { IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Rounded.ArrowBack, "返回") } },
                actions = {
                    IconButton(onClick = { csvImportLauncher.launch(arrayOf("text/*", "application/csv", "*/*")) }) {
                        Icon(Icons.Rounded.FileUpload, "导入 CSV")
                    }
                    IconButton(onClick = { csvExportLauncher.launch("bupt-ledger.csv") }) {
                        Icon(Icons.Rounded.FileDownload, "导出 CSV")
                    }
                    IconButton(onClick = { showAdd = true }) { Icon(Icons.Rounded.Add, "记一笔") }
                },
            )
        },
    ) { innerPadding ->
        LazyColumn(
            modifier = Modifier.fillMaxSize().padding(innerPadding),
            contentPadding = PaddingValues(horizontal = 20.dp, vertical = 12.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            item {
                BlCard(onClick = { showBudgetDialog = true }) {
                    if (state.monthlyBudgetCents > 0L) {
                        BudgetProgressBar(state.monthExpenseCents, state.monthlyBudgetCents)
                    } else {
                        Text("设置月度预算", style = MaterialTheme.typography.titleMedium)
                    }
                    Spacer(Modifier.height(8.dp))
                    Text(
                        "支出 ${formatCents(state.monthExpenseCents)} · 收入 ${formatCents(state.monthIncomeCents)}",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
            item {
                BlSectionHeader(
                    title = "固定支出",
                    actionLabel = "添加",
                    onActionClick = { showRecurringDialog = true },
                )
            }
            if (state.recurringExpenses.isEmpty()) {
                item {
                    BlCard(containerColor = MaterialTheme.colorScheme.surfaceContainerLow) {
                        Text("暂无固定支出", style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }
            } else {
                items(state.recurringExpenses, key = { it.id }) { rec ->
                    BlCard {
                        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                            Column(Modifier.weight(1f)) {
                                Text(rec.name, style = MaterialTheme.typography.titleMedium)
                                Text("每月 ${rec.dayOfMonth} 日 · 下次 ${clampOccurrence(nextMonth, rec.dayOfMonth)}", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            }
                            Text(formatCents(rec.amountCents), style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
                            IconButton(onClick = { onDeleteRecurring(rec.id) }) { Icon(Icons.Rounded.DeleteOutline, "删除") }
                        }
                    }
                }
            }
            item { BlSectionHeader("收支明细 (${state.ledgerEntries.size})") }
            if (state.ledgerEntries.isEmpty()) {
                item {
                    BlCard(containerColor = MaterialTheme.colorScheme.surfaceContainerLow) {
                        Text("暂无记录，可点击右上角新增或导入 CSV", style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }
            } else {
                items(state.ledgerEntries, key = { it.id }) { item ->
                    BlCard {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Icon(Icons.Rounded.Payments, null, tint = if (item.type == EntryType.INCOME) BlThemeTokens.extendedColors.success else MaterialTheme.colorScheme.secondary)
                            Spacer(Modifier.width(12.dp))
                            Column(Modifier.weight(1f)) {
                                Text("${item.category}${if (item.note.isNotBlank()) " · ${item.note}" else ""}", style = MaterialTheme.typography.titleSmall)
                                Text("${item.date}", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            }
                            Text(
                                text = if (item.type == EntryType.INCOME) "+${formatCents(item.amountCents)}" else "-${formatCents(item.amountCents)}",
                                style = MaterialTheme.typography.titleMedium,
                                color = if (item.type == EntryType.INCOME) BlThemeTokens.extendedColors.success else MaterialTheme.colorScheme.onSurface,
                            )
                            IconButton(onClick = { onDeleteEntry(item.id) }) { Icon(Icons.Rounded.DeleteOutline, "删除") }
                        }
                    }
                }
            }
        }
    }
    if (showAdd) {
        QuickExpenseDialog(onDismiss = { showAdd = false }, onSave = { t, c, cents, n -> onAddEntry(t, c, cents, n); showAdd = false })
    }
    if (showBudgetDialog) {
        var yuan by remember { mutableStateOf(if (state.monthlyBudgetCents > 0L) (state.monthlyBudgetCents / 100).toString() else "") }
        AlertDialog(
            onDismissRequest = { showBudgetDialog = false },
            title = { Text("月度预算（元）") },
            text = { OutlinedTextField(value = yuan, onValueChange = { yuan = it }, label = { Text("金额（留空清除）") }, singleLine = true) },
            confirmButton = {
                TextButton(onClick = {
                    val cents = yuan.toDoubleOrNull()?.let { Math.round(it * 100) } ?: 0L
                    onSetBudget(cents)
                    showBudgetDialog = false
                }) { Text("保存") }
            },
            dismissButton = { TextButton(onClick = { showBudgetDialog = false }) { Text("取消") } },
        )
    }
    if (showRecurringDialog) {
        var name by remember { mutableStateOf("") }
        var yuan by remember { mutableStateOf("") }
        var day by remember { mutableStateOf("1") }
        AlertDialog(
            onDismissRequest = { showRecurringDialog = false },
            title = { Text("添加固定支出") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(value = name, onValueChange = { name = it }, label = { Text("名称") }, singleLine = true)
                    OutlinedTextField(value = yuan, onValueChange = { yuan = it }, label = { Text("金额（元）") }, singleLine = true)
                    OutlinedTextField(value = day, onValueChange = { day = it.filter(Char::isDigit) }, label = { Text("每月几号（1-31）") }, singleLine = true)
                }
            },
            confirmButton = {
                val cents = yuan.toDoubleOrNull()?.let { Math.round(it * 100) } ?: 0L
                TextButton(
                    enabled = name.isNotBlank() && cents > 0L,
                    onClick = {
                        onAddRecurring(name, cents, (day.toIntOrNull() ?: 1).coerceIn(1, 31), "固定支出")
                        showRecurringDialog = false
                    },
                ) { Text("保存") }
            },
            dismissButton = { TextButton(onClick = { showRecurringDialog = false }) { Text("取消") } },
        )
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SportScreen(
    state: AppUiState,
    onBack: () -> Unit,
    onAddSport: (String, Int, String) -> Unit,
    onUpdateGoal: (Int, Int) -> Unit,
) {
    var showAdd by remember { mutableStateOf(false) }
    var showGoal by remember { mutableStateOf(false) }
    val progress = (state.weeklySportMinutes.toFloat() / state.sportGoal.weeklyMinutes.coerceAtLeast(1).toFloat()).coerceIn(0f, 1f)
    Scaffold(
        containerColor = MaterialTheme.colorScheme.background,
        topBar = {
            TopAppBar(
                colors = TopAppBarDefaults.topAppBarColors(containerColor = MaterialTheme.colorScheme.background),
                title = { Text("运动记录") },
                navigationIcon = { IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Rounded.ArrowBack, "返回") } },
                actions = { IconButton(onClick = { showAdd = true }) { Icon(Icons.Rounded.Add, "新增记录") } },
            )
        },
    ) { innerPadding ->
        LazyColumn(
            modifier = Modifier.fillMaxSize().padding(innerPadding),
            contentPadding = PaddingValues(horizontal = 20.dp, vertical = 12.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            item {
                BlCard(onClick = { showGoal = true }) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        RingProgress(progress, "${state.weeklySportMinutes}m", "目标 ${state.sportGoal.weeklyMinutes}m", size = 90.dp)
                        Spacer(Modifier.width(18.dp))
                        Column {
                            Text("本周运动进度", style = MaterialTheme.typography.titleMedium)
                            Spacer(Modifier.height(4.dp))
                            Text("${state.sportRecords.size} / ${state.sportGoal.weeklySessions} 次 · 点击调整目标", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                    }
                }
            }
            if (state.sportRecords.isEmpty()) {
                item {
                    BlCard(containerColor = MaterialTheme.colorScheme.surfaceContainerLow) {
                        Text("暂无运动记录，点击右上角「+」添加", style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }
            } else {
                items(state.sportRecords, key = { it.id }) { rec ->
                    BlCard {
                        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Icon(Icons.AutoMirrored.Rounded.DirectionsRun, null, tint = MaterialTheme.colorScheme.primary)
                                Spacer(Modifier.width(12.dp))
                                Column {
                                    Text(rec.type, style = MaterialTheme.typography.titleSmall)
                                    Text("${rec.date}${if (rec.note.isNotBlank()) " · ${rec.note}" else ""}", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                }
                            }
                            BlChip("${rec.minutes} 分钟", ChipTone.INFO)
                        }
                    }
                }
            }
        }
    }
    if (showAdd) {
        var type by remember { mutableStateOf("") }
        var mins by remember { mutableStateOf("30") }
        var note by remember { mutableStateOf("") }
        AlertDialog(
            onDismissRequest = { showAdd = false },
            title = { Text("记录运动") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(value = type, onValueChange = { type = it }, label = { Text("项目") }, singleLine = true)
                    OutlinedTextField(value = mins, onValueChange = { mins = it.filter(Char::isDigit) }, label = { Text("时长（分钟）") }, singleLine = true)
                    OutlinedTextField(value = note, onValueChange = { note = it }, label = { Text("备注") }, singleLine = true)
                }
            },
            confirmButton = {
                TextButton(onClick = { onAddSport(type, mins.toIntOrNull() ?: 30, note); showAdd = false }) { Text("保存") }
            },
            dismissButton = { TextButton(onClick = { showAdd = false }) { Text("取消") } },
        )
    }
    if (showGoal) {
        var mins by remember { mutableStateOf(state.sportGoal.weeklyMinutes.toString()) }
        var sessions by remember { mutableStateOf(state.sportGoal.weeklySessions.toString()) }
        AlertDialog(
            onDismissRequest = { showGoal = false },
            title = { Text("每周目标") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(value = mins, onValueChange = { mins = it.filter(Char::isDigit) }, label = { Text("分钟数") }, singleLine = true)
                    OutlinedTextField(value = sessions, onValueChange = { sessions = it.filter(Char::isDigit) }, label = { Text("次数") }, singleLine = true)
                }
            },
            confirmButton = {
                TextButton(onClick = {
                    onUpdateGoal(mins.toIntOrNull() ?: 150, sessions.toIntOrNull() ?: 3)
                    showGoal = false
                }) { Text("保存") }
            },
            dismissButton = { TextButton(onClick = { showGoal = false }) { Text("取消") } },
        )
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun GradesScreen(
    state: AppUiState,
    onBack: () -> Unit,
    onToggleGrade: (String) -> Unit,
    onSyncJwgl: () -> Unit,
    onOpenJwglLogin: () -> Unit,
) {
    val selected = state.grades.filter { it.id in state.selectedGradeIds }
    val summary = AgendaBuilder.computeWeightedGpa(selected)
    Scaffold(
        containerColor = MaterialTheme.colorScheme.background,
        topBar = {
            TopAppBar(
                colors = TopAppBarDefaults.topAppBarColors(containerColor = MaterialTheme.colorScheme.background),
                title = { Text("成绩与 GPA") },
                navigationIcon = { IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Rounded.ArrowBack, "返回") } },
                actions = {
                    IconButton(onClick = if (state.isJwglConnected) onSyncJwgl else onOpenJwglLogin, enabled = !state.isSyncing) {
                        Icon(Icons.Rounded.Refresh, "同步成绩")
                    }
                },
            )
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
                BlCard(containerColor = BlThemeTokens.extendedColors.heroCard, showBorder = false) {
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.Bottom) {
                        Column {
                            Text("加权 GPA", style = MaterialTheme.typography.labelMedium, color = BlThemeTokens.extendedColors.onHeroCardMuted)
                            Text("${summary.weightedGpa}", style = MaterialTheme.typography.displaySmall, color = BlThemeTokens.extendedColors.onHeroCard, fontWeight = FontWeight.Bold)
                        }
                        Column(horizontalAlignment = Alignment.End) {
                            Text("均分 ${summary.weightedAverage}", style = MaterialTheme.typography.titleMedium, color = BlThemeTokens.extendedColors.onHeroCard)
                            Text("${summary.countedCourses} 门 · ${summary.totalCredits} 学分", style = MaterialTheme.typography.bodySmall, color = BlThemeTokens.extendedColors.onHeroCardMuted)
                        }
                    }
                }
            }
            if (state.grades.isEmpty()) {
                item {
                    BlCard {
                        Text("暂无成绩记录", style = MaterialTheme.typography.titleMedium)
                        Spacer(Modifier.height(10.dp))
                        Button(onClick = if (state.isJwglConnected) onSyncJwgl else onOpenJwglLogin) {
                            Text(if (state.isJwglConnected) "从教务同步" else "去侧边栏登录教务")
                        }
                    }
                }
            } else {
                items(state.grades, key = { it.id }) { g ->
                    BlCard(onClick = { onToggleGrade(g.id) }) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Checkbox(checked = g.id in state.selectedGradeIds, onCheckedChange = { onToggleGrade(g.id) })
                            Column(Modifier.weight(1f)) {
                                Text(g.courseName, style = MaterialTheme.typography.titleSmall)
                                Text("${g.credit} 学分 · ${g.courseType}", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            }
                            Column(horizontalAlignment = Alignment.End) {
                                Text("${g.score}", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                                Text("GPA ${g.gpa ?: "--"}", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.primary)
                            }
                        }
                    }
                }
            }
        }
    }
}

private enum class ClassroomQueryMode(val label: String) {
    BY_TIME("按时间段查"),
    BY_ROOM("按教室查"),
}

private fun classroomBuildingOf(room: String): String {
    val trimmed = room.trim()
    val dash = trimmed.indexOfAny(charArrayOf('-', '－', '—', ' '))
    if (dash > 0) return trimmed.substring(0, dash)
    val prefix = trimmed.takeWhile { !it.isDigit() }.trim()
    return prefix.ifEmpty { "其他" }
}

private data class ClassroomScheduleRow(
    val room: String,
    val building: String,
    val freeSlotIndices: Set<Int>,
)

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun ClassroomsScreen(
    state: AppUiState,
    initialStart: LocalTime?,
    initialEnd: LocalTime?,
    onBack: () -> Unit,
    onQueryCampus: (CampusId) -> Unit,
    onOpenJwglLogin: () -> Unit,
    onAddStudyPlan: (String, LocalTime, LocalTime) -> Unit,
) {
    var campus by remember { mutableStateOf(CampusId.XITUCHENG) }
    var queryMode by remember { mutableStateOf(ClassroomQueryMode.BY_TIME) }
    var selectedSlotNames by remember(campus) { mutableStateOf<Set<String>>(emptySet()) }
    var selectedBuilding by remember(campus) { mutableStateOf("全部") }
    var roomQuery by remember { mutableStateOf("") }
    var onlyFreeNow by remember { mutableStateOf(false) }
    var pendingRoomAction by remember { mutableStateOf<Triple<String, LocalTime, LocalTime>?>(null) }

    val slots = state.classrooms[campus].orEmpty()
    val nowTime = state.now.toLocalTime()
    val cs = MaterialTheme.colorScheme
    val ext = BlThemeTokens.extendedColors

    // Pre-select slots matching initialStart..initialEnd or current time when data loads
    LaunchedEffect(campus, slots) {
        if (slots.isNotEmpty() && selectedSlotNames.none { name -> slots.any { it.nodeName == name } }) {
            val matched = if (initialStart != null && initialEnd != null) {
                slots.filter { it.startTime.isBefore(initialEnd) && it.endTime.isAfter(initialStart) }
            } else {
                val live = slots.filter { !nowTime.isBefore(it.startTime) && !nowTime.isAfter(it.endTime) }
                if (live.isNotEmpty()) live else listOf(slots.first())
            }
            selectedSlotNames = matched.map { it.nodeName }.toSet()
        }
    }

    LaunchedEffect(campus, state.isJwglConnected) {
        if (state.isJwglConnected && state.classrooms[campus].isNullOrEmpty() && !state.isLoadingClassrooms) {
            onQueryCampus(campus)
        }
    }

    val allRoomsIndexed = remember(slots) {
        val map = LinkedHashMap<String, MutableSet<Int>>()
        slots.forEachIndexed { idx, slot ->
            slot.classrooms.forEach { room ->
                map.getOrPut(room) { LinkedHashSet() }.add(idx)
            }
        }
        map.entries
            .map { (room, indices) -> ClassroomScheduleRow(room, classroomBuildingOf(room), indices) }
            .sortedWith(compareBy<ClassroomScheduleRow> { it.building }.thenBy { it.room })
    }

    val buildings = remember(allRoomsIndexed) {
        listOf("全部") + allRoomsIndexed.map { it.building }.distinct()
    }

    val currentSlotIndex = remember(slots, nowTime) {
        slots.indexOfFirst { !nowTime.isBefore(it.startTime) && !nowTime.isAfter(it.endTime) }
    }

    val selectedSlots = slots.filter { it.nodeName in selectedSlotNames }
    val timeModeRooms = remember(slots, selectedSlotNames, selectedBuilding, roomQuery) {
        val targetSlots = if (selectedSlots.isEmpty()) slots else selectedSlots
        if (targetSlots.isEmpty()) {
            emptyList()
        } else {
            val shared = targetSlots.map { it.classrooms.toSet() }
                .reduce { acc, set -> acc intersect set }
                .sorted()
            val q = roomQuery.trim()
            shared.filter { room ->
                (selectedBuilding == "全部" || classroomBuildingOf(room) == selectedBuilding) &&
                    (q.isEmpty() || room.contains(q, ignoreCase = true))
            }
        }
    }

    val roomModeRows = remember(allRoomsIndexed, selectedBuilding, roomQuery, onlyFreeNow, currentSlotIndex) {
        val q = roomQuery.trim()
        allRoomsIndexed.filter { row ->
            (selectedBuilding == "全部" || row.building == selectedBuilding) &&
                (q.isEmpty() || row.room.contains(q, ignoreCase = true) || row.building.contains(q, ignoreCase = true)) &&
                (!onlyFreeNow || (currentSlotIndex >= 0 && currentSlotIndex in row.freeSlotIndices))
        }
    }

    Scaffold(
        containerColor = cs.background,
        topBar = {
            TopAppBar(
                colors = TopAppBarDefaults.topAppBarColors(containerColor = cs.background),
                title = { Text("今日空教室", fontWeight = FontWeight.Bold) },
                navigationIcon = { IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Rounded.ArrowBack, "返回") } },
                actions = {
                    IconButton(onClick = { onQueryCampus(campus) }, enabled = !state.isLoadingClassrooms && state.isJwglConnected) {
                        Icon(Icons.Rounded.Refresh, "刷新")
                    }
                },
            )
        },
    ) { innerPadding ->
        LazyColumn(
            modifier = Modifier.fillMaxSize().padding(innerPadding),
            contentPadding = PaddingValues(horizontal = 20.dp, vertical = 12.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            if (state.isLoadingClassrooms) {
                item { LinearProgressIndicator(modifier = Modifier.fillMaxWidth()) }
            }

            // 1. Campus switcher
            item {
                SingleChoiceSegmentedButtonRow(Modifier.fillMaxWidth()) {
                    CampusId.entries.forEachIndexed { idx, c ->
                        SegmentedButton(
                            selected = campus == c,
                            onClick = {
                                campus = c
                                selectedBuilding = "全部"
                            },
                            shape = SegmentedButtonDefaults.itemShape(idx, CampusId.entries.size),
                        ) { Text(c.displayName) }
                    }
                }
            }

            // 2. Dual query mode switcher: By Time vs By Room
            item {
                SingleChoiceSegmentedButtonRow(Modifier.fillMaxWidth()) {
                    ClassroomQueryMode.entries.forEachIndexed { idx, mode ->
                        SegmentedButton(
                            selected = queryMode == mode,
                            onClick = { queryMode = mode },
                            shape = SegmentedButtonDefaults.itemShape(idx, ClassroomQueryMode.entries.size),
                            icon = {
                                Icon(
                                    imageVector = if (mode == ClassroomQueryMode.BY_TIME) Icons.Rounded.Schedule else Icons.Rounded.MeetingRoom,
                                    contentDescription = null,
                                    modifier = Modifier.size(16.dp),
                                )
                            },
                        ) { Text(mode.label) }
                    }
                }
            }

            if (!state.isJwglConnected) {
                item {
                    BlCard {
                        Text("请先登录移动教务", style = MaterialTheme.typography.titleMedium)
                        Spacer(Modifier.height(6.dp))
                        Text("登录移动教务后，可实时按时间段或按教室查询今日空闲状态。", style = MaterialTheme.typography.bodySmall, color = cs.onSurfaceVariant)
                        Spacer(Modifier.height(12.dp))
                        Button(onClick = onOpenJwglLogin) { Text("打开侧边栏登录") }
                    }
                }
            } else if (slots.isEmpty() && !state.isLoadingClassrooms) {
                item {
                    BlCard {
                        Text("暂无 ${campus.displayName} 今日空教室数据", style = MaterialTheme.typography.titleMedium)
                        Spacer(Modifier.height(10.dp))
                        OutlinedButton(onClick = { onQueryCampus(campus) }) { Text("重新查询") }
                    }
                }
            } else if (slots.isNotEmpty()) {
                // 3. Shared search input & building filter strip
                item {
                    OutlinedTextField(
                        value = roomQuery,
                        onValueChange = { roomQuery = it },
                        placeholder = {
                            Text(
                                if (queryMode == ClassroomQueryMode.BY_ROOM) "输入教室号或楼栋（如 教三-201 / N-201）"
                                else "筛选教室关键词（可选）",
                            )
                        },
                        leadingIcon = { Icon(Icons.Rounded.Search, contentDescription = null) },
                        trailingIcon = {
                            if (roomQuery.isNotEmpty()) {
                                IconButton(onClick = { roomQuery = "" }) {
                                    Icon(Icons.Rounded.Close, contentDescription = "清除")
                                }
                            }
                        },
                        singleLine = true,
                        shape = RoundedCornerShape(16.dp),
                        modifier = Modifier.fillMaxWidth(),
                    )
                }

                if (buildings.size > 2) {
                    item {
                        LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            items(buildings) { b ->
                                FilterChip(
                                    selected = selectedBuilding == b,
                                    onClick = { selectedBuilding = b },
                                    label = { Text(b) },
                                )
                            }
                        }
                    }
                }

                if (queryMode == ClassroomQueryMode.BY_TIME) {
                    // ─── Mode 1: By Time Period (Multi-select slots + continuous intersection) ───
                    item {
                        BlCard {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Text("选择查询时段（可多选求连续空闲）", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
                                Text(
                                    text = if (selectedSlots.isEmpty()) "全天交集" else "已选 ${selectedSlots.size} 段",
                                    style = MaterialTheme.typography.labelMedium,
                                    color = cs.primary,
                                )
                            }
                            Spacer(Modifier.height(8.dp))
                            // Quick time presets
                            LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                item {
                                    FilterChip(
                                        selected = currentSlotIndex >= 0 && selectedSlotNames == setOf(slots[currentSlotIndex].nodeName),
                                        enabled = currentSlotIndex >= 0,
                                        onClick = {
                                            if (currentSlotIndex >= 0) {
                                                selectedSlotNames = setOf(slots[currentSlotIndex].nodeName)
                                            }
                                        },
                                        label = { Text("当前时段") },
                                    )
                                }
                                item {
                                    val morning = slots.filter { it.endTime <= LocalTime.of(12, 30) }.map { it.nodeName }.toSet()
                                    FilterChip(
                                        selected = morning.isNotEmpty() && selectedSlotNames == morning,
                                        enabled = morning.isNotEmpty(),
                                        onClick = { selectedSlotNames = morning },
                                        label = { Text("上午") },
                                    )
                                }
                                item {
                                    val afternoon = slots.filter { it.startTime >= LocalTime.of(12, 30) && it.endTime <= LocalTime.of(18, 20) }.map { it.nodeName }.toSet()
                                    FilterChip(
                                        selected = afternoon.isNotEmpty() && selectedSlotNames == afternoon,
                                        enabled = afternoon.isNotEmpty(),
                                        onClick = { selectedSlotNames = afternoon },
                                        label = { Text("下午") },
                                    )
                                }
                                item {
                                    val evening = slots.filter { it.startTime >= LocalTime.of(18, 20) }.map { it.nodeName }.toSet()
                                    FilterChip(
                                        selected = evening.isNotEmpty() && selectedSlotNames == evening,
                                        enabled = evening.isNotEmpty(),
                                        onClick = { selectedSlotNames = evening },
                                        label = { Text("晚间") },
                                    )
                                }
                                item {
                                    val allSet = slots.map { it.nodeName }.toSet()
                                    FilterChip(
                                        selected = selectedSlotNames == allSet,
                                        onClick = { selectedSlotNames = allSet },
                                        label = { Text("全天空闲") },
                                    )
                                }
                            }
                            Spacer(Modifier.height(8.dp))
                            FlowRow(
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                                verticalArrangement = Arrangement.spacedBy(6.dp),
                            ) {
                                slots.forEach { slot ->
                                    val chosen = slot.nodeName in selectedSlotNames
                                    FilterChip(
                                        selected = chosen,
                                        onClick = {
                                            selectedSlotNames = if (chosen && selectedSlotNames.size > 1) {
                                                selectedSlotNames - slot.nodeName
                                            } else if (chosen) {
                                                selectedSlotNames
                                            } else {
                                                selectedSlotNames + slot.nodeName
                                            }
                                        },
                                        label = { Text("${slot.nodeName} (${slot.startTime.format(HHMM)}–${slot.endTime.format(HHMM)})") },
                                    )
                                }
                            }
                        }
                    }

                    val rangeStart = (selectedSlots.minOfOrNull { it.startTime } ?: slots.first().startTime)
                    val rangeEnd = (selectedSlots.maxOfOrNull { it.endTime } ?: slots.last().endTime)

                    item {
                        BlSectionHeader(
                            title = "${rangeStart.format(HHMM)}–${rangeEnd.format(HHMM)} 连续空闲 (${timeModeRooms.size} 间)",
                        )
                    }

                    if (timeModeRooms.isEmpty()) {
                        item {
                            BlCard {
                                Text("所选时段暂无同时空闲的教室", style = MaterialTheme.typography.titleSmall)
                                Spacer(Modifier.height(4.dp))
                                Text("可减少勾选的时段或切换其他楼栋查看。", style = MaterialTheme.typography.bodySmall, color = cs.onSurfaceVariant)
                            }
                        }
                    } else {
                        val grouped = timeModeRooms.groupBy { classroomBuildingOf(it) }.entries.toList()
                        items(grouped, key = { "b-${it.key}" }) { (building, rooms) ->
                            BlCard {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically,
                                ) {
                                    Text(building, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
                                    BlChip("${rooms.size} 间空闲", ChipTone.SUCCESS)
                                }
                                Spacer(Modifier.height(10.dp))
                                FlowRow(
                                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                                    verticalArrangement = Arrangement.spacedBy(8.dp),
                                ) {
                                    rooms.forEach { room ->
                                        Surface(
                                            modifier = Modifier
                                                .clip(RoundedCornerShape(10.dp))
                                                .clickable { pendingRoomAction = Triple(room, rangeStart, rangeEnd) },
                                            shape = RoundedCornerShape(10.dp),
                                            color = cs.surfaceContainerHigh,
                                            border = BorderStroke(1.dp, cs.outlineVariant),
                                        ) {
                                            Text(
                                                text = room,
                                                style = MaterialTheme.typography.labelLarge,
                                                modifier = Modifier.padding(horizontal = 12.dp, vertical = 7.dp),
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    }
                } else {
                    // ─── Mode 2: By Classroom (Inspect every room's full-day timeline) ───
                    item {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Text(
                                text = "共匹配 ${roomModeRows.size} 间教室",
                                style = MaterialTheme.typography.labelLarge,
                                color = cs.onSurfaceVariant,
                            )
                            FilterChip(
                                selected = onlyFreeNow,
                                enabled = currentSlotIndex >= 0,
                                onClick = { onlyFreeNow = !onlyFreeNow },
                                label = { Text("只看当前空闲") },
                            )
                        }
                    }

                    if (roomModeRows.isEmpty()) {
                        item {
                            BlCard {
                                Text("未找到匹配的教室", style = MaterialTheme.typography.titleSmall)
                                Spacer(Modifier.height(4.dp))
                                Text(
                                    "请尝试缩短教室号关键词（如输入 201 或 教三），或关闭「只看当前空闲」。",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = cs.onSurfaceVariant,
                                )
                            }
                        }
                    } else {
                        items(roomModeRows, key = { "r-${it.room}" }) { row ->
                            val freeNow = currentSlotIndex >= 0 && currentSlotIndex in row.freeSlotIndices
                            BlCard {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically,
                                ) {
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text(
                                            text = row.room,
                                            style = MaterialTheme.typography.titleMedium,
                                            fontWeight = FontWeight.Bold,
                                        )
                                        Text(
                                            text = "${row.building} · 今日空闲 ${row.freeSlotIndices.size} / ${slots.size} 个时段",
                                            style = MaterialTheme.typography.bodySmall,
                                            color = cs.onSurfaceVariant,
                                        )
                                    }
                                    BlChip(
                                        label = if (freeNow) "当前空闲" else "空闲 ${row.freeSlotIndices.size} 段",
                                        tone = if (freeNow) ChipTone.SUCCESS else ChipTone.NEUTRAL,
                                    )
                                }
                                Spacer(Modifier.height(10.dp))
                                FlowRow(
                                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                                    verticalArrangement = Arrangement.spacedBy(6.dp),
                                ) {
                                    slots.forEachIndexed { idx, slot ->
                                        val isFree = idx in row.freeSlotIndices
                                        Surface(
                                            modifier = Modifier
                                                .clip(RoundedCornerShape(10.dp))
                                                .then(
                                                    if (isFree) {
                                                        Modifier.clickable {
                                                            pendingRoomAction = Triple(row.room, slot.startTime, slot.endTime)
                                                        }
                                                    } else Modifier,
                                                ),
                                            shape = RoundedCornerShape(10.dp),
                                            color = if (isFree) ext.successContainer else cs.surfaceContainerLow,
                                            border = BorderStroke(
                                                width = if (idx == currentSlotIndex) 1.5.dp else 0.8.dp,
                                                color = when {
                                                    idx == currentSlotIndex -> cs.primary
                                                    isFree -> ext.success.copy(alpha = 0.35f)
                                                    else -> cs.outlineVariant
                                                },
                                            ),
                                        ) {
                                            Column(
                                                modifier = Modifier.padding(horizontal = 9.dp, vertical = 6.dp),
                                            ) {
                                                Text(
                                                    text = "${slot.nodeName} · ${if (isFree) "空闲" else "有课"}",
                                                    style = MaterialTheme.typography.labelSmall,
                                                    fontWeight = if (isFree) FontWeight.SemiBold else FontWeight.Normal,
                                                    color = if (isFree) ext.onSuccessContainer else cs.onSurfaceVariant.copy(alpha = 0.7f),
                                                    maxLines = 1,
                                                    overflow = TextOverflow.Ellipsis,
                                                )
                                                Text(
                                                    text = "${slot.startTime.format(HHMM)}–${slot.endTime.format(HHMM)}",
                                                    style = MaterialTheme.typography.labelSmall,
                                                    color = if (isFree) ext.onSuccessContainer.copy(alpha = 0.85f) else cs.onSurfaceVariant.copy(alpha = 0.55f),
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
            item { Spacer(Modifier.height(24.dp)) }
        }
    }

    pendingRoomAction?.let { (room, sTime, eTime) ->
        AlertDialog(
            onDismissRequest = { pendingRoomAction = null },
            title = { Text(room) },
            text = {
                Text("空闲时段：${sTime.format(HHMM)}–${eTime.format(HHMM)}\n可将其加入今日自习日程，或切换到「按教室查」查看该教室全天占用情况。")
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        pendingRoomAction = null
                        onAddStudyPlan(room, sTime, eTime)
                    },
                ) { Text("加入自习日程") }
            },
            dismissButton = {
                Row {
                    if (queryMode == ClassroomQueryMode.BY_TIME) {
                        TextButton(
                            onClick = {
                                pendingRoomAction = null
                                roomQuery = room
                                selectedBuilding = "全部"
                                onlyFreeNow = false
                                queryMode = ClassroomQueryMode.BY_ROOM
                            },
                        ) { Text("查看全天时段") }
                    }
                    TextButton(onClick = { pendingRoomAction = null }) { Text("关闭") }
                }
            },
        )
    }
}
