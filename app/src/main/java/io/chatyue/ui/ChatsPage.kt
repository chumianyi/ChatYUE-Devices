package io.chatyue.ui

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.Card
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import io.chatyue.data.AgentsStore
import io.chatyue.data.ChatStore

@Composable
fun ChatsPage(onOpenDrawer: () -> Unit, onOpenChat: (String) -> Unit) {
    val ctx = LocalContext.current
    val all = AgentsStore.cloudAgents() + AgentsStore.localAgents(ctx)
    val msgs = ChatStore.load(ctx)
    Scaffold(topBar = { TopBar("本地聊天", onOpenDrawer) }) { pad ->
        Column(Modifier.fillMaxSize().padding(pad).padding(16.dp)) {
            Text("所有会话仅保存在本机，不会上传云端。", style = MaterialTheme.typography.bodySmall)
            Spacer(Modifier.padding(4.dp))
            LazyColumn {
                items(all) { a ->
                    val count = msgs.count { it.agentId == a.id }
                    Card(Modifier.fillMaxWidth().padding(vertical = 6.dp).clickable { onOpenChat(a.id) }) {
                        Row(Modifier.padding(12.dp)) {
                            AgentAvatar(a)
                            Spacer(Modifier.padding(8.dp))
                            Column(Modifier.weight(1f)) {
                                Text(a.name, style = MaterialTheme.typography.titleMedium)
                                Text(if (count == 0) "尚无消息" else "$count 条消息 · 本地存储", style = MaterialTheme.typography.bodySmall)
                            }
                        }
                    }
                }
            }
        }
    }
}
