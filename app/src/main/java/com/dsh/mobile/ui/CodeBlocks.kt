package com.dsh.mobile.ui

import android.content.ContentValues
import android.content.Context
import android.os.Build
import android.os.Environment
import android.provider.MediaStore
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.material.icons.outlined.ExpandLess
import androidx.compose.material.icons.outlined.OpenInFull
import androidx.compose.material.icons.outlined.UnfoldMore
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.ContentCopy
import androidx.compose.material.icons.outlined.Save
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.dsh.mobile.ui.theme.LocalDsh
import com.dsh.mobile.ui.theme.DshShape
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import android.content.Intent
import android.os.Bundle
import android.widget.Toast
import androidx.compose.material.icons.outlined.Visibility
import androidx.compose.material.icons.automirrored.outlined.OpenInNew
import androidx.core.content.FileProvider
import com.dsh.mobile.data.Wire

/**
 * 把一条消息切成"正文 / 代码块"两类片段。
 *
 * 代码块是 ```lang … ``` 围栏。**没闭合的围栏按代码处理**：回复是流式落地的，
 * 十有八九会被渲染到"围栏刚开、还没收尾"的那一帧，这时把半截代码当正文排，
 * 屏幕上就是一片乱码（真机反馈过）。
 */
sealed interface MsgSegment {
    data class Body(val text: String) : MsgSegment
    data class Code(val lang: String, val code: String) : MsgSegment
}

fun splitCodeBlocks(text: String): List<MsgSegment> {
    if (text.contains("```")) return splitFences(text)
    // 没有围栏的裸标记（SVG/HTML）：从"以标记开头的那一行"起整段算代码——电脑端
    // 经常直接把 SVG/HTML 贴在正文里，不处理的话满屏都是乱码
    val lines = text.lines()
    val start = lines.indexOfFirst { rawMarkup(it) != null }
    if (start >= 0) {
        val body = lines.take(start).joinToString("\n").trim()
        val code = lines.drop(start).joinToString("\n").trim()
        val out = mutableListOf<MsgSegment>()
        if (body.isNotBlank()) out += MsgSegment.Body(body)
        out += MsgSegment.Code(rawMarkup(lines[start]) ?: "txt", code)
        return out
    }
    return listOf(MsgSegment.Body(text))
}

/** 从某一行开始是裸标记代码的话，返回语言名（只认一行开头，避免正文里提到标签被误判）。 */
private fun rawMarkup(line: String): String? {
    val t = line.trimStart()
    return when {
        t.startsWith("<svg", true) || t.startsWith("<?xml", true) -> "svg"
        t.startsWith("<!doctype html", true) || t.startsWith("<html", true) -> "html"
        else -> null
    }
}

private fun splitFences(text: String): List<MsgSegment> {
    val out = mutableListOf<MsgSegment>()
    val buf = StringBuilder()
    var inCode = false
    var lang = ""
    text.split("\n").forEach { line ->
        val fence = line.trimStart().startsWith("```")
        when {
            fence && !inCode -> {
                if (buf.isNotBlank()) out += MsgSegment.Body(buf.toString().trimEnd())
                buf.setLength(0)
                lang = line.trim().removePrefix("```").trim().take(24)
                inCode = true
            }
            fence && inCode -> {
                out += MsgSegment.Code(lang, buf.toString().trimEnd())
                buf.setLength(0)
                lang = ""
                inCode = false
            }
            else -> {
                val raw = if (!inCode) rawMarkup(line) else null
                if (raw != null) {
                    if (buf.isNotBlank()) out += MsgSegment.Body(buf.toString().trimEnd())
                    buf.setLength(0)
                    lang = raw
                    inCode = true
                }
                buf.append(line)
                if (line.isNotEmpty() || !inCode) buf.append("\n")
            }
        }
    }
    if (buf.isNotEmpty()) {
        out += if (inCode) MsgSegment.Code(lang, buf.toString().trimEnd())
        else MsgSegment.Body(buf.toString().trimEnd())
    }
    return out.filterNot { it is MsgSegment.Body && it.text.isBlank() }
}

/** 代码的语言 → 存盘用的扩展名。 */
fun codeExtension(lang: String): String = when (lang.lowercase()) {
    "svg" -> "svg"
    "html", "htm" -> "html"
    "css" -> "css"
    "js", "javascript" -> "js"
    "ts", "typescript" -> "ts"
    "json" -> "json"
    "xml" -> "xml"
    "python", "py" -> "py"
    "kotlin", "kt" -> "kt"
    "java" -> "java"
    "sh", "bash", "shell" -> "sh"
    "yaml", "yml" -> "yaml"
    "sql" -> "sql"
    "md", "markdown" -> "md"
    else -> "txt"
}

/**
 * 把文本写进系统"下载"。Android 10+ 走 MediaStore（免权限），更低版本退回应用自己的
 * 外部目录；失败返回 null（调用方给提示）。
 */
fun saveTextToDownloads(context: Context, fileName: String, content: String): String? = runCatching {
    if (Build.VERSION.SDK_INT >= 29) {
        // 0.2.66：MIME 按扩展名给——之前一律 text/plain，MediaStore 会把 .svg 存成 .svg.txt。
        val ext = fileName.substringAfterLast('.', "").lowercase()
        val mime = when (ext) {
            "svg" -> "image/svg+xml"
            "html", "htm" -> "text/html"
            "md" -> "text/markdown"
            "json" -> "application/json"
            "xml" -> "application/xml"
            "txt" -> "text/plain"
            else -> "application/octet-stream"
        }
        val values = ContentValues().apply {
            put(MediaStore.Downloads.DISPLAY_NAME, fileName)
            put(MediaStore.Downloads.MIME_TYPE, mime)
            put(MediaStore.Downloads.IS_PENDING, 1)
        }
        val resolver = context.contentResolver
        val uri = resolver.insert(MediaStore.Downloads.EXTERNAL_CONTENT_URI, values) ?: return null
        resolver.openOutputStream(uri)?.use { it.write(content.toByteArray()) }
        values.clear()
        values.put(MediaStore.Downloads.IS_PENDING, 0)
        resolver.update(uri, values, null, null)
        "下载/$fileName"
    } else {
        val dir = context.getExternalFilesDir(Environment.DIRECTORY_DOWNLOADS) ?: context.filesDir
        val f = File(dir, fileName)
        f.writeText(content)
        f.absolutePath
    }
}.getOrNull()

/** 保存任意字节文件到「下载」（隔空传输收取电脑文件用）。返回保存位置，失败 null。 */
fun saveBytesToDownloads(context: Context, fileName: String, mime: String, bytes: ByteArray): String? = runCatching {
    val safeName = fileName.ifBlank { "dsh-${System.currentTimeMillis()}" }
    if (Build.VERSION.SDK_INT >= 29) {
        val values = ContentValues().apply {
            put(MediaStore.Downloads.DISPLAY_NAME, safeName)
            put(MediaStore.Downloads.MIME_TYPE, mime.ifBlank { "application/octet-stream" })
            put(MediaStore.Downloads.IS_PENDING, 1)
        }
        val resolver = context.contentResolver
        val uri = resolver.insert(MediaStore.Downloads.EXTERNAL_CONTENT_URI, values) ?: return null
        resolver.openOutputStream(uri)?.use { it.write(bytes) }
        values.clear()
        values.put(MediaStore.Downloads.IS_PENDING, 0)
        resolver.update(uri, values, null, null)
        "下载/$safeName"
    } else {
        val dir = context.getExternalFilesDir(Environment.DIRECTORY_DOWNLOADS) ?: context.filesDir
        val f = File(dir, safeName)
        f.writeBytes(bytes)
        f.absolutePath
    }
}.getOrNull()

/** 一眼认出「这行是错误」的启发式（"只看错误"过滤用）。 */
private val ERROR_LINE_RE = Regex("(?i)(error|fail|✗|失败|错误|exception|fatal|panic|traceback)")

/** 代码块卡片：和正文分开，自带语言标签 + 复制/保存，长行横向滚动不折行。 */
@Composable
fun CodeCard(
    lang: String,
    code: String,
    onCopy: (String) -> Unit,
    onSave: (String, String) -> Unit,
    onPreview: ((Wire.Artifact) -> Unit)? = null,
    onOpenExternal: ((String, String) -> Unit)? = null,
    onViewAll: ((String, String) -> Unit)? = null,
) {
    val palette = LocalDsh.current
    var expanded by remember(code) { mutableStateOf(false) }
    val lines = remember(code) { code.lines() }
    val lineCount = lines.size
    val visible = if (expanded) lineCount else minOf(lineCount, 8)
    // S2 §6：横向滚动只属于这一个视口；padding 属于「滚动内容」——滚到最左就是第一列字符，
    // 不再给代码区套内部纵向滚动（折叠 8 行 / 展开全文都交给消息流）。
    val hScroll = rememberScrollState()
    // 「只看错误」：≥8 行且确实含错误行时才出现。只影响显示——复制/保存始终给全文。
    val errorIdx = remember(code) { lines.indices.filter { ERROR_LINE_RE.containsMatchIn(lines[it]) } }
    val canFilter = lineCount >= 8 && errorIdx.isNotEmpty()
    var errorsOnly by remember(code) { mutableStateOf(false) }
    val shown = if (errorsOnly && errorIdx.isNotEmpty()) errorIdx.map { lines[it] } else lines.take(visible)
    Column(
        Modifier
            .fillMaxWidth()
            .clip(DshShape.card)
            .background(palette.surface)
            .border(1.dp, palette.divider, DshShape.card),
    ) {
        Row(
            Modifier
                .fillMaxWidth()
                .heightIn(min = 44.dp)
                .padding(start = 14.dp, end = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                text = (lang.ifBlank { "code" }.lowercase()) + " · " + lineCount + " 行",
                style = MaterialTheme.typography.labelSmall.copy(letterSpacing = 0.6.sp),
                color = palette.textTertiary,
            )
            Spacer(Modifier.weight(1f))
            if (canFilter) {
                Text(
                    "只看错误 · " + errorIdx.size,
                    style = MaterialTheme.typography.labelSmall,
                    color = if (errorsOnly) palette.accent else palette.textTertiary,
                    modifier = Modifier
                        .clip(DshShape.control)
                        .background(if (errorsOnly) palette.accent.copy(alpha = 0.14f) else palette.surfaceHi)
                        .clickable { errorsOnly = !errorsOnly }
                        .padding(horizontal = 10.dp, vertical = 4.dp),
                )
                Spacer(Modifier.width(4.dp))
            }
            CodeAction(Icons.Outlined.ContentCopy, "复制代码") { onCopy(code) }
            CodeAction(Icons.Outlined.Save, "保存为文件") { onSave(lang, code) }
        }
        Box(Modifier.fillMaxWidth().height(1.dp).background(palette.divider))
        Box(Modifier.fillMaxWidth().background(palette.codeBg)) {
            Box(Modifier.horizontalScroll(hScroll)) {
                Text(
                    text = highlightFor(lang, shown.joinToString("\n"), palette.dark),
                    fontFamily = FontFamily.Monospace,
                    fontSize = 13.sp,
                    lineHeight = 20.sp,
                    color = palette.codeText,
                    softWrap = false,
                    modifier = Modifier.padding(horizontal = 16.dp, vertical = 12.dp),
                )
            }
            // 横向还能滚时，右缘给一道「还有内容」的渐隐——长日志不再像被硬裁掉
            if (hScroll.canScrollForward) {
                Box(
                    Modifier
                        .align(Alignment.CenterEnd)
                        .fillMaxHeight()
                        .width(26.dp)
                        .background(
                            androidx.compose.ui.graphics.Brush.horizontalGradient(
                                listOf(androidx.compose.ui.graphics.Color.Transparent, palette.codeBg)
                            )
                        ),
                )
            }
        }
        if (lineCount > 8 && !errorsOnly) {
            // S3 §1.3：卡内展开最多 16 行；超过 16 行走「查看全部」进全屏阅读器，
            // 不在消息流里建纵向滚动窗。
            val viewAll = lineCount > 16 && onViewAll != null
            Box(Modifier.fillMaxWidth().height(1.dp).background(palette.divider))
            Row(
                Modifier
                    .fillMaxWidth()
                    .heightIn(min = 44.dp)
                    .clickable { if (viewAll) onViewAll?.invoke(lang, code) else expanded = !expanded }
                    .padding(horizontal = 14.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                Icon(
                    when {
                        viewAll -> Icons.Outlined.OpenInFull
                        expanded -> Icons.Outlined.ExpandLess
                        else -> Icons.Outlined.UnfoldMore
                    },
                    contentDescription = null,
                    tint = palette.textSecondary,
                    modifier = Modifier.size(16.dp),
                )
                Text(
                    when {
                        viewAll -> "查看全部 " + lineCount + " 行"
                        expanded -> "收起"
                        else -> "展开全部 " + lineCount + " 行"
                    },
                    style = MaterialTheme.typography.labelLarge,
                    color = palette.textSecondary,
                )
            }
        }
    }
}

@Composable
private fun CodeAction(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    label: String,
    onClick: () -> Unit,
) {
    val palette = LocalDsh.current
    // 30dp 触控区 + 16dp 线性图标：卡片顶栏是一行辅助操作，不该比正文还抢眼
    Box(
        Modifier
            .size(30.dp)
            .clip(CircleShape)
            .clickable(onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        Icon(icon, contentDescription = label, tint = palette.textTertiary, modifier = Modifier.size(16.dp))
    }
}

/** 生成一个带时间戳的文件名，避免互相覆盖。 */
/**
 * 这份代码能不能在应用内预览；不能就返回 null（那就干脆不显示预览按钮）。
 * 电脑端经常把整份 SVG/HTML 直接贴在正文或写进文件，两种开头都要认。
 */
fun codePreviewKind(lang: String, code: String): String? {
    val l = lang.trim().lowercase()
    val head = code.trimStart().take(400).lowercase()
    return when {
        l.startsWith("svg") -> "svg"
        l == "html" || l == "htm" || l == "xhtml" || l.startsWith("html") -> "html"
        head.startsWith("<!doctype html") || head.startsWith("<html") -> "html"
        head.contains("<svg") -> "svg"
        else -> null
    }
}

/**
 * 交给系统里能打开它的应用：图形给图库/浏览器，网页给浏览器，其余当文本。
 * 文件先落到 cacheDir/shared（FileProvider 已声明），不能写进别人的沙盒。
 */
fun openCodeExternally(context: Context, lang: String, code: String) {
    val mime = when (codePreviewKind(lang, code)) {
        "svg" -> "image/svg+xml"
        "html" -> "text/html"
        else -> "text/plain"
    }
    runCatching {
        val dir = File(context.cacheDir, "shared").apply { mkdirs() }
        val file = File(dir, codeFileName(lang))
        file.writeText(code)
        val uri = FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", file)
        val view = Intent(Intent.ACTION_VIEW)
            .setDataAndType(uri, mime)
            .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_ACTIVITY_NEW_TASK)
        context.startActivity(Intent.createChooser(view, "打开方式"))
    }.onFailure { error ->
        Toast.makeText(context, "没有能打开它的应用：${error.message ?: "未知原因"}", Toast.LENGTH_SHORT).show()
    }
}

fun codeFileName(lang: String): String {
    val stamp = SimpleDateFormat("yyyyMMdd-HHmmss", Locale.US).format(Date())
    return "dsh-$stamp.${codeExtension(lang)}"
}
