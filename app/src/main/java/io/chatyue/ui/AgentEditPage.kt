package io.chatyue.ui

import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ArrowBack
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import io.chatyue.data.AgentsStore
import io.chatyue.data.ChatAgent
import io.chatyue.data.GlmImage
import java.util.UUID

@OptIn(androidx.compose.material3.ExperimentalMaterial3Api::class)
@Composable
fun AgentEditPage(id: String, onBack: () -> Unit) {
    val ctx = LocalContext.current
    val isNew = id == "new"
    val original = if (isNew) null else (AgentsStore.cloudAgents() + AgentsStore.localAgents(ctx)).find { it.id == id }

    val name = remember { mutableStateOf(original?.name.orEmpty()) }
    val desc = remember { mutableStateOf(original?.desc.orEmpty()) }
    val prompt = remember { mutableStateOf(original?.prompt.orEmpty()) }
    val avatarBmp = remember { mutableStateOf(original?.let { GlmImage.load(ctx, it) }) }
    val source = remember { mutableStateOf(if (isNew) ChatAgent.SOURCE_LOCAL else original?.source ?: ChatAgent.SOURCE_LOCAL) }

    Scaffold(topBar = {
        androidx.compose.material3.TopAppBar(
            title = { Text(if (isNew) "新建智能体" else "编辑智能体") },
            navigationIcon = { IconButton(onBack) { Icon(Icons.Filled.ArrowBack, "返回") } }
        )
    }) { pad ->
        Column(
            Modifier.fillMaxSize().padding(pad).padding(16.dp).verticalScroll(rememberScrollState())
        ) {
            Row(verticalAlignment = androidx.compose.ui.Alignment.CenterVertically) {
                avatarBmp.value?.let {
                    Image(it.asImageBitmap(), contentDescription = "头像", Modifier.size(72.dp))
                } ?: Text("（无头像）")
                Spacer(Modifier.padding(8.dp))
                Button(onClick = {
                    val draft = ChatAgent(
                        id = original?.id ?: UUID.randomUUID().toString(),
                        name = name.value.ifEmpty { "新智能体" },
                        desc = desc.value, prompt = prompt.value,
                        modelTag = "GLM · 自建", source = source.value
                    )
                    GlmImage.generate(ctx, draft, object : GlmImage.Callback {
                        override fun onDone(path: String?, s: String, bitmap: android.graphics.Bitmap?) {
                            avatarBmp.value = bitmap
                        }
                    })
                }) { Text("生成头像") }
            }
            Spacer(Modifier.height(12.dp))
            OutlinedTextField(name.value, { name.value = it }, label = { Text("名称") }, modifier = Modifier.fillMaxWidth())
            Spacer(Modifier.height(8.dp))
            OutlinedTextField(desc.value, { desc.value = it }, label = { Text("简介") }, modifier = Modifier.fillMaxWidth())
            Spacer(Modifier.height(8.dp))
            OutlinedTextField(prompt.value, { prompt.value = it }, label = { Text("System 提示词") }, modifier = Modifier.fillMaxWidth(), minLines = 4)
            Spacer(Modifier.height(16.dp))
            Button(
                modifier = Modifier.fillMaxWidth(),
                enabled = name.value.isNotBlank() && source.value == ChatAgent.SOURCE_LOCAL,
                onClick = {
                    val agent = ChatAgent(
                        id = original?.id ?: UUID.randomUUID().toString(),
                        name = name.value.trim(), desc = desc.value.trim(),
                        prompt = prompt.value.trim(), modelTag = "GLM · 自建",
                        source = ChatAgent.SOURCE_LOCAL,
                        avatarPath = avatarBmp.value?.let { GlmImage.existingPath(ctx, original ?: ChatAgent("x", "", "", "", "", 1)) }
                    )
                    AgentsStore.addOrUpdate(ctx, agent)
                    GlmImage.generate(ctx, agent, object : GlmImage.Callback {
                        override fun onDone(path: String?, s: String, bitmap: android.graphics.Bitmap?) {}
                    })
                    onBack()
                }
            ) { Text(if (isNew) "创建（仅存本地）" else "保存") }
            if (source.value != ChatAgent.SOURCE_LOCAL) {
                Spacer(Modifier.height(8.dp))
                Text("云端预置智能体不可编辑，请新建自建智能体。", style = MaterialTheme.typography.bodySmall)
            }
        }
    }
}
