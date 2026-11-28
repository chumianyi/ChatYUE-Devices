/*
 * 初始化页面视觉与流程复刻自 twoyi（io.twoyi.Render2Activity / BootLogTexture /
 * LoadingAnimationView），遵循原项目 MPL-2.0 协议。原始版权归 weishu 及 twoyi 贡献者：
 *   https://github.com/twoyi/twoyi
 * 本文件是该初始化页面在 Jetpack Compose 下的实现，"两仪"品牌在本产品中显示为"虚拟化"。
 *
 * This Source Code Form is subject to the terms of the Mozilla Public
 * License, v. 2.0. If a copy of the MPL was not distributed with this
 * file, You can obtain one at https://mozilla.org/MPL/2.0/.
 */
package io.chatyue.ui

import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import io.chatyue.vm.Vm
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext

/** twoyi 原版加载环的四色（Google 红 / 蓝 / 绿 / 黄），来自 ac_render.xml。 */
private val RingColors = listOf(
    Color(0xFFDB4437), // lav_google_red
    Color(0xFF4285F4), // lav_google_blue
    Color(0xFF0F9D58), // lav_google_green
    Color(0xFFF4B400)  // lav_google_yellow
)

/**
 * 初始化页面：黑底 + 旋转四色环 + 滚动启动日志 + 分阶段提示。
 * 文案与 twoyi 原版 strings.xml 对应，仅把品牌"两仪"替换为"虚拟化"。
 */
@Composable
fun BootScreen(status: String) {
    val ctx = LocalContext.current

    // 四段式提示：对应 extracting_tips / first_boot_tips / first_boot_tips2 / first_boot_tips3
    var tipIndex by remember { mutableStateOf(0) }
    LaunchedEffect(Unit) {
        delay(5_000); tipIndex = 1
        delay(5_000); tipIndex = 2
        delay(5_000); tipIndex = 3
    }
    val tips = listOf(
        "虚拟化正在初始化系统…",
        "第一次初始化时间较长，请耐心等待…",
        "初始化过程一切正常，请继续等待…",
        "初始化即将完成，请稍等…"
    )

    // 真实的容器内核日志尾部，来自 Vm.logTail（读取 last_kmsg / kmsg）
    var log by remember { mutableStateOf("") }
    LaunchedEffect(Unit) {
        while (true) {
            log = withContext(Dispatchers.IO) { Vm.logTail(ctx, 12) }
            delay(700)
        }
    }

    val spin by rememberInfiniteTransition(label = "boot-ring").animateFloat(
        initialValue = 0f,
        targetValue = 360f,
        animationSpec = infiniteRepeatable(
            animation = tween(1400, easing = LinearEasing),
            repeatMode = RepeatMode.Restart
        ),
        label = "spin"
    )

    Box(Modifier.fillMaxSize()) {
        Column(
            Modifier.fillMaxSize(),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Spacer(Modifier.height(28.dp))
            Text(
                tips[tipIndex.coerceIn(0, tips.lastIndex)],
                style = MaterialTheme.typography.titleMedium,
                color = Color.White.copy(alpha = 0.92f),
                textAlign = TextAlign.Center
            )
            Spacer(Modifier.height(4.dp))
            Text(
                status,
                style = MaterialTheme.typography.labelSmall,
                color = Color.White.copy(alpha = 0.55f),
                textAlign = TextAlign.Center
            )

            Spacer(Modifier.height(20.dp))
            // 四色加载环：与 twoyi LoadingAnimationView 观感一致
            Canvas(modifier = Modifier.size(112.dp)) {
                val stroke = 9.dp.toPx()
                val inset = stroke / 2
                val s = Size(size.width - stroke, size.height - stroke)
                val step = 360f / RingColors.size
                RingColors.forEachIndexed { i, c ->
                    drawArc(
                        color = c,
                        startAngle = spin + i * step + 6f,
                        sweepAngle = step - 12f,
                        useCenter = false,
                        topLeft = androidx.compose.ui.geometry.Offset(inset, inset),
                        size = s,
                        style = Stroke(width = stroke)
                    )
                }
            }

            Spacer(Modifier.height(18.dp))
            Text(
                "启动日志",
                style = MaterialTheme.typography.labelSmall,
                color = Color.White.copy(alpha = 0.4f)
            )
            Spacer(Modifier.height(6.dp))
            Text(
                log.ifBlank { "等待内核输出…" },
                style = MaterialTheme.typography.labelSmall.copy(fontFamily = FontFamily.Monospace),
                color = Color.White.copy(alpha = 0.55f),
                textAlign = TextAlign.Start,
                modifier = Modifier.fillMaxWidth().padding(horizontal = 18.dp).height(150.dp)
            )
        }
    }
}
