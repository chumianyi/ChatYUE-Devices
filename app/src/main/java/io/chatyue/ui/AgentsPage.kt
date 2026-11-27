package io.chatyue.ui

import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material3.Card
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import io.chatyue.data.AgentsStore
import io.chatyue.data.ChatAgent

@OptIn(ExperimentalFoundationApi::class)
@Composable
fun AgentsPage(onOpenDrawer: () -> Unit, onOpenAgent: (String) -> Unit, onCreate: () -> Unit) {
    val ctx = LocalContext.current
    val clouds = AgentsStore.cloudAgents()
    val locals = AgentsStore.localAgents(ctx)

    Scaffold(
        topBar = { TopBar("智能体", onOpenDrawer) },
        floatingActionButton = {
            FloatingActionButton(onClick = onCreate) { androidx.compose.material3.Icon(Icons.Filled.Add, "新建") }
        }
    ) { pad ->
        LazyColumn(Modifier.fillMaxSize().padding(pad).padding(16.dp)) {
            item {
                Text("云端预置 · 4", style = MaterialTheme.typography.titleMedium)
                Spacer(Modifier.height(8.dp))
            }
            items(clouds) { AgentRow(it, onOpenAgent) }
            item {
                Spacer(Modifier.height(20.dp))
                Text("我的自建 · ${locals.size}（仅存本地，不上传云端）", style = MaterialTheme.typography.titleMedium)
                Spacer(Modifier.height(8.dp))
            }
            items(locals) { AgentRow(it, onOpenAgent) }
        }
    }
}

@Composable
private fun AgentRow(a: ChatAgent, onClick: (String) -> Unit) {
    Card(
        Modifier.fillMaxWidth().padding(vertical = 6.dp)
            .combinedClickable(onClick = { onClick(a.id) }, onLongClick = { onClick(a.id) })
    ) {
        Row(Modifier.padding(12.dp), verticalAlignment = Alignment.CenterVertically) {
            AgentAvatar(a)
            Spacer(Modifier.padding(8.dp))
            Column(Modifier.weight(1f)) {
                Text(a.name, style = MaterialTheme.typography.titleMedium)
                Text(a.desc, style = MaterialTheme.typography.bodySmall)
                Text(a.modelTag, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.primary)
            }
        }
    }
}
