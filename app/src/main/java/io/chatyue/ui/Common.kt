package io.chatyue.ui

import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Menu
import androidx.compose.material3.CenterAlignedTopAppBar
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import io.chatyue.data.ChatAgent
import io.chatyue.data.GlmImage
import android.content.Context
import android.graphics.Bitmap
import androidx.compose.ui.platform.LocalContext

@Composable
private fun rememberAvatar(ctx: Context, key: String, agent: ChatAgent): Bitmap? =
    remember(key) { GlmImage.load(ctx, agent) }

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun TopBar(title: String, onMenu: () -> Unit, actions: @Composable androidx.compose.foundation.layout.RowScope.() -> Unit = {}) {
    CenterAlignedTopAppBar(
        title = { Text(title) },
        navigationIcon = {
            IconButton(onClick = onMenu) { Icon(Icons.Filled.Menu, contentDescription = "菜单") }
        },
        actions = actions
    )
}

@Composable
fun AgentAvatar(agent: ChatAgent, modifier: Modifier = Modifier) {
    val ctx: Context = LocalContext.current
    val bmp = rememberAvatar(ctx, agent.id, agent)
    if (bmp != null) {
        Image(bitmap = bmp.asImageBitmap(), contentDescription = agent.name, modifier = modifier.size(48.dp))
    }
}
