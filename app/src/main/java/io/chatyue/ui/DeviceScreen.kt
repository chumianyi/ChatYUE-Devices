package io.chatyue.ui

import android.view.ViewGroup
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ArrowBackIosNew
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Smartphone
import androidx.compose.material.icons.filled.Square
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import io.chatyue.core.Store
import io.chatyue.data.Agent
import io.chatyue.vm.PhoneActor
import io.chatyue.vm.PhoneStep
import io.chatyue.vm.Vm
import io.chatyue.vm.VmInput
import io.chatyue.vm.VmState
import io.chatyue.vm.VmSurfaceView
import io.twoyi.utils.RomManager
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File

@Composable
fun DeviceScreen(
    onMenu: (() -> Unit)?,
    onNeedLogin: () -> Unit,
    agent: Agent?,
    sessionTick: Int
) {
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    val steps = remember { mutableStateListOf<PhoneStep>() }
    var task by remember { mutableStateOf("") }
    var busyText by remember { mutableStateOf("") }
    var result by remember { mutableStateOf("") }
    var showLog by remember { mutableStateOf(false) }
    var logText by remember { mutableStateOf("") }

    val main = remember { android.os.Handler(android.os.Looper.getMainLooper()) }
    val actor = remember {
        PhoneActor(
            ctx = ctx,
            scope = scope,
            onStep = { step ->
                main.post {
                    steps.add(0, step)
                    while (steps.size > 24) steps.removeAt(steps.size - 1)
                }
            },
            onBusy = { text -> main.post { busyText = text } },
            onDone = { text, ok ->
                main.post {
                    result = text
                    busyText = ""
                    if (!ok) showLog = true
                }
            }
        )
    }

    val activity = ctx as? android.app.Activity
    DisposableEffect(Unit) {
        if (activity != null) Vm.keepAwake(activity)
        onDispose {
            actor.stop()
            if (activity != null) Vm.allowSleep(activity)
        }
    }

    LaunchedEffect(Vm.state) {
        if (Vm.state == VmState.RUNNING) {
            busyText = ""
        }
    }

    fun boot() {
        if (Vm.state == VmState.EXTRACTING || Vm.state == VmState.BOOTING) return
        Vm.resetError()
        result = ""
        scope.launch {
            val ok = withContext(Dispatchers.IO) { Vm.prepare(ctx) }
            if (!ok) return@launch
            Vm.markBooting()
            delay(200)
            withContext(Dispatchers.IO) { Vm.awaitBoot(90) }
        }
    }

    fun run(taskText: String) {
        if (Vm.state != VmState.RUNNING) {
            result = "容器还没起来，先启动它。"
            return
        }
        if (Store.cookie(ctx) == null) {
            onNeedLogin()
            return
        }
        if (taskText.isBlank()) {
            result = "写下要它做的事。"
            return
        }
        steps.clear()
        result = ""
        actor.start(taskText.trim())
    }

    Column(Modifier.fillMaxSize().imePadding()) {
        PageHeader(
            title = "设备",
            subtitle = when (Vm.state) {
                VmState.IDLE -> "两仪容器 · 未启动"
                VmState.EXTRACTING -> "正在准备系统镜像"
                VmState.BOOTING -> "容器启动中"
                VmState.RUNNING -> "容器运行中 · 本机"
                VmState.SUSPENDED -> "容器在后台 · 画面已脱离"
                VmState.FAILED -> "启动失败"
            },
            onMenu = onMenu,
            actions = {
                if (Vm.state == VmState.RUNNING) {
                    IconButton(onClick = { VmInput.back() }) {
                        Icon(Icons.Filled.ArrowBackIosNew, contentDescription = "返回", modifier = Modifier.size(17.dp))
                    }
                    IconButton(onClick = { VmInput.home() }) {
                        Icon(Icons.Filled.Home, contentDescription = "主屏", modifier = Modifier.size(19.dp))
                    }
                    IconButton(onClick = { VmInput.recents() }) {
                        Icon(Icons.Filled.Square, contentDescription = "多任务", modifier = Modifier.size(15.dp))
                    }
                }
            }
        )

        BoxWithConstraints(
            Modifier.weight(1f).fillMaxWidth()
                .padding(horizontal = 14.dp, vertical = 6.dp)
                .clip(RoundedCornerShape(30.dp))
                .background(Color(0xFF0C0F0E)),
            contentAlignment = Alignment.Center
        ) {
            when (Vm.state) {
                VmState.IDLE, VmState.FAILED -> IdleStage(
                    failed = Vm.state == VmState.FAILED,
                    error = Vm.error,
                    showLog = showLog,
                    logText = logText,
                    onToggleLog = {
                        showLog = !showLog
                        if (showLog) logText = Vm.logTail(ctx)
                    },
                    onBoot = { boot() },
                    onCopyHint = {
                        val cm = ctx.getSystemService(android.content.Context.CLIPBOARD_SERVICE) as android.content.ClipboardManager
                        cm.setPrimaryClip(
                            android.content.ClipData.newPlainText(
                                "ChatYUE",
                                "adb shell settings put global settings_enable_monitor_phantom_procs false"
                            )
                        )
                    },
                    romSize = remember(Vm.state) { folderSize(RomManager.getRootfsDir(ctx)) }
                )
                VmState.EXTRACTING -> BootingStage(status = Vm.status)
                VmState.SUSPENDED -> SuspendedStage(onResume = { Vm.resume() })
                VmState.BOOTING, VmState.RUNNING -> {
                    val phoneModifier = Modifier
                        .fillMaxHeight(0.97f)
                        .aspectRatio(9f / 19.5f)
                        .clip(RoundedCornerShape(24.dp))
                        .border(1.dp, Color.White.copy(alpha = 0.10f), RoundedCornerShape(24.dp))
                    AndroidView(
                        factory = { c ->
                            VmSurfaceView(c).apply {
                                layoutParams = ViewGroup.LayoutParams(
                                    ViewGroup.LayoutParams.MATCH_PARENT,
                                    ViewGroup.LayoutParams.MATCH_PARENT
                                )
                            }
                        },
                        modifier = phoneModifier
                    )
                    if (Vm.state == VmState.BOOTING) {
                        Box(
                            Modifier.fillMaxSize()
                                .background(Color.Black.copy(alpha = 0.35f)),
                            contentAlignment = Alignment.Center
                        ) {
                            BootingStage(status = Vm.status)
                        }
                    } else {
                        Box(
                            Modifier.align(Alignment.TopStart).padding(14.dp)
                                .clip(RoundedCornerShape(50))
                                .background(Color.Black.copy(alpha = 0.45f))
                                .padding(horizontal = 10.dp, vertical = 5.dp)
                        ) {
                            Text(
                                if (busyText.isNotEmpty()) busyText else "AI 可以看到这块屏幕",
                                style = MaterialTheme.typography.labelSmall,
                                color = Color.White.copy(alpha = 0.85f)
                            )
                        }
                    }
                }
            }
        }

        Column(
            Modifier.fillMaxWidth()
                .padding(horizontal = 14.dp)
                .padding(top = 4.dp, bottom = 10.dp)
        ) {
            if (Vm.state != VmState.RUNNING) {
                Row(Modifier.fillMaxWidth().padding(vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        if (Vm.state == VmState.SUSPENDED)
                            "容器还在后台跑，接回画面才能让智能体继续操作。"
                        else "启动容器后才能让智能体接管。镜像只解压到本机应用目录。",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.weight(1f)
                    )
                    when (Vm.state) {
                        VmState.IDLE, VmState.FAILED -> YueTextButton("启动") { boot() }
                        VmState.SUSPENDED -> YueTextButton("接回画面") { Vm.resume() }
                        else -> Unit
                    }
                }
                return@Column
            }

            Row(verticalAlignment = Alignment.CenterVertically) {
                if (agent != null) AgentAvatar(agent, 30.dp)
                Spacer(Modifier.width(8.dp))
                Text(
                    agent?.name ?: "智能体",
                    style = MaterialTheme.typography.titleMedium
                )
                Spacer(Modifier.width(8.dp))
                Text(
                    if (busyText.isNotEmpty()) busyText else "读屏识元素，自己动手点",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Spacer(Modifier.weight(1f))
                if (actor.running) {
                    Row(
                        Modifier.clip(RoundedCornerShape(50))
                            .background(MaterialTheme.colorScheme.errorContainer.copy(alpha = 0.6f))
                            .clickable { actor.stop() }
                            .padding(horizontal = 12.dp, vertical = 6.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Icon(
                            Icons.Filled.Close,
                            contentDescription = null,
                            modifier = Modifier.size(13.dp),
                            tint = MaterialTheme.colorScheme.onErrorContainer
                        )
                        Spacer(Modifier.width(4.dp))
                        Text(
                            "停止",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onErrorContainer
                        )
                    }
                } else {
                    Row(
                        Modifier.clip(RoundedCornerShape(50))
                            .background(MaterialTheme.colorScheme.primary)
                            .clickable { run(task) }
                            .padding(horizontal = 12.dp, vertical = 6.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Icon(
                            Icons.Filled.PlayArrow,
                            contentDescription = null,
                            modifier = Modifier.size(14.dp),
                            tint = MaterialTheme.colorScheme.onPrimary
                        )
                        Spacer(Modifier.width(3.dp))
                        Text(
                            "执行",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onPrimary
                        )
                    }
                }
            }

            Spacer(Modifier.height(8.dp))
            Row(verticalAlignment = Alignment.CenterVertically) {
                OutlinedTextField(
                    value = task,
                    onValueChange = { task = it },
                    placeholder = { Text("例如：打开设置，把屏幕亮度调到最高", style = MaterialTheme.typography.bodySmall) },
                    modifier = Modifier.weight(1f).heightIn(min = 46.dp, max = 96.dp),
                    shape = RoundedCornerShape(16.dp),
                    maxLines = 3
                )
            }

            if (steps.isNotEmpty() || result.isNotEmpty()) {
                Spacer(Modifier.height(6.dp))
                LazyColumn(Modifier.fillMaxWidth().heightIn(max = 168.dp)) {
                    if (result.isNotEmpty()) {
                        item {
                            Text(
                                result,
                                style = MaterialTheme.typography.bodySmall,
                                color = if (result.contains("失败") || result.contains("无法")) MaterialTheme.colorScheme.error
                                else MaterialTheme.colorScheme.onSurface,
                                modifier = Modifier.padding(vertical = 4.dp)
                            )
                        }
                    }
                    itemsIndexed(steps) { index, step ->
                        Row(
                            Modifier.fillMaxWidth().padding(vertical = 3.dp),
                            verticalAlignment = Alignment.Top
                        ) {
                            if (step.thumb != null) {
                                androidx.compose.foundation.Image(
                                    bitmap = step.thumb.asImageBitmap(),
                                    contentDescription = null,
                                    modifier = Modifier.size(width = 34.dp, height = 60.dp)
                                        .clip(RoundedCornerShape(4.dp))
                                )
                                Spacer(Modifier.width(8.dp))
                            }
                            Column(Modifier.weight(1f)) {
                                Text(
                                    "第 ${step.index + 1} 步 · ${step.action}",
                                    style = MaterialTheme.typography.labelMedium,
                                    color = MaterialTheme.colorScheme.onSurface
                                )
                                if (step.thought.isNotBlank()) {
                                    Text(
                                        step.thought,
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        maxLines = 2,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                                if (step.error.isNotBlank()) {
                                    Text(
                                        step.error,
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.error
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun IdleStage(
    failed: Boolean,
    error: String,
    showLog: Boolean,
    logText: String,
    onToggleLog: () -> Unit,
    onBoot: () -> Unit,
    onCopyHint: () -> Unit,
    romSize: Long
) {
    Column(
        Modifier.fillMaxWidth().padding(horizontal = 26.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Box(
            Modifier.size(58.dp).clip(RoundedCornerShape(18.dp))
                .background(Color.White.copy(alpha = 0.06f)),
            contentAlignment = Alignment.Center
        ) {
            Icon(
                Icons.Filled.Smartphone,
                contentDescription = null,
                tint = Color.White.copy(alpha = 0.7f),
                modifier = Modifier.size(26.dp)
            )
        }
        Spacer(Modifier.height(16.dp))
        Text(
            if (failed) "容器没有起来" else "一台跑在这里的手机",
            style = MaterialTheme.typography.headlineSmall,
            color = Color.White
        )
        Spacer(Modifier.height(8.dp))
        Text(
            error.ifEmpty {
                "两仪引擎 + 官方系统镜像，开机后这块屏幕就是一个完整 Android。\n智能体可以看见画面、点击和滑动。"
            },
            style = MaterialTheme.typography.bodySmall,
            color = Color.White.copy(alpha = 0.62f),
            textAlign = androidx.compose.ui.text.style.TextAlign.Center
        )
        if (romSize > 0) {
            Spacer(Modifier.height(8.dp))
            Text(
                "已解压镜像 " + (romSize / 1024 / 1024) + " MB",
                style = MaterialTheme.typography.labelSmall,
                color = Color.White.copy(alpha = 0.4f)
            )
        }
        Spacer(Modifier.height(22.dp))
        Row(
            Modifier.clip(RoundedCornerShape(50))
                .background(Color.White)
                .clickable(onClick = onBoot)
                .padding(horizontal = 22.dp, vertical = 11.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Icon(Icons.Filled.PlayArrow, contentDescription = null, tint = Color(0xFF10201E), modifier = Modifier.size(17.dp))
            Spacer(Modifier.width(6.dp))
            Text(
                if (failed) "重新启动" else "启动容器",
                style = MaterialTheme.typography.labelLarge,
                color = Color(0xFF10201E)
            )
        }
        if (failed) {
            Spacer(Modifier.height(12.dp))
            Text(
                if (showLog) "收起日志" else "查看容器日志",
                style = MaterialTheme.typography.labelSmall,
                color = Color.White.copy(alpha = 0.55f),
                modifier = Modifier.clickable(onClick = onToggleLog).padding(4.dp)
            )
            Spacer(Modifier.height(10.dp))
            Text(
                "Android 12 以上若反复开机失败：解锁开发者选项后执行\n" +
                    "adb shell settings put global settings_enable_monitor_phantom_procs false\n" +
                    "（点此复制）",
                style = MaterialTheme.typography.labelSmall,
                color = Color.White.copy(alpha = 0.5f),
                textAlign = androidx.compose.ui.text.style.TextAlign.Center,
                modifier = Modifier.clickable(onClick = onCopyHint).padding(horizontal = 8.dp)
            )
            if (showLog) {
                Text(
                    logText.ifBlank { "没有读到内核日志。" },
                    style = MaterialTheme.typography.labelSmall.copy(
                        fontFamily = androidx.compose.ui.text.font.FontFamily.Monospace
                    ),
                    color = Color.White.copy(alpha = 0.6f),
                    modifier = Modifier.heightIn(max = 120.dp).padding(top = 6.dp)
                )
            }
        }
    }
}

@Composable
private fun SuspendedStage(onResume: () -> Unit) {
    Column(horizontalAlignment = Alignment.CenterHorizontally) {
        Icon(
            Icons.Filled.Smartphone,
            contentDescription = null,
            tint = Color.White.copy(alpha = 0.55f),
            modifier = Modifier.size(30.dp)
        )
        Spacer(Modifier.height(12.dp))
        Text("容器在后台运行", style = MaterialTheme.typography.titleMedium, color = Color.White.copy(alpha = 0.85f))
        Spacer(Modifier.height(6.dp))
        Text(
            "离开设备页时释放了渲染窗口，进程还在。接回画面不会重新开机。",
            style = MaterialTheme.typography.bodySmall,
            color = Color.White.copy(alpha = 0.5f),
            textAlign = androidx.compose.ui.text.style.TextAlign.Center
        )
        Spacer(Modifier.height(18.dp))
        Row(
            Modifier.clip(RoundedCornerShape(50))
                .background(Color.White)
                .clickable(onClick = onResume)
                .padding(horizontal = 22.dp, vertical = 10.dp)
        ) {
            Text("接回画面", style = MaterialTheme.typography.labelLarge, color = Color(0xFF10201E))
        }
    }
}

@Composable
private fun BootingStage(status: String) {
    Column(horizontalAlignment = Alignment.CenterHorizontally) {
        CircularProgressIndicator(
            Modifier.size(28.dp),
            strokeWidth = 2.dp,
            color = Color.White.copy(alpha = 0.8f)
        )
        Spacer(Modifier.height(14.dp))
        Text(status, style = MaterialTheme.typography.bodySmall, color = Color.White.copy(alpha = 0.7f))
    }
}
