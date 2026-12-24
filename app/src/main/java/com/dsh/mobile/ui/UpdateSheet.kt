package com.dsh.mobile.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.ArrowUpward
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.style.TextAlign
import com.dsh.mobile.ui.theme.DshShape
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.dsh.mobile.data.AppState
import com.dsh.mobile.data.BridgeRepository
import com.dsh.mobile.data.UpdateInfo
import com.dsh.mobile.ui.theme.LocalDsh

/**
 * The banner that announces a newer build. It must be *impossible to miss* —
 * 用户反馈过"找不到更新入口"，所以它不是一行小字，而是一张带强调色描边、
 * 有明确「立即更新」按钮的卡片（会话列表和配对页各挂一张）。
 */
@Composable
fun UpdateBanner(info: UpdateInfo, onOpen: () -> Unit, onDismiss: () -> Unit) {
    val palette = LocalDsh.current
    Column(
        Modifier
            .fillMaxWidth()
            .padding(start = 16.dp, end = 16.dp, top = 6.dp, bottom = 2.dp)
            .clip(RoundedCornerShape(16.dp))
            .background(palette.accent.copy(alpha = 0.12f))
            .border(1.dp, palette.accent.copy(alpha = 0.55f), RoundedCornerShape(16.dp))
            .clickable(onClick = onOpen)
            .padding(horizontal = 14.dp, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            Icon(
                Icons.Outlined.ArrowUpward,
                contentDescription = null,
                tint = palette.accent,
                modifier = Modifier.size(22.dp),
            )
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(1.dp)) {
                Text(
                    "发现新版本 v${info.version}",
                    style = MaterialTheme.typography.bodyLarge,
                    color = palette.textPrimary,
                )
                Text(
                    if (info.notes.isNotBlank()) info.notes.lineSequence().first().take(48) else "点此查看更新内容",
                    style = MaterialTheme.typography.labelSmall,
                    color = palette.textSecondary,
                    maxLines = 1,
                )
            }
        }
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            Box(
                Modifier
                    .weight(1f)
                    .height(40.dp)
                    .clip(RoundedCornerShape(999.dp))
                    .background(palette.primaryBtn)
                    .clickable(onClick = onOpen),
                contentAlignment = Alignment.Center,
            ) {
                Text("立即更新", style = MaterialTheme.typography.bodyMedium, color = palette.onPrimaryBtn)
            }
            Text(
                "稍后",
                style = MaterialTheme.typography.bodyMedium,
                color = palette.textSecondary,
                modifier = Modifier
                    .clip(RoundedCornerShape(999.dp))
                    .clickable(onClick = onDismiss)
                    .padding(horizontal = 14.dp, vertical = 8.dp),
            )
        }
    }
}

/** Release notes + install, in the same sheet register as everything else. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun UpdateSheet(state: AppState, repo: BridgeRepository, onDismiss: () -> Unit) {
    val palette = LocalDsh.current
    val info = state.update ?: return
    ModalBottomSheet(
        onDismissRequest = onDismiss,
        containerColor = palette.surface,
        dragHandle = { SheetHandle() },
    ) {
        Column(
            Modifier
                .fillMaxWidth()
                .padding(horizontal = 20.dp)
                .verticalScroll(rememberScrollState()),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Text("更新到 ${info.version}", style = MaterialTheme.typography.titleMedium, color = palette.textPrimary)
            Text(
                buildString {
                    append("当前版本 ").append(state.version)
                    if (info.size > 0) append(" · 安装包 ").append("%.1f MB".format(info.size / 1048576.0))
                    if (info.source.isNotBlank()) append(" · 来源 ").append(if (info.source == "github") "GitHub" else runCatching { java.net.URI(info.apkUrl).host }.getOrNull().orEmpty().ifBlank { "中继镜像" })
                },
                style = MaterialTheme.typography.labelSmall,
                color = palette.textTertiary,
            )
            if (info.notes.isNotBlank()) {
                Box(
                    Modifier
                        .fillMaxWidth()
                        .heightIn(max = 260.dp)
                        .clip(RoundedCornerShape(14.dp))
                        .background(palette.surfaceHi)
                        .padding(14.dp)
                        .verticalScroll(rememberScrollState()),
                ) {
                    Text(
                        info.notes.trim(),
                        style = MaterialTheme.typography.bodySmall,
                        color = palette.textSecondary,
                    )
                }
            }
            Text(
                "覆盖安装：签名一致，配对和设置都会保留。装好后回到这里就是新版本。",
                style = MaterialTheme.typography.labelSmall,
                color = palette.textTertiary,
            )

            if (state.updateProgress >= 0) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    LinearProgressIndicator(
                        progress = { state.updateProgress / 100f },
                        color = palette.accent,
                        trackColor = palette.surfaceHi,
                        modifier = Modifier.weight(1f).height(4.dp).clip(RoundedCornerShape(999.dp)),
                    )
                    Text("${state.updateProgress}%", style = MaterialTheme.typography.labelSmall, color = palette.textSecondary)
                }
            }

            if (state.updateReady) {
                Text("安装包已下载并通过校验，可直接安装。", style = MaterialTheme.typography.labelSmall, color = palette.accent)
            }
            UpdateActions(
                ready = state.updateReady,
                busy = state.updateBusy,
                progress = state.updateProgress,
                onPrimary = repo::downloadUpdate,
                onBrowser = repo::openUpdatePage,
                onLater = { repo.dismissUpdate(); onDismiss() },
            )
            Spacer(Modifier.height(10.dp))
        }
    }
}

/** Full-width primary action and balanced secondary actions; no clipping on narrow screens. */
@Composable
internal fun UpdateActions(
    ready: Boolean,
    busy: Boolean,
    progress: Int,
    onPrimary: () -> Unit,
    onBrowser: () -> Unit,
    onLater: () -> Unit,
) {
    Column(Modifier.fillMaxWidth().padding(vertical = 6.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        UpdateAction(
            text = when {
                progress >= 0 -> "下载中"
                busy -> "正在校验"
                ready -> "安装"
                else -> "下载并安装"
            },
            primary = true,
            enabled = !busy,
            modifier = Modifier.fillMaxWidth().testTag("update-primary"),
            onClick = onPrimary,
        )
        Row(Modifier.fillMaxWidth().height(IntrinsicSize.Min), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            UpdateAction("用浏览器打开", false, !busy, Modifier.weight(1f).fillMaxHeight().testTag("update-browser"), onBrowser)
            UpdateAction("稍后", false, !busy, Modifier.weight(1f).fillMaxHeight().testTag("update-later"), onLater)
        }
    }
}

@Composable
private fun UpdateAction(text: String, primary: Boolean, enabled: Boolean, modifier: Modifier, onClick: () -> Unit) {
    val palette = LocalDsh.current
    Box(
        modifier.heightIn(min = 48.dp)
            .clip(DshShape.control)
            .background(if (primary && enabled) palette.primaryBtn else if (primary) palette.surfaceHi else palette.surface)
            .border(1.dp, if (primary && enabled) androidx.compose.ui.graphics.Color.Transparent else palette.divider, DshShape.control)
            .clickable(enabled = enabled, role = Role.Button, onClick = onClick)
            .padding(horizontal = 8.dp, vertical = 12.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text(text, style = MaterialTheme.typography.bodySmall,
            color = if (!enabled) palette.textTertiary else if (primary) palette.onPrimaryBtn else palette.textPrimary,
            textAlign = TextAlign.Center)
    }
}

/** A one-line "checking…" state so the settings row can show progress. */
@Composable
fun UpdateChecking() {
    CircularProgressIndicator(
        color = LocalDsh.current.accent,
        strokeWidth = 2.dp,
        modifier = Modifier.size(16.dp),
    )
}
