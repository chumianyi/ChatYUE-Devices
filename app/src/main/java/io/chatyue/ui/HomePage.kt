package io.chatyue.ui

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.Card
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import io.chatyue.data.AgentsStore

@Composable
fun HomePage(onOpenDrawer: () -> Unit, onNavigate: (String) -> Unit) {
    val ctx = LocalContext.current
    val clouds = AgentsStore.cloudAgents()
    Scaffold(topBar = { TopBar("ChatYUE", onOpenDrawer) }) { pad ->
        LazyColumn(
            modifier = Modifier.fillMaxSize().padding(pad).padding(16.dp)
        ) {
            item {
                Text("智能体", style = MaterialTheme.typography.headlineMedium)
                Text("4 个云端智能体 + 自建，头像由 GLM 免费模型或本地生成", style = MaterialTheme.typography.bodyMedium)
                Spacer(Modifier.height(12.dp))
            }
            items(clouds) { a ->
                Card(
                    modifier = Modifier.fillMaxWidth().padding(vertical = 6.dp)
                        .clickable { onNavigate("chat/${a.id}") }
                ) {
                    Row(Modifier.padding(12.dp), verticalAlignment = Alignment.CenterVertically) {
                        AgentAvatar(a)
                        Spacer(Modifier.padding(8.dp))
                        Column(Modifier.weight(1f)) {
                            Text(a.name, style = MaterialTheme.typography.titleMedium)
                            Text(a.desc, style = MaterialTheme.typography.bodySmall)
                        }
                    }
                }
            }
            item {
                Spacer(Modifier.height(16.dp))
                Card(modifier = Modifier.fillMaxWidth().clickable { onNavigate("vm") }) {
                    Column(Modifier.padding(16.dp)) {
                        Text("两仪虚拟机", style = MaterialTheme.typography.titleMedium)
                        Text("在手机上本地运行 Android 容器，AI 可直接操作其中的应用", style = MaterialTheme.typography.bodySmall)
                    }
                }
            }
        }
    }
}
