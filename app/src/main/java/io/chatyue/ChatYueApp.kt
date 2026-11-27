package io.chatyue

import android.app.Application
import io.chatyue.data.AgentsStore
import io.chatyue.data.GlmImage
import io.twoyi.TwoyiSocketServer
import io.twoyi.utils.RomManager

class ChatYueApp : Application() {
    override fun onCreate() {
        super.onCreate()
        // 引擎通信通道与 ROM 启动目录（不依赖 twoyi 任何 UI）
        RomManager.ensureBootFiles(this)
        TwoyiSocketServer.getInstance(this).start()

        // 保证 4 个云端智能体都有头像图片
        GlmImage.ensureCloudAvatars(this, AgentsStore.cloudAgents())
    }
}
