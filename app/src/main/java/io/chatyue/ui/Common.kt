package io.chatyue.ui

import android.graphics.Bitmap
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ArrowBack
import androidx.compose.material.icons.filled.Menu
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import io.chatyue.data.Agent
import io.chatyue.data.AgentRepo
import io.chatyue.data.Avatars
import io.chatyue.theme.LocalUiTheme
import io.chatyue.theme.UiTheme
import top.yukonga.miuix.kmp.basic.Button as MiuixButton
import top.yukonga.miuix.kmp.basic.Card as MiuixCard
import top.yukonga.miuix.kmp.basic.Switch as MiuixSwitch
import top.yukonga.miuix.kmp.basic.TextButton as MiuixTextButton

private fun accentColor(a: Agent) = Color(a.accent)

@Composable
fun YueCard(
    modifier: Modifier = Modifier,
    onClick: (() -> Unit)? = null,
    padding: PaddingValues = PaddingValues(16.dp),
    content: @Composable ColumnScope.() -> Unit
) {
    val clickable = if (onClick != null) modifier.clickable(onClick = onClick) else modifier
    if (LocalUiTheme.current == UiTheme.MIUIX) {
        MiuixCard(modifier = clickable.fillMaxWidth(), content = content)
    } else {
        Card(
            modifier = clickable.fillMaxWidth(),
            shape = MaterialTheme.shapes.large,
            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
        ) {
            Column(Modifier.padding(padding), content = content)
        }
    }
}

@Composable
fun YueButton(
    text: String,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    onClick: () -> Unit
) {
    if (LocalUiTheme.current == UiTheme.MIUIX) {
        MiuixButton(
            onClick = onClick,
            modifier = modifier,
            enabled = enabled
        ) {
            Text(text, style = MaterialTheme.typography.labelLarge)
        }
    } else {
        androidx.compose.material3.Button(
            onClick = onClick,
            modifier = modifier,
            enabled = enabled,
            shape = MaterialTheme.shapes.medium
        ) {
            Text(text, style = MaterialTheme.typography.labelLarge)
        }
    }
}

@Composable
fun YueTextButton(
    text: String,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    onClick: () -> Unit
) {
    if (LocalUiTheme.current == UiTheme.MIUIX) {
        MiuixTextButton(text = text, onClick = onClick, modifier = modifier, enabled = enabled)
    } else {
        androidx.compose.material3.TextButton(onClick = onClick, modifier = modifier, enabled = enabled) {
            Text(text, style = MaterialTheme.typography.labelLarge)
        }
    }
}

@Composable
fun YueSwitch(checked: Boolean, onCheckedChange: (Boolean) -> Unit, modifier: Modifier = Modifier) {
    if (LocalUiTheme.current == UiTheme.MIUIX) {
        MiuixSwitch(checked = checked, onCheckedChange = onCheckedChange, modifier = modifier)
    } else {
        androidx.compose.material3.Switch(checked = checked, onCheckedChange = onCheckedChange, modifier = modifier)
    }
}

@Composable
fun AgentAvatar(agent: Agent, size: Dp = 46.dp, modifier: Modifier = Modifier) {
    val ctx = LocalContext.current
    val file = remember(agent.id, agent.cloud) { AgentRepo.avatarFile(ctx, agent) }
    val bmp: Bitmap? = remember(file.absolutePath, file.lastModified()) { Avatars.load(file, 256) }
    val accent = accentColor(agent)
    Box(
        modifier
            .size(size)
            .clip(CircleShape)
            .background(Brush.linearGradient(listOf(accent.copy(alpha = 0.85f), accent.copy(alpha = 0.45f))))
    ) {
        if (bmp != null) {
            Image(
                bitmap = bmp.asImageBitmap(),
                contentDescription = agent.name,
                contentScale = ContentScale.Crop,
                modifier = Modifier.size(size)
            )
        } else {
            Canvas(Modifier.size(size)) {
                drawCircle(
                    brush = Brush.radialGradient(
                        listOf(accent.copy(alpha = 0.9f), Color.Transparent),
                        center = Offset(this.size.width * 0.35f, this.size.height * 0.3f),
                        radius = this.size.minDimension * 0.9f
                    ),
                    radius = this.size.minDimension / 2
                )
            }
        }
    }
}

@Composable
fun Pill(
    text: String,
    selected: Boolean = false,
    modifier: Modifier = Modifier,
    onClick: (() -> Unit)? = null
) {
    val bg = if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.surfaceVariant
    val fg = if (selected) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.onSurfaceVariant
    val shape = RoundedCornerShape(50)
    val m = if (onClick != null) modifier.clip(shape).clickable(onClick = onClick) else modifier.clip(shape)
    Box(
        m.background(bg, shape).padding(horizontal = 14.dp, vertical = 7.dp),
        contentAlignment = Alignment.Center
    ) {
        Text(text, color = fg, style = MaterialTheme.typography.labelMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
}

@Composable
fun PageHeader(
    title: String,
    subtitle: String? = null,
    onMenu: (() -> Unit)? = null,
    onBack: (() -> Unit)? = null,
    actions: @Composable RowScope.() -> Unit = {}
) {
    Row(
        Modifier.fillMaxWidth().padding(start = 8.dp, end = 8.dp, top = 6.dp, bottom = 2.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        when {
            onBack != null -> IconButton(onClick = onBack) {
                Icon(Icons.Filled.ArrowBack, contentDescription = "返回", tint = LocalContentColor.current)
            }
            onMenu != null -> IconButton(onClick = onMenu) {
                Icon(Icons.Filled.Menu, contentDescription = "菜单")
            }
            else -> Spacer(Modifier.width(12.dp))
        }
        Column(Modifier.weight(1f)) {
            Text(title, style = MaterialTheme.typography.headlineSmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
            if (!subtitle.isNullOrBlank()) {
                Text(
                    subtitle,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }
        Row(verticalAlignment = Alignment.CenterVertically, content = actions)
    }
}

@Composable
fun SectionLabel(text: String, trailing: String? = null) {
    Row(Modifier.fillMaxWidth().padding(horizontal = 2.dp, vertical = 10.dp), verticalAlignment = Alignment.CenterVertically) {
        Text(text, style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onSurfaceVariant)
        Spacer(Modifier.weight(1f))
        if (trailing != null) {
            Text(trailing, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.outline)
        }
    }
}

@Composable
fun InfoRow(label: String, value: String) {
    Row(Modifier.fillMaxWidth().padding(vertical = 6.dp)) {
        Text(label, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        Spacer(Modifier.weight(1f))
        Text(value, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurface)
    }
}

@Composable
fun DividerLine() {
    Box(
        Modifier.fillMaxWidth().height(1.dp)
            .background(MaterialTheme.colorScheme.outlineVariant)
    )
}

/**
 * 轻量 Markdown：标题、无序列表、代码块、行内粗体与等宽代码。
 * 够用且不会把模型输出当 HTML 渲染。
 */
@Composable
fun MarkdownText(text: String, modifier: Modifier = Modifier, color: Color = MaterialTheme.colorScheme.onSurface) {
    val blocks = remember(text) { splitBlocks(text) }
    Column(modifier, verticalArrangement = Arrangement.spacedBy(6.dp)) {
        blocks.forEach { block ->
            when (block.kind) {
                "code" -> Box(
                    Modifier.fillMaxWidth()
                        .clip(RoundedCornerShape(12.dp))
                        .background(MaterialTheme.colorScheme.surfaceVariant)
                        .padding(12.dp)
                ) {
                    Text(
                        block.text.trimEnd(),
                        style = MaterialTheme.typography.bodySmall.copy(fontFamily = FontFamily.Monospace, fontSize = 12.sp),
                        color = color
                    )
                }
                "h" -> Text(
                    block.text,
                    style = MaterialTheme.typography.titleMedium.copy(fontFamily = FontFamily.Serif, fontSize = 17.sp),
                    color = color
                )
                "li" -> Row {
                    Text("·", color = MaterialTheme.colorScheme.primary, modifier = Modifier.padding(end = 8.dp))
                    Text(inlineMarkdown(block.text), style = MaterialTheme.typography.bodyLarge, color = color)
                }
                else -> Text(inlineMarkdown(block.text), style = MaterialTheme.typography.bodyLarge, color = color)
            }
        }
    }
}

private data class Block(val kind: String, val text: String)

private fun splitBlocks(src: String): List<Block> {
    val lines = src.replace("\r\n", "\n").split("\n")
    val out = ArrayList<Block>()
    val buffer = StringBuilder()
    var inCode = false
    fun flush() {
        if (buffer.isNotBlank()) out.add(Block("p", buffer.toString().trim()))
        buffer.clear()
    }
    for (line in lines) {
        if (line.trimStart().startsWith("```")) {
            if (inCode) {
                out.add(Block("code", buffer.toString()))
                buffer.clear()
            } else {
                flush()
            }
            inCode = !inCode
            continue
        }
        if (inCode) {
            buffer.append(line).append("\n")
            continue
        }
        val t = line.trim()
        if (t.isEmpty()) {
            flush()
        } else if (t.startsWith("#")) {
            flush()
            out.add(Block("h", t.trimStart('#').trim()))
        } else if (t.startsWith("- ") || t.startsWith("* ")) {
            flush()
            out.add(Block("li", t.substring(2)))
        } else {
            buffer.append(line).append("\n")
        }
    }
    if (buffer.isNotBlank()) {
        if (inCode) out.add(Block("code", buffer.toString())) else out.add(Block("p", buffer.toString().trim()))
    }
    return out
}

private fun inlineMarkdown(text: String): AnnotatedString = buildAnnotatedString {
    var i = 0
    while (i < text.length) {
        when {
            text.startsWith("**", i) -> {
                val end = text.indexOf("**", i + 2)
                if (end > i + 2) {
                    pushStyle(SpanStyle(fontWeight = FontWeight.SemiBold))
                    append(text.substring(i + 2, end))
                    pop()
                    i = end + 2
                } else {
                    append(text[i]); i++
                }
            }
            text[i] == '`' -> {
                val end = text.indexOf('`', i + 1)
                if (end > i + 1) {
                    pushStyle(SpanStyle(fontFamily = FontFamily.Monospace, fontSize = 14.sp))
                    append(text.substring(i + 1, end))
                    pop()
                    i = end + 1
                } else {
                    append(text[i]); i++
                }
            }
            else -> {
                append(text[i]); i++
            }
        }
    }
}


fun folderSize(dir: java.io.File): Long {
    if (!dir.exists()) return 0
    return try {
        dir.walkTopDown().filter { it.isFile }.map { it.length() }.sum()
    } catch (_: Throwable) {
        0
    }
}
