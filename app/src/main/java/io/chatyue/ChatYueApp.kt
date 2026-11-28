package io.chatyue

import android.app.Application
import io.chatyue.data.AgentRepo
import io.twoyi.TwoyiSocketServer
import io.twoyi.utils.RomManager

class ChatYueApp : Application() {
    override fun onCreate() {
        super.onCreate()
        // 虚拟化引擎的 LocalSocket 通道与容器启动目录，完全不依赖 twoyi 的界面。
        Thread { runCatching { RomManager.ensureBootFiles(this) } }.start()
        TwoyiSocketServer.getInstance(this).start()
        // 内置头像先落到私有目录，离线也能看到四个完整的云端智能体。
        runCatching { AgentRepo.seedAvatars(this) }
    }
}
