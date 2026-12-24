package com.dsh.mobile.ui

import android.Manifest
import android.content.pm.PackageManager
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.QrCodeScanner
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CheckboxDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import com.dsh.mobile.data.AppState
import com.dsh.mobile.data.BridgeRepository
import com.dsh.mobile.data.PairingDraft
import com.dsh.mobile.data.Wire
import com.dsh.mobile.R
import com.dsh.mobile.ui.theme.LocalDsh
import com.dsh.mobile.ui.theme.DshShape

/** Where a fresh install points before anyone types anything. */
/**
 * 默认**不**指向任何人的服务器。以前这里写死了作者的公网地址，别人装了这个
 * App 就会一直去连作者的电脑——这正是"扫码连不上"的一半原因。现在默认空着，
 * 扫码（配对二维码里带着电脑地址）或手动填自己的电脑地址都可以。
 */
private const val DEFAULT_BASE = ""

/**
 * Pairing: the ChatGPT form language — quiet title, a full-width pill for the
 * primary action, and the scanner as the one path everyone walks.
 *
 * 扫码是唯一显性路径：二维码自带电脑地址与配对码，扫完即连；手填地址+配对码
 * 收进「手动配对」折叠区（默认收起）——普通用户不需要看到「服务器地址」这几个字
 * （用户反馈红线："扫完码必须能直接连上电脑直接使用，不要有多余的动作"）。
 */
@Composable
fun PairingScreen(
    state: AppState,
    repo: BridgeRepository,
    manualRequested: Boolean = false,
    onManualChanged: (Boolean) -> Unit = {},
) {
    val palette = LocalDsh.current
    val context = LocalContext.current
    var base by rememberSaveable { mutableStateOf(state.base.ifBlank { DEFAULT_BASE }) }
    var code by rememberSaveable { mutableStateOf("") }
    var deviceName by rememberSaveable { mutableStateOf(defaultDeviceName()) }
    // config lets the phone edit models and write API keys; on by default
    var withConfig by rememberSaveable { mutableStateOf(true) }
    var showUpdate by remember { mutableStateOf(false) }
    // 手动配对折叠开关：默认收起，让扫码站在 C 位。
    var showManual by rememberSaveable { mutableStateOf(manualRequested) }
    // The toast fades after a few seconds. A pairing error must remain readable
    // until the next attempt, with a diagnostic entry alongside it.
    var pairingError by rememberSaveable { mutableStateOf("") }
    LaunchedEffect(manualRequested) { if (manualRequested) showManual = true }
    LaunchedEffect(Unit) {
        if (manualRequested) repo.pairingDraft?.let { draft ->
            if (base.isBlank()) base = draft.base
            deviceName = draft.deviceName.ifBlank { defaultDeviceName() }
            withConfig = draft.withConfig
        }
    }
    LaunchedEffect(state.pairing) {
        if (state.pairing) pairingError = ""
    }
    LaunchedEffect(state.toast?.seq) {
        state.toast?.message?.takeIf { it.startsWith("配对失败") }?.let { error ->
            pairingError = error
            // A failed scan should reveal the form that holds its address/code.
            showManual = true
            onManualChanged(true)
        }
    }

    // The scanner is its own screen (ScanScreen) and pairs on this form's
    // behalf, so it needs to know what the form currently holds.
    fun handOverDraft() {
        repo.pairingDraft = PairingDraft(base, deviceName, withConfig)
    }

    val permissionLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { granted ->
        if (granted) {
            handOverDraft()
            repo.openScan()
        } else {
            repo.toast("需要相机权限才能扫码")
        }
    }

    fun launchScan() {
        val granted = ContextCompat.checkSelfPermission(context, Manifest.permission.CAMERA) ==
            PackageManager.PERMISSION_GRANTED
        if (granted) {
            handOverDraft()
            repo.openScan()
        } else {
            permissionLauncher.launch(Manifest.permission.CAMERA)
        }
    }

    // A scan that could not pair lands the user back here; fill in what it read
    // so the retry is one tap instead of typing a code they cannot see.
    LaunchedEffect(Unit) {
        repo.scanned?.let { payload ->
            repo.scanned = null
            val scannedBase = payload.base
            if (scannedBase != null && scannedBase.isNotBlank()) base = scannedBase
            code = Wire.formatCode(payload.code)
            repo.pairingDraft?.let { draft ->
                deviceName = draft.deviceName.ifBlank { defaultDeviceName() }
                withConfig = draft.withConfig
            }
            showManual = true
            onManualChanged(true)
        }
    }

    Column(
        Modifier
            .fillMaxSize()
            .statusBarsPadding()
            .navigationBarsPadding()
            .imePadding()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 24.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        Spacer(Modifier.height(10.dp))
        // 未配对也要能摸到更新与设置：用户反馈过"停在配对页就再也进不去设置、
        // 收不到更新"。版本号本身就是更新入口，齿轮直通设置。
        Row(
            Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                text = when {
                    state.updateChecking -> "检查更新中…"
                    state.update != null -> "有新版本 v${state.update?.version}"
                    else -> "v${state.version}"
                },
                style = MaterialTheme.typography.labelMedium,
                color = if (state.update != null) palette.accent else palette.textTertiary,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier
                    .weight(1f, fill = false)
                    .clip(DshShape.card)
                    .clickable(enabled = !state.updateChecking, role = Role.Button) {
                        if (state.update != null) showUpdate = true else repo.checkUpdate(manual = true)
                    }
                    .padding(horizontal = 10.dp, vertical = 6.dp),
            )
            Spacer(Modifier.weight(1f))
            CircleButton(Icons.Outlined.Settings, "设置", size = 48.dp) { repo.openSettings() }
        }
        Spacer(Modifier.height(18.dp))
        WhaleMascot(
            resId = R.drawable.whale_wave,
            size = 88.dp,
            contentDescription = null,
            modifier = Modifier.align(Alignment.CenterHorizontally),
        )
        Spacer(Modifier.height(4.dp))
        Text(
            "DeepSeek Harness",
            fontSize = 24.sp,
            fontWeight = FontWeight.SemiBold,
            color = palette.textPrimary,
        )
        Text(
            "任务在电脑上执行。连接后，你可以在手机上发任务、看进度、查看生成的文件。",
            style = MaterialTheme.typography.bodyLarge,
            color = palette.textSecondary,
        )
        state.update?.let { info ->
            UpdateBanner(info = info, onOpen = { showUpdate = true }, onDismiss = { repo.dismissUpdate() })
        }
        Spacer(Modifier.height(12.dp))

        // 旧的绑定失效时（被电脑端解除、或电脑端数据被重置），扫码即恢复——
        // 不再把用户带进"填服务器地址"的老路。
        if (state.base.isNotBlank() && state.token == null) {
            Text(
                "上次的连接已失效——扫一下电脑上的二维码即可恢复连接",
                style = MaterialTheme.typography.bodySmall,
                color = palette.textSecondary,
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(DshShape.card)
                    .background(palette.surface)
                    .padding(horizontal = 16.dp, vertical = 12.dp),
            )
        }

        // 主路径：扫码。二维码里自带电脑地址与配对码，扫完自动连上。
        Box(
            Modifier
                .fillMaxWidth()
                .heightIn(min = 54.dp)
                .clip(DshShape.card)
                .background(if (state.pairing) palette.surfaceHi else palette.primaryBtn)
                .clickable(enabled = !state.pairing, role = Role.Button) { launchScan() }
                .padding(vertical = 10.dp, horizontal = 12.dp),
            contentAlignment = Alignment.Center,
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(
                    Icons.Outlined.QrCodeScanner,
                    contentDescription = null,
                    tint = if (state.pairing) palette.textSecondary else palette.onPrimaryBtn,
                    modifier = Modifier.size(20.dp),
                )
                Spacer(Modifier.width(8.dp))
                Text(
                    if (state.pairing) "正在配对…" else "扫码配对",
                    style = MaterialTheme.typography.bodyLarge,
                    color = if (state.pairing) palette.textSecondary else palette.onPrimaryBtn,
                )
            }
        }

        // 手动配对：折叠，给"二维码扫不了"的少数场景留的口子。
        Text(
            if (showManual) "收起手动配对 ▴" else "手动配对（填地址和配对码）▾",
            style = MaterialTheme.typography.labelMedium,
            color = palette.textTertiary,
            modifier = Modifier
                .clip(DshShape.control)
                .heightIn(min = 48.dp)
                .clickable(enabled = !state.pairing, role = Role.Button) {
                    showManual = !showManual
                    onManualChanged(showManual)
                }
                .padding(horizontal = 6.dp, vertical = 12.dp),
        )

        if (pairingError.isNotBlank() && !state.pairing) {
            Column(
                Modifier.fillMaxWidth().clip(DshShape.card)
                    .background(palette.errorBg).padding(12.dp),
                verticalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                SelectionContainer {
                    Text(pairingError, style = MaterialTheme.typography.bodyMedium, color = palette.danger)
                }
                Text(
                    "查看诊断日志",
                    color = palette.accent,
                    modifier = Modifier.heightIn(min = 48.dp)
                        .clickable(role = Role.Button) { repo.openLogs() }
                        .padding(vertical = 12.dp),
                )
            }
        }

        if (showManual) {
            Column(verticalArrangement = Arrangement.spacedBy(14.dp)) {
            DshField(
                label = "服务器地址",
                value = base,
                onValueChange = { base = it },
                placeholder = "粘贴电脑端显示的地址",
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Uri),
            )
            DshField(
                label = "配对码",
                value = code,
                onValueChange = { code = Wire.formatCode(it) },
                placeholder = "XXXX-XXXX",
                keyboardOptions = KeyboardOptions(
                    capitalization = KeyboardCapitalization.Characters,
                    keyboardType = KeyboardType.Ascii,
                ),
            )
            DshField(
                label = "设备名称",
                value = deviceName,
                onValueChange = { deviceName = it },
            )
            Row(
                Modifier
                    .fillMaxWidth()
                    .clip(DshShape.card)
                    .clickable { withConfig = !withConfig }
                    .padding(vertical = 4.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                Checkbox(
                    checked = withConfig,
                    onCheckedChange = { withConfig = it },
                    colors = CheckboxDefaults.colors(
                        checkedColor = palette.primaryBtn,
                        checkmarkColor = palette.onPrimaryBtn,
                        uncheckedColor = palette.textSecondary,
                    ),
                )
                Column(Modifier.weight(1f)) {
                    Text("允许在这台手机上改模型配置", style = MaterialTheme.typography.bodyMedium, color = palette.textPrimary)
                    Text(
                        "开启后可以在手机上申请添加/删除提供商与模型、写入 API Key 的权限；关闭则只申请查看会话和发消息。",
                        style = MaterialTheme.typography.labelSmall,
                        color = palette.textSecondary,
                    )
                }
            }
            Box(
                Modifier
                    .fillMaxWidth()
                    .heightIn(min = 54.dp)
                    .clip(DshShape.card)
                    .border(1.dp, palette.surfaceHi, DshShape.card)
                    .clickable(enabled = !state.pairing, role = Role.Button) { repo.pair(base, code, deviceName, withConfig) }
                    .padding(horizontal = 12.dp, vertical = 10.dp),
                contentAlignment = Alignment.Center,
            ) {
                Text(
                    "用配对码配对",
                    style = MaterialTheme.typography.bodyLarge,
                    color = palette.textPrimary,
                )
            }
            }
        }

        if (state.repairing && state.token != null) {
            Row(
                Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                Text(
                    "当前绑定仍然有效。",
                    style = MaterialTheme.typography.labelSmall,
                    color = palette.textSecondary,
                    modifier = Modifier.weight(1f),
                )
                Pill("取消重新配对", onClick = { repo.cancelRepair() })
            }
        }
        // （旧的「用配对码配对/扫码配对」按钮已重排：扫码升为顶部主按钮，
        //  「用配对码配对」移入手动配对折叠区。）

        if (state.pairing) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                CircularProgressIndicator(modifier = Modifier.size(16.dp), strokeWidth = 2.dp, color = palette.accent)
                Text("正在配对…", style = MaterialTheme.typography.bodySmall, color = palette.textSecondary)
            }
        }

        Column(verticalArrangement = Arrangement.spacedBy(3.dp)) {
            Text(
                "第一次使用（两步）",
                style = MaterialTheme.typography.labelMedium,
                color = palette.textSecondary,
            )
            Text(
                "1）电脑上打开 DeepSeek Harness，点左下角「设置 → 手机配对」显示二维码；",
                style = MaterialTheme.typography.labelSmall,
                color = palette.textSecondary,
            )
            Text(
                "2）点上面的「扫码配对」，对准二维码扫一下，即可连上。",
                style = MaterialTheme.typography.labelSmall,
                color = palette.textSecondary,
            )
            Text(
                "网络范围：同一 Wi-Fi 下直连；不在同一网络时需要在电脑端开启远程中继。" +
                    "配对后默认获得「查看会话 + 发消息」权限；模型配置等更敏感的操作需要电脑端重新授权。",
                style = MaterialTheme.typography.labelSmall,
                color = palette.textSecondary,
            )
        }
        // 配对失败/连不上时最需要日志：入口放这里，不用等配对成功
        Text(
            "连接遇到问题？查看错误日志",
            style = MaterialTheme.typography.labelMedium,
            color = palette.textTertiary,
            modifier = Modifier
                .clip(DshShape.control)
                .clickable { repo.openLogs() }
                .padding(horizontal = 6.dp, vertical = 6.dp),
        )
        Spacer(Modifier.height(28.dp))
    }

    if (showUpdate && state.update != null) {
        UpdateSheet(state = state, repo = repo, onDismiss = { showUpdate = false })
    }
}

/** A filled field with a small label above it, ChatGPT's form row. */
@Composable
private fun DshField(
    label: String,
    value: String,
    onValueChange: (String) -> Unit,
    placeholder: String? = null,
    keyboardOptions: KeyboardOptions = KeyboardOptions.Default,
) {
    val palette = LocalDsh.current
    var focused by remember { mutableStateOf(false) }
    Column(verticalArrangement = Arrangement.spacedBy(7.dp)) {
        Text(label, style = MaterialTheme.typography.bodySmall, color = palette.textSecondary)
        BasicTextField(
            value = value,
            onValueChange = onValueChange,
            modifier = Modifier
                .fillMaxWidth()
                .onFocusChanged { focused = it.isFocused }
                .clip(DshShape.control)
                .background(palette.surface)
                .border(1.dp, if (focused) palette.focusRing else palette.outline, DshShape.control)
                .padding(horizontal = 16.dp, vertical = 15.dp),
            singleLine = true,
            textStyle = MaterialTheme.typography.bodyLarge.copy(color = palette.textPrimary),
            cursorBrush = SolidColor(palette.accent),
            keyboardOptions = keyboardOptions,
            decorationBox = { innerTextField ->
                Box(contentAlignment = Alignment.CenterStart) {
                    if (value.isEmpty() && placeholder != null) {
                        Text(
                            placeholder,
                            style = MaterialTheme.typography.bodyLarge,
                            color = palette.textTertiary,
                        )
                    }
                    innerTextField()
                }
            },
        )
    }
}

fun defaultDeviceName(): String {
    val model = Build.MODEL.orEmpty()
    return if (model.isBlank() || model == Build.UNKNOWN) "Android 手机" else model
}
