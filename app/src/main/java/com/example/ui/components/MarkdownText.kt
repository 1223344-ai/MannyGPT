package com.example.ui.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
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
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.R
import com.example.ui.theme.JetBrainsMonoFamily

internal sealed interface MarkdownBlock {
    data class Paragraph(val text: String) : MarkdownBlock
    data class Heading(val level: Int, val text: String) : MarkdownBlock
    data class BulletItem(val text: String) : MarkdownBlock
    data class NumberedItem(val index: String, val text: String) : MarkdownBlock
    data class Blockquote(val text: String) : MarkdownBlock
    data class Table(val headers: List<String>, val rows: List<List<String>>) : MarkdownBlock
    data class Diagram(val steps: List<String>) : MarkdownBlock
    data class CodeBlock(val language: String, val code: String) : MarkdownBlock
}

@Composable
fun MarkdownText(
    markdown: String,
    onCopyCode: (String) -> Unit,
    modifier: Modifier = Modifier
) {
    val blocks = remember(markdown) { parseMarkdownBlocks(markdown) }
    val primaryColor = MaterialTheme.colorScheme.primary
    val secondaryColor = MaterialTheme.colorScheme.secondary
    val onSurface = MaterialTheme.colorScheme.onBackground
    val codeBg = MaterialTheme.colorScheme.surfaceVariant
    val borderColor = MaterialTheme.colorScheme.outline

    Column(
        modifier = modifier,
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        blocks.forEach { block ->
            when (block) {
                is MarkdownBlock.Heading -> {
                    val style = when (block.level) {
                        1 -> MaterialTheme.typography.titleLarge.copy(fontWeight = FontWeight.Bold)
                        2 -> MaterialTheme.typography.titleMedium.copy(
                            fontSize = 18.sp,
                            fontWeight = FontWeight.SemiBold
                        )
                        else -> MaterialTheme.typography.titleSmall.copy(
                            fontSize = 15.sp,
                            fontWeight = FontWeight.SemiBold
                        )
                    }
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        modifier = Modifier.padding(top = 6.dp)
                    ) {
                        Box(
                            modifier = Modifier
                                .size(width = 3.5.dp, height = if (block.level <= 2) 18.dp else 15.dp)
                                .clip(RoundedCornerShape(2.dp))
                                .background(if (block.level == 1) primaryColor else secondaryColor)
                        )
                        Text(
                            text = parseInlineMarkdown(block.text, codeBg),
                            style = style,
                            color = onSurface
                        )
                    }
                }

                is MarkdownBlock.Paragraph -> {
                    Text(
                        text = parseInlineMarkdown(block.text, codeBg),
                        style = MaterialTheme.typography.bodyLarge,
                        color = onSurface
                    )
                }

                is MarkdownBlock.BulletItem -> {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.Top
                    ) {
                        Box(
                            modifier = Modifier
                                .padding(top = 9.dp, end = 10.dp, start = 4.dp)
                                .size(7.dp)
                                .clip(CircleShape)
                                .background(secondaryColor)
                        )
                        Text(
                            text = parseInlineMarkdown(block.text, codeBg),
                            style = MaterialTheme.typography.bodyLarge,
                            color = onSurface,
                            modifier = Modifier.weight(1f)
                        )
                    }
                }

                is MarkdownBlock.NumberedItem -> {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.Top
                    ) {
                        Surface(
                            shape = CircleShape,
                            color = MaterialTheme.colorScheme.primaryContainer,
                            modifier = Modifier
                                .padding(top = 2.dp, end = 10.dp)
                                .size(22.dp)
                        ) {
                            Box(contentAlignment = Alignment.Center) {
                                Text(
                                    text = block.index,
                                    style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.Bold),
                                    color = primaryColor
                                )
                            }
                        }
                        Text(
                            text = parseInlineMarkdown(block.text, codeBg),
                            style = MaterialTheme.typography.bodyLarge,
                            color = onSurface,
                            modifier = Modifier.weight(1f)
                        )
                    }
                }

                is MarkdownBlock.Blockquote -> {
                    Surface(
                        shape = RoundedCornerShape(14.dp),
                        color = MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.55f),
                        border = BorderStroke(1.dp, borderColor.copy(alpha = 0.65f)),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Row(
                            modifier = Modifier
                                .frostedSnowTexture(
                                    frostColor = secondaryColor,
                                    accentColor = primaryColor,
                                    drawCrystal = false
                                )
                                .height(IntrinsicSize.Min)
                                .padding(vertical = 12.dp, horizontal = 14.dp)
                        ) {
                            Box(
                                modifier = Modifier
                                    .width(3.5.dp)
                                    .fillMaxHeight()
                                    .background(primaryColor, RoundedCornerShape(2.dp))
                            )
                            Spacer(modifier = Modifier.width(12.dp))
                            Text(
                                text = parseInlineMarkdown(block.text, codeBg),
                                style = MaterialTheme.typography.bodyLarge,
                                color = onSurface,
                                modifier = Modifier.weight(1f)
                            )
                        }
                    }
                }

                is MarkdownBlock.Table -> {
                    Surface(
                        shape = RoundedCornerShape(14.dp),
                        color = MaterialTheme.colorScheme.surface.copy(alpha = 0.85f),
                        border = BorderStroke(1.dp, borderColor.copy(alpha = 0.75f)),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(
                            modifier = Modifier
                                .horizontalScroll(rememberScrollState())
                                .fillMaxWidth()
                        ) {
                            Row(
                                modifier = Modifier
                                    .background(MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.65f))
                                    .padding(vertical = 10.dp, horizontal = 12.dp),
                                horizontalArrangement = Arrangement.spacedBy(16.dp)
                            ) {
                                block.headers.forEach { header ->
                                    Text(
                                        text = parseInlineMarkdown(header, codeBg),
                                        style = MaterialTheme.typography.labelLarge,
                                        color = MaterialTheme.colorScheme.onPrimaryContainer,
                                        modifier = Modifier.widthIn(min = 96.dp, max = 220.dp)
                                    )
                                }
                            }
                            block.rows.forEachIndexed { rowIndex, rowCells ->
                                HorizontalDivider(color = borderColor.copy(alpha = 0.4f))
                                val bg = if (rowIndex % 2 == 1) {
                                    codeBg.copy(alpha = 0.30f)
                                } else {
                                    Color.Transparent
                                }
                                Row(
                                    modifier = Modifier
                                        .background(bg)
                                        .padding(vertical = 10.dp, horizontal = 12.dp),
                                    horizontalArrangement = Arrangement.spacedBy(16.dp)
                                ) {
                                    block.headers.indices.forEach { colIdx ->
                                        val cell = rowCells.getOrNull(colIdx).orEmpty()
                                        Text(
                                            text = parseInlineMarkdown(cell, codeBg),
                                            style = MaterialTheme.typography.bodyMedium,
                                            color = onSurface,
                                            modifier = Modifier.widthIn(min = 96.dp, max = 220.dp)
                                        )
                                    }
                                }
                            }
                        }
                    }
                }

                is MarkdownBlock.Diagram -> {
                    Surface(
                        shape = RoundedCornerShape(16.dp),
                        color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f),
                        border = BorderStroke(1.dp, borderColor),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(
                            modifier = Modifier.padding(14.dp),
                            verticalArrangement = Arrangement.spacedBy(0.dp)
                        ) {
                            block.steps.forEachIndexed { index, step ->
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                                ) {
                                    Box(
                                        contentAlignment = Alignment.Center,
                                        modifier = Modifier
                                            .size(26.dp)
                                            .clip(CircleShape)
                                            .background(primaryColor)
                                    ) {
                                        Text(
                                            text = "${index + 1}",
                                            style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.Bold),
                                            color = MaterialTheme.colorScheme.onPrimary
                                        )
                                    }
                                    Surface(
                                        shape = RoundedCornerShape(12.dp),
                                        color = MaterialTheme.colorScheme.surface,
                                        border = BorderStroke(1.dp, borderColor.copy(alpha = 0.7f)),
                                        modifier = Modifier.weight(1f)
                                    ) {
                                        Text(
                                            text = parseInlineMarkdown(step, codeBg),
                                            style = MaterialTheme.typography.bodyMedium,
                                            color = onSurface,
                                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 9.dp)
                                        )
                                    }
                                }
                                if (index < block.steps.lastIndex) {
                                    Box(
                                        modifier = Modifier
                                            .padding(start = 12.dp)
                                            .width(2.dp)
                                            .height(14.dp)
                                            .background(borderColor)
                                    )
                                }
                            }
                        }
                    }
                }

                is MarkdownBlock.CodeBlock -> {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(14.dp))
                            .background(codeBg)
                            .border(1.dp, borderColor, RoundedCornerShape(14.dp))
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(start = 14.dp, end = 4.dp, top = 4.dp, bottom = 2.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Text(
                                text = block.language.ifBlank { "code" },
                                style = MaterialTheme.typography.labelMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                            IconButton(
                                onClick = { onCopyCode(block.code) },
                                modifier = Modifier.size(40.dp)
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.ContentCopy,
                                    contentDescription = stringResource(R.string.copy_text),
                                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                    modifier = Modifier.size(16.dp)
                                )
                            }
                        }
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .horizontalScroll(rememberScrollState())
                                .padding(start = 14.dp, end = 14.dp, bottom = 14.dp)
                        ) {
                            Text(
                                text = block.code,
                                fontFamily = JetBrainsMonoFamily,
                                fontSize = 13.sp,
                                lineHeight = 20.sp,
                                color = onSurface
                            )
                        }
                    }
                }
            }
        }
    }
}

private val DIAGRAM_LANGUAGES = setOf("diagram", "flow", "steps", "scheme", "схема")
private val TABLE_SEPARATOR_REGEX = Regex("^\\|?(\\s*:?-{2,}:?\\s*\\|)+\\s*:?-{2,}:?\\s*\\|?$")

private fun parseTableRow(line: String): List<String> =
    line.trim()
        .removePrefix("|")
        .removeSuffix("|")
        .split("|")
        .map { cleanLatexToPlainText(it.trim()) }

private fun parseDiagramSteps(rawBlock: String): List<String> {
    val lines = rawBlock.lines().map { it.trim() }.filter { it.isNotEmpty() }
    val steps = mutableListOf<String>()
    for (line in lines) {
        if ("->" in line) {
            line.split("->").map { cleanLatexToPlainText(it.trim()) }.filter { it.isNotEmpty() }.forEach {
                steps.add(it)
            }
        } else {
            steps.add(cleanLatexToPlainText(line))
        }
    }
    return steps
}

internal fun parseMarkdownBlocks(input: String): List<MarkdownBlock> {
    val lines = input.replace("\r\n", "\n").split("\n")
    val blocks = mutableListOf<MarkdownBlock>()
    val paragraphBuffer = StringBuilder()
    var inCodeBlock = false
    var codeLang = ""
    val codeBuffer = StringBuilder()
    val tableBuffer = mutableListOf<String>()

    fun flushParagraph() {
        val text = paragraphBuffer.toString().trim()
        if (text.isNotEmpty()) {
            blocks.add(MarkdownBlock.Paragraph(text))
        }
        paragraphBuffer.clear()
    }

    fun flushTable() {
        if (tableBuffer.isEmpty()) return
        val nonSeparatorRows = tableBuffer.filterNot { TABLE_SEPARATOR_REGEX.matches(it.trim()) }
        if (nonSeparatorRows.isNotEmpty()) {
            val headers = parseTableRow(nonSeparatorRows.first())
            val rows = nonSeparatorRows.drop(1).map { parseTableRow(it) }
            if (headers.isNotEmpty()) {
                blocks.add(MarkdownBlock.Table(headers = headers, rows = rows))
            }
        }
        tableBuffer.clear()
    }

    for (line in lines) {
        val trimmed = line.trim()
        if (trimmed.startsWith("```")) {
            flushTable()
            if (!inCodeBlock) {
                flushParagraph()
                inCodeBlock = true
                codeLang = trimmed.removePrefix("```").trim()
                codeBuffer.clear()
            } else {
                val rawCode = codeBuffer.toString().trimEnd()
                if (codeLang.lowercase() in DIAGRAM_LANGUAGES) {
                    val steps = parseDiagramSteps(rawCode)
                    if (steps.isNotEmpty()) {
                        blocks.add(MarkdownBlock.Diagram(steps))
                    }
                } else {
                    blocks.add(MarkdownBlock.CodeBlock(language = codeLang, code = rawCode))
                }
                inCodeBlock = false
                codeLang = ""
                codeBuffer.clear()
            }
            continue
        }

        if (inCodeBlock) {
            if (codeBuffer.isNotEmpty()) codeBuffer.append('\n')
            codeBuffer.append(line)
            continue
        }

        if (trimmed.startsWith("|") && trimmed.indexOf('|', startIndex = 1) >= 0) {
            flushParagraph()
            tableBuffer.add(trimmed)
            continue
        } else if (tableBuffer.isNotEmpty()) {
            flushTable()
        }

        val cleanedTrimmed = cleanLatexToPlainText(trimmed)

        when {
            cleanedTrimmed.isEmpty() -> flushParagraph()
            cleanedTrimmed.startsWith("### ") -> {
                flushParagraph()
                blocks.add(MarkdownBlock.Heading(3, cleanedTrimmed.removePrefix("### ").trim()))
            }
            cleanedTrimmed.startsWith("## ") -> {
                flushParagraph()
                blocks.add(MarkdownBlock.Heading(2, cleanedTrimmed.removePrefix("## ").trim()))
            }
            cleanedTrimmed.startsWith("# ") -> {
                flushParagraph()
                blocks.add(MarkdownBlock.Heading(1, cleanedTrimmed.removePrefix("# ").trim()))
            }
            cleanedTrimmed.startsWith("> ") -> {
                flushParagraph()
                blocks.add(MarkdownBlock.Blockquote(cleanedTrimmed.removePrefix("> ").trim()))
            }
            cleanedTrimmed.startsWith("- ") || cleanedTrimmed.startsWith("* ") -> {
                flushParagraph()
                blocks.add(MarkdownBlock.BulletItem(cleanedTrimmed.drop(2).trim()))
            }
            Regex("^\\d+\\.\\s+.*").matches(cleanedTrimmed) -> {
                flushParagraph()
                val dotIdx = cleanedTrimmed.indexOf('.')
                val index = cleanedTrimmed.substring(0, dotIdx)
                val body = cleanedTrimmed.substring(dotIdx + 1).trim()
                blocks.add(MarkdownBlock.NumberedItem(index, body))
            }
            else -> {
                if (paragraphBuffer.isNotEmpty()) paragraphBuffer.append(' ')
                paragraphBuffer.append(cleanedTrimmed)
            }
        }
    }

    flushTable()
    if (inCodeBlock && codeBuffer.isNotEmpty()) {
        val rawCode = codeBuffer.toString().trimEnd()
        if (codeLang.lowercase() in DIAGRAM_LANGUAGES) {
            val steps = parseDiagramSteps(rawCode)
            if (steps.isNotEmpty()) {
                blocks.add(MarkdownBlock.Diagram(steps))
            }
        } else {
            blocks.add(MarkdownBlock.CodeBlock(codeLang, rawCode))
        }
    }
    flushParagraph()
    return blocks
}

internal fun cleanLatexToPlainText(line: String): String {
    if ('$' !in line && '\\' !in line) return line
    val codeSpanRegex = Regex("`[^`]*`")
    val out = StringBuilder()
    var lastIdx = 0
    for (match in codeSpanRegex.findAll(line)) {
        if (match.range.first > lastIdx) {
            out.append(stripLatexFromProse(line.substring(lastIdx, match.range.first)))
        }
        out.append(match.value)
        lastIdx = match.range.last + 1
    }
    if (lastIdx < line.length) {
        out.append(stripLatexFromProse(line.substring(lastIdx)))
    }
    return out.toString()
}

private val LATEX_DISPLAY_DOLLAR_REGEX = Regex("\\$\\$([^\\n]+?)\\$\\$")
private val LATEX_INLINE_DOLLAR_REGEX = Regex("(?<![\\p{L}0-9])\\$([^\\s$\\n](?:[^$\\n]{0,138}?[^\\s$\\n])?)\\$(?![\\p{L}0-9])")
private val LATEX_BRACKET_DISPLAY_REGEX = Regex("\\\\\\[([^\\n]+?)\\\\]")
private val LATEX_PAREN_INLINE_REGEX = Regex("\\\\\\(([^\\n]+?)\\\\\\)")
private val CURRENCY_PROSE_BETWEEN_REGEX = Regex("^\\d[\\d.,\\s]*\\s+[\\p{L}]+\\s+.*")
private val LATEX_ORPHAN_LEADING_DOLLAR_REGEX = Regex("(?<![0-9\\p{L}])\\$(?=[\\p{L}(\\[\\\\])")
private val LATEX_ORPHAN_TRAILING_DOLLAR_REGEX = Regex("(?<=[\\p{L}),.])\\$(?![0-9])")
private val LATEX_FRAC_REGEX = Regex("\\\\(?:d|t)?frac\\{([^{}]+)\\}\\{([^{}]+)\\}")
private val LATEX_SQRT_REGEX = Regex("\\\\sqrt\\{([^{}]+)\\}")
private val LATEX_TEXT_WRAPPER_REGEX = Regex("\\\\(?:text|mathrm|mathbf|mathit|operatorname|boldsymbol)\\{([^{}]*)\\}")
private val LATEX_SUP_2_REGEX = Regex("\\^\\{2\\}|\\^2(?![0-9])")
private val LATEX_SUP_3_REGEX = Regex("\\^\\{3\\}|\\^3(?![0-9])")
private val LATEX_SUP_BRACE_REGEX = Regex("\\^\\{([^{}]+)\\}")
private val LATEX_SUB_BRACE_REGEX = Regex("_\\{([^{}]+)\\}")

private val LATEX_SYMBOL_REPLACEMENTS = listOf(
    "\\cdot" to "·",
    "\\times" to "×",
    "\\div" to "÷",
    "\\pm" to "±",
    "\\mp" to "∓",
    "\\approx" to "≈",
    "\\neq" to "≠",
    "\\ne" to "≠",
    "\\leq" to "≤",
    "\\le" to "≤",
    "\\geq" to "≥",
    "\\ge" to "≥",
    "\\infty" to "∞",
    "\\rightarrow" to "→",
    "\\to" to "→",
    "\\leftarrow" to "←",
    "\\Rightarrow" to "⇒",
    "\\Leftrightarrow" to "⇔",
    "\\alpha" to "α",
    "\\beta" to "β",
    "\\gamma" to "γ",
    "\\delta" to "δ",
    "\\Delta" to "Δ",
    "\\theta" to "θ",
    "\\lambda" to "λ",
    "\\pi" to "π",
    "\\sigma" to "σ",
    "\\Sigma" to "Σ",
    "\\in" to "∈",
    "\\notin" to "∉",
    "\\subset" to "⊂",
    "\\cup" to "∪",
    "\\cap" to "∩",
    "\\forall" to "∀",
    "\\exists" to "∃",
    "\\left" to "",
    "\\right" to "",
    "\\quad" to " ",
    "\\qquad" to " ",
    "\\," to " ",
    "\\;" to " ",
    "\\%" to "%"
)

private fun stripLatexFromProse(segment: String): String {
    var s = segment
    s = LATEX_DISPLAY_DOLLAR_REGEX.replace(s) { it.groupValues[1].trim() }
    s = LATEX_BRACKET_DISPLAY_REGEX.replace(s) { it.groupValues[1].trim() }
    s = LATEX_PAREN_INLINE_REGEX.replace(s) { it.groupValues[1].trim() }

    s = LATEX_INLINE_DOLLAR_REGEX.replace(s) { match ->
        val inner = match.groupValues[1]
        if (CURRENCY_PROSE_BETWEEN_REGEX.matches(inner.trim())) {
            match.value
        } else {
            inner.trim()
        }
    }

    s = LATEX_ORPHAN_LEADING_DOLLAR_REGEX.replace(s, "")
    s = LATEX_ORPHAN_TRAILING_DOLLAR_REGEX.replace(s, "")

    repeat(2) {
        s = LATEX_FRAC_REGEX.replace(s) { m ->
            val num = m.groupValues[1].trim()
            val den = m.groupValues[2].trim()
            val numWrapped = if (num.any { it == '+' || it == '-' || it == ' ' }) "($num)" else num
            val denWrapped = if (den.any { it == '+' || it == '-' || it == ' ' }) "($den)" else den
            "$numWrapped/$denWrapped"
        }
        s = LATEX_SQRT_REGEX.replace(s) { m -> "√(${m.groupValues[1].trim()})" }
        s = LATEX_TEXT_WRAPPER_REGEX.replace(s) { m -> m.groupValues[1] }
    }

    s = LATEX_SUP_2_REGEX.replace(s, "²")
    s = LATEX_SUP_3_REGEX.replace(s, "³")
    s = LATEX_SUP_BRACE_REGEX.replace(s) { m ->
        val exp = m.groupValues[1]
        if (exp.length == 1) "^$exp" else "^($exp)"
    }
    s = LATEX_SUB_BRACE_REGEX.replace(s) { m -> "_${m.groupValues[1]}" }

    for ((cmd, replacement) in LATEX_SYMBOL_REPLACEMENTS) {
        if (cmd in s) {
            s = s.replace(cmd, replacement)
        }
    }
    return s
}

private fun parseInlineMarkdown(
    text: String,
    inlineCodeBg: Color
): AnnotatedString = buildAnnotatedString {
    var i = 0
    while (i < text.length) {
        when {
            text.startsWith("**", i) -> {
                val end = text.indexOf("**", i + 2)
                if (end != -1) {
                    withStyle(SpanStyle(fontWeight = FontWeight.Bold)) {
                        append(text.substring(i + 2, end))
                    }
                    i = end + 2
                } else {
                    append(text[i])
                    i++
                }
            }
            text[i] == '`' -> {
                val end = text.indexOf('`', i + 1)
                if (end != -1) {
                    withStyle(
                        SpanStyle(
                            fontFamily = JetBrainsMonoFamily,
                            fontSize = 14.sp,
                            background = inlineCodeBg
                        )
                    ) {
                        append(" ${text.substring(i + 1, end)} ")
                    }
                    i = end + 1
                } else {
                    append(text[i])
                    i++
                }
            }
            text[i] == '*' && (i + 1 < text.length && text[i + 1] != ' ') -> {
                val end = text.indexOf('*', i + 1)
                if (end != -1 && end > i + 1) {
                    withStyle(SpanStyle(fontStyle = FontStyle.Italic)) {
                        append(text.substring(i + 1, end))
                    }
                    i = end + 1
                } else {
                    append(text[i])
                    i++
                }
            }
            else -> {
                append(text[i])
                i++
            }
        }
    }
}
