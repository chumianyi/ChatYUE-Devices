package io.chatyue

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.SideEffect
import androidx.core.view.WindowCompat
import io.chatyue.theme.isNight
import androidx.compose.ui.Modifier
import io.chatyue.core.Store
import io.chatyue.theme.AppTheme
import io.chatyue.ui.AppRoot

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent {
            var theme by remember { mutableStateOf(Store.theme(this@MainActivity)) }
            var dark by remember { mutableStateOf(Store.dark(this@MainActivity)) }
            val night = isNight(dark)
            SideEffect {
                WindowCompat.getInsetsController(window, window.decorView).apply {
                    isAppearanceLightStatusBars = !night
                    isAppearanceLightNavigationBars = !night
                }
            }
            AppTheme(theme, dark) {
                Box(
                    Modifier.fillMaxSize()
                        .background(MaterialTheme.colorScheme.background)
                        .windowInsetsPadding(WindowInsets.safeDrawing)
                ) {
                    AppRoot(
                        theme = theme,
                        dark = dark,
                        onThemeChange = {
                            theme = it
                            Store.setTheme(this@MainActivity, it)
                        },
                        onDarkChange = {
                            dark = it
                            Store.setDark(this@MainActivity, it)
                        }
                    )
                }
            }
        }
    }
}
