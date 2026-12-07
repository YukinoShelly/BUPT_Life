package io.github.yukinoshelly.buptlife.feature.me

import android.annotation.SuppressLint
import android.graphics.Bitmap
import android.os.Handler
import android.os.Looper
import android.webkit.CookieManager
import android.webkit.WebResourceError
import android.webkit.WebResourceRequest
import android.webkit.WebSettings
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.ErrorOutline
import androidx.compose.material.icons.rounded.Info
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Security
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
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
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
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
import androidx.compose.ui.viewinterop.AndroidView
import io.github.yukinoshelly.buptlife.AppUiState
import io.github.yukinoshelly.buptlife.core.campus.ucloud.CasTicket
import io.github.yukinoshelly.buptlife.core.designsystem.component.BlCard
import io.github.yukinoshelly.buptlife.core.designsystem.component.BlSectionHeader
import io.github.yukinoshelly.buptlife.core.designsystem.theme.BlThemeTokens
import io.github.yukinoshelly.buptlife.core.model.ConnectionMode
import io.github.yukinoshelly.buptlife.core.model.ThemeMode
import io.github.yukinoshelly.buptlife.data.RealCampusRepository

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun PreferencesScreen(
    state: AppUiState,
    onBack: () -> Unit,
    onSetThemeMode: (ThemeMode) -> Unit,
    onSetShowWeekend: (Boolean) -> Unit,
    onSetShowGhostCourses: (Boolean) -> Unit,
    onSaveOcr: (Boolean, String) -> Unit,
) {
    var ocrEnabled by remember { mutableStateOf(state.settings.ocrEnabled) }
    var ocrToken by remember { mutableStateOf("") }

    Scaffold(
        containerColor = MaterialTheme.colorScheme.background,
        topBar = {
            TopAppBar(
                colors = TopAppBarDefaults.topAppBarColors(containerColor = MaterialTheme.colorScheme.background),
                title = { Text("外观与偏好设置") },
                navigationIcon = { IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Rounded.ArrowBack, "返回") } },
            )
        },
    ) { innerPadding ->
        LazyColumn(
            modifier = Modifier.fillMaxSize().padding(innerPadding),
            contentPadding = PaddingValues(horizontal = 20.dp, vertical = 12.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            item { BlSectionHeader("主题与课表") }
            item {
                BlCard {
                    Text("主题模式", style = MaterialTheme.typography.labelLarge)
                    Spacer(Modifier.height(10.dp))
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
                    Spacer(Modifier.height(14.dp))
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                        Text("课表显示周末", style = MaterialTheme.typography.bodyLarge)
                        Switch(checked = state.settings.showWeekend, onCheckedChange = onSetShowWeekend)
                    }
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                        Text("课表显示非本周课程", style = MaterialTheme.typography.bodyLarge)
                        Switch(checked = state.settings.showGhostCourses, onCheckedChange = onSetShowGhostCourses)
                    }
                }
            }

            item { BlSectionHeader("验证码识别（可选）") }
            item {
                BlCard {
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                        Column(Modifier.weight(1f)) {
                            Text("Byrdocs OCR", style = MaterialTheme.typography.titleSmall)
                            Text("默认关闭，Token 经 Keystore 加密保存", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                        Switch(checked = ocrEnabled, onCheckedChange = { ocrEnabled = it })
                    }
                    if (ocrEnabled) {
                        Spacer(Modifier.height(10.dp))
                        OutlinedTextField(
                            value = ocrToken,
                            onValueChange = { ocrToken = it },
                            label = { Text(if (state.settings.ocrTokenConfigured) "已配置（留空不变）" else "OCR Token") },
                            visualTransformation = PasswordVisualTransformation(),
                            singleLine = true,
                            modifier = Modifier.fillMaxWidth(),
                        )
                    }
                    Spacer(Modifier.height(12.dp))
                    Button(onClick = { onSaveOcr(ocrEnabled, ocrToken) }, modifier = Modifier.fillMaxWidth()) {
                        Text("保存设置")
                    }
                }
            }

            item {
                BlCard {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(Icons.Rounded.Info, null, tint = MaterialTheme.colorScheme.onSurfaceVariant)
                        Spacer(Modifier.width(12.dp))
                        Column {
                            Text("BUPT 生活 v2.0.0", style = MaterialTheme.typography.titleSmall)
                            Text("直连北邮官方服务 · 凭据仅存本机", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                    }
                }
            }
        }
    }
}

@SuppressLint("SetJavaScriptEnabled")
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun UcloudLoginScreen(
    state: AppUiState,
    onBack: () -> Unit,
    onSaveOcr: (Boolean, String) -> Unit,
    onTicketCaptured: (String) -> Unit,
    onPasswordLogin: (String, String) -> Unit,
) {
    val handler = remember { Handler(Looper.getMainLooper()) }
    var scanMode by remember { mutableStateOf(true) }
    var focusQr by remember { mutableStateOf(true) }
    var statusText by remember { mutableStateOf("正在加载学校扫码页…") }
    var webViewRef by remember { mutableStateOf<WebView?>(null) }
    var normalUserAgent by remember { mutableStateOf("") }
    var navCounter by remember { mutableIntStateOf(0) }
    var pageModeApplied by remember { mutableStateOf(false) }
    var qrTabSelected by remember { mutableStateOf(false) }
    var ticketHandled by remember { mutableStateOf(false) }
    var disposed by remember { mutableStateOf(false) }
    val renew = state.isUcloudConnected

    fun isCurrentPage(view: WebView, url: String, navId: Int): Boolean =
        !disposed && view === webViewRef && navCounter == navId && !ticketHandled && url == view.url

    fun selectLoginMode(view: WebView, url: String, navId: Int, retries: Int) {
        if (!isCurrentPage(view, url, navId)) return
        view.evaluateJavascript(BuptCasWebHelper.selectModeScript(scanMode)) { handled ->
            if (!isCurrentPage(view, url, navId)) return@evaluateJavascript
            if (handled == "true") {
                if (scanMode) {
                    qrTabSelected = true
                    statusText = "等待校方二维码加载…"
                }
            } else if (retries > 0) {
                handler.postDelayed({ selectLoginMode(view, url, navId, retries - 1) }, 500L)
            } else if (scanMode) {
                statusText = "扫码控件暂未加载，可点「加载扫码页」重试或用「密码登录」"
            }
        }
    }

    fun updateQrLayout(view: WebView, url: String, navId: Int) {
        if (!scanMode || !isCurrentPage(view, url, navId)) return
        val focus = focusQr
        view.evaluateJavascript(BuptCasWebHelper.qrLayoutScript(focus)) { result ->
            if (!scanMode || !isCurrentPage(view, url, navId)) return@evaluateJavascript
            if (focus && focusQr && qrTabSelected && result == "\"focused\"") {
                statusText = "请按学校页面提示扫码"
            }
            handler.postDelayed({ updateQrLayout(view, url, navId) }, 800L)
        }
    }

    fun loadMode(scan: Boolean) {
        val wv = webViewRef ?: return
        if (ticketHandled) return
        handler.removeCallbacksAndMessages(null)
        scanMode = scan
        focusQr = scan
        pageModeApplied = false
        qrTabSelected = false
        navCounter++
        wv.stopLoading()
        val baseUa = normalUserAgent.ifBlank { wv.settings.userAgentString }
        wv.settings.userAgentString = if (scan) BuptCasWebHelper.desktopUserAgent(baseUa) else baseUa
        wv.settings.useWideViewPort = false
        wv.settings.loadWithOverviewMode = false
        statusText = if (scan) "正在加载学校扫码页…" else "正在加载学校密码登录页…"
        wv.loadUrl(BuptCasWebHelper.startUrl(renew))
    }

    DisposableEffect(Unit) {
        onDispose {
            disposed = true
            handler.removeCallbacksAndMessages(null)
            webViewRef?.stopLoading()
            webViewRef?.destroy()
            webViewRef = null
        }
    }

    Scaffold(
        containerColor = MaterialTheme.colorScheme.background,
        topBar = {
            TopAppBar(
                colors = TopAppBarDefaults.topAppBarColors(containerColor = MaterialTheme.colorScheme.background),
                title = {
                    Column {
                        Text("教学云认证", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
                        Text(statusText, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                },
                navigationIcon = { IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Rounded.ArrowBack, "返回") } },
                actions = {
                    IconButton(onClick = { loadMode(scanMode) }) {
                        Icon(Icons.Rounded.Refresh, "重新加载")
                    }
                },
            )
        },
    ) { innerPadding ->
        Column(
            modifier = Modifier.fillMaxSize().padding(innerPadding).padding(horizontal = 16.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            if (state.isAuthBusy) {
                LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
            }

            // v1.3.3 mode toolbar: 加载扫码页 | 完整页/放大二维码 | 密码登录
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                if (scanMode) {
                    Button(
                        onClick = { loadMode(true) },
                        modifier = Modifier.weight(1f),
                        contentPadding = PaddingValues(horizontal = 8.dp, vertical = 10.dp),
                    ) { Text("加载扫码页") }
                    OutlinedButton(
                        onClick = {
                            focusQr = !focusQr
                            webViewRef?.evaluateJavascript(BuptCasWebHelper.qrLayoutScript(focusQr), null)
                            statusText = if (focusQr) "正在适配扫码区…" else "正在查看学校完整认证页"
                        },
                        modifier = Modifier.weight(1f),
                        contentPadding = PaddingValues(horizontal = 8.dp, vertical = 10.dp),
                    ) { Text(if (focusQr) "完整页" else "放大二维码") }
                    OutlinedButton(
                        onClick = { loadMode(false) },
                        modifier = Modifier.weight(1f),
                        contentPadding = PaddingValues(horizontal = 8.dp, vertical = 10.dp),
                    ) { Text("密码登录") }
                } else {
                    OutlinedButton(
                        onClick = { loadMode(true) },
                        modifier = Modifier.weight(1f),
                        contentPadding = PaddingValues(horizontal = 8.dp, vertical = 10.dp),
                    ) { Text("切回扫码登录") }
                    Button(
                        onClick = { loadMode(false) },
                        modifier = Modifier.weight(1f),
                        contentPadding = PaddingValues(horizontal = 8.dp, vertical = 10.dp),
                    ) { Text("刷新密码页") }
                }
            }

            AndroidView(
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f)
                    .clip(RoundedCornerShape(16.dp)),
                factory = { ctx ->
                    CookieManager.getInstance().setAcceptCookie(true)
                    WebView(ctx).apply {
                        CookieManager.getInstance().setAcceptThirdPartyCookies(this, true)
                        webViewRef = this
                        normalUserAgent = settings.userAgentString
                        settings.javaScriptEnabled = true
                        settings.domStorageEnabled = true
                        settings.setSupportZoom(true)
                        settings.builtInZoomControls = true
                        settings.displayZoomControls = false
                        settings.allowFileAccess = false
                        settings.allowContentAccess = false
                        settings.mixedContentMode = WebSettings.MIXED_CONTENT_NEVER_ALLOW
                        settings.useWideViewPort = false
                        settings.loadWithOverviewMode = false
                        settings.userAgentString = BuptCasWebHelper.desktopUserAgent(normalUserAgent)

                        webViewClient = object : WebViewClient() {
                            private fun interceptMainFrame(url: String?): Boolean {
                                if (ticketHandled || url.isNullOrBlank()) return false
                                val ticket = CasTicket.extractCallbackTicket(url)
                                if (ticket != null) {
                                    ticketHandled = true
                                    handler.removeCallbacksAndMessages(null)
                                    stopLoading()
                                    statusText = "已获取认证票据，正在登录教学云…"
                                    onTicketCaptured(ticket)
                                    return true
                                }
                                if (CasTicket.isSchoolUrl(url)) {
                                    return false
                                }
                                statusText = "已阻止跳转到北邮统一认证以外的地址"
                                return true
                            }

                            override fun shouldOverrideUrlLoading(view: WebView?, request: WebResourceRequest?): Boolean {
                                // CRITICAL (from v1.3.3 HomeworkFlow): only filter main-frame navigation so QR subframes load freely!
                                val req = request ?: return false
                                return req.isForMainFrame && interceptMainFrame(req.url?.toString())
                            }

                            override fun onPageStarted(view: WebView?, url: String?, favicon: Bitmap?) {
                                val wv = view ?: return
                                if (wv !== webViewRef) return
                                navCounter++
                                pageModeApplied = false
                                if (interceptMainFrame(url)) {
                                    wv.stopLoading()
                                } else {
                                    statusText = if (scanMode) "正在加载学校扫码页…" else "北邮统一认证 · 密码登录"
                                }
                            }

                            override fun onPageFinished(view: WebView?, url: String?) {
                                val wv = view ?: return
                                if (wv !== webViewRef || pageModeApplied || url.isNullOrBlank() || url != wv.url || !BuptCasWebHelper.isEntry(url)) {
                                    return
                                }
                                pageModeApplied = true
                                val currentNav = navCounter
                                if (scanMode) {
                                    updateQrLayout(wv, url, currentNav)
                                }
                                selectLoginMode(wv, url, currentNav, 8)
                            }

                            override fun onReceivedError(
                                view: WebView?,
                                request: WebResourceRequest?,
                                error: WebResourceError?,
                            ) {
                                if (view === webViewRef && request?.isForMainFrame == true) {
                                    statusText = "无法打开北邮统一认证页面，请检查网络后重试"
                                }
                            }
                        }
                        loadUrl(BuptCasWebHelper.startUrl(renew))
                    }
                },
            )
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
    var url by remember { mutableStateOf(state.settings.gatewayUrl) }

    Scaffold(
        containerColor = MaterialTheme.colorScheme.background,
        topBar = {
            TopAppBar(
                colors = TopAppBarDefaults.topAppBarColors(containerColor = MaterialTheme.colorScheme.background),
                title = { Text("连接模式") },
                navigationIcon = { IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Rounded.ArrowBack, "返回") } },
            )
        },
    ) { innerPadding ->
        Column(
            modifier = Modifier.fillMaxSize().padding(innerPadding).padding(horizontal = 20.dp, vertical = 12.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            BlCard {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(Icons.Rounded.Security, null, tint = MaterialTheme.colorScheme.primary)
                    Spacer(Modifier.width(8.dp))
                    Text("默认直连学校官方域名", style = MaterialTheme.typography.titleMedium)
                }
                Spacer(Modifier.height(12.dp))
                SingleChoiceSegmentedButtonRow(Modifier.fillMaxWidth()) {
                    SegmentedButton(
                        selected = mode == ConnectionMode.DIRECT,
                        onClick = { mode = ConnectionMode.DIRECT },
                        shape = SegmentedButtonDefaults.itemShape(0, 2),
                    ) { Text("官方直连") }
                    SegmentedButton(
                        selected = mode == ConnectionMode.GATEWAY,
                        onClick = { mode = ConnectionMode.GATEWAY },
                        shape = SegmentedButtonDefaults.itemShape(1, 2),
                    ) { Text("自建网关") }
                }
                if (mode == ConnectionMode.GATEWAY) {
                    Spacer(Modifier.height(12.dp))
                    OutlinedTextField(
                        value = url,
                        onValueChange = { url = it },
                        label = { Text("HTTPS 网关地址") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth(),
                    )
                }
                Spacer(Modifier.height(14.dp))
                Button(onClick = { onSave(mode, url) }, modifier = Modifier.fillMaxWidth()) { Text("保存") }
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
        containerColor = MaterialTheme.colorScheme.background,
        topBar = {
            TopAppBar(
                colors = TopAppBarDefaults.topAppBarColors(containerColor = MaterialTheme.colorScheme.background),
                title = { Text("同步中心") },
                navigationIcon = { IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Rounded.ArrowBack, "返回") } },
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
                Button(onClick = onSyncAll, enabled = !state.isSyncing, modifier = Modifier.fillMaxWidth()) {
                    Text(if (state.isSyncing) "正在同步…" else "同步全部已登录账号")
                }
            }
            if (state.syncLogs.isEmpty()) {
                item {
                    BlCard(containerColor = MaterialTheme.colorScheme.surfaceContainerLow) {
                        Text("暂无同步记录", style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }
            } else {
                items(state.syncLogs, key = { it.id }) { log ->
                    BlCard {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Icon(
                                if (log.success) Icons.Rounded.CheckCircle else Icons.Rounded.ErrorOutline,
                                contentDescription = null,
                                tint = if (log.success) BlThemeTokens.extendedColors.success else MaterialTheme.colorScheme.error,
                            )
                            Spacer(Modifier.width(12.dp))
                            Column(Modifier.weight(1f)) {
                                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                                    Text(log.sourceLabel, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Medium)
                                    Text(log.timeLabel, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                }
                                Spacer(Modifier.height(2.dp))
                                Text(log.summary, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            }
                        }
                    }
                }
            }
        }
    }
}
