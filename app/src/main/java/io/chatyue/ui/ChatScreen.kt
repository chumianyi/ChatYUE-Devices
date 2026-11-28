package io.chatyue.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Send
import androidx.compose.material.icons.filled.Smartphone
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.Menu
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import io.chatyue.core.Store
import io.chatyue.data.Agent
import io.chatyue.data.ChatRepo
import io.chatyue.data.Message
import io.chatyue.net.Cloud
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch

private fun suggestions(agent: Agent): List<String> = when (agent.id) {
    "mozhou" -> listOf("把这段想法扩成一篇八百字随笔", "帮我改掉这篇稿子的套话", "给这篇文章起五个标题")
    "qingwu" -> listOf("核对这条说法的出处", "把这两种相反的观点并列整理", "帮我查一个概念的可靠定义")
    "bailu" -> listOf("这段 Kotlin 协程代码为什么泄漏", "写一个可运行的 WebSocket 客户端", "解释这个报错的根因")
    "yantai" -> listOf("比较两种技术方案的取舍", "把这个需求拆成模块", "列出这个计划的假设和风险")
    else -> listOf("先问我三个问题，再开始", "用一句话说清你能做什么", "给我一个可执行的下一步")
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ChatScreen(
    agent: Agent?,
    agents: List<Agent>,
    onMenu: (() -> Unit)?,
    onSelectAgent: (Agent) -> Unit,
    onOpenAgents: () -> Unit,
    onOpenDevice: () -> Unit,
    onNeedLogin: () -> Unit,
    sessionTick: Int
) {
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    val listState = rememberLazyListState()

    var picker by remember { mutableStateOf(false) }
    var messages by remember(agent?.id, sessionTick) {
        mutableStateOf(if (agent == null) emptyList() else ChatRepo.load(ctx, agent.id))
    }
    var input by remember { mutableStateOf("") }
    var busy by remember { mutableStateOf(false) }
    var streamText by remember { mutableStateOf("") }
    var streamReason by remember { mutableStateOf("") }
    var error by remember { mutableStateOf("") }
    var job by remember { mutableStateOf<Job?>(null) }

    LaunchedEffect(agent?.id) {
        streamText = ""
        streamReason = ""
        error = ""
    }

    LaunchedEffect(messages.size, streamText.length) {
        if (messages.isNotEmpty() || streamText.isNotEmpty()) {
            val target = messages.size + if (streamText.isNotEmpty() || busy) 1 else 0
            if (target > 0) runCatching { listState.animateScrollToItem((target - 1).coerceAtLeast(0)) }
        }
    }

    fun send(text: String) {
        val a = agent ?: return
        val content = text.trim()
        if (content.isEmpty() || busy) return
        if (Store.cookie(ctx) == null) {
            onNeedLogin()
            return
        }
        input = ""
        error = ""
        val user = Message("user", content)
        messages = messages + user
        ChatRepo.save(ctx, a.id, messages)
        busy = true
        streamText = ""
        streamReason = ""
        job = scope.launch {
            try {
                val history = messages.dropLast(1)
                    .filter { it.role == "user" || it.role == "assistant" }
                    .map { it.role to it.text }
                val cookie = Store.cookie(ctx) ?: ""
                val reply = if (a.cloud) {
                    Cloud.chatCloud(
                        cookie, a.id, content,
                        Store.conversationId(ctx, a.id),
                        onReasoning = { streamReason += it },
                        onDelta = { streamText += it }
                    )
                } else {
                    Cloud.chatLocal(
                        cookie, a.prompt, history, content, a.model,
                        onReasoning = { streamReason += it },
                        onDelta = { streamText += it }
                    )
                }
                if (a.cloud && reply.conversationId.isNotBlank()) {
                    Store.setConversationId(ctx, a.id, reply.conversationId)
                }
                val bot = Message("assistant", reply.text, reply.reasoning.ifEmpty { streamReason })
                messages = messages + bot
                ChatRepo.save(ctx, a.id, messages)
            } catch (t: Throwable) {
                error = t.message ?: "请求失败"
                messages = messages + Message("assistant", "这一条没有发出去：" + error)
                ChatRepo.save(ctx, a.id, messages)
            } finally {
                streamText = ""
                streamReason = ""
                busy = false
            }
        }
    }

    Column(Modifier.fillMaxSize().imePadding()) {
        if (agent == null) {
            PageHeader("对话", onMenu = onMenu)
            Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                Text("还没有智能体", color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            return@Column
        }

        Row(
            Modifier.fillMaxWidth().padding(start = 6.dp, end = 8.dp, top = 6.dp, bottom = 4.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            if (onMenu != null) {
                IconButton(onClick = onMenu) {
                    Icon(Icons.Filled.Menu, contentDescription = "菜单", modifier = Modifier.size(21.dp))
                }
            }
            Box(Modifier.clickable { picker = true }) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    AgentAvatar(agent, 38.dp)
                    Spacer(Modifier.width(10.dp))
                    Column {
                        Text(
                            agent.name,
                            style = MaterialTheme.typography.titleMedium,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text(
                                agent.tagline,
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.weight(1f, fill = false)
                            )
                            Icon(
                                Icons.Filled.KeyboardArrowDown,
                                contentDescription = "切换智能体",
                                tint = MaterialTheme.colorScheme.outline,
                                modifier = Modifier.size(14.dp)
                            )
                        }
                    }
                }
            }
            Spacer(Modifier.weight(1f))
            IconButton(onClick = onOpenDevice) {
                Icon(Icons.Filled.Smartphone, contentDescription = "设备", modifier = Modifier.size(20.dp))
            }
            IconButton(onClick = {
                ChatRepo.clear(ctx, agent.id)
                messages = emptyList()
                error = ""
            }) {
                Icon(Icons.Filled.Add, contentDescription = "新对话", modifier = Modifier.size(22.dp))
            }
        }
        Box(
            Modifier.height(1.dp).fillMaxWidth()
                .background(MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.6f))
        )

        LazyColumn(
            Modifier.weight(1f).fillMaxWidth(),
            state = listState,
            contentPadding = androidx.compose.foundation.layout.PaddingValues(horizontal = 16.dp, vertical = 14.dp),
            verticalArrangement = Arrangement.spacedBy(18.dp)
        ) {
            if (messages.isEmpty() && streamText.isEmpty()) {
                item {
                    Column(Modifier.fillMaxWidth().padding(top = 26.dp)) {
                        Text(
                            "和${agent.name}说点什么",
                            style = MaterialTheme.typography.headlineSmall
                        )
                        Spacer(Modifier.height(6.dp))
                        Text(
                            if (agent.cloud) "云端通道 · 记录同步到账号"
                            else "本机智能体 · 设定只在这台设备",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        Spacer(Modifier.height(18.dp))
                        suggestions(agent).forEach { s ->
                            Box(
                                Modifier.fillMaxWidth().padding(vertical = 5.dp)
                                    .clip(RoundedCornerShape(16.dp))
                                    .background(MaterialTheme.colorScheme.surface)
                                    .border(
                                        1.dp, MaterialTheme.colorScheme.outlineVariant,
                                        RoundedCornerShape(16.dp)
                                    )
                                    .clickable { send(s) }
                                    .padding(horizontal = 16.dp, vertical = 14.dp)
                            ) {
                                Text(s, style = MaterialTheme.typography.bodyMedium)
                            }
                        }
                    }
                }
            }

            itemsIndexed(messages) { index, msg ->
                MessageRow(agent, msg, index)
            }

            if (busy) {
                item {
                    AssistantStreaming(agent, streamText, streamReason)
                }
            }
        }

        if (error.isNotEmpty()) {
            Row(
                Modifier.fillMaxWidth().padding(horizontal = 18.dp, vertical = 4.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    error,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.error,
                    modifier = Modifier.weight(1f)
                )
                IconButton(onClick = { error = "" }) {
                    Icon(Icons.Filled.Close, contentDescription = "关闭", modifier = Modifier.size(16.dp))
                }
            }
        }

        Row(
            Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 10.dp),
            verticalAlignment = Alignment.Bottom
        ) {
            OutlinedTextField(
                value = input,
                onValueChange = { input = it },
                placeholder = {
                    Text(
                        if (Store.cookie(ctx) == null) "登录后开始对话" else "发消息",
                        style = MaterialTheme.typography.bodyMedium
                    )
                },
                modifier = Modifier.weight(1f).heightIn(min = 50.dp, max = 150.dp),
                shape = RoundedCornerShape(22.dp),
                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Default),
                maxLines = 5
            )
            Spacer(Modifier.width(8.dp))
            Box(
                Modifier.size(48.dp)
                    .clip(RoundedCornerShape(50))
                    .background(
                        if (input.isBlank() || busy) MaterialTheme.colorScheme.surfaceVariant
                        else MaterialTheme.colorScheme.primary
                    )
                    .clickable(enabled = input.isNotBlank() && !busy) { send(input) },
                contentAlignment = Alignment.Center
            ) {
                if (busy) {
                    CircularProgressIndicator(Modifier.size(20.dp), strokeWidth = 2.dp)
                } else {
                    Icon(
                        Icons.Filled.Send,
                        contentDescription = "发送",
                        tint = if (input.isBlank()) MaterialTheme.colorScheme.outline
                        else MaterialTheme.colorScheme.onPrimary,
                        modifier = Modifier.size(20.dp)
                    )
                }
            }
        }
        if (busy) {
            Row(Modifier.fillMaxWidth().padding(bottom = 8.dp), horizontalArrangement = Arrangement.Center) {
                Text(
                    "生成中 · 点上方按钮不会重复发送",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.outline
                )
            }
        }
    }

    if (picker) {
        AgentPickerSheet(
            agents = agents,
            current = agent,
            onDismiss = { picker = false },
            onSelect = {
                picker = false
                onSelectAgent(it)
            },
            onManage = {
                picker = false
                onOpenAgents()
            }
        )
    }
}

@Composable
private fun MessageRow(agent: Agent, msg: Message, index: Int) {
    var showReason by remember(msg.ts, index) { mutableStateOf(false) }
    if (msg.role == "user") {
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
            Box(
                Modifier.widthIn(max = 320.dp)
                    .clip(RoundedCornerShape(20.dp, 20.dp, 6.dp, 20.dp))
                    .background(MaterialTheme.colorScheme.primary)
                    .padding(horizontal = 16.dp, vertical = 11.dp)
            ) {
                Text(
                    msg.text,
                    style = MaterialTheme.typography.bodyLarge,
                    color = MaterialTheme.colorScheme.onPrimary
                )
            }
        }
    } else {
        Row(Modifier.fillMaxWidth()) {
            AgentAvatar(agent, 30.dp)
            Spacer(Modifier.width(10.dp))
            Column(Modifier.weight(1f)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        agent.name,
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    if (msg.reasoning.isNotBlank()) {
                        Spacer(Modifier.width(10.dp))
                        Text(
                            if (showReason) "收起思考" else "思考过程",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.clickable { showReason = !showReason }
                        )
                    }
                }
                Spacer(Modifier.height(5.dp))
                if (showReason && msg.reasoning.isNotBlank()) {
                    Box(
                        Modifier.fillMaxWidth()
                            .clip(RoundedCornerShape(12.dp))
                            .background(MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.7f))
                            .padding(12.dp)
                    ) {
                        Text(
                            msg.reasoning,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    Spacer(Modifier.height(8.dp))
                }
                MarkdownText(msg.text)
            }
        }
    }
}

@Composable
private fun AssistantStreaming(agent: Agent, text: String, reason: String) {
    Row(Modifier.fillMaxWidth()) {
        AgentAvatar(agent, 30.dp)
        Spacer(Modifier.width(10.dp))
        Column(Modifier.weight(1f)) {
            Text(
                if (text.isEmpty()) "正在想…" else agent.name,
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            Spacer(Modifier.height(6.dp))
            if (text.isEmpty()) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    CircularProgressIndicator(Modifier.size(14.dp), strokeWidth = 2.dp)
                    Spacer(Modifier.width(8.dp))
                    Text(
                        if (reason.isNotEmpty()) "思考中，已写 ${reason.length} 字" else "等待模型返回",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.outline
                    )
                }
            } else {
                MarkdownText(text)
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun AgentPickerSheet(
    agents: List<Agent>,
    current: Agent?,
    onDismiss: () -> Unit,
    onSelect: (Agent) -> Unit,
    onManage: () -> Unit
) {
    ModalBottomSheet(
        onDismissRequest = onDismiss,
        containerColor = MaterialTheme.colorScheme.surface
    ) {
        Column(Modifier.padding(horizontal = 18.dp).padding(bottom = 26.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text("换一个智能体", style = MaterialTheme.typography.headlineSmall)
                Spacer(Modifier.weight(1f))
                Text(
                    "管理",
                    style = MaterialTheme.typography.labelLarge,
                    color = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.clickable(onClick = onManage).padding(8.dp)
                )
            }
            Spacer(Modifier.height(8.dp))
            LazyColumn(Modifier.heightIn(max = 420.dp)) {
                items(agents) { a ->
                    val selected = a.id == current?.id
                    Row(
                        Modifier.fillMaxWidth()
                            .clip(RoundedCornerShape(16.dp))
                            .background(if (selected) MaterialTheme.colorScheme.primaryContainer else Color.Transparent)
                            .clickable { onSelect(a) }
                            .padding(horizontal = 10.dp, vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        AgentAvatar(a, 40.dp)
                        Spacer(Modifier.width(12.dp))
                        Column(Modifier.weight(1f)) {
                            Text(a.name, style = MaterialTheme.typography.titleMedium)
                            Text(
                                a.tagline,
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                        Text(
                            if (a.cloud) "云端" else "本机",
                            style = MaterialTheme.typography.labelSmall,
                            color = if (a.cloud) MaterialTheme.colorScheme.primary
                            else MaterialTheme.colorScheme.secondary
                        )
                    }
                }
            }
        }
    }
}
