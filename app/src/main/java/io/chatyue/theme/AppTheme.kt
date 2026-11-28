package io.chatyue.theme

import android.content.Context
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import top.yukonga.miuix.kmp.theme.ColorSchemeMode
import top.yukonga.miuix.kmp.theme.MiuixTheme
import top.yukonga.miuix.kmp.theme.ThemeController

enum class UiTheme { M3, MIUIX }
enum class DarkPref { SYSTEM, LIGHT, DARK }

private const val PREF = "chatyue_ui"
private const val KEY_THEME = "theme_mode"
private const val KEY_DARK = "dark_mode"

fun readTheme(c: Context): UiTheme =
    if (c.getSharedPreferences(PREF, Context.MODE_PRIVATE).getString(KEY_THEME, "m3") == "miuix")
        UiTheme.MIUIX else UiTheme.M3

fun writeTheme(c: Context, t: UiTheme) = c.getSharedPreferences(PREF, Context.MODE_PRIVATE)
    .edit().putString(KEY_THEME, if (t == UiTheme.MIUIX) "miuix" else "m3").apply()

fun readDark(c: Context): DarkPref = when (
    c.getSharedPreferences(PREF, Context.MODE_PRIVATE).getString(KEY_DARK, "system")
) {
    "light" -> DarkPref.LIGHT
    "dark" -> DarkPref.DARK
    else -> DarkPref.SYSTEM
}

fun writeDark(c: Context, d: DarkPref) = c.getSharedPreferences(PREF, Context.MODE_PRIVATE)
    .edit().putString(KEY_DARK, d.name.lowercase()).apply()

val LocalUiTheme = staticCompositionLocalOf { UiTheme.M3 }

// ---------------------------------------------------------------- 配色

private val Paper = Color(0xFFF6F2E9)
private val PaperDeep = Color(0xFFEFE9DC)
private val Ink = Color(0xFF1B1C1A)
private val InkSoft = Color(0xFF5C5F58)
private val Jade = Color(0xFF2E4B4A)
private val JadeSoft = Color(0xFFDCE7E2)
private val Rust = Color(0xFF9C4A3C)
private val Line = Color(0xFFDCD4C5)

private val Night = Color(0xFF101211)
private val NightSurface = Color(0xFF181B1A)
private val Moon = Color(0xFFE9E3D6)
private val MoonSoft = Color(0xFFA8ADA6)
private val JadeNight = Color(0xFF9DC3BC)

private val M3Light = lightColorScheme(
    primary = Jade,
    onPrimary = Paper,
    primaryContainer = JadeSoft,
    onPrimaryContainer = Color(0xFF102B29),
    secondary = Rust,
    onSecondary = Color.White,
    secondaryContainer = Color(0xFFF3DED8),
    onSecondaryContainer = Color(0xFF3A120C),
    background = Paper,
    onBackground = Ink,
    surface = Color(0xFFFBF8F1),
    onSurface = Ink,
    surfaceVariant = PaperDeep,
    onSurfaceVariant = InkSoft,
    outline = Line,
    outlineVariant = Color(0xFFEAE3D5),
    error = Color(0xFF8C2F27)
)

private val M3Dark = darkColorScheme(
    primary = JadeNight,
    onPrimary = Color(0xFF0B2321),
    primaryContainer = Color(0xFF264441),
    onPrimaryContainer = Color(0xFFD3EDE8),
    secondary = Color(0xFFD9A08F),
    onSecondary = Color(0xFF3A1510),
    background = Night,
    onBackground = Moon,
    surface = NightSurface,
    onSurface = Moon,
    surfaceVariant = Color(0xFF242827),
    onSurfaceVariant = MoonSoft,
    outline = Color(0xFF3B403D),
    outlineVariant = Color(0xFF2A2E2C),
    error = Color(0xFFE5A79E)
)

private val MiuixLight = lightColorScheme(
    primary = Color(0xFF2F6BD8),
    onPrimary = Color.White,
    primaryContainer = Color(0xFFE3EDFF),
    onPrimaryContainer = Color(0xFF0A2A5E),
    secondary = Color(0xFF4A5B78),
    background = Color(0xFFF2F3F7),
    onBackground = Color(0xFF14161A),
    surface = Color(0xFFFFFFFF),
    onSurface = Color(0xFF14161A),
    surfaceVariant = Color(0xFFE9EBF2),
    onSurfaceVariant = Color(0xFF5C6170),
    outline = Color(0xFFD5D8E2),
    outlineVariant = Color(0xFFE6E8EF),
    error = Color(0xFFC0392B)
)

private val MiuixDark = darkColorScheme(
    primary = Color(0xFF7FA9FF),
    onPrimary = Color(0xFF061A38),
    primaryContainer = Color(0xFF1D3155),
    onPrimaryContainer = Color(0xFFD7E4FF),
    background = Color(0xFF0C0D10),
    onBackground = Color(0xFFEDEEF2),
    surface = Color(0xFF16181D),
    onSurface = Color(0xFFEDEEF2),
    surfaceVariant = Color(0xFF23262E),
    onSurfaceVariant = Color(0xFFA6ABBA),
    outline = Color(0xFF343843),
    outlineVariant = Color(0xFF23262E),
    error = Color(0xFFE57373)
)

private val YueShapes = Shapes(
    extraSmall = androidx.compose.foundation.shape.RoundedCornerShape(10.dp),
    small = androidx.compose.foundation.shape.RoundedCornerShape(14.dp),
    medium = androidx.compose.foundation.shape.RoundedCornerShape(20.dp),
    large = androidx.compose.foundation.shape.RoundedCornerShape(26.dp),
    extraLarge = androidx.compose.foundation.shape.RoundedCornerShape(34.dp)
)

private fun yueTypography(): Typography {
    val serif = FontFamily.Serif
    val sans = FontFamily.SansSerif
    val base = Typography()
    return base.copy(
        displaySmall = TextStyle(fontFamily = serif, fontWeight = FontWeight.Medium, fontSize = 34.sp, lineHeight = 42.sp, letterSpacing = 0.5.sp),
        headlineLarge = TextStyle(fontFamily = serif, fontWeight = FontWeight.Medium, fontSize = 30.sp, lineHeight = 38.sp),
        headlineMedium = TextStyle(fontFamily = serif, fontWeight = FontWeight.Medium, fontSize = 26.sp, lineHeight = 34.sp),
        headlineSmall = TextStyle(fontFamily = serif, fontWeight = FontWeight.Medium, fontSize = 22.sp, lineHeight = 30.sp),
        titleLarge = TextStyle(fontFamily = serif, fontWeight = FontWeight.Medium, fontSize = 20.sp, lineHeight = 28.sp),
        titleMedium = TextStyle(fontFamily = sans, fontWeight = FontWeight.Medium, fontSize = 16.sp, lineHeight = 22.sp),
        bodyLarge = TextStyle(fontFamily = sans, fontSize = 16.sp, lineHeight = 26.sp),
        bodyMedium = TextStyle(fontFamily = sans, fontSize = 14.sp, lineHeight = 23.sp),
        bodySmall = TextStyle(fontFamily = sans, fontSize = 12.sp, lineHeight = 18.sp),
        labelLarge = TextStyle(fontFamily = sans, fontWeight = FontWeight.Medium, fontSize = 13.sp, letterSpacing = 0.2.sp),
        labelMedium = TextStyle(fontFamily = sans, fontSize = 11.sp, letterSpacing = 0.4.sp),
        labelSmall = TextStyle(fontFamily = sans, fontSize = 10.sp, letterSpacing = 0.6.sp)
    )
}

private val YueType = yueTypography()

private fun darkWanted(pref: DarkPref, system: Boolean) = when (pref) {
    DarkPref.SYSTEM -> system
    DarkPref.LIGHT -> false
    DarkPref.DARK -> true
}

@Composable
fun AppTheme(theme: UiTheme, darkPref: DarkPref, content: @Composable () -> Unit) {
    val dark = darkWanted(darkPref, isSystemInDarkTheme())
    CompositionLocalProvider(LocalUiTheme provides theme) {
        if (theme == UiTheme.MIUIX) {
            val mode = when {
                darkPref == DarkPref.SYSTEM -> ColorSchemeMode.System
                dark -> ColorSchemeMode.Dark
                else -> ColorSchemeMode.Light
            }
            MiuixTheme(controller = ThemeController(colorSchemeMode = mode)) {
                MaterialTheme(
                    colorScheme = if (dark) MiuixDark else MiuixLight,
                    typography = YueType,
                    shapes = YueShapes,
                    content = content
                )
            }
        } else {
            MaterialTheme(
                colorScheme = if (dark) M3Dark else M3Light,
                typography = YueType,
                shapes = YueShapes,
                content = content
            )
        }
    }
}

@Composable
fun isNight(darkPref: DarkPref): Boolean = darkWanted(darkPref, isSystemInDarkTheme())
