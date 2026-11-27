package io.chatyue.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ArrowBack
import androidx.compose.material.icons.filled.Send
import androidx.compose.material3.Card
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import io.chatyue.data.AgentsStore
import io.chatyue.data.ChatMessage
import io.chatyue.data.ChatStore
import io.chatyue.data.GlmChat
import kotlinx.coroutines.launch
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

@OptIn(androidx.compose.material3.ExperimentalMaterial3Api::class)
@Composable
fun ChatPage(agentId: String, onBack: () -> Unit) {
    val ctx = LocalContext.current
    val agent = remember { (AgentsStore.cloudAgents() + AgentsStore.localAgents(ctx)).find { it.id == agentId } }
    val msgs = remember { mutableStateOf(ChatStore.historyFor(ctx, agentId).toMutableList()) }
    val input = remember { mutableStateOf("") }
    val busy = remember { mutableStateOf(false) }
    val listState = rememberLazyListState()
    val scope = rememberCoroutineScope()

    fun send() {
        val text = input.value.trim()
        if (text.isEmpty() || busy.value) return
        input.value = ""
        val userMsg = ChatMessage(agentId = agentId, role = "user", content = text)
        msgs.value.add(userMsg)
        ChatStore.append(ctx, userMsg)
        busy.value = true
        scope.launch {
            val reply = withContext(Dispatchers.IO) {
                val history = msgs.value.filter { it.role == "user" || it.role == "assistant" }
                    .map { it.role to it.content }
                GlmChat.chat(ctx, agent?.prompt.orEmpty(), history, text)
            }
            val botMsg = ChatMessage(agentId = agentId, role = "assistant", content = reply)
            msgs.value.add(botMsg)
            ChatStore.append(ctx, botMsg)
            busy.value = false
            listState.animateScrollToItem(msgs.value.size - 1)
        }
    }

    Scaffold(topBar = {
        TopAppBar(
            title = { Text(agent?.name ?: "聊天") },
            navigationIcon = { IconButton(onBack) { Icon(Icons.Filled.ArrowBack, "返回") } }
        )
    }) { pad ->
        Column(Modifier.fillMaxSize().padding(pad)) {
            LazyColumn(
                Modifier.weight(1f).padding(horizontal = 12.dp),
                state = listState,
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                items(msgs.value) { m ->
                    Row(
                        Modifier.fillMaxWidth(),
                        horizontalArrangement = if (m.role == "user") Arrangement.End else Arrangement.Start
                    ) {
                        Card {
                            Text(m.content, Modifier.padding(12.dp))
                        }
                    }
                }
                if (busy.value) {
                    item { Text("思考中…", style = MaterialTheme.typography.bodySmall) }
                }
            }
            Row(Modifier.fillMaxWidth().padding(8.dp), verticalAlignment = Alignment.CenterVertically) {
                OutlinedTextField(
                    input.value, { input.value = it },
                    label = { Text("发消息（仅存本地）") },
                    modifier = Modifier.weight(1f)
                )
                IconButton(onClick = { send() }) { Icon(Icons.Filled.Send, "发送") }
            }
        }
    }
}
