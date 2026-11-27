package io.chatyue.ui

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import io.chatyue.data.GlmChat
import io.chatyue.data.GlmImage
import io.chatyue.theme.DarkPref
import io.chatyue.theme.UiTheme
import io.chatyue.theme.writeDark
import io.chatyue.theme.writeTheme

@Composable
fun SettingsPage(
    onOpenDrawer: () -> Unit,
    onThemeChange: (UiTheme) -> Unit,
    onDarkChange: (DarkPref) -> Unit
) {
    val ctx = LocalContext.current
    val sp = remember { ctx.getSharedPreferences("chatyue", android.content.Context.MODE_PRIVATE) }
    val themeIdx = remember { mutableStateOf(0) }
    val darkIdx = remember { mutableStateOf(0) }
    val imageKey = remember { mutableStateOf(sp.getString(GlmImage.KEY_GLM_IMAGE_KEY, "").orEmpty()) }
    val chatKey = remember { mutableStateOf(sp.getString(GlmChat.KEY_GLM_CHAT_KEY, "").orEmpty()) }

    Scaffold(topBar = { TopBar("设置", onOpenDrawer) }) { pad ->
        Column(Modifier.fillMaxSize().padding(pad).padding(16.dp)) {
            Text("主题风格", style = MaterialTheme.typography.titleMedium)
            SingleChoiceSegmentedButtonRow(Modifier.fillMaxWidth()) {
                listOf("Material 3", "Miuix").forEachIndexed { idx, label ->
                    SegmentedButton(
                        selected = themeIdx.value == idx,
                        onClick = {
                            themeIdx.value = idx
                            val t = if (idx == 0) UiTheme.M3 else UiTheme.MIUIX
                            writeTheme(ctx, t); onThemeChange(t)
                        },
                        shape = SegmentedButtonDefaults.itemShape(idx, 2)
                    ) { Text(label) }
                }
            }
            Spacer(Modifier.height(8.dp))
            Text("深色模式", style = MaterialTheme.typography.titleMedium)
            SingleChoiceSegmentedButtonRow(Modifier.fillMaxWidth()) {
                listOf("跟随系统", "浅色", "深色").forEachIndexed { idx, label ->
                    SegmentedButton(
                        selected = darkIdx.value == idx,
                        onClick = {
                            darkIdx.value = idx
                            val d = when (idx) { 0 -> DarkPref.SYSTEM; 1 -> DarkPref.LIGHT; else -> DarkPref.DARK }
                            writeDark(ctx, d); onDarkChange(d)
                        },
                        shape = SegmentedButtonDefaults.itemShape(idx, 3)
                    ) { Text(label) }
                }
            }
            Spacer(Modifier.height(20.dp))
            Text("GLM 配置（密钥仅存本机，不上传）", style = MaterialTheme.typography.titleMedium)
            OutlinedTextField(
                imageKey.value,
                { imageKey.value = it; sp.edit().putString(GlmImage.KEY_GLM_IMAGE_KEY, it).apply() },
                label = { Text("图片模型 Key（cogview-3-flash）") },
                modifier = Modifier.fillMaxWidth()
            )
            OutlinedTextField(
                chatKey.value,
                { chatKey.value = it; sp.edit().putString(GlmChat.KEY_GLM_CHAT_KEY, it).apply() },
                label = { Text("对话模型 Key（glm-4-flash）") },
                modifier = Modifier.fillMaxWidth()
            )
            Spacer(Modifier.height(16.dp))
            Text("未填 Key 时：头像本地绘制，聊天为纯本地存储，均不联网上传。", style = MaterialTheme.typography.bodySmall)
        }
    }
}
