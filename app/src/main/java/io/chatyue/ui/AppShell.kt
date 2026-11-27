package io.chatyue.ui

import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Chat
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.Person
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.Smartphone
import androidx.compose.material3.DrawerValue
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalDrawerSheet
import androidx.compose.material3.ModalNavigationDrawer
import androidx.compose.material3.NavigationDrawerItem
import androidx.compose.material3.NavigationDrawerItemDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.rememberDrawerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.unit.dp
import androidx.navigation.NavHostController
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.rememberNavController
import io.chatyue.R
import io.chatyue.theme.DarkPref
import io.chatyue.theme.UiTheme
import kotlinx.coroutines.launch

private data class DrawerItem(val route: String, val label: String, val icon: ImageVector)

@Composable
fun AppShell(
    onThemeChange: (UiTheme) -> Unit,
    onDarkChange: (DarkPref) -> Unit
) {
    val nav = rememberNavController()
    val drawer = rememberDrawerState(DrawerValue.Closed)
    val scope = rememberCoroutineScope()

    val items = listOf(
        DrawerItem("home", "首页", Icons.Filled.Home),
        DrawerItem("agents", "智能体", Icons.Filled.Person),
        DrawerItem("chats", "本地聊天", Icons.Filled.Chat),
        DrawerItem("vm", "两仪虚拟机", Icons.Filled.Smartphone),
        DrawerItem("settings", "设置", Icons.Filled.Settings)
    )

    ModalNavigationDrawer(
        drawerState = drawer,
        drawerContent = {
            ModalDrawerSheet(modifier = Modifier.width(280.dp)) {
                Column(Modifier.padding(16.dp)) {
                    Image(
                        painter = painterResource(R.mipmap.ic_launcher),
                        contentDescription = null,
                        modifier = Modifier.size(56.dp)
                    )
                    Spacer(Modifier.height(12.dp))
                    Text("ChatYUE", style = MaterialTheme.typography.headlineSmall)
                    Text("概念版 · Android 12+", style = MaterialTheme.typography.bodySmall)
                }
                HorizontalDivider()
                Spacer(Modifier.height(8.dp))
                items.forEach { item ->
                    NavigationDrawerItem(
                        icon = { Icon(item.icon, contentDescription = null) },
                        label = { Text(item.label) },
                        selected = false,
                        onClick = {
                            scope.launch { drawer.close() }
                            nav.navigate(item.route) {
                                popUpTo("home") { inclusive = false }
                                launchSingleTop = true
                            }
                        },
                        modifier = Modifier.padding(NavigationDrawerItemDefaults.ItemPadding)
                    )
                }
            }
        }
    ) {
        Box(Modifier.fillMaxSize()) {
            AppNavHost(
                nav = nav,
                onOpenDrawer = { scope.launch { drawer.open() } },
                onThemeChange = onThemeChange,
                onDarkChange = onDarkChange
            )
        }
    }
}

@Composable
private fun AppNavHost(
    nav: NavHostController,
    onOpenDrawer: () -> Unit,
    onThemeChange: (UiTheme) -> Unit,
    onDarkChange: (DarkPref) -> Unit
) {
    NavHost(nav, startDestination = "home") {
        composable("home") { HomePage(onOpenDrawer, onNavigate = { nav.navigate(it) }) }
        composable("agents") { AgentsPage(onOpenDrawer, onOpenAgent = { nav.navigate("agent/$it") }, onCreate = { nav.navigate("agent/new") }) }
        composable("agent/{id}") { back ->
            AgentEditPage(back.arguments?.getString("id") ?: "new", onBack = { nav.popBackStack() })
        }
        composable("chats") { ChatsPage(onOpenDrawer, onOpenChat = { nav.navigate("chat/$it") }) }
        composable("chat/{id}") { back ->
            ChatPage(back.arguments?.getString("id") ?: "", onBack = { nav.popBackStack() })
        }
        composable("vm") { VirtualPhonePage(onOpenDrawer) }
        composable("settings") { SettingsPage(onOpenDrawer, onThemeChange, onDarkChange) }
    }
}
