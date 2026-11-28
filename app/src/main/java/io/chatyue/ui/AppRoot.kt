package io.chatyue.ui

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ChatBubble
import androidx.compose.material.icons.filled.Person
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.Smartphone
import androidx.compose.material.icons.outlined.ChatBubbleOutline
import androidx.compose.material.icons.outlined.PersonOutline
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.material.icons.outlined.Smartphone
import androidx.compose.material3.DrawerValue
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalDrawerSheet
import androidx.compose.material3.ModalNavigationDrawer
import androidx.compose.material3.Text
import androidx.compose.material3.rememberDrawerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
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
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import io.chatyue.BuildConfig
import io.chatyue.core.Store
import io.chatyue.data.Agent
import io.chatyue.data.AgentRepo
import io.chatyue.theme.DarkPref
import io.chatyue.theme.UiTheme
import io.chatyue.vm.Vm
import kotlinx.coroutines.launch

enum class Tab(val label: String) {
    Chat("对话"), Agents("智能体"), Device("设备"), Settings("设置")
}

private data class NavSpec(val tab: Tab, val icon: ImageVector, val active: ImageVector)

private val NAV = listOf(
    NavSpec(Tab.Chat, Icons.Outlined.ChatBubbleOutline, Icons.Filled.ChatBubble),
    NavSpec(Tab.Agents, Icons.Outlined.PersonOutline, Icons.Filled.Person),
    NavSpec(Tab.Device, Icons.Outlined.Smartphone, Icons.Filled.Smartphone),
    NavSpec(Tab.Settings, Icons.Outlined.Settings, Icons.Filled.Settings)
)

@Composable
fun AppRoot(
    theme: UiTheme,
    dark: DarkPref,
    onThemeChange: (UiTheme) -> Unit,
    onDarkChange: (DarkPref) -> Unit
) {
    val ctx = LocalContext.current
    var onboarded by remember { mutableStateOf(Store.onboarded(ctx)) }
    if (!onboarded) {
        OnboardingScreen(
            theme = theme,
            dark = dark,
            onThemeChange = onThemeChange,
            onDarkChange = onDarkChange,
            onDone = {
                Store.setOnboarded(ctx, true)
                onboarded = true
            }
        )
    } else {
        AppShell(theme, dark, onThemeChange, onDarkChange)
    }
}

@Composable
private fun AppShell(
    theme: UiTheme,
    dark: DarkPref,
    onThemeChange: (UiTheme) -> Unit,
    onDarkChange: (DarkPref) -> Unit
) {
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    val drawer = rememberDrawerState(DrawerValue.Closed)

    var tab by remember { mutableStateOf(Tab.Chat) }
    var editing by remember { mutableStateOf<String?>(null) } // null 表示不在编辑页
    var showAuth by remember { mutableStateOf(false) }
    var sessionTick by remember { mutableIntStateOf(0) }
    var agentId by remember {
        mutableStateOf(Store.lastAgent(ctx) ?: AgentRepo.cloud(ctx).firstOrNull()?.id ?: "")
    }

    val allAgents = remember(sessionTick) { AgentRepo.all(ctx) }
    val current = allAgents.find { it.id == agentId } ?: allAgents.firstOrNull()

    LaunchedEffect(Unit) {
        AgentRepo.seedAvatars(ctx)
        if (Store.cookie(ctx) != null) {
            AgentRepo.refreshCloud(ctx)
            sessionTick++
        }
    }

    BackHandler(enabled = editing != null) { editing = null }
    BackHandler(enabled = editing == null && tab != Tab.Chat) { tab = Tab.Chat }

    val content: @Composable (onMenu: (() -> Unit)?) -> Unit = { onMenu ->
        when (tab) {
            Tab.Chat -> ChatScreen(
                agent = current,
                agents = allAgents,
                onMenu = onMenu,
                onSelectAgent = {
                    agentId = it.id
                    Store.setLastAgent(ctx, it.id)
                },
                onOpenAgents = { tab = Tab.Agents },
                onOpenDevice = { tab = Tab.Device },
                onNeedLogin = { showAuth = true },
                sessionTick = sessionTick
            )
            Tab.Agents -> AgentsScreen(
                agents = allAgents,
                onMenu = onMenu,
                onOpenChat = {
                    agentId = it.id
                    Store.setLastAgent(ctx, it.id)
                    tab = Tab.Chat
                },
                onCreate = { editing = "new" },
                onEdit = { editing = it.id },
                onDelete = { AgentRepo.deleteLocal(ctx, it.id); sessionTick++ }
            )
            Tab.Device -> DeviceScreen(
                onMenu = onMenu,
                onNeedLogin = { showAuth = true },
                agent = current,
                sessionTick = sessionTick
            )
            Tab.Settings -> SettingsScreen(
                onMenu = onMenu,
                theme = theme,
                dark = dark,
                onThemeChange = onThemeChange,
                onDarkChange = onDarkChange,
                onNeedLogin = { showAuth = true },
                onLogout = { sessionTick++ },
                sessionTick = sessionTick
            )
        }
    }

    BoxWithConstraints(Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background)) {
        val wide = maxWidth >= 840.dp
        if (wide) {
            Row(Modifier.fillMaxSize()) {
                SideBar(
                    tab = tab,
                    userName = Store.userName(ctx),
                    onSelect = { tab = it },
                    onAccount = { if (Store.cookie(ctx) == null) showAuth = true else tab = Tab.Settings },
                    modifier = Modifier.width(250.dp).fillMaxHeight()
                )
                Box(Modifier.weight(1f).fillMaxHeight()) { content(null) }
            }
        } else {
            ModalNavigationDrawer(
                drawerState = drawer,
                drawerContent = {
                    ModalDrawerSheet(drawerContainerColor = MaterialTheme.colorScheme.surface) {
                        SideBar(
                            tab = tab,
                            userName = Store.userName(ctx),
                            onSelect = {
                                tab = it
                                scope.launch { drawer.close() }
                            },
                            onAccount = {
                                scope.launch { drawer.close() }
                                if (Store.cookie(ctx) == null) showAuth = true else tab = Tab.Settings
                            },
                            modifier = Modifier.fillMaxHeight()
                        )
                    }
                }
            ) {
                content { scope.launch { drawer.open() } }
            }
        }
    }

    if (editing != null) {
        AgentEditScreen(
            agentId = editing!!,
            onBack = { editing = null },
            onSaved = { agent ->
                agentId = agent.id
                Store.setLastAgent(ctx, agent.id)
                sessionTick++
                editing = null
            }
        )
    }

    if (showAuth) {
        AccountSheet(
            onDismiss = { showAuth = false },
            onDone = {
                showAuth = false
                sessionTick++
                scope.launch { AgentRepo.refreshCloud(ctx) }
            }
        )
    }
}

@Composable
private fun SideBar(
    tab: Tab,
    userName: String,
    onSelect: (Tab) -> Unit,
    onAccount: () -> Unit,
    modifier: Modifier = Modifier
) {
    Column(
        modifier
            .background(MaterialTheme.colorScheme.surface)
            .padding(horizontal = 14.dp, vertical = 22.dp)
    ) {
        Row(Modifier.padding(horizontal = 6.dp), verticalAlignment = Alignment.CenterVertically) {
            Box(
                Modifier.size(40.dp).clip(RoundedCornerShape(13.dp))
                    .background(MaterialTheme.colorScheme.primary),
                contentAlignment = Alignment.Center
            ) {
                Text(
                    "阅",
                    color = MaterialTheme.colorScheme.onPrimary,
                    style = MaterialTheme.typography.titleLarge.copy(fontFamily = FontFamily.Serif)
                )
            }
            Spacer(Modifier.width(10.dp))
            Column {
                Text(
                    "ChatYUE",
                    style = MaterialTheme.typography.titleLarge.copy(fontWeight = FontWeight.SemiBold)
                )
                Text(
                    "概念版 · 4.0",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.outline
                )
            }
        }
        Spacer(Modifier.height(26.dp))
        NAV.forEach { spec ->
            val selected = tab == spec.tab
            Row(
                Modifier.fillMaxWidth()
                    .clip(RoundedCornerShape(14.dp))
                    .background(if (selected) MaterialTheme.colorScheme.primaryContainer else Color.Transparent)
                    .clickable { onSelect(spec.tab) }
                    .padding(horizontal = 14.dp, vertical = 12.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Icon(
                    if (selected) spec.active else spec.icon,
                    contentDescription = spec.tab.label,
                    tint = if (selected) MaterialTheme.colorScheme.onPrimaryContainer else MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.size(20.dp)
                )
                Spacer(Modifier.width(14.dp))
                Text(
                    spec.tab.label,
                    style = MaterialTheme.typography.titleMedium,
                    color = if (selected) MaterialTheme.colorScheme.onPrimaryContainer else MaterialTheme.colorScheme.onSurface
                )
                if (spec.tab == Tab.Device && Vm.state == io.chatyue.vm.VmState.RUNNING) {
                    Spacer(Modifier.weight(1f))
                    Box(Modifier.size(7.dp).clip(RoundedCornerShape(50)).background(MaterialTheme.colorScheme.primary))
                }
            }
        }
        Spacer(Modifier.height(20.dp))
        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
        Spacer(Modifier.height(16.dp))
        Text("本机", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.outline)
        Spacer(Modifier.height(8.dp))
        Text(
            "对话与自建智能体只存在这台设备上。云端通道仅用于模型推理。",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        Spacer(Modifier.height(22.dp))
        Row(
            Modifier.fillMaxWidth().clip(RoundedCornerShape(14.dp))
                .background(MaterialTheme.colorScheme.surfaceVariant)
                .clickable(onClick = onAccount)
                .padding(12.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Box(
                Modifier.size(32.dp).clip(RoundedCornerShape(50))
                    .background(MaterialTheme.colorScheme.primary.copy(alpha = 0.14f)),
                contentAlignment = Alignment.Center
            ) {
                Text(
                    if (userName.isBlank()) "游" else userName.take(1),
                    style = MaterialTheme.typography.labelLarge,
                    color = MaterialTheme.colorScheme.primary
                )
            }
            Spacer(Modifier.width(10.dp))
            Column(Modifier.weight(1f)) {
                Text(
                    if (userName.isBlank()) "未登录" else userName,
                    style = MaterialTheme.typography.titleMedium,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    if (userName.isBlank()) "点击登录云端账号" else "云端账号",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.outline
                )
            }
        }
        Spacer(Modifier.weight(1f))
        Spacer(Modifier.height(18.dp))
        Text(
            "v${BuildConfig.VERSION_NAME} · arm64",
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.outline
        )
    }
}
