package io.github.yukinoshelly.buptlife.feature.me

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.FactCheck
import androidx.compose.material.icons.automirrored.rounded.Logout
import androidx.compose.material.icons.rounded.CloudDone
import androidx.compose.material.icons.rounded.CloudOff
import androidx.compose.material.icons.rounded.CloudQueue
import androidx.compose.material.icons.rounded.ExpandLess
import androidx.compose.material.icons.rounded.ExpandMore
import androidx.compose.material.icons.rounded.History
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.MeetingRoom
import androidx.compose.material.icons.rounded.QrCodeScanner
import androidx.compose.material.icons.rounded.School
import androidx.compose.material.icons.rounded.Sync
import androidx.compose.material.icons.rounded.Tune
import androidx.compose.material3.Button
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalDrawerSheet
import androidx.compose.material3.NavigationDrawerItem
import androidx.compose.material3.NavigationDrawerItemDefaults
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import io.github.yukinoshelly.buptlife.AppUiState
import io.github.yukinoshelly.buptlife.R
import io.github.yukinoshelly.buptlife.core.designsystem.component.BlChip
import io.github.yukinoshelly.buptlife.core.designsystem.component.ChipTone
import io.github.yukinoshelly.buptlife.core.designsystem.theme.BlThemeTokens
import io.github.yukinoshelly.buptlife.core.model.AccountStatus
import io.github.yukinoshelly.buptlife.core.model.CampusAccountKind
import io.github.yukinoshelly.buptlife.core.model.ConnectionMode

/**
 * Google Material 3 style Navigation Drawer for campus accounts, inline login, and quick tools.
 */
@Composable
fun AccountNavigationDrawerSheet(
    state: AppUiState,
    onCloseDrawer: () -> Unit,
    onLoginJwgl: (userNo: String, password: String, rememberPwd: Boolean, onSuccess: () -> Unit) -> Unit,
    onLogoutJwgl: () -> Unit,
    onSyncJwgl: () -> Unit,
    onOpenUcloudWebViewLogin: () -> Unit,
    onLoginUcloudPassword: (username: String, password: String, onSuccess: () -> Unit) -> Unit,
    onLogoutUcloud: () -> Unit,
    onSyncUcloud: () -> Unit,
    onSyncAll: () -> Unit,
    onOpenSyncCenter: () -> Unit,
    onOpenWorksPatrol: () -> Unit,
    onOpenClassrooms: () -> Unit,
    onOpenGatewayConfig: () -> Unit,
    onOpenPreferences: () -> Unit,
) {
    val cs = MaterialTheme.colorScheme
    val ext = BlThemeTokens.extendedColors
    val jwglAcc = state.accounts.firstOrNull { it.kind == CampusAccountKind.JWGL }
    val ucloudAcc = state.accounts.firstOrNull { it.kind == CampusAccountKind.UCLOUD }
    val jwglConnected = jwglAcc?.status == AccountStatus.CONNECTED
    val ucloudConnected = ucloudAcc?.status == AccountStatus.CONNECTED

    var expandJwglForm by remember { mutableStateOf(false) }
    var expandUcloudPwdForm by remember { mutableStateOf(false) }

    var jwglUser by remember { mutableStateOf("") }
    var jwglPwd by remember { mutableStateOf("") }
    var jwglRemember by remember { mutableStateOf(true) }

    var ucloudUser by remember { mutableStateOf("") }
    var ucloudPwd by remember { mutableStateOf("") }

    ModalDrawerSheet(
        modifier = Modifier
            .widthIn(min = 300.dp, max = 340.dp)
            .fillMaxHeight(),
        drawerShape = RoundedCornerShape(topEnd = 28.dp, bottomEnd = 28.dp),
        drawerContainerColor = cs.surfaceContainerLow,
    ) {
        Column(
            modifier = Modifier
                .fillMaxHeight()
                .verticalScroll(rememberScrollState())
                .padding(vertical = 12.dp),
        ) {
            // 1. Google-style Brand Header
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 20.dp, vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Image(
                    painter = painterResource(id = R.drawable.ic_launcher_v133),
                    contentDescription = "BUPT生活",
                    contentScale = ContentScale.Fit,
                    modifier = Modifier
                        .size(36.dp)
                        .clip(RoundedCornerShape(10.dp)),
                )
                Spacer(Modifier.width(12.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Text("BUPT 生活", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.SemiBold)
                    Text(
                        "校园账号与服务侧边栏",
                        style = MaterialTheme.typography.labelMedium,
                        color = cs.onSurfaceVariant,
                    )
                }
                if (jwglConnected || ucloudConnected) {
                    IconButton(onClick = onSyncAll, enabled = !state.isSyncing) {
                        Icon(Icons.Rounded.Sync, contentDescription = "同步全部账号", tint = cs.primary)
                    }
                }
            }

            if (state.isAuthBusy || state.isSyncing) {
                LinearProgressIndicator(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 20.dp, vertical = 4.dp),
                )
            }

            // Active Account Summary Pill (Google Account Switcher Header Style)
            Surface(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 6.dp),
                shape = RoundedCornerShape(20.dp),
                color = ext.heroCard,
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 14.dp, vertical = 12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Box(
                        modifier = Modifier
                            .size(40.dp)
                            .clip(CircleShape)
                            .background(cs.primary),
                        contentAlignment = Alignment.Center,
                    ) {
                        Text(
                            text = state.displayUserName.take(1).ifBlank { "邮" },
                            style = MaterialTheme.typography.titleMedium,
                            color = cs.onPrimary,
                            fontWeight = FontWeight.Bold,
                        )
                    }
                    Spacer(Modifier.width(12.dp))
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = state.displayUserName,
                            style = MaterialTheme.typography.titleMedium,
                            color = ext.onHeroCard,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                        Text(
                            text = state.displayStudentSummary,
                            style = MaterialTheme.typography.labelSmall,
                            color = ext.onHeroCardMuted,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }
            }

            HorizontalDivider(modifier = Modifier.padding(vertical = 8.dp, horizontal = 16.dp))

            // 2. Section: Campus Accounts (Inline Google-style Account Tiles)
            Text(
                text = "校园账号",
                style = MaterialTheme.typography.labelLarge,
                color = cs.onSurfaceVariant,
                modifier = Modifier.padding(horizontal = 24.dp, vertical = 6.dp),
            )

            // ── JWGL Account Tile ──
            Surface(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 12.dp, vertical = 4.dp),
                shape = RoundedCornerShape(20.dp),
                color = if (expandJwglForm) cs.surfaceContainerHigh else cs.surface,
            ) {
                Column(modifier = Modifier.padding(12.dp)) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(12.dp))
                            .clickable { expandJwglForm = !expandJwglForm }
                            .padding(vertical = 2.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Box(
                            modifier = Modifier
                                .size(36.dp)
                                .clip(CircleShape)
                                .background(if (jwglConnected) ext.successContainer else cs.surfaceContainerHighest),
                            contentAlignment = Alignment.Center,
                        ) {
                            Icon(
                                Icons.Rounded.School,
                                contentDescription = null,
                                tint = if (jwglConnected) ext.onSuccessContainer else cs.onSurfaceVariant,
                                modifier = Modifier.size(20.dp),
                            )
                        }
                        Spacer(Modifier.width(10.dp))
                        Column(modifier = Modifier.weight(1f)) {
                            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                Text("移动教务", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
                                BlChip(
                                    label = if (jwglConnected) "已登录" else "未登录",
                                    tone = if (jwglConnected) ChipTone.SUCCESS else ChipTone.NEUTRAL,
                                )
                            }
                            Text(
                                text = if (jwglConnected) {
                                    "${jwglAcc?.realName.orEmpty()} · 上次同步 ${jwglAcc?.lastSyncLabel.orEmpty()}"
                                } else {
                                    "同步课表、考试、成绩与空教室"
                                },
                                style = MaterialTheme.typography.labelSmall,
                                color = cs.onSurfaceVariant,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                        Icon(
                            if (expandJwglForm) Icons.Rounded.ExpandLess else Icons.Rounded.ExpandMore,
                            contentDescription = "展开移动教务操作",
                            tint = cs.onSurfaceVariant,
                        )
                    }

                    if (jwglConnected && !expandJwglForm) {
                        Spacer(Modifier.height(8.dp))
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            OutlinedButton(
                                onClick = onSyncJwgl,
                                enabled = !state.isSyncing,
                                modifier = Modifier.weight(1f),
                            ) {
                                Icon(Icons.Rounded.Sync, null, Modifier.size(16.dp))
                                Spacer(Modifier.width(4.dp))
                                Text("同步课表")
                            }
                            TextButton(onClick = onLogoutJwgl) {
                                Icon(Icons.AutoMirrored.Rounded.Logout, null, Modifier.size(16.dp))
                                Spacer(Modifier.width(4.dp))
                                Text("退出")
                            }
                        }
                    }

                    AnimatedVisibility(visible = expandJwglForm) {
                        Column(
                            modifier = Modifier.padding(top = 10.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            OutlinedTextField(
                                value = jwglUser,
                                onValueChange = { jwglUser = it },
                                label = { Text("学号") },
                                singleLine = true,
                                modifier = Modifier.fillMaxWidth(),
                            )
                            OutlinedTextField(
                                value = jwglPwd,
                                onValueChange = { jwglPwd = it },
                                label = { Text("移动教务密码") },
                                visualTransformation = PasswordVisualTransformation(),
                                singleLine = true,
                                modifier = Modifier.fillMaxWidth(),
                            )
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Text("Keystore 记住密码", style = MaterialTheme.typography.labelMedium)
                                Switch(checked = jwglRemember, onCheckedChange = { jwglRemember = it })
                            }
                            Button(
                                onClick = {
                                    onLoginJwgl(jwglUser, jwglPwd, jwglRemember) {
                                        jwglPwd = ""
                                        expandJwglForm = false
                                        onCloseDrawer()
                                    }
                                },
                                enabled = jwglUser.isNotBlank() && jwglPwd.isNotEmpty() && !state.isAuthBusy,
                                modifier = Modifier.fillMaxWidth(),
                            ) {
                                Text(if (state.isAuthBusy) "正在登录…" else if (jwglConnected) "切换账号并同步" else "登录移动教务")
                            }
                            if (jwglConnected) {
                                TextButton(
                                    onClick = {
                                        onLogoutJwgl()
                                        expandJwglForm = false
                                    },
                                    modifier = Modifier.align(Alignment.End),
                                ) { Text("退出当前教务账号") }
                            }
                        }
                    }
                }
            }

            // ── UCloud Account Tile ──
            Surface(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 12.dp, vertical = 4.dp),
                shape = RoundedCornerShape(20.dp),
                color = if (expandUcloudPwdForm) cs.surfaceContainerHigh else cs.surface,
            ) {
                Column(modifier = Modifier.padding(12.dp)) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(12.dp))
                            .clickable { expandUcloudPwdForm = !expandUcloudPwdForm }
                            .padding(vertical = 2.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Box(
                            modifier = Modifier
                                .size(36.dp)
                                .clip(CircleShape)
                                .background(if (ucloudConnected) ext.successContainer else cs.surfaceContainerHighest),
                            contentAlignment = Alignment.Center,
                        ) {
                            Icon(
                                if (ucloudConnected) Icons.Rounded.CloudDone else Icons.Rounded.CloudOff,
                                contentDescription = null,
                                tint = if (ucloudConnected) ext.onSuccessContainer else cs.onSurfaceVariant,
                                modifier = Modifier.size(20.dp),
                            )
                        }
                        Spacer(Modifier.width(10.dp))
                        Column(modifier = Modifier.weight(1f)) {
                            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                Text("教学云", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
                                BlChip(
                                    label = if (ucloudConnected) "已登录" else "未登录",
                                    tone = if (ucloudConnected) ChipTone.SUCCESS else ChipTone.NEUTRAL,
                                )
                            }
                            Text(
                                text = if (ucloudConnected) {
                                    "${ucloudAcc?.realName.orEmpty()} · ${ucloudAcc?.quotaLabel.orEmpty()}"
                                } else {
                                    "同步作业、测验、正在上课与全课巡检"
                                },
                                style = MaterialTheme.typography.labelSmall,
                                color = cs.onSurfaceVariant,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                        Icon(
                            if (expandUcloudPwdForm) Icons.Rounded.ExpandLess else Icons.Rounded.ExpandMore,
                            contentDescription = "展开教学云登录",
                            tint = cs.onSurfaceVariant,
                        )
                    }

                    Spacer(Modifier.height(8.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Button(
                            onClick = {
                                onCloseDrawer()
                                onOpenUcloudWebViewLogin()
                            },
                            modifier = Modifier.weight(1f),
                        ) {
                            Icon(Icons.Rounded.QrCodeScanner, null, Modifier.size(16.dp))
                            Spacer(Modifier.width(4.dp))
                            Text(if (ucloudConnected) "重新认证" else "扫码/网页")
                        }
                        if (ucloudConnected) {
                            OutlinedButton(onClick = onSyncUcloud, enabled = !state.isSyncing) {
                                Text("同步")
                            }
                        } else {
                            OutlinedButton(onClick = { expandUcloudPwdForm = !expandUcloudPwdForm }) {
                                Text("密码")
                            }
                        }
                    }

                    AnimatedVisibility(visible = expandUcloudPwdForm) {
                        Column(
                            modifier = Modifier.padding(top = 10.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            OutlinedTextField(
                                value = ucloudUser,
                                onValueChange = { ucloudUser = it },
                                label = { Text("统一认证学号") },
                                singleLine = true,
                                modifier = Modifier.fillMaxWidth(),
                            )
                            OutlinedTextField(
                                value = ucloudPwd,
                                onValueChange = { ucloudPwd = it },
                                label = { Text("统一认证密码（不落盘）") },
                                visualTransformation = PasswordVisualTransformation(),
                                singleLine = true,
                                modifier = Modifier.fillMaxWidth(),
                            )
                            Button(
                                onClick = {
                                    onLoginUcloudPassword(ucloudUser, ucloudPwd) {
                                        ucloudPwd = ""
                                        expandUcloudPwdForm = false
                                        onCloseDrawer()
                                    }
                                },
                                enabled = ucloudUser.isNotBlank() && ucloudPwd.isNotEmpty() && !state.isAuthBusy,
                                modifier = Modifier.fillMaxWidth(),
                            ) {
                                Text(if (state.isAuthBusy) "正在认证…" else "统一认证直连登录")
                            }
                            if (ucloudConnected) {
                                TextButton(
                                    onClick = {
                                        onLogoutUcloud()
                                        expandUcloudPwdForm = false
                                    },
                                    modifier = Modifier.align(Alignment.End),
                                ) { Text("退出当前教学云账号") }
                            }
                        }
                    }
                }
            }

            HorizontalDivider(modifier = Modifier.padding(vertical = 8.dp, horizontal = 16.dp))

            // 3. Google Material 3 Pill NavigationDrawerItems
            Text(
                text = "校园工具与系统",
                style = MaterialTheme.typography.labelLarge,
                color = cs.onSurfaceVariant,
                modifier = Modifier.padding(horizontal = 24.dp, vertical = 6.dp),
            )

            NavigationDrawerItem(
                label = { Text("同步中心") },
                selected = false,
                onClick = {
                    onCloseDrawer()
                    onOpenSyncCenter()
                },
                icon = { Icon(Icons.Rounded.History, contentDescription = null) },
                badge = {
                    if (state.syncLogs.isNotEmpty()) {
                        Text("${state.syncLogs.size}", style = MaterialTheme.typography.labelMedium)
                    }
                },
                modifier = Modifier.padding(NavigationDrawerItemDefaults.ItemPadding),
            )

            NavigationDrawerItem(
                label = { Text("教学云全课巡检") },
                selected = false,
                onClick = {
                    onCloseDrawer()
                    onOpenWorksPatrol()
                },
                icon = { Icon(Icons.AutoMirrored.Rounded.FactCheck, contentDescription = null) },
                modifier = Modifier.padding(NavigationDrawerItemDefaults.ItemPadding),
            )

            NavigationDrawerItem(
                label = { Text("今日空教室查询") },
                selected = false,
                onClick = {
                    onCloseDrawer()
                    onOpenClassrooms()
                },
                icon = { Icon(Icons.Rounded.MeetingRoom, contentDescription = null) },
                modifier = Modifier.padding(NavigationDrawerItemDefaults.ItemPadding),
            )

            NavigationDrawerItem(
                label = { Text("连接模式与边缘网关") },
                selected = false,
                onClick = {
                    onCloseDrawer()
                    onOpenGatewayConfig()
                },
                icon = { Icon(Icons.Rounded.CloudQueue, contentDescription = null) },
                badge = {
                    Text(
                        if (state.settings.connectionMode == ConnectionMode.DIRECT) "直连" else "网关",
                        style = MaterialTheme.typography.labelSmall,
                        color = cs.onSurfaceVariant,
                    )
                },
                modifier = Modifier.padding(NavigationDrawerItemDefaults.ItemPadding),
            )

            NavigationDrawerItem(
                label = { Text("外观与偏好设置") },
                selected = false,
                onClick = {
                    onCloseDrawer()
                    onOpenPreferences()
                },
                icon = { Icon(Icons.Rounded.Tune, contentDescription = null) },
                modifier = Modifier.padding(NavigationDrawerItemDefaults.ItemPadding),
            )

            Spacer(Modifier.height(16.dp))
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 24.dp, vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Icon(Icons.Rounded.Lock, contentDescription = null, modifier = Modifier.size(14.dp), tint = cs.onSurfaceVariant)
                Spacer(Modifier.width(6.dp))
                Text(
                    "Android Keystore 硬件加密 · v2.0.0",
                    style = MaterialTheme.typography.labelSmall,
                    color = cs.onSurfaceVariant,
                )
            }
        }
    }
}
