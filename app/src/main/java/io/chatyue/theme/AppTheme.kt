package io.chatyue.theme

import android.content.Context
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.staticCompositionLocalOf
import top.yukonga.miuix.kmp.theme.ColorSchemeMode
import top.yukonga.miuix.kmp.theme.MiuixTheme
import top.yukonga.miuix.kmp.theme.ThemeController

private const val PREF = "chatyue_ui"
private const val KEY_THEME = "theme_mode" // m3 | miuix
private const val KEY_DARK = "dark_mode"    // system | light | dark

enum class UiTheme(val value: String) { M3("m3"), MIUIX("miuix") }
enum class DarkPref(val value: String) { SYSTEM("system"), LIGHT("light"), DARK("dark") }

fun readTheme(c: Context): UiTheme =
    if (c.getSharedPreferences(PREF, Context.MODE_PRIVATE).getString(KEY_THEME, "miuix") == "m3")
        UiTheme.M3 else UiTheme.MIUIX

fun writeTheme(c: Context, t: UiTheme) =
    c.getSharedPreferences(PREF, Context.MODE_PRIVATE).edit().putString(KEY_THEME, t.value).apply()

fun readDark(c: Context): DarkPref = when (
    c.getSharedPreferences(PREF, Context.MODE_PRIVATE).getString(KEY_DARK, "system")
) {
    "light" -> DarkPref.LIGHT
    "dark" -> DarkPref.DARK
    else -> DarkPref.SYSTEM
}

fun writeDark(c: Context, d: DarkPref) =
    c.getSharedPreferences(PREF, Context.MODE_PRIVATE).edit().putString(KEY_DARK, d.value).apply()

/** 供 UI 读取当前是否是 Miuix 主题（用于选择组件风格）。 */
val LocalUiTheme = staticCompositionLocalOf { UiTheme.MIUIX }

private fun darkWanted(pref: DarkPref, systemDark: Boolean) = when (pref) {
    DarkPref.SYSTEM -> systemDark
    DarkPref.LIGHT -> false
    DarkPref.DARK -> true
}

/**
 * 统一主题入口：在 M3 与开源 Miuix 之间运行时切换。
 * 两种分支下 UI 都使用 AndroidX Compose 通用组件，保证一致渲染；
 * Miuix 分支额外套 MiuixTheme 提供其配色/字体，供 Miuix 组件使用。
 */
@Composable
fun AppTheme(
    theme: UiTheme,
    darkPref: DarkPref,
    content: @Composable () -> Unit
) {
    val dark = darkWanted(darkPref, isSystemInDarkTheme())
    CompositionLocalProvider(LocalUiTheme provides theme) {
        when (theme) {
            UiTheme.M3 -> {
                MaterialTheme(
                    colorScheme = if (dark) darkColorScheme() else lightColorScheme(),
                    content = content
                )
            }
            UiTheme.MIUIX -> {
                val mode = when {
                    darkPref == DarkPref.SYSTEM -> ColorSchemeMode.System
                    dark -> ColorSchemeMode.Dark
                    else -> ColorSchemeMode.Light
                }
                val controller = ThemeController(colorSchemeMode = mode)
                MiuixTheme(controller = controller) {
                    // Miuix 风格配色：青蓝色主调，与原生 M3 的紫色调形成明显区分
                    val miuixLight = lightColorScheme(
                        primary = androidx.compose.ui.graphics.Color(0xFF0F7B83),
                        onPrimary = androidx.compose.ui.graphics.Color.White,
                        primaryContainer = androidx.compose.ui.graphics.Color(0xFFB8EBEE),
                        secondary = androidx.compose.ui.graphics.Color(0xFF3A6EA5)
                    )
                    val miuixDark = darkColorScheme(
                        primary = androidx.compose.ui.graphics.Color(0xFF66D2DA),
                        onPrimary = androidx.compose.ui.graphics.Color(0xFF00363A),
                        primaryContainer = androidx.compose.ui.graphics.Color(0xFF004F53),
                        secondary = androidx.compose.ui.graphics.Color(0xFFA9C7FF)
                    )
                    MaterialTheme(colorScheme = if (dark) miuixDark else miuixLight, content = content)
                }
            }
        }
    }
}
