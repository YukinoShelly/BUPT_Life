package io.github.yukinoshelly.buptlife.core.designsystem.component

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.ChevronRight
import androidx.compose.material.icons.rounded.Sync
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import io.github.yukinoshelly.buptlife.core.designsystem.theme.BlThemeTokens
import io.github.yukinoshelly.buptlife.core.model.AccountStatus
import io.github.yukinoshelly.buptlife.core.model.AccountSummary
import io.github.yukinoshelly.buptlife.core.model.CampusAccountKind
import io.github.yukinoshelly.buptlife.core.model.GoingSite
import io.github.yukinoshelly.buptlife.core.model.NextClassState
import io.github.yukinoshelly.buptlife.core.model.formatCents
import java.time.format.DateTimeFormatter

private val HH_MM: DateTimeFormatter = DateTimeFormatter.ofPattern("HH:mm")

enum class ChipTone { NEUTRAL, INFO, SUCCESS, WARNING, ERROR }

@Composable
fun BlChip(
    label: String,
    tone: ChipTone = ChipTone.NEUTRAL,
    modifier: Modifier = Modifier,
) {
    val ext = BlThemeTokens.extendedColors
    val cs = MaterialTheme.colorScheme
    val (bg, fg) = when (tone) {
        ChipTone.NEUTRAL -> cs.surfaceContainerHigh to cs.onSurfaceVariant
        ChipTone.INFO -> cs.primaryContainer to cs.onPrimaryContainer
        ChipTone.SUCCESS -> ext.successContainer to ext.onSuccessContainer
        ChipTone.WARNING -> ext.warningContainer to ext.onWarningContainer
        ChipTone.ERROR -> cs.errorContainer to cs.onErrorContainer
    }
    Surface(
        modifier = modifier,
        shape = RoundedCornerShape(10.dp),
        color = bg,
    ) {
        Text(
            text = label,
            color = fg,
            style = MaterialTheme.typography.labelMedium,
            modifier = Modifier.padding(horizontal = 9.dp, vertical = 4.dp),
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

@Composable
fun BlCard(
    modifier: Modifier = Modifier,
    containerColor: Color = MaterialTheme.colorScheme.surfaceContainer,
    showBorder: Boolean = containerColor == MaterialTheme.colorScheme.surfaceContainer,
    onClick: (() -> Unit)? = null,
    content: @Composable ColumnScope.() -> Unit,
) {
    val shape = MaterialTheme.shapes.medium
    val cardModifier = if (onClick != null) {
        modifier.fillMaxWidth().clip(shape).clickable(onClick = onClick)
    } else {
        modifier.fillMaxWidth()
    }
    Card(
        modifier = cardModifier,
        shape = shape,
        colors = CardDefaults.cardColors(containerColor = containerColor),
        border = if (showBorder) BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant) else null,
        elevation = CardDefaults.cardElevation(defaultElevation = 0.dp),
    ) {
        Column(
            modifier = Modifier.padding(BlThemeTokens.spacing.l),
            content = content,
        )
    }
}

@Composable
fun BlSectionHeader(
    title: String,
    actionLabel: String? = null,
    onActionClick: (() -> Unit)? = null,
    modifier: Modifier = Modifier,
) {
    Row(
        modifier = modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween,
    ) {
        Text(
            text = title,
            style = MaterialTheme.typography.titleMedium,
            color = MaterialTheme.colorScheme.onSurface,
        )
        if (actionLabel != null && onActionClick != null) {
            TextButton(onClick = onActionClick) {
                Text(actionLabel)
                Icon(Icons.Rounded.ChevronRight, contentDescription = null, modifier = Modifier.size(18.dp))
            }
        }
    }
}

@Composable
fun GoingNowBanner(
    site: GoingSite,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val ext = BlThemeTokens.extendedColors
    Surface(
        modifier = modifier
            .fillMaxWidth()
            .clip(MaterialTheme.shapes.medium)
            .clickable(onClick = onClick),
        color = ext.successContainer,
        shape = MaterialTheme.shapes.medium,
        border = BorderStroke(1.dp, ext.success.copy(alpha = 0.28f)),
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Box(
                modifier = Modifier
                    .size(10.dp)
                    .clip(CircleShape)
                    .background(ext.success),
            )
            Spacer(Modifier.width(10.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = "正在上课 · ${site.courseName}",
                    style = MaterialTheme.typography.labelLarge,
                    color = ext.onSuccessContainer,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Text(
                    text = "${site.startTime.format(HH_MM)}–${site.endTime.format(HH_MM)}${if (site.teachers.isNotBlank()) " · ${site.teachers}" else ""}",
                    style = MaterialTheme.typography.labelMedium,
                    color = ext.onSuccessContainer.copy(alpha = 0.85f),
                )
            }
            Icon(
                Icons.Rounded.ChevronRight,
                contentDescription = "查看课程活动",
                tint = ext.onSuccessContainer,
            )
        }
    }
}

@Composable
fun NextClassCard(
    state: NextClassState,
    onClickCourse: (String) -> Unit,
    onImportOrSync: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val ext = BlThemeTokens.extendedColors
    Card(
        modifier = modifier.fillMaxWidth(),
        shape = MaterialTheme.shapes.large,
        colors = CardDefaults.cardColors(containerColor = ext.heroCard),
        elevation = CardDefaults.cardElevation(defaultElevation = 0.dp),
    ) {
        Column(modifier = Modifier.padding(20.dp)) {
            when (state) {
                is NextClassState.InProgress -> {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Surface(
                            shape = RoundedCornerShape(10.dp),
                            color = ext.heroAccent.copy(alpha = 0.24f),
                        ) {
                            Text(
                                text = "上课中 · 距下课 ${state.minutesRemaining} 分钟",
                                color = ext.heroAccent,
                                style = MaterialTheme.typography.labelMedium,
                                modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp),
                            )
                        }
                        Text(
                            text = "${state.meeting.startTime.format(HH_MM)}–${state.meeting.endTime.format(HH_MM)}",
                            style = MaterialTheme.typography.labelLarge,
                            color = ext.onHeroCardMuted,
                        )
                    }
                    Spacer(Modifier.height(12.dp))
                    Text(
                        text = state.course.name,
                        style = MaterialTheme.typography.headlineSmall,
                        color = ext.onHeroCard,
                        modifier = Modifier.clickable { onClickCourse(state.course.id) },
                    )
                    Spacer(Modifier.height(4.dp))
                    Text(
                        text = "${state.meeting.location} · ${state.course.teacher} · 第${state.meeting.startSection}–${state.meeting.endSection}节",
                        style = MaterialTheme.typography.bodyMedium,
                        color = ext.onHeroCardMuted,
                    )
                    Spacer(Modifier.height(14.dp))
                    LinearProgressIndicator(
                        progress = { state.progress.coerceIn(0f, 1f) },
                        modifier = Modifier.fillMaxWidth().height(6.dp).clip(CircleShape),
                        color = ext.heroAccent,
                        trackColor = ext.onHeroCard.copy(alpha = 0.16f),
                    )
                }

                is NextClassState.Upcoming -> {
                    Surface(
                        shape = RoundedCornerShape(10.dp),
                        color = ext.heroAccent.copy(alpha = 0.24f),
                    ) {
                        Text(
                            text = "下一节 · 还有 ${state.minutesUntilStart} 分钟",
                            color = ext.heroAccent,
                            style = MaterialTheme.typography.labelMedium,
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp),
                        )
                    }
                    Spacer(Modifier.height(10.dp))
                    Text(
                        text = state.course.name,
                        style = MaterialTheme.typography.headlineSmall,
                        color = ext.onHeroCard,
                        modifier = Modifier.clickable { onClickCourse(state.course.id) },
                    )
                    Spacer(Modifier.height(4.dp))
                    Text(
                        text = "${state.meeting.startTime.format(HH_MM)}–${state.meeting.endTime.format(HH_MM)} · ${state.meeting.location} · ${state.course.teacher}",
                        style = MaterialTheme.typography.bodyMedium,
                        color = ext.onHeroCardMuted,
                    )
                }

                is NextClassState.FinishedForToday -> {
                    Text(
                        text = "今天的课已全部结束",
                        style = MaterialTheme.typography.titleLarge,
                        color = ext.onHeroCard,
                    )
                    Spacer(Modifier.height(4.dp))
                    val tomorrowText = state.tomorrowFirst?.let { (c, m) ->
                        "明天第一节：${c.name}（${m.startTime.format(HH_MM)} · ${m.location}）"
                    } ?: "明天暂无排课，适合自主安排复习"
                    Text(
                        text = tomorrowText,
                        style = MaterialTheme.typography.bodyMedium,
                        color = ext.onHeroCardMuted,
                    )
                }

                NextClassState.NoTimetable -> {
                    Text(
                        text = "还没有本学期课表",
                        style = MaterialTheme.typography.titleLarge,
                        color = ext.onHeroCard,
                    )
                    Spacer(Modifier.height(6.dp))
                    TextButton(onClick = onImportOrSync) {
                        Text("登录移动教务同步或导入课表", color = ext.heroAccent)
                    }
                }
            }
        }
    }
}

@Composable
fun BudgetProgressBar(
    spentCents: Long,
    budgetCents: Long,
    onDarkHero: Boolean = false,
    modifier: Modifier = Modifier,
) {
    val ratio = if (budgetCents > 0) spentCents.toFloat() / budgetCents.toFloat() else 0f
    val ext = BlThemeTokens.extendedColors
    val cs = MaterialTheme.colorScheme
    val barColor = when {
        ratio > 1f -> cs.error
        ratio > 0.8f -> ext.heroAccent
        else -> if (onDarkHero) Color(0xFF6B9E78) else cs.secondary
    }
    val primaryText = if (onDarkHero) ext.onHeroCard else cs.onSurface
    val subText = if (onDarkHero) ext.onHeroCardMuted else cs.onSurfaceVariant
    val trackColor = if (onDarkHero) ext.onHeroCard.copy(alpha = 0.16f) else cs.surfaceContainerHighest

    Column(modifier = modifier.fillMaxWidth()) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.Bottom,
        ) {
            Text(
                text = formatCents(spentCents),
                style = if (onDarkHero) MaterialTheme.typography.displaySmall else MaterialTheme.typography.titleMedium,
                color = primaryText,
            )
            Text(
                text = "预算 ${formatCents(budgetCents)} (${(ratio * 100).toInt()}%)",
                style = MaterialTheme.typography.bodyMedium,
                color = if (ratio > 1f) cs.error else subText,
            )
        }
        Spacer(Modifier.height(10.dp))
        LinearProgressIndicator(
            progress = { ratio.coerceIn(0f, 1f) },
            modifier = Modifier.fillMaxWidth().height(8.dp).clip(CircleShape),
            color = barColor,
            trackColor = trackColor,
        )
    }
}

@Composable
fun RingProgress(
    progress: Float,
    centerTitle: String,
    centerSubtitle: String,
    size: Dp = 84.dp,
    modifier: Modifier = Modifier,
) {
    val ringColor = MaterialTheme.colorScheme.secondary
    val track = MaterialTheme.colorScheme.surfaceContainerHighest
    Box(modifier = modifier.size(size), contentAlignment = Alignment.Center) {
        Canvas(modifier = Modifier.size(size)) {
            val stroke = Stroke(width = 9.dp.toPx(), cap = StrokeCap.Round)
            drawArc(color = track, startAngle = -90f, sweepAngle = 360f, useCenter = false, style = stroke)
            drawArc(
                color = ringColor,
                startAngle = -90f,
                sweepAngle = 360f * progress.coerceIn(0f, 1f),
                useCenter = false,
                style = stroke,
            )
        }
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            Text(text = centerTitle, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
            Text(text = centerSubtitle, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}

@Composable
fun AccountStatusCard(
    account: AccountSummary,
    onLoginClick: () -> Unit,
    onSyncClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val title = if (account.kind == CampusAccountKind.JWGL) "移动教务（JWGL）" else "教学云平台（UCloud）"
    val (chipLabel, tone) = when (account.status) {
        AccountStatus.CONNECTED -> "已连接" to ChipTone.SUCCESS
        AccountStatus.EXPIRED -> "已过期" to ChipTone.WARNING
        AccountStatus.LOGGED_OUT -> "未登录" to ChipTone.NEUTRAL
    }
    BlCard(modifier = modifier) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(text = title, style = MaterialTheme.typography.titleMedium)
            BlChip(label = chipLabel, tone = tone)
        }
        Spacer(Modifier.height(6.dp))
        Text(
            text = "${account.realName}（${account.studentIdMasked}）· ${account.roleSummary}",
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Spacer(Modifier.height(4.dp))
        Text(
            text = "最近同步：${account.lastSyncLabel}",
            style = MaterialTheme.typography.labelMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        account.quotaLabel?.let {
            Spacer(Modifier.height(2.dp))
            Text(
                text = it,
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.primary,
            )
        }
        Spacer(Modifier.height(10.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            TextButton(onClick = onSyncClick) {
                Icon(Icons.Rounded.Sync, contentDescription = null, modifier = Modifier.size(18.dp))
                Spacer(Modifier.width(4.dp))
                Text("立即同步 / 测试")
            }
            TextButton(onClick = onLoginClick) {
                Text(if (account.status == AccountStatus.CONNECTED) "管理 / 重新登录" else "立即登录")
            }
        }
    }
}
