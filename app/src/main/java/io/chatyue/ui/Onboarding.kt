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
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import io.chatyue.core.Store
import io.chatyue.data.AgentRepo
import io.chatyue.net.Cloud
import io.chatyue.theme.DarkPref
import io.chatyue.theme.UiTheme
import kotlinx.coroutines.launch

@Composable
fun OnboardingScreen(
    theme: UiTheme,
    dark: DarkPref,
    onThemeChange: (UiTheme) -> Unit,
    onDarkChange: (DarkPref) -> Unit,
    onDone: () -> Unit
) {
    val ctx = LocalContext.current
    var page by remember { mutableStateOf(0) }

    Box(
        Modifier.fillMaxSize()
            .background(
                Brush.verticalGradient(
                    listOf(
                        MaterialTheme.colorScheme.background,
                        MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.55f)
                    )
                )
            )
    ) {
        Column(
            Modifier.fillMaxSize().padding(horizontal = 26.dp, vertical = 30.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Text(
                    "ChatYUE",
                    style = MaterialTheme.typography.titleMedium.copy(fontFamily = FontFamily.Serif),
                    color = MaterialTheme.colorScheme.onBackground
                )
                Spacer(Modifier.weight(1f))
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    repeat(3) { i ->
                        Box(
                            Modifier.height(3.dp).width(if (i == page) 22.dp else 10.dp)
                                .clip(RoundedCornerShape(50))
                                .background(
                                    if (i <= page) MaterialTheme.colorScheme.primary
                                    else MaterialTheme.colorScheme.outlineVariant
                                )
                        )
                    }
                }
            }
            Spacer(Modifier.height(28.dp))
            when (page) {
                0 -> WelcomePage(onNext = { page = 1 })
                1 -> AccountPage(
                    onSkip = { page = 2 },
                    onDone = { page = 2 }
                )
                else -> ThemePage(
                    theme = theme,
                    dark = dark,
                    onThemeChange = onThemeChange,
                    onDarkChange = onDarkChange,
                    onDone = {
                        Store.setOnboarded(ctx, true)
                        onDone()
                    }
                )
            }
        }
    }
}

@Composable
private fun WelcomePage(onNext: () -> Unit) {
    Column(Modifier.fillMaxSize(), horizontalAlignment = Alignment.CenterHorizontally) {
        Spacer(Modifier.height(30.dp))
        Box(
            Modifier.size(96.dp).clip(RoundedCornerShape(32.dp))
                .background(MaterialTheme.colorScheme.primary),
            contentAlignment = Alignment.Center
        ) {
            Text(
                "阅",
                style = MaterialTheme.typography.displaySmall,
                color = MaterialTheme.colorScheme.onPrimary
            )
        }
        Spacer(Modifier.height(30.dp))
        Text(
            "给你的智能体\n一台手机",
            style = MaterialTheme.typography.displaySmall,
            color = MaterialTheme.colorScheme.onBackground,
            textAlign = TextAlign.Center,
            lineHeight = MaterialTheme.typography.displaySmall.lineHeight
        )
        Spacer(Modifier.height(16.dp))
        Text(
            "虚拟化容器在本机开机，智能体看着屏幕、点击、滑动，\n把一个真实的应用流程走完。",
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            textAlign = TextAlign.Center
        )
        Spacer(Modifier.height(34.dp))
        Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            FeatureLine("01", "本机容器", "系统镜像解压到应用私有目录，不上传屏幕与操作记录。")
            FeatureLine("02", "看得见的手", "每一步取帧、判断、注入触摸，动作与画面同步呈现。")
            FeatureLine("03", "两套皮", "Material 3 与 Miuix 随时换，界面不重开。")
        }
        Spacer(Modifier.weight(1f))
        YueButton("开始", Modifier.fillMaxWidth().height(50.dp), onClick = onNext)
        Spacer(Modifier.height(10.dp))
        Text(
            "Android 15 及以上 · arm64",
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.outline
        )
    }
}

@Composable
private fun FeatureLine(index: String, title: String, desc: String) {
    Row(Modifier.fillMaxWidth()) {
        Text(
            index,
            style = MaterialTheme.typography.labelMedium,
            color = MaterialTheme.colorScheme.primary,
            modifier = Modifier.padding(top = 3.dp)
        )
        Spacer(Modifier.width(14.dp))
        Column {
            Text(title, style = MaterialTheme.typography.titleMedium)
            Text(desc, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}

@Composable
private fun AccountPage(onSkip: () -> Unit, onDone: () -> Unit) {
    Column(Modifier.fillMaxSize()) {
        Text("登录云端", style = MaterialTheme.typography.headlineMedium)
        Spacer(Modifier.height(8.dp))
        Text(
            "登录后才能使用 4 个云端智能体的模型通道。自建智能体只存本机，不会上传。",
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        Spacer(Modifier.height(20.dp))
        AccountForm(onSuccess = onDone)
        Spacer(Modifier.weight(1f))
        TextButton(onClick = onSkip, modifier = Modifier.fillMaxWidth()) {
            Text("先不登录，直接进入", color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}

@Composable
private fun ThemePage(
    theme: UiTheme,
    dark: DarkPref,
    onThemeChange: (UiTheme) -> Unit,
    onDarkChange: (DarkPref) -> Unit,
    onDone: () -> Unit
) {
    Column(Modifier.fillMaxSize()) {
        Text("挑一套皮", style = MaterialTheme.typography.headlineMedium)
        Spacer(Modifier.height(8.dp))
        Text(
            "之后在设置里随时切换，对话记录不受影响。",
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        Spacer(Modifier.height(22.dp))
        ThemeOption(
            title = "Material 3",
            desc = "纸感底色、衬线标题、克制的青与朱",
            selected = theme == UiTheme.M3,
            onClick = { onThemeChange(UiTheme.M3) },
            swatches = listOf(0xFFF6F2E9, 0xFF2E4B4A, 0xFF9C4A3C)
        )
        Spacer(Modifier.height(12.dp))
        ThemeOption(
            title = "Miuix",
            desc = "澎湃风格的大圆角卡片与高饱和蓝",
            selected = theme == UiTheme.MIUIX,
            onClick = { onThemeChange(UiTheme.MIUIX) },
            swatches = listOf(0xFFF2F3F7, 0xFF2F6BD8, 0xFF14161A)
        )
        Spacer(Modifier.height(22.dp))
        Text("明暗", style = MaterialTheme.typography.titleMedium)
        Spacer(Modifier.height(10.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Pill("跟随系统", dark == DarkPref.SYSTEM, Modifier.weight(1f)) { onDarkChange(DarkPref.SYSTEM) }
            Pill("浅色", dark == DarkPref.LIGHT, Modifier.weight(1f)) { onDarkChange(DarkPref.LIGHT) }
            Pill("深色", dark == DarkPref.DARK, Modifier.weight(1f)) { onDarkChange(DarkPref.DARK) }
        }
        Spacer(Modifier.weight(1f))
        YueButton("进入 ChatYUE", Modifier.fillMaxWidth().height(50.dp), onClick = onDone)
    }
}

@Composable
private fun ThemeOption(
    title: String,
    desc: String,
    selected: Boolean,
    swatches: List<Long>,
    onClick: () -> Unit
) {
    YueCard(onClick = onClick) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text(title, style = MaterialTheme.typography.titleMedium)
                Text(desc, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                Spacer(Modifier.height(10.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    swatches.forEach { c ->
                        Box(
                            Modifier.size(18.dp).clip(RoundedCornerShape(50))
                                .background(androidx.compose.ui.graphics.Color(c))
                        )
                    }
                }
            }
            if (selected) {
                Box(
                    Modifier.size(24.dp).clip(RoundedCornerShape(50))
                        .background(MaterialTheme.colorScheme.primary),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        Icons.Filled.Check,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.onPrimary,
                        modifier = Modifier.size(15.dp)
                    )
                }
            }
        }
    }
}

/** 登录/注册表单，引导页与底部弹层共用。 */
@Composable
fun AccountForm(onSuccess: () -> Unit, compact: Boolean = false) {
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    var register by remember { mutableStateOf(false) }
    var username by remember { mutableStateOf("") }
    var password by remember { mutableStateOf("") }
    var nickname by remember { mutableStateOf("") }
    var busy by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf("") }

    fun submit() {
        if (busy) return
        val u = username.trim()
        if (u.length < 3) {
            error = "用户名至少 3 位"
            return
        }
        if (password.length < 6) {
            error = "密码至少 6 位"
            return
        }
        busy = true
        error = ""
        scope.launch {
            try {
                val s = if (register) Cloud.register(u, password, nickname.trim()) else Cloud.login(u, password)
                Store.saveSession(ctx, s.cookie, s.name.ifBlank { u }, s.userId)
                AgentRepo.refreshCloud(ctx)
                onSuccess()
            } catch (t: Throwable) {
                error = t.message ?: "登录失败"
            } finally {
                busy = false
            }
        }
    }

    Column {
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Pill(if (register) "注册" else "登录", selected = !register, Modifier.weight(1f)) { register = false }
            Pill("注册新账号", selected = register, Modifier.weight(1f)) { register = true }
        }
        Spacer(Modifier.height(14.dp))
        OutlinedTextField(
            value = username,
            onValueChange = { username = it; error = "" },
            label = { Text("用户名") },
            singleLine = true,
            modifier = Modifier.fillMaxWidth(),
            shape = MaterialTheme.shapes.small
        )
        Spacer(Modifier.height(10.dp))
        OutlinedTextField(
            value = password,
            onValueChange = { password = it; error = "" },
            label = { Text("密码") },
            singleLine = true,
            visualTransformation = PasswordVisualTransformation(),
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password),
            modifier = Modifier.fillMaxWidth(),
            shape = MaterialTheme.shapes.small
        )
        if (register) {
            Spacer(Modifier.height(10.dp))
            OutlinedTextField(
                value = nickname,
                onValueChange = { nickname = it },
                label = { Text("昵称（可选）") },
                singleLine = true,
                modifier = Modifier.fillMaxWidth(),
                shape = MaterialTheme.shapes.small
            )
        }
        if (error.isNotEmpty()) {
            Spacer(Modifier.height(8.dp))
            Text(error, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall)
        }
        Spacer(Modifier.height(16.dp))
        YueButton(
            if (busy) "连接中…" else if (register) "注册并登录" else "登录",
            Modifier.fillMaxWidth().height(if (compact) 46.dp else 50.dp),
            enabled = !busy
        ) { submit() }
        if (busy) {
            Spacer(Modifier.height(12.dp))
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.Center) {
                CircularProgressIndicator(Modifier.size(18.dp), strokeWidth = 2.dp)
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AccountSheet(onDismiss: () -> Unit, onDone: () -> Unit) {
    ModalBottomSheet(
        onDismissRequest = onDismiss,
        containerColor = MaterialTheme.colorScheme.surface
    ) {
        Column(
            Modifier.padding(horizontal = 22.dp).padding(bottom = 34.dp)
                .imePadding()
        ) {
            Text("云端账号", style = MaterialTheme.typography.headlineSmall)
            Spacer(Modifier.height(6.dp))
            Text(
                "仅用于云端智能体与视觉模型通道；自建智能体不会上传。",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            Spacer(Modifier.height(18.dp))
            AccountForm(onSuccess = onDone, compact = true)
        }
    }
}
