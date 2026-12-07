package io.github.yukinoshelly.buptlife.feature.life

import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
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
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.DirectionsRun
import androidx.compose.material.icons.automirrored.rounded.FactCheck
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Calculate
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.FileDownload
import androidx.compose.material.icons.rounded.FileUpload
import androidx.compose.material.icons.rounded.MeetingRoom
import androidx.compose.material.icons.rounded.Menu
import androidx.compose.material.icons.rounded.Payments
import androidx.compose.material.icons.rounded.Refresh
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
import androidx.compose.ui.graphics.vector.ImageVector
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
    val slots = state.classrooms[campus].orEmpty()
    val gapStart = initialStart ?: LocalTime.of(11, 30)
    val gapEnd = initialEnd ?: LocalTime.of(14, 15)
    val continuousFree = AgendaBuilder.intersectFreeClassrooms(slots, gapStart, gapEnd)

    LaunchedEffect(campus, state.isJwglConnected) {
        if (state.isJwglConnected && state.classrooms[campus].isNullOrEmpty() && !state.isLoadingClassrooms) {
            onQueryCampus(campus)
        }
    }

    Scaffold(
        containerColor = MaterialTheme.colorScheme.background,
        topBar = {
            TopAppBar(
                colors = TopAppBarDefaults.topAppBarColors(containerColor = MaterialTheme.colorScheme.background),
                title = { Text("今日空教室") },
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
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            if (state.isLoadingClassrooms) {
                item { LinearProgressIndicator(modifier = Modifier.fillMaxWidth()) }
            }
            item {
                SingleChoiceSegmentedButtonRow(Modifier.fillMaxWidth()) {
                    CampusId.entries.forEachIndexed { idx, c ->
                        SegmentedButton(
                            selected = campus == c,
                            onClick = { campus = c },
                            shape = SegmentedButtonDefaults.itemShape(idx, CampusId.entries.size),
                        ) { Text(c.displayName) }
                    }
                }
            }
            if (!state.isJwglConnected) {
                item {
                    BlCard {
                        Text("请先登录移动教务", style = MaterialTheme.typography.titleMedium)
                        Spacer(Modifier.height(10.dp))
                        Button(onClick = onOpenJwglLogin) { Text("打开侧边栏登录") }
                    }
                }
            } else if (slots.isEmpty() && !state.isLoadingClassrooms) {
                item {
                    BlCard {
                        Text("暂无 ${campus.displayName} 空教室数据", style = MaterialTheme.typography.titleMedium)
                        Spacer(Modifier.height(10.dp))
                        OutlinedButton(onClick = { onQueryCampus(campus) }) { Text("重新查询") }
                    }
                }
            } else {
                if (continuousFree.isNotEmpty()) {
                    item {
                        BlCard(containerColor = MaterialTheme.colorScheme.primaryContainer, showBorder = false) {
                            Text(
                                "${gapStart.format(HHMM)}–${gapEnd.format(HHMM)} 全程空闲",
                                style = MaterialTheme.typography.titleSmall,
                                color = MaterialTheme.colorScheme.onPrimaryContainer,
                            )
                            Spacer(Modifier.height(8.dp))
                            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                continuousFree.forEach { room ->
                                    OutlinedButton(onClick = { onAddStudyPlan(room, gapStart, gapEnd) }) { Text(room) }
                                }
                            }
                        }
                    }
                }
                item { BlSectionHeader("按节次明细") }
                items(slots, key = { it.nodeName }) { slot ->
                    BlCard {
                        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                            Text("${slot.nodeName} · ${slot.startTime.format(HHMM)}–${slot.endTime.format(HHMM)}", style = MaterialTheme.typography.titleSmall)
                            BlChip("${slot.classrooms.size} 间", ChipTone.SUCCESS)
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
}
