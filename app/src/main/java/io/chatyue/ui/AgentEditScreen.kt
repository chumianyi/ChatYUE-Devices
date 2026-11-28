package io.chatyue.ui

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.DeleteOutline
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.dp
import io.chatyue.core.Store
import io.chatyue.data.Agent
import io.chatyue.data.AgentRepo
import io.chatyue.data.Avatars
import io.chatyue.net.Cloud
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.ByteArrayOutputStream
import java.io.File

private val ACCENTS = listOf(
    0xFF2E4B4AL, 0xFF9C4A3CL, 0xFF3E5C76L, 0xFF2F6F5EL,
    0xFF8A6A3BL, 0xFF7A4B3AL, 0xFF4A4458L, 0xFF1F6F6BL
)

@Composable
fun AgentEditScreen(
    agentId: String,
    onBack: () -> Unit,
    onSaved: (Agent) -> Unit,
    onNeedLogin: () -> Unit = {}
) {
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    val isNew = agentId == "new"
    val existing = remember(agentId) { if (isNew) null else AgentRepo.local(ctx).find { it.id == agentId } }

    var name by remember { mutableStateOf(existing?.name.orEmpty()) }
    var tagline by remember { mutableStateOf(existing?.tagline.orEmpty()) }
    var prompt by remember { mutableStateOf(existing?.prompt.orEmpty()) }
    var accent by remember { mutableStateOf(existing?.accent ?: ACCENTS.first()) }
    var model by remember { mutableStateOf(existing?.model ?: "thinking") }
    var generating by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf("") }
    var avatarTick by remember { mutableIntStateOf(0) }

    val id = remember(agentId) { existing?.id ?: AgentRepo.newId() }
    val avatarFile = remember(id) { AgentRepo.avatarFile(ctx, "local_$id.jpg") }
    val avatar: Bitmap? = remember(avatarTick, avatarFile.length()) { Avatars.load(avatarFile, 512) }

    fun generate() {
        if (generating) return
        if (Store.cookie(ctx) == null) {
            onNeedLogin()
            return
        }
        if (name.isBlank()) {
            error = "先写个名字，再生成头像"
            return
        }
        generating = true
        error = ""
        scope.launch {
            try {
                val promptText = buildString {
                    append("为中文智能体「").append(name.trim()).append("」生成头像。定位：")
                    append(tagline.ifBlank { "一个安静的对话者" }).append("。")
                    append("当代水墨人物小像，单色为主，大量留白，面部含蓄不写实，方形构图，")
                    append("画面干净，无任何文字、字母、印章、水印。")
                }
                val raw = Cloud.generateImage(Store.cookie(ctx) ?: "", promptText)
                val cropped = cropWatermark(raw)
                if (cropped != null) {
                    avatarFile.writeBytes(cropped)
                    avatarTick++
                } else {
                    error = "图片解码失败"
                }
            } catch (t: Throwable) {
                error = "生成失败：" + (t.message ?: "未知错误")
            } finally {
                generating = false
            }
        }
    }

    fun save() {
        if (name.isBlank()) {
            error = "名称不能为空"
            return
        }
        if (prompt.isBlank()) {
            error = "System 提示词不能为空"
            return
        }
        if (!avatarFile.exists()) {
            error = "先生成一张头像，每个智能体都要有自己的脸"
            return
        }
        val agent = Agent(id, name.trim(), tagline.trim(), prompt.trim(), accent, false, model)
        AgentRepo.saveLocal(ctx, agent)
        onSaved(agent)
    }

    Column(Modifier.fillMaxSize()) {
        PageHeader(
            title = if (isNew) "新建智能体" else "编辑智能体",
            subtitle = "只存本机 · 不上传云端",
            onBack = onBack,
            actions = {
                Text(
                    "保存",
                    style = MaterialTheme.typography.titleMedium,
                    color = if (avatarFile.exists()) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outline,
                    modifier = Modifier.clickable { save() }.padding(horizontal = 12.dp, vertical = 8.dp)
                )
            }
        )

        Column(
            Modifier.fillMaxSize().verticalScroll(rememberScrollState())
                .padding(horizontal = 18.dp).padding(bottom = 30.dp)
        ) {
            Spacer(Modifier.height(10.dp))
            Row(verticalAlignment = Alignment.CenterVertically) {
                Box(
                    Modifier.size(92.dp).clip(CircleShape)
                        .background(Color(accent).copy(alpha = 0.16f)),
                    contentAlignment = Alignment.Center
                ) {
                    if (avatar != null) {
                        Image(
                            avatar.asImageBitmap(),
                            contentDescription = "头像",
                            modifier = Modifier.size(92.dp).clip(CircleShape)
                        )
                    } else {
                        Text(
                            "无",
                            style = MaterialTheme.typography.headlineSmall,
                            color = Color(accent)
                        )
                    }
                    if (generating) {
                        Box(
                            Modifier.size(92.dp).clip(CircleShape)
                                .background(MaterialTheme.colorScheme.scrim.copy(alpha = 0.35f)),
                            contentAlignment = Alignment.Center
                        ) {
                            CircularProgressIndicator(
                                Modifier.size(26.dp),
                                strokeWidth = 2.dp,
                                color = Color.White
                            )
                        }
                    }
                }
                Spacer(Modifier.width(18.dp))
                Column(Modifier.weight(1f)) {
                    Text(
                        "头像",
                        style = MaterialTheme.typography.titleMedium
                    )
                    Text(
                        "由图片模型现场生成，裁掉水印后只存本机。",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Spacer(Modifier.height(10.dp))
                    Row(
                        Modifier.clip(RoundedCornerShape(50))
                            .background(MaterialTheme.colorScheme.primaryContainer)
                            .clickable { generate() }
                            .padding(horizontal = 14.dp, vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Icon(
                            Icons.Filled.AutoAwesome,
                            contentDescription = null,
                            modifier = Modifier.size(15.dp),
                            tint = MaterialTheme.colorScheme.onPrimaryContainer
                        )
                        Spacer(Modifier.width(6.dp))
                        Text(
                            when {
                                generating -> "生成中…"
                                avatarFile.exists() -> "重新生成"
                                else -> "生成头像"
                            },
                            style = MaterialTheme.typography.labelLarge,
                            color = MaterialTheme.colorScheme.onPrimaryContainer
                        )
                    }
                }
            }

            Spacer(Modifier.height(22.dp))
            OutlinedTextField(
                value = name,
                onValueChange = { name = it; error = "" },
                label = { Text("名称") },
                singleLine = true,
                modifier = Modifier.fillMaxWidth(),
                shape = MaterialTheme.shapes.small
            )
            Spacer(Modifier.height(10.dp))
            OutlinedTextField(
                value = tagline,
                onValueChange = { tagline = it },
                label = { Text("一句话定位") },
                singleLine = true,
                modifier = Modifier.fillMaxWidth(),
                shape = MaterialTheme.shapes.small
            )
            Spacer(Modifier.height(10.dp))
            OutlinedTextField(
                value = prompt,
                onValueChange = { prompt = it; error = "" },
                label = { Text("System 提示词") },
                minLines = 5,
                maxLines = 10,
                modifier = Modifier.fillMaxWidth(),
                shape = MaterialTheme.shapes.small,
                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Default)
            )

            Spacer(Modifier.height(20.dp))
            SectionLabel("主题色")
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                ACCENTS.forEach { c ->
                    Box(
                        Modifier.size(30.dp).clip(CircleShape)
                            .background(Color(c))
                            .clickable { accent = c },
                        contentAlignment = Alignment.Center
                    ) {
                        if (accent == c) {
                            Box(
                                Modifier.size(10.dp).clip(CircleShape)
                                    .background(Color.White)
                            )
                        }
                    }
                }
            }

            Spacer(Modifier.height(20.dp))
            SectionLabel("模型档位")
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Pill("深思", model == "thinking", Modifier.weight(1f)) { model = "thinking" }
                Pill("快速", model == "fast", Modifier.weight(1f)) { model = "fast" }
            }
            Spacer(Modifier.height(6.dp))
            Text(
                "本机智能体的对话由云端模型完成，但提示词、名称和历史不写服务端数据库，也不进入云端目录。",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )

            if (error.isNotEmpty()) {
                Spacer(Modifier.height(12.dp))
                Text(error, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall)
            }

            Spacer(Modifier.height(22.dp))
            YueButton(
                if (isNew) "创建（仅存本机）" else "保存修改",
                Modifier.fillMaxWidth().height(50.dp),
                onClick = { save() }
            )

            if (!isNew) {
                Spacer(Modifier.height(18.dp))
                Row(
                    Modifier.fillMaxWidth().clickable {
                        AgentRepo.deleteLocal(ctx, id)
                        onBack()
                    }.padding(vertical = 12.dp),
                    horizontalArrangement = Arrangement.Center
                ) {
                    Icon(
                        Icons.Filled.DeleteOutline,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.error,
                        modifier = Modifier.size(18.dp)
                    )
                    Spacer(Modifier.width(6.dp))
                    Text("删除这个智能体", color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodyMedium)
                }
            }
        }
    }
}

/** 裁掉图片模型右下角的「AI生成」标记，再取中心正方形；头像里不留文字。 */
private suspend fun cropWatermark(raw: ByteArray): ByteArray? = withContext(Dispatchers.Default) {
    try {
        val src = BitmapFactory.decodeByteArray(raw, 0, raw.size) ?: return@withContext null
        val h = (src.height * 0.93f).toInt().coerceAtLeast(1)
        val cut = Bitmap.createBitmap(src, 0, 0, src.width, h)
        val side = minOf(cut.width, cut.height)
        val square = Bitmap.createBitmap(cut, (cut.width - side) / 2, (cut.height - side) / 2, side, side)
        val out = ByteArrayOutputStream()
        square.compress(Bitmap.CompressFormat.JPEG, 88, out)
        src.recycle()
        cut.recycle()
        square.recycle()
        out.toByteArray()
    } catch (_: Throwable) {
        null
    }
}
