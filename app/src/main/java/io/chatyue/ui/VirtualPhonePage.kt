package io.chatyue.ui

import android.view.ViewGroup
import android.widget.FrameLayout
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import io.chatyue.engine.VmController
import io.chatyue.engine.VmSurface
import io.twoyi.utils.RomManager
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

@Composable
fun VirtualPhonePage(onOpenDrawer: () -> Unit) {
    val ctx = LocalContext.current
    val phase = remember { mutableStateOf("idle") } // idle / extracting / booting / running / failed
    val scope = rememberCoroutineScope()

    fun boot() {
        if (phase.value == "extracting" || phase.value == "booting") return
        phase.value = "extracting"
        scope.launch {
            val ok = withContext(Dispatchers.IO) {
                val romExist = RomManager.romExist(ctx)
                val needsUpgrade = RomManager.needsUpgrade(ctx)
                RomManager.extractRootfs(ctx, romExist, needsUpgrade, false)
                RomManager.initRootfs(ctx)
                romExist || needsUpgrade || RomManager.romExist(ctx)
            }
            if (!ok) {
                phase.value = "failed"
                return@launch
            }
            // 进入 booting 后 UI 会挂载 SurfaceView，surfaceCreated 里调用 Renderer.init 真正启动容器
            phase.value = "booting"
            val booted = VmController.waitBoot(30)
            phase.value = if (booted) "running" else "failed"
        }
    }

    Scaffold(topBar = { TopBar("两仪虚拟机", onOpenDrawer) }) { pad ->
        Column(Modifier.fillMaxSize().padding(pad)) {
            when (phase.value) {
                "idle", "failed" -> {
                    Column(Modifier.padding(16.dp)) {
                        Text("在本机本地运行 Android 容器（twoyi 引擎 + 官方 ROM）。", style = MaterialTheme.typography.bodyMedium)
                        Spacer(Modifier.height(12.dp))
                        Text("首次启动会解压约 200MB 的 rootfs，可能需要 1-2 分钟。", style = MaterialTheme.typography.bodySmall)
                        if (phase.value == "failed") {
                            Spacer(Modifier.height(12.dp))
                            Text("启动超时或失败，请重试。", color = MaterialTheme.colorScheme.error)
                        }
                        Spacer(Modifier.height(20.dp))
                        Button(onClick = { boot() }) { Text(if (phase.value == "failed") "重试启动" else "启动虚拟机") }
                    }
                }
                "extracting" -> Text("正在解压 ROM…", Modifier.padding(16.dp))
                "booting", "running" -> {
                    Text(
                        if (phase.value == "booting") "容器启动中，请稍候…" else "容器运行中",
                        Modifier.padding(horizontal = 16.dp, vertical = 8.dp),
                        style = MaterialTheme.typography.bodySmall
                    )
                    AndroidView(
                        modifier = Modifier.weight(1f).fillMaxSize(),
                        factory = { c ->
                            FrameLayout(c).apply {
                                layoutParams = ViewGroup.LayoutParams(
                                    ViewGroup.LayoutParams.MATCH_PARENT,
                                    ViewGroup.LayoutParams.MATCH_PARENT
                                )
                            }
                        },
                        update = { container ->
                            if (container.childCount == 0) {
                                val surface = VmSurface(ctx)
                                container.addView(
                                    surface,
                                    ViewGroup.LayoutParams(
                                        ViewGroup.LayoutParams.MATCH_PARENT,
                                        ViewGroup.LayoutParams.MATCH_PARENT
                                    )
                                )
                            }
                        }
                    )
                    Row(Modifier.padding(8.dp)) {
                        Button(onClick = { VmController.home() }) { Text("Home") }
                        Spacer(Modifier.width(8.dp))
                        Button(onClick = { VmController.back() }) { Text("返回") }
                        Spacer(Modifier.width(8.dp))
                        Button(onClick = { VmController.recents() }) { Text("多任务") }
                    }
                }
            }
        }
    }
}
