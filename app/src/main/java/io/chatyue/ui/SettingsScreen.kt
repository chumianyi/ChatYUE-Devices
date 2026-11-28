package io.chatyue.ui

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
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.layout.heightIn
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import io.chatyue.BuildConfig
import io.chatyue.core.Store
import io.chatyue.data.AgentRepo
import io.chatyue.theme.DarkPref
import io.chatyue.theme.UiTheme
import io.chatyue.vm.Vm
import io.chatyue.vm.VmState
import io.twoyi.utils.RomManager
import java.io.File
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

@Composable
fun SettingsScreen(
    onMenu: (() -> Unit)?,
    theme: UiTheme,
    dark: DarkPref,
    onThemeChange: (UiTheme) -> Unit,
    onDarkChange: (DarkPref) -> Unit,
    onNeedLogin: () -> Unit,
    onLogout: () -> Unit,
    sessionTick: Int
) {
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    var confirmClear by remember { mutableStateOf(false) }
    var clearing by remember { mutableStateOf(false) }
    var romSize by remember { mutableLongStateOf(0L) }
    var refreshing by remember { mutableStateOf(false) }
    var message by remember { mutableStateOf("") }
    var showLicense by remember { mutableStateOf(false) }
    var licenseText by remember { mutableStateOf("") }

    LaunchedEffect(sessionTick, clearing) {
        romSize = withContext(Dispatchers.IO) { folderSize(RomManager.getRootfsDir(ctx)) }
    }

    Column(Modifier.fillMaxSize()) {
        PageHeader(title = "设置", subtitle = "外观、账号与本机容器", onMenu = onMenu)
        Column(
            Modifier.fillMaxSize().verticalScroll(rememberScrollState())
                .padding(horizontal = 16.dp).padding(bottom = 28.dp)
        ) {
            SectionLabel("外观")
            YueCard(padding = androidx.compose.foundation.layout.PaddingValues(14.dp)) {
                ThemeRow(
                    title = "Material 3",
                    desc = "纸感、衬线标题、青与朱",
                    selected = theme == UiTheme.M3,
                    colors = listOf(0xFFF6F2E9, 0xFF2E4B4A, 0xFF9C4A3C)
                ) { onThemeChange(UiTheme.M3) }
                Spacer(Modifier.height(12.dp))
                ThemeRow(
                    title = "Miuix",
                    desc = "澎湃的大圆角与高饱和蓝",
                    selected = theme == UiTheme.MIUIX,
                    colors = listOf(0xFFF2F3F7, 0xFF2F6BD8, 0xFF14161A)
                ) { onThemeChange(UiTheme.MIUIX) }
            }
            Spacer(Modifier.height(12.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Pill("跟随系统", dark == DarkPref.SYSTEM, Modifier.weight(1f)) { onDarkChange(DarkPref.SYSTEM) }
                Pill("浅色", dark == DarkPref.LIGHT, Modifier.weight(1f)) { onDarkChange(DarkPref.LIGHT) }
                Pill("深色", dark == DarkPref.DARK, Modifier.weight(1f)) { onDarkChange(DarkPref.DARK) }
            }

            Spacer(Modifier.height(20.dp))
            SectionLabel("账号")
            val cookie = Store.cookie(ctx)
            YueCard(padding = androidx.compose.foundation.layout.PaddingValues(16.dp)) {
                if (cookie == null) {
                    Text("还没有登录", style = MaterialTheme.typography.titleMedium)
                    Spacer(Modifier.height(4.dp))
                    Text(
                        "云端智能体和视觉模型需要账号。自建智能体始终只在本机。",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Spacer(Modifier.height(12.dp))
                    YueButton("登录 / 注册", Modifier.fillMaxWidth(), onClick = onNeedLogin)
                } else {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Box(
                            Modifier.size(40.dp).clip(CircleShape)
                                .background(MaterialTheme.colorScheme.primary.copy(alpha = 0.14f)),
                            contentAlignment = Alignment.Center
                        ) {
                            Text(
                                Store.userName(ctx).take(1).ifBlank { "友" },
                                style = MaterialTheme.typography.titleMedium,
                                color = MaterialTheme.colorScheme.primary
                            )
                        }
                        Spacer(Modifier.width(12.dp))
                        Column(Modifier.weight(1f)) {
                            Text(
                                Store.userName(ctx).ifBlank { "已登录" },
                                style = MaterialTheme.typography.titleMedium
                            )
                            Text(
                                "云端会话保留 30 天",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.outline
                            )
                        }
                        YueTextButton("退出") {
                            scope.launch {
                                withContext(Dispatchers.IO) {
                                    Store.cookie(ctx)?.let { io.chatyue.net.Cloud.logout(it) }
                                }
                                Store.clearSession(ctx)
                                onLogout()
                            }
                        }
                    }
                    Spacer(Modifier.height(10.dp))
                    DividerLine()
                    Spacer(Modifier.height(10.dp))
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(
                            "同步云端智能体目录与头像",
                            style = MaterialTheme.typography.bodyMedium,
                            modifier = Modifier.weight(1f)
                        )
                        YueTextButton(if (refreshing) "同步中…" else "同步", enabled = !refreshing) {
                            refreshing = true
                            scope.launch {
                                val ok = AgentRepo.refreshCloud(ctx)
                                message = if (ok) "云端目录已更新" else "同步失败，稍后再试"
                                refreshing = false
                            }
                        }
                    }
                }
                if (message.isNotEmpty()) {
                    Spacer(Modifier.height(8.dp))
                    Text(message, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.primary)
                }
            }

            Spacer(Modifier.height(20.dp))
            SectionLabel("本机容器")
            YueCard(padding = androidx.compose.foundation.layout.PaddingValues(16.dp)) {
                InfoRow("引擎", "虚拟化 0.5.4（twoyi）")
                InfoRow("架构", "arm64-v8a")
                InfoRow("镜像占用", if (romSize > 0) "${romSize / 1024 / 1024} MB" else "尚未解压")
                InfoRow("状态", when (Vm.state) {
                    VmState.IDLE -> "未启动"
                    VmState.EXTRACTING -> "解压中"
                    VmState.BOOTING -> "启动中"
                    VmState.RUNNING -> "运行中"
                    VmState.SUSPENDED -> "后台运行"
                    VmState.FAILED -> "启动失败"
                })
                Spacer(Modifier.height(8.dp))
                DividerLine()
                Spacer(Modifier.height(10.dp))
                Text(
                    "镜像来自 twoyi 官方 ROM，解压在应用私有目录；屏幕帧只在本机与视觉模型之间传递，不落服务端。",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Spacer(Modifier.height(10.dp))
                YueTextButton("清理已解压镜像", enabled = Vm.state != VmState.RUNNING && Vm.state != VmState.SUSPENDED && !clearing) {
                    confirmClear = true
                }
            }

            Spacer(Modifier.height(20.dp))
            SectionLabel("关于")
            YueCard(padding = androidx.compose.foundation.layout.PaddingValues(16.dp)) {
                InfoRow("版本", BuildConfig.VERSION_NAME + " · " + BuildConfig.VERSION_CODE)
                InfoRow("最低系统", "Android 15（API 35）")
                InfoRow("编译目标", "API 37 / arm64")
                Spacer(Modifier.height(8.dp))
                Text(
                    "概念版 4.1。没有演示按钮，也没有占位页面：每个入口都接到真实实现。",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Spacer(Modifier.height(14.dp))
                DividerLine()
                Spacer(Modifier.height(12.dp))
                Text("开源致谢", style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.onSurface)
                Spacer(Modifier.height(6.dp))
                Text(
                    "本机虚拟化容器基于 twoyi（作者 weishu）构建，启动初始化页面与引擎桥接沿用其设计。\n" +
                        "twoyi 以 MPL-2.0 协议开源，本产品保留其版权声明与协议全文，并遵循同一协议。",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Spacer(Modifier.height(8.dp))
                YueTextButton("查看 MPL-2.0 协议全文") {
                    if (licenseText.isEmpty()) {
                        licenseText = ctx.assets.open("license/MPL-2.0.txt")
                            .bufferedReader().use { it.readText() }
                    }
                    showLicense = true
                }
            }
            Spacer(Modifier.height(26.dp))
            Text(
                "ChatYUE · 本机优先",
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.outline,
                modifier = Modifier.fillMaxWidth().padding(bottom = 10.dp),
                textAlign = androidx.compose.ui.text.style.TextAlign.Center
            )
        }
    }

    if (showLicense) {
        AlertDialog(
            onDismissRequest = { showLicense = false },
            title = { Text("Mozilla Public License 2.0") },
            text = {
                Text(
                    licenseText,
                    style = MaterialTheme.typography.labelSmall,
                    modifier = Modifier.heightIn(max = 420.dp).verticalScroll(rememberScrollState())
                )
            },
            confirmButton = { TextButton(onClick = { showLicense = false }) { Text("关闭") } }
        )
    }

    if (confirmClear) {
        AlertDialog(
            onDismissRequest = { confirmClear = false },
            title = { Text("清理容器镜像？") },
            text = { Text("会删除已解压的系统目录，下次启动需要重新解压约 200MB。聊天记录与智能体不受影响。") },
            confirmButton = {
                TextButton(onClick = {
                    confirmClear = false
                    clearing = true
                    scope.launch {
                        withContext(Dispatchers.IO) {
                            deleteDir(RomManager.getRootfsDir(ctx))
                        }
                        romSize = 0
                        clearing = false
                        Vm.resetError()
                    }
                }) { Text("清理") }
            },
            dismissButton = {
                TextButton(onClick = { confirmClear = false }) { Text("取消") }
            }
        )
    }
}

@Composable
private fun ThemeRow(
    title: String,
    desc: String,
    selected: Boolean,
    colors: List<Long>,
    onClick: () -> Unit
) {
    Row(
        Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp)).clickable(onClick = onClick)
            .padding(vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            colors.forEach { c ->
                Box(
                    Modifier.size(16.dp).clip(CircleShape).background(Color(c))
                )
            }
        }
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f)) {
            Text(title, style = MaterialTheme.typography.titleMedium)
            Text(desc, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        if (selected) {
            Icon(
                Icons.Filled.Check,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.primary,
                modifier = Modifier.size(18.dp)
            )
        }
    }
}

private fun deleteDir(dir: File) {
    try {
        if (dir.exists()) dir.deleteRecursively()
    } catch (_: Throwable) {
    }
}
