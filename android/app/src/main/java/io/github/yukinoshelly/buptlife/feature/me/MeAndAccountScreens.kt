package io.github.yukinoshelly.buptlife.feature.me

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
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
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.ChevronRight
import androidx.compose.material.icons.rounded.CloudQueue
import androidx.compose.material.icons.rounded.ErrorOutline
import androidx.compose.material.icons.rounded.History
import androidx.compose.material.icons.rounded.Info
import androidx.compose.material.icons.rounded.QrCode2
import androidx.compose.material.icons.rounded.Security
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import io.github.yukinoshelly.buptlife.AppUiState
import io.github.yukinoshelly.buptlife.core.designsystem.component.AccountStatusCard
import io.github.yukinoshelly.buptlife.core.designsystem.component.BlCard
import io.github.yukinoshelly.buptlife.core.designsystem.component.BlChip
import io.github.yukinoshelly.buptlife.core.designsystem.component.BlSectionHeader
import io.github.yukinoshelly.buptlife.core.designsystem.component.ChipTone
import io.github.yukinoshelly.buptlife.core.designsystem.theme.BlThemeTokens
import io.github.yukinoshelly.buptlife.core.model.CampusAccountKind
import io.github.yukinoshelly.buptlife.core.model.ConnectionMode
import io.github.yukinoshelly.buptlife.core.model.ThemeMode

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun MeScreen(
    state: AppUiState,
    onSetThemeMode: (ThemeMode) -> Unit,
    onSetShowWeekend: (Boolean) -> Unit,
    onSetShowGhostCourses: (Boolean) -> Unit,
    onOpenJwglLogin: () -> Unit,
    onOpenUcloudLogin: () -> Unit,
    onOpenSyncCenter: () -> Unit,
    onOpenGatewayConfig: () -> Unit,
    onTriggerSync: (CampusAccountKind) -> Unit,
) {
    Scaffold(
        topBar = { TopAppBar(title = { Text("我的与校园账号") }) },
    ) { innerPadding ->
        LazyColumn(
            modifier = Modifier.fillMaxSize().padding(innerPadding),
            contentPadding = PaddingValues(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            item {
                val ext = BlThemeTokens.extendedColors
                BlCard(containerColor = ext.heroCard, showBorder = false) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Image(
                            painter = painterResource(id = R.drawable.mascot_avatar),
                            contentDescription = "用户头像",
                            contentScale = ContentScale.Crop,
                            modifier = Modifier
                                .size(56.dp)
                                .clip(CircleShape),
                        )
                        Spacer(Modifier.width(14.dp))
                        Column(Modifier.weight(1f)) {
                            Text("测试同学（演示模式）", style = MaterialTheme.typography.titleLarge, color = ext.onHeroCard)
                            Spacer(Modifier.height(2.dp))
                            Text("学号 2099****01 · 凭据仅存于本机 Keystore", style = MaterialTheme.typography.bodyMedium, color = ext.onHeroCardMuted)
                        }
                    }
                }
            }

            item { BlSectionHeader("校园账号（独立管理）") }
            items(state.accounts, key = { it.kind }) { acc ->
                AccountStatusCard(
                    account = acc,
                    onLoginClick = {
                        if (acc.kind == CampusAccountKind.JWGL) onOpenJwglLogin() else onOpenUcloudLogin()
                    },
                    onSyncClick = { onTriggerSync(acc.kind) },
                )
            }

            item { BlSectionHeader("外观与课表显示（实时生效）") }
            item {
                BlCard {
                    Text("主题模式", style = MaterialTheme.typography.labelLarge)
                    Spacer(Modifier.height(8.dp))
                    val modes = listOf(ThemeMode.SYSTEM to "跟随系统", ThemeMode.LIGHT to "浅色", ThemeMode.DARK to "深色")
                    SingleChoiceSegmentedButtonRow(Modifier.fillMaxWidth()) {
                        modes.forEachIndexed { idx, (mode, label) ->
                            SegmentedButton(
                                selected = state.settings.themeMode == mode,
                                onClick = { onSetThemeMode(mode) },
                                shape = SegmentedButtonDefaults.itemShape(idx, modes.size),
                            ) { Text(label) }
                        }
                    }
                    Spacer(Modifier.height(10.dp))
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                        Text("课表显示周末列", style = MaterialTheme.typography.bodyLarge)
                        Switch(checked = state.settings.showWeekend, onCheckedChange = onSetShowWeekend)
                    }
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                        Text("课表显示非本周幽灵课", style = MaterialTheme.typography.bodyLarge)
                        Switch(checked = state.settings.showGhostCourses, onCheckedChange = onSetShowGhostCourses)
                    }
                }
            }

            item { BlSectionHeader("同步、网关与系统") }
            item {
                BlCard(onClick = onOpenSyncCenter) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(Icons.Rounded.History, null, tint = MaterialTheme.colorScheme.primary)
                        Spacer(Modifier.width(12.dp))
                        Column(Modifier.weight(1f)) {
                            Text("同步中心", style = MaterialTheme.typography.titleMedium)
                            Text("查看最近 ${state.syncLogs.size} 条同步记录与错误排错", style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                        Icon(Icons.Rounded.ChevronRight, null)
                    }
                }
            }
            item {
                BlCard(onClick = onOpenGatewayConfig) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(Icons.Rounded.CloudQueue, null, tint = MaterialTheme.colorScheme.secondary)
                        Spacer(Modifier.width(12.dp))
                        Column(Modifier.weight(1f)) {
                            Text("高级：连接模式与边缘网关", style = MaterialTheme.typography.titleMedium)
                            Text(
                                if (state.settings.connectionMode == ConnectionMode.DIRECT) "当前：本地优先直连学校官方域名（推荐）"
                                else "当前：自建聚合网关（${state.settings.gatewayUrl.ifBlank { "未填写" }}）",
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                        Icon(Icons.Rounded.ChevronRight, null)
                    }
                }
            }
            item {
                BlCard {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(Icons.Rounded.Info, null, tint = MaterialTheme.colorScheme.onSurfaceVariant)
                        Spacer(Modifier.width(12.dp))
                        Column {
                            Text("BUPT 生活 v2.0.0-alpha.1", style = MaterialTheme.typography.titleMedium)
                            Text(
                                "独立 Compose + Material 3 架构。接口规范参考 YouXam/ucloud、Linear1024/dsh-bupt-ucloud 与 Yokumii/bupt-api-collected。",
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun UcloudLoginScreen(
    state: AppUiState,
    onBack: () -> Unit,
    onSaveOcr: (Boolean, Boolean) -> Unit,
    onTestLoginSuccess: (String) -> Unit,
) {
    var mode by remember { mutableIntStateOf(0) } // 0=扫码 1=密码+视觉验证码 2=OCR高级选项
    var fullPageZoom by remember { mutableStateOf(false) }
    var username by remember { mutableStateOf("2099000001") }
    var password by remember { mutableStateOf("") }
    var captchaCode by remember { mutableStateOf("") }
    var ocrEnabled by remember { mutableStateOf(state.settings.ocrEnabled) }
    var ocrToken by remember { mutableStateOf("") }
    val modes = listOf("扫码登录", "密码+验证码", "OCR 选项")

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text("教学云三模认证登录") },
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
                    modes.forEachIndexed { idx, label ->
                        SegmentedButton(
                            selected = mode == idx,
                            onClick = { mode = idx },
                            shape = SegmentedButtonDefaults.itemShape(idx, modes.size),
                        ) { Text(label) }
                    }
                }
            }
            when (mode) {
                0 -> {
                    item {
                        BlCard {
                            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                                Text("CAS WebView 扫码视图（桌面 UA）", style = MaterialTheme.typography.titleMedium)
                                BlChip(if (fullPageZoom) "完整页" else "聚焦扫码区", ChipTone.INFO)
                            }
                            Spacer(Modifier.height(10.dp))
                            Box(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(180.dp)
                                    .clip(RoundedCornerShape(12.dp))
                                    .background(MaterialTheme.colorScheme.surfaceContainerLowest),
                                contentAlignment = Alignment.Center,
                            ) {
                                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                                    Icon(Icons.Rounded.QrCode2, null, Modifier.size(96.dp), tint = MaterialTheme.colorScheme.primary)
                                    Text("演示用模拟 CAS 二维码（不读取密码）", style = MaterialTheme.typography.labelMedium)
                                }
                            }
                            Spacer(Modifier.height(10.dp))
                            Text("同机扫码指引：系统截图 → 扫码工具相册选图识别。拦截 ST- ticket 后立即关闭页面。", style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            Spacer(Modifier.height(10.dp))
                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                OutlinedButton(onClick = { fullPageZoom = !fullPageZoom }, modifier = Modifier.weight(1f)) {
                                    Text(if (fullPageZoom) "切回适配宽度" else "切换完整页")
                                }
                                Button(onClick = { onTestLoginSuccess("CAS 扫码登录成功，已换取学生角色 Token") }, modifier = Modifier.weight(1f)) {
                                    Text("模拟扫码回调")
                                }
                            }
                        }
                    }
                }

                1 -> {
                    item {
                        BlCard {
                            Text("原生统一认证登录（支持 5 分钟视觉验证码接力）", style = MaterialTheme.typography.titleMedium)
                            Spacer(Modifier.height(10.dp))
                            OutlinedTextField(value = username, onValueChange = { username = it }, label = { Text("学号") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                            Spacer(Modifier.height(8.dp))
                            OutlinedTextField(
                                value = password,
                                onValueChange = { password = it },
                                label = { Text("统一认证密码（只写不回显）") },
                                visualTransformation = PasswordVisualTransformation(),
                                singleLine = true,
                                modifier = Modifier.fillMaxWidth(),
                            )
                            Spacer(Modifier.height(8.dp))
                            OutlinedTextField(
                                value = captchaCode,
                                onValueChange = { captchaCode = it },
                                label = { Text("风控验证码（演示：BUPT）") },
                                singleLine = true,
                                modifier = Modifier.fillMaxWidth(),
                            )
                            Spacer(Modifier.height(12.dp))
                            Button(onClick = { onTestLoginSuccess("测试登录通过：测试同学 · 角色 JS005 · Token 有效") }, modifier = Modifier.fillMaxWidth()) {
                                Text("测试登录并保存会话")
                            }
                        }
                    }
                }

                2 -> {
                    item {
                        BlCard {
                            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                                Column(Modifier.weight(1f)) {
                                    Text("启用 Byrdocs OCR 自动打码", style = MaterialTheme.typography.titleMedium)
                                    Text("默认关闭；仅显式开启后才允许连接 ocr.byrdocs.org，Token 只写不回显。", style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                }
                                Switch(checked = ocrEnabled, onCheckedChange = { ocrEnabled = it })
                            }
                            Spacer(Modifier.height(10.dp))
                            OutlinedTextField(
                                value = ocrToken,
                                onValueChange = { ocrToken = it },
                                label = { Text(if (state.settings.ocrTokenConfigured) "已配置 OCR Token（留空保持不变）" else "Byrdocs OCR Token") },
                                visualTransformation = PasswordVisualTransformation(),
                                singleLine = true,
                                modifier = Modifier.fillMaxWidth(),
                            )
                            Spacer(Modifier.height(12.dp))
                            Button(onClick = { onSaveOcr(ocrEnabled, ocrToken.isNotBlank()) }, modifier = Modifier.fillMaxWidth()) {
                                Text("保存 OCR 设置")
                            }
                        }
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun JwglLoginScreen(
    onBack: () -> Unit,
    onLoginSuccess: (String) -> Unit,
) {
    var userNo by remember { mutableStateOf("2099000001") }
    var password by remember { mutableStateOf("") }
    var rememberPwd by remember { mutableStateOf(true) }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text("移动教务登录（JWGL）") },
                navigationIcon = { IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Rounded.ArrowBack, "返回") } },
            )
        },
    ) { innerPadding ->
        Column(
            modifier = Modifier.fillMaxSize().padding(innerPadding).padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            BlCard {
                Text("本地直连 jwglweixin.bupt.edu.cn（AES-ECB + 双重 Base64 编码）", style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.primary)
                Spacer(Modifier.height(10.dp))
                OutlinedTextField(value = userNo, onValueChange = { userNo = it }, label = { Text("学号") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                Spacer(Modifier.height(8.dp))
                OutlinedTextField(
                    value = password,
                    onValueChange = { password = it },
                    label = { Text("移动教务密码") },
                    visualTransformation = PasswordVisualTransformation(),
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )
                Spacer(Modifier.height(8.dp))
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                    Text("在 Keystore 加密记住密码以自动续登", style = MaterialTheme.typography.bodyMedium)
                    Switch(checked = rememberPwd, onCheckedChange = { rememberPwd = it })
                }
                Spacer(Modifier.height(6.dp))
                Text("提示：若连接超时，请确认已连接校园网或校园 VPN。", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                Spacer(Modifier.height(12.dp))
                Button(onClick = { onLoginSuccess("移动教务演示登录成功，已校验 18 个教学周") }, modifier = Modifier.fillMaxWidth()) {
                    Text("登录并同步课表")
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun GatewayConfigScreen(
    state: AppUiState,
    onBack: () -> Unit,
    onSave: (ConnectionMode, String) -> Unit,
) {
    var mode by remember { mutableStateOf(state.settings.connectionMode) }
    var url by remember { mutableStateOf(state.settings.gatewayUrl.ifBlank { "https://bupt-gateway.example.workers.dev" }) }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text("连接模式与自建聚合网关") },
                navigationIcon = { IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Rounded.ArrowBack, "返回") } },
            )
        },
    ) { innerPadding ->
        Column(
            modifier = Modifier.fillMaxSize().padding(innerPadding).padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            BlCard {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(Icons.Rounded.Security, null, tint = MaterialTheme.colorScheme.primary)
                    Spacer(Modifier.width(8.dp))
                    Text("默认使用本地直连，零第三方服务器信任。", style = MaterialTheme.typography.titleMedium)
                }
                Spacer(Modifier.height(10.dp))
                SingleChoiceSegmentedButtonRow(Modifier.fillMaxWidth()) {
                    SegmentedButton(
                        selected = mode == ConnectionMode.DIRECT,
                        onClick = { mode = ConnectionMode.DIRECT },
                        shape = SegmentedButtonDefaults.itemShape(0, 2),
                    ) { Text("官方直连（默认）") }
                    SegmentedButton(
                        selected = mode == ConnectionMode.GATEWAY,
                        onClick = { mode = ConnectionMode.GATEWAY },
                        shape = SegmentedButtonDefaults.itemShape(1, 2),
                    ) { Text("自建聚合网关") }
                }
                if (mode == ConnectionMode.GATEWAY) {
                    Spacer(Modifier.height(10.dp))
                    OutlinedTextField(
                        value = url,
                        onValueChange = { url = it },
                        label = { Text("HTTPS 网关基址（bupt-gateway）") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth(),
                    )
                    Spacer(Modifier.height(6.dp))
                    Text("支持 WebCal .ics 日历订阅、校外反代、D1 课程反查共享缓存（零明文密码存储）。", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                Spacer(Modifier.height(12.dp))
                Button(onClick = { onSave(mode, url) }, modifier = Modifier.fillMaxWidth()) { Text("保存配置") }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SyncCenterScreen(
    state: AppUiState,
    onBack: () -> Unit,
    onSyncAll: () -> Unit,
) {
    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text("同步中心（近 20 条记录）") },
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
                Button(onClick = onSyncAll, modifier = Modifier.fillMaxWidth()) {
                    Text("立即触发全源前台同步（遵守防重入与限流）")
                }
            }
            items(state.syncLogs, key = { it.id }) { log ->
                BlCard {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(
                            if (log.success) Icons.Rounded.CheckCircle else Icons.Rounded.ErrorOutline,
                            contentDescription = null,
                            tint = if (log.success) BlThemeTokens.extendedColors.success else MaterialTheme.colorScheme.error,
                        )
                        Spacer(Modifier.width(10.dp))
                        Column(Modifier.weight(1f)) {
                            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                                Text(log.sourceLabel, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Medium)
                                Text(log.timeLabel, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            }
                            Text(log.summary, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                    }
                }
            }
        }
    }
}
