package com.dsh.mobile.ui

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.InlineTextContent
import androidx.compose.foundation.text.appendInlineContent
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.ExperimentalTextApi
import androidx.compose.ui.text.Placeholder
import androidx.compose.ui.text.PlaceholderVerticalAlign
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.text.LinkAnnotation
import androidx.compose.ui.text.LinkInteractionListener
import androidx.compose.ui.text.TextLinkStyles
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.dsh.mobile.ui.theme.LocalDsh
import com.dsh.mobile.ui.theme.DshShape

/** 0.4.6：消息里链接的点击去向（ChatScreen 注入：http(s) 外开、电脑文件路径走预览）。 */
val LocalDshLinkHandler = compositionLocalOf<((String) -> Unit)?> { null }

/**
 * 电脑端回的是 Markdown（标题、列表、表格、行内代码…）。手机上原先直接当纯文本画，
 * 于是表格就变成一堆 `|` `-` `*` `#`。这里把常用的块级元素解析成结构，再画成真正的
 * 排版：表格画成表格，标题画成标题。
 *
 * 解析（[Markdown]）和绘制（[MarkdownText]）是分开的 —— 前者是纯函数，能直接写单测。
 */

sealed interface MdBlock {
    data class Heading(val level: Int, val text: String) : MdBlock
    data class Para(val text: String, val indent: Int = 0) : MdBlock
    data class Bullets(val items: List<String>, val indent: Int = 0) : MdBlock
    data class Numbers(
        val items: List<String>,
        val start: Int = 1,
        val indent: Int = 0,
        val delimiter: String = ".",
    ) : MdBlock
    data class Quote(val text: String) : MdBlock
    data class Table(val header: List<String>, val rows: List<List<String>>) : MdBlock
    /** 独立成行的数学公式（`\[ … \]` / `$$ … $$`），交给 KaTeX 画。 */
    data class Formula(val latex: String) : MdBlock
    object Rule : MdBlock
}

/** 行内片段：加粗 / 斜体 / 行内代码 / 删除线 / 链接 / 数学公式。 */
data class MdSpan(
    val text: String,
    val bold: Boolean = false,
    val italic: Boolean = false,
    val code: Boolean = false,
    val strike: Boolean = false,
    val link: String? = null,
    /** true = 这段文本是 LaTeX 公式，要渲染成公式而不是源码。 */
    val math: Boolean = false,
    /** 公式的展示模式（`\[ … \]` / `$$ … $$` 是块级语义）。 */
    val display: Boolean = false,
)

object Markdown {

    private val bulletRe = Regex("^([-*+])\\s+(.*)$")
    private val numberRe = Regex("^(\\d{1,3})([.)])\\s+(.*)$")
    private val linkRe = Regex("^\\[([^\\]]*)\\]\\(([^)\\s]+)\\)")

    fun parse(text: String): List<MdBlock> {
        val out = ArrayList<MdBlock>()
        val lines = text.replace("\r\n", "\n").replace('\r', '\n').split('\n')
        // Counters belong to list levels, not contiguous rendering blocks. A nested
        // list or an indented paragraph splits blocks without ending the parent.
        data class ListLevel(val indent: Int, val delimiter: String, var next: Int, var contentIndent: Int)
        val levels = mutableListOf<ListLevel>()
        fun indentation(raw: String): Int {
            var columns = 0
            for (c in raw) {
                when (c) {
                    ' ' -> columns++
                    '\t' -> columns += 4 - columns % 4
                    else -> return columns
                }
            }
            return columns
        }
        fun contentIndent(raw: String, markerLength: Int): Int {
            val markerEnd = indentation(raw) + markerLength
            var column = markerEnd
            for (c in raw.trimStart(' ', '\t').drop(markerLength)) {
                when (c) {
                    ' ' -> column++
                    '\t' -> column += 4 - column % 4
                    else -> break
                }
            }
            // CommonMark uses one column of padding when the gap exceeds four.
            return markerEnd + (column - markerEnd).let { if (it in 1..4) it else 1 }
        }
        fun level(indent: Int, delimiter: String, start: Int, contentIndent: Int): ListLevel {
            // A marker remains in a parent item only at or beyond its content column.
            while (levels.size > 1 && indent < levels[levels.lastIndex - 1].contentIndent) {
                levels.removeAt(levels.lastIndex)
            }
            val previous = levels.lastOrNull()
            if (previous == null || indent >= previous.contentIndent) {
                val visualIndent = if (previous == null) indent else maxOf(indent, previous.indent + 1)
                levels += ListLevel(visualIndent, delimiter, start, contentIndent)
            } else if (previous.delimiter != delimiter) {
                levels[levels.lastIndex] = ListLevel(previous.indent, delimiter, start, contentIndent)
            }
            return levels.last()
        }
        fun isSibling(indent: Int, current: ListLevel): Boolean =
            indent < current.contentIndent &&
                (levels.size == 1 || indent >= levels[levels.lastIndex - 1].contentIndent)
        var i = 0
        while (i < lines.size) {
            val line = lines[i].trim()
            val indent = indentation(lines[i])
            if (line.isNotEmpty() && !bulletRe.matches(line) && !numberRe.matches(line)) {
                while (levels.isNotEmpty() && indent <= levels.last().indent) levels.removeAt(levels.lastIndex)
            }
            when {
                line.isEmpty() -> i++

                isRule(line) -> {
                    out += MdBlock.Rule
                    i++
                }

                headingLevel(line) > 0 -> {
                    out += MdBlock.Heading(headingLevel(line), line.dropWhile { it == '#' }.trim())
                    i++
                }

                line.startsWith("\\[") || line.startsWith("$$") -> {
                    val (latex, next) = collectFormula(lines, i)
                    if (latex != null) {
                        out += MdBlock.Formula(latex)
                        i = next
                    } else {
                        // 找不到闭合的 `\]` / `$$`：不能把后面整段都吞了，按普通文本处理
                        out += MdBlock.Para(line)
                        i++
                    }
                }

                isTableStart(lines, i) -> {
                    val header = cells(lines[i])
                    i += 2 // header + delimiter
                    val rows = ArrayList<List<String>>()
                    while (i < lines.size && lines[i].isNotBlank() && hasTablePipe(lines[i])) {
                        val next = lines[i].trim()
                        if (headingLevel(next) > 0 || next.startsWith(">") ||
                            bulletRe.matches(next) || numberRe.matches(next) ||
                            next.startsWith("\\[") || next.startsWith("$$") ||
                            next.startsWith("```") || next.startsWith("~~~") || isTableStart(lines, i)
                        ) break
                        rows += cells(lines[i])
                        i++
                    }
                    // 分隔行后面没有数据行时，仍画表头（比丢掉强）
                    out += MdBlock.Table(header, rows)
                }

                line.startsWith(">") -> {
                    val buf = ArrayList<String>()
                    while (i < lines.size && lines[i].trim().startsWith(">")) {
                        buf += lines[i].trim().removePrefix(">").trim()
                        i++
                    }
                    out += MdBlock.Quote(buf.joinToString("\n"))
                }

                bulletRe.matches(line) -> {
                    val current = level(indent, "bullet", 0, contentIndent(lines[i], 1))
                    val items = ArrayList<String>()
                    while (i < lines.size) {
                        val match = bulletRe.matchEntire(lines[i].trim()) ?: break
                        if (!isSibling(indentation(lines[i]), current)) break
                        items += match.groupValues[2]
                        current.contentIndent = contentIndent(lines[i], 1)
                        i++
                    }
                    out += MdBlock.Bullets(items, current.indent)
                }

                numberRe.matches(line) -> {
                    val first = numberRe.matchEntire(line)!!
                    val delimiter = first.groupValues[2]
                    val markerLength = first.groupValues[1].length + delimiter.length
                    val current = level(indent, delimiter, first.groupValues[1].toInt(), contentIndent(lines[i], markerLength))
                    val start = current.next
                    val items = ArrayList<String>()
                    while (i < lines.size) {
                        val match = numberRe.matchEntire(lines[i].trim()) ?: break
                        if (match.groupValues[2] != delimiter || !isSibling(indentation(lines[i]), current)) break
                        items += match.groupValues[3]
                        current.next++
                        current.contentIndent = contentIndent(lines[i], match.groupValues[1].length + delimiter.length)
                        i++
                    }
                    out += MdBlock.Numbers(items, start, current.indent, delimiter)
                }

                else -> {
                    val paragraphIndent = if (levels.isEmpty()) 0 else indent
                    val buf = ArrayList<String>()
                    while (i < lines.size) {
                        val l = lines[i].trim()
                        val exitsList = buf.isNotEmpty() && levels.isNotEmpty() &&
                            indentation(lines[i]) <= levels.last().indent
                        val stops = exitsList || l.isEmpty() || isRule(l) || headingLevel(l) > 0 ||
                            l.startsWith("\\[") || l.startsWith("$$") ||
                            isTableStart(lines, i) ||
                            l.startsWith(">") || bulletRe.matches(l) || numberRe.matches(l)
                        if (stops) break
                        buf += l
                        i++
                    }
                    if (buf.isNotEmpty()) out += MdBlock.Para(buf.joinToString("\n"), paragraphIndent)
                }
            }
        }
        return out
    }

    /**
     * 从 [start] 行开始收一段块级公式。
     * 支持两种写法：`\[ … \]` 和 `$$ … $$`；开闭既可能同行、也可能各占一行。
     * 找不到闭合返回 (null, start)，调用方按普通文本处理 —— 绝不吞掉后文。
     */
    private fun collectFormula(lines: List<String>, start: Int): Pair<String?, Int> {
        val first = lines[start].trim()
        val (open, close) = if (first.startsWith("\\[")) "\\[" to "\\]" else "$$" to "$$"
        val afterOpen = first.removePrefix(open)
        if (afterOpen.contains(close)) {
            val latex = afterOpen.substringBefore(close).trim()
            return if (latex.isEmpty()) null to start else latex to start + 1
        }
        val buf = ArrayList<String>()
        if (afterOpen.isNotBlank()) buf += afterOpen
        var j = start + 1
        while (j < lines.size) {
            val l = lines[j].trim()
            if (l.contains(close)) {
                val before = l.substringBefore(close).trim()
                if (before.isNotEmpty()) buf += before
                val latex = buf.joinToString("\n").trim()
                return if (latex.isEmpty()) null to start else latex to j + 1
            }
            buf += l
            j++
        }
        return null to start
    }

    /** 行内解析：`**粗**`、`*斜*`、`` `码` ``、`~~删~~`、`[文字](链接)`、`\(公式\)`。 */
    fun inlines(text: String): List<MdSpan> = scan(text)

    private fun scan(text: String, bold: Boolean = false, italic: Boolean = false, strike: Boolean = false): List<MdSpan> {
        val out = ArrayList<MdSpan>()
        val sb = StringBuilder()
        fun flush() {
            if (sb.isNotEmpty()) {
                out += MdSpan(sb.toString(), bold = bold, italic = italic, strike = strike)
                sb.clear()
            }
        }
        var i = 0
        while (i < text.length) {
            val c = text[i]
            when {
                c == '`' -> {
                    val end = text.indexOf('`', i + 1)
                    if (end > i + 1) {
                        flush()
                        out += MdSpan(text.substring(i + 1, end), code = true)
                        i = end + 1
                    } else {
                        sb.append(c)
                        i++
                    }
                }

                // ---- 数学公式：先于一切强调语法处理，公式内容原样交给 KaTeX ----
                text.startsWith("\\(", i) -> {
                    val end = text.indexOf("\\)", i + 2)
                    if (end > i + 1) {
                        flush()
                        out += MdSpan(text.substring(i + 2, end).replace('\n', ' ').trim(), math = true)
                        i = end + 2
                    } else {
                        sb.append(c)
                        i++
                    }
                }

                text.startsWith("\\[", i) -> {
                    val end = text.indexOf("\\]", i + 2)
                    if (end > i + 1) {
                        flush()
                        out += MdSpan(text.substring(i + 2, end).replace('\n', ' ').trim(), math = true, display = true)
                        i = end + 2
                    } else {
                        sb.append(c)
                        i++
                    }
                }

                text.startsWith("$$", i) -> {
                    val end = text.indexOf("$$", i + 2)
                    if (end > i + 1) {
                        flush()
                        out += MdSpan(text.substring(i + 2, end).replace('\n', ' ').trim(), math = true, display = true)
                        i = end + 2
                    } else {
                        sb.append("$$")
                        i += 2
                    }
                }

                c == '$' -> {
                    // 单个 $ 是行内公式，但要躲开「$5-$10 两块钱」这种写法：
                    // 开 $ 后不能是空白、收 $ 前不能是空白、收 $ 后面不能是数字、不跨行。
                    val openOk = i + 1 < text.length && !text[i + 1].isWhitespace() && text[i + 1] != '$'
                    var close = -1
                    if (openOk) {
                        var j = i + 1
                        while (j < text.length) {
                            val ch = text[j]
                            if (ch == '\n') break
                            if (ch == '$' && !text[j - 1].isWhitespace() && text[j - 1] != '\\') {
                                val after = text.getOrNull(j + 1)
                                if (after == null || !after.isDigit()) {
                                    close = j
                                    break
                                }
                            }
                            j++
                        }
                    }
                    if (close > i + 1) {
                        flush()
                        out += MdSpan(text.substring(i + 1, close).trim(), math = true)
                        i = close + 1
                    } else {
                        sb.append(c)
                        i++
                    }
                }

                c == '\\' -> {
                    // 转义：\$ 就是美元符号，\\ 就是一个反斜杠；其它（\sigma 之类）原样保留
                    when (text.getOrNull(i + 1)) {
                        '$' -> {
                            sb.append('$')
                            i += 2
                        }

                        '\\' -> {
                            sb.append('\\')
                            i += 2
                        }

                        else -> {
                            sb.append(c)
                            i++
                        }
                    }
                }

                text.startsWith("~~", i) -> {
                    val end = text.indexOf("~~", i + 2)
                    if (end > i) {
                        flush()
                        out += scan(text.substring(i + 2, end), bold, italic, true)
                        i = end + 2
                    } else {
                        sb.append('~')
                        i++
                    }
                }

                text.startsWith("**", i) -> {
                    val end = text.indexOf("**", i + 2)
                    if (end > i) {
                        flush()
                        out += scan(text.substring(i + 2, end), true, italic, strike)
                        i = end + 2
                    } else {
                        sb.append('*')
                        i++
                    }
                }

                text.startsWith("__", i) -> {
                    val end = text.indexOf("__", i + 2)
                    if (end > i) {
                        flush()
                        out += scan(text.substring(i + 2, end), true, italic, strike)
                        i = end + 2
                    } else {
                        sb.append('_')
                        i++
                    }
                }

                c == '*' || c == '_' -> {
                    // 单个 * 或 _ 起斜体；找不到闭合就当普通字符（别吃掉 "2*3=6" 这种）
                    val end = text.indexOf(c, i + 1)
                    if (end > i + 1 && !text.startsWith("$c$c", end)) {
                        flush()
                        out += scan(text.substring(i + 1, end), bold, true, strike)
                        i = end + 1
                    } else {
                        sb.append(c)
                        i++
                    }
                }

                c == '!' && text.startsWith("![", i) -> {
                    // Markdown 图片：手机不加载远程图，但也不能把 `![说明](链接)` 整串亮出来 ——
                    // 降级成链接展示（电脑端能直接显示图片，两边语义一致）。
                    val m = linkRe.find(text.substring(i + 1))
                    if (m != null) {
                        flush()
                        out += scan(m.groupValues[1], bold, italic, strike).map { it.copy(link = m.groupValues[2]) }
                        i += 1 + m.value.length
                    } else {
                        sb.append(c)
                        i++
                    }
                }

                c == '[' -> {
                    val m = linkRe.find(text.substring(i))
                    if (m != null) {
                        flush()
                        val label = m.groupValues[1]
                        val url = m.groupValues[2]
                        out += scan(label, bold, italic, strike).map { it.copy(link = url) }
                        i += m.value.length
                    } else {
                        sb.append(c)
                        i++
                    }
                }

                else -> {
                    sb.append(c)
                    i++
                }
            }
        }
        flush()
        return out
    }

    fun isRule(line: String): Boolean {
        val s = line.replace(" ", "")
        if (s.length < 3) return false
        return s.all { it == '-' } || s.all { it == '*' } || s.all { it == '_' }
    }

    fun headingLevel(line: String): Int {
        val n = line.takeWhile { it == '#' }.length
        return if (n in 1..6 && line.length > n && line[n] == ' ') n else 0
    }

    /** `| a | b |` → `[a, b]`；转义的 `\|` 不当分隔。 */
    fun cells(line: String): List<String> {
        var s = line.trim()
        if (s.startsWith("|")) s = s.substring(1)
        if (s.endsWith("|") && !s.endsWith("\\|")) s = s.dropLast(1)
        return s.split(Regex("(?<!\\\\)\\|")).map { it.trim().replace("\\|", "|") }
    }

    private fun hasTablePipe(line: String): Boolean = Regex("(?<!\\\\)\\|").containsMatchIn(line)

    private fun isTableStart(lines: List<String>, index: Int): Boolean =
        index + 1 < lines.size && hasTablePipe(lines[index]) &&
            isTableSeparator(lines[index + 1]) && cells(lines[index]).size == cells(lines[index + 1]).size

    fun isTableSeparator(line: String): Boolean {
        val l = line.trim()
        if (!hasTablePipe(l)) return false
        val cs = cells(l)
        return cs.isNotEmpty() && cs.all { it.matches(Regex(":?-+:?")) }
    }
}

// ------------------------------------------------------------------ 绘制

/**
 * 把一段 Markdown 画出来。表格、标题、列表都按真排版画，不再是满屏的 `|` 和 `#`。
 */
@Composable
fun MarkdownText(text: String, color: Color, modifier: Modifier = Modifier) {
    val palette = LocalDsh.current
    val blocks = remember(text) { Markdown.parse(text) }
    Column(modifier) {
        blocks.forEach { block ->
            when (block) {
                is MdBlock.Heading -> {
                    AnnotatedText(
                        text = block.text,
                        color = color,
                        style = headingStyle(block.level),
                        modifier = Modifier.padding(top = 10.dp, bottom = 4.dp),
                    )
                }

                is MdBlock.Para -> AnnotatedText(
                    text = block.text,
                    color = color,
                    style = MaterialTheme.typography.bodyLarge,
                    modifier = Modifier.padding(start = (block.indent.coerceIn(0, 10) * 8).dp, bottom = 6.dp),
                )

                is MdBlock.Bullets -> Column(Modifier.padding(start = (block.indent.coerceIn(0, 10) * 8).dp, bottom = 6.dp)) {
                    block.items.forEach { item ->
                        Row(Modifier.fillMaxWidth().padding(vertical = 2.dp)) {
                            Text("•", style = MaterialTheme.typography.bodyLarge, color = color, modifier = Modifier.width(16.dp))
                            AnnotatedText(
                                text = item,
                                color = color,
                                style = MaterialTheme.typography.bodyLarge,
                                modifier = Modifier.weight(1f),
                            )
                        }
                    }
                }

                is MdBlock.Numbers -> Column(Modifier.padding(start = (block.indent.coerceIn(0, 10) * 8).dp, bottom = 6.dp)) {
                    val digits = (block.start + (block.items.size - 1).coerceAtLeast(0)).toString().length
                    val markerWidth = (22 + (digits - 1).coerceAtLeast(0) * 8).dp
                    block.items.forEachIndexed { index, item ->
                        Row(Modifier.fillMaxWidth().padding(vertical = 2.dp)) {
                            Text(
                                "${block.start + index}${block.delimiter}",
                                style = MaterialTheme.typography.bodyLarge,
                                color = palette.textTertiary,
                                modifier = Modifier.width(markerWidth),
                            )
                            AnnotatedText(
                                text = item,
                                color = color,
                                style = MaterialTheme.typography.bodyLarge,
                                modifier = Modifier.weight(1f),
                            )
                        }
                    }
                }

                is MdBlock.Quote -> Row(Modifier.fillMaxWidth().padding(bottom = 6.dp).height(IntrinsicSize.Min)) {
                    Box(
                        Modifier
                            .width(3.dp)
                            .fillMaxHeight()
                            .testTag("markdown-quote-bar")
                            .background(palette.accent.copy(alpha = 0.5f)),
                    )
                    Spacer(Modifier.width(10.dp))
                    AnnotatedText(
                        text = block.text,
                        color = palette.textSecondary,
                        style = MaterialTheme.typography.bodyMedium,
                        modifier = Modifier.testTag("markdown-quote-text"),
                    )
                }

                is MdBlock.Table -> TableBlock(block, palette.surface, palette.textPrimary)

                is MdBlock.Formula -> MathFormulaBlock(block.latex, color)

                MdBlock.Rule -> HorizontalDivider(
                    color = palette.textTertiary.copy(alpha = 0.25f),
                    modifier = Modifier.padding(vertical = 10.dp),
                )
            }
        }
    }
}


@Composable
private fun headingStyle(level: Int) = when (level) {
    1 -> MaterialTheme.typography.titleLarge.copy(fontSize = 20.sp, fontWeight = FontWeight.Bold)
    2 -> MaterialTheme.typography.titleMedium.copy(fontSize = 17.sp, fontWeight = FontWeight.Bold)
    3 -> MaterialTheme.typography.titleSmall.copy(fontSize = 15.5.sp, fontWeight = FontWeight.SemiBold)
    else -> MaterialTheme.typography.bodyLarge.copy(fontWeight = FontWeight.SemiBold)
}

/**
 * 表格：少列铺满视口，多列保持可读宽度并允许横向滚动。
 */
@Composable
private fun TableBlock(table: MdBlock.Table, surface: Color, textColor: Color) {
    val palette = LocalDsh.current
    val border = palette.textTertiary.copy(alpha = 0.25f)
    val shape = DshShape.control
    val columns = maxOf(table.header.size, table.rows.maxOfOrNull { it.size } ?: 0).coerceAtLeast(1)
    androidx.compose.foundation.layout.BoxWithConstraints(Modifier.fillMaxWidth().padding(vertical = 4.dp)) {
        val viewportWidth = maxWidth
        val tableWidth = maxOf(viewportWidth, 104.dp * columns)
        Column {
            Box(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).testTag("markdown-table-scroll")) {
                Column(Modifier.width(tableWidth).clip(shape).border(1.dp, border, shape)) {
                    Row(Modifier.fillMaxWidth().background(surface)) {
                        repeat(columns) { c ->
                            AnnotatedText(
                                text = table.header.getOrElse(c) { "" }, color = textColor,
                                style = MaterialTheme.typography.labelLarge,
                                modifier = Modifier.weight(1f).padding(horizontal = 10.dp, vertical = 8.dp),
                                textColor = textColor,
                            )
                        }
                    }
                    HorizontalDivider(color = border)
                    table.rows.forEachIndexed { r, row ->
                        Row(Modifier.fillMaxWidth()) {
                            repeat(columns) { c ->
                                AnnotatedText(
                                    text = row.getOrElse(c) { "" }, color = textColor,
                                    style = MaterialTheme.typography.bodySmall,
                                    modifier = Modifier.weight(1f).padding(horizontal = 10.dp, vertical = 8.dp),
                                    textColor = textColor,
                                )
                            }
                        }
                        if (r != table.rows.lastIndex) HorizontalDivider(color = border)
                    }
                }
            }
            if (tableWidth > viewportWidth) {
                Text("左右滑动查看完整表格", style = MaterialTheme.typography.labelSmall,
                    color = palette.textSecondary, modifier = Modifier.padding(top = 4.dp))
            }
        }
    }
}

/** 行内片段 → AnnotatedString（+ 行内公式图）。 */
@OptIn(ExperimentalTextApi::class)
@Composable
private fun annotated(
    text: String,
    color: Color,
    style: TextStyle,
): Pair<AnnotatedString, Map<String, InlineTextContent>> {
    val palette = LocalDsh.current
    val density = LocalDensity.current
    val spans = remember(text) { Markdown.inlines(text) }

    // 行内公式字号跟正文同档（大字模式跟着放大）。
    // 注意单位：传给 KaTeX 的是 CSS px —— Android WebView 里 1 CSS px 与 1dp 视觉同大，
    // 由 WebView 自己按 density 缩放；这里再乘 density 就会放大成套娃。
    val baseSp = if (style.fontSize.isSp) style.fontSize.value else 15f
    val sizeCss = (baseSp * density.fontScale).toInt().coerceIn(10, 48)
    val pad = with(density) { 4.dp.roundToPx() }
    val argb = color.toArgb()

    // 先把渲染任务排上（幂等）；每完成一张图，peek() 会带着这段文字重组
    val jobs = remember(spans, argb, sizeCss) {
        spans.filter { it.math }.map { it to MathRender.key(it.text, it.display, argb, sizeCss) }
    }
    LaunchedEffect(jobs) {
        jobs.forEach { (span, _) -> MathRender.ensure(span.text, span.display, argb, sizeCss, pad) }
    }

    // 0.4.6：链接可点——http(s) 外开，电脑文件路径走预览（去向由 ChatScreen 注入）。
    val linkHandler = LocalDshLinkHandler.current
    val uriHandler = LocalUriHandler.current
    val linkListener = remember(linkHandler, uriHandler) {
        LinkInteractionListener { clicked ->
            val url = (clicked as? LinkAnnotation.Url)?.url.orEmpty()
            when {
                linkHandler != null -> linkHandler(url)
                url.startsWith("http://") || url.startsWith("https://") -> runCatching { uriHandler.openUri(url) }
            }
        }
    }

    val inline = HashMap<String, InlineTextContent>()
    val out = buildAnnotatedString {
        var mathId = 0
        spans.forEach { span ->
            if (span.math) {
                val bmp = MathRender.peek(MathRender.key(span.text, span.display, argb, sizeCss))
                if (bmp == null) {
                    // 渲染完成前：LaTeX 原文淡色占位，就绪后自动换图，版面不跳
                    withStyle(SpanStyle(color = palette.textTertiary, fontFamily = FontFamily.Monospace)) {
                        append(span.text)
                    }
                } else {
                    val id = "math-${mathId++}"
                    inline[id] = InlineTextContent(
                        Placeholder(
                            width = with(density) { bmp.width.toSp() },
                            height = with(density) { bmp.height.toSp() },
                            // 底边≈基线：位图已裁到墨迹，行内公式看齐文字基线
                            placeholderVerticalAlign = PlaceholderVerticalAlign.AboveBaseline,
                        ),
                    ) {
                        Image(bitmap = bmp, contentDescription = span.text)
                    }
                    appendInlineContent(id, span.text)
                }
            } else {
                val s = SpanStyle(
                    color = if (span.link != null) palette.link else color,
                    fontWeight = if (span.bold) FontWeight.Bold else null,
                    fontStyle = if (span.italic) FontStyle.Italic else null,
                    fontFamily = if (span.code) FontFamily.Monospace else null,
                    textDecoration = when {
                        span.strike -> TextDecoration.LineThrough
                        span.link != null -> TextDecoration.Underline
                        else -> null
                    },
                )
                if (span.link != null) {
                    pushLink(
                        LinkAnnotation.Url(
                            url = span.link,
                            styles = TextLinkStyles(style = SpanStyle(color = palette.link, textDecoration = TextDecoration.Underline)),
                            linkInteractionListener = linkListener,
                        ),
                    )
                    withStyle(s) { append(span.text) }
                    pop()
                } else {
                    withStyle(s) { append(span.text) }
                }
            }
        }
    }
    return out to inline
}

/** 一行带行内格式（含公式图）的文字。 */
@Composable
private fun AnnotatedText(
    text: String,
    color: Color,
    style: TextStyle,
    modifier: Modifier = Modifier,
    textColor: Color = Color.Unspecified,
) {
    val (textAnnotated, inlineContent) = annotated(text, color, style)
    Text(
        text = textAnnotated,
        inlineContent = inlineContent,
        style = style,
        modifier = modifier,
        color = textColor,
    )
}

/**
 * 「长文速览」的一节：标题（可为空 = 开头段）+ 正文。
 */
data class ReadSection(val title: String, val body: String)

private val SECTION_HEADING = Regex("^\\s{0,3}#{1,3}\\s+(.+?)\\s*#*\\s*$")
private val SECTION_BOLD = Regex("^\\s{0,3}\\*\\*([^*]{1,30})\\*\\*\\s*[:：]?\\s*$")

/**
 * 长回答速览（评审稿：长答案先给「地图」）：按 Markdown 标题（#~###）或整行加粗
 * 切成小节——正文行原样保留，渲染仍走 MarkdownText。
 * 代码围栏内的 `# 注释` 绝不当标题（fence 状态机跟着翻转）。
 */
fun splitSections(markdown: String): List<ReadSection> {
    val sections = mutableListOf<ReadSection>()
    val buffer = StringBuilder()
    var currentTitle: String? = null
    var inFence = false

    fun flush() {
        val body = buffer.toString().trim()
        if (currentTitle != null || body.isNotEmpty()) {
            sections += ReadSection(currentTitle.orEmpty(), body)
        }
        buffer.clear()
        currentTitle = null
    }

    for (line in markdown.lines()) {
        val fence = line.trimStart().startsWith("```")
        if (fence) inFence = !inFence
        val head = if (!fence && !inFence) {
            SECTION_HEADING.find(line) ?: SECTION_BOLD.find(line)
        } else {
            null
        }
        if (head != null) {
            flush()
            currentTitle = head.groupValues[1].trim()
        } else {
            buffer.appendLine(line)
        }
    }
    flush()
    return sections
}
