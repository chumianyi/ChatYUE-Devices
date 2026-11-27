package io.chatyue

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.runtime.Composable
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import io.chatyue.theme.AppTheme
import io.chatyue.theme.readDark
import io.chatyue.theme.readTheme
import io.chatyue.theme.UiTheme
import io.chatyue.theme.DarkPref
import io.chatyue.ui.AppShell

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent {
            val theme = remember { mutableStateOf(readTheme(this@MainActivity)) }
            val dark = remember { mutableStateOf(readDark(this@MainActivity)) }
            AppTheme(theme = theme.value, darkPref = dark.value) {
                AppShell(
                    onThemeChange = { t: UiTheme -> theme.value = t },
                    onDarkChange = { d: DarkPref -> dark.value = d }
                )
            }
        }
    }
}
