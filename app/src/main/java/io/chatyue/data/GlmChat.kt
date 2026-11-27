package io.chatyue.data

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL

/** 云端智能体聊天：GLM Chat Completions API。Key 从用户设置读取；无 Key 时返回本地提示。 */
object GlmChat {
    const val KEY_GLM_CHAT_KEY = "glm_chat_key"
    private const val ENDPOINT = "https://open.bigmodel.cn/api/paas/v4/chat/completions"
    private const val MODEL = "glm-4-flash"

    fun chat(c: Context, system: String, history: List<Pair<String, String>>, userText: String): String {
        val key = c.getSharedPreferences("chatyue", Context.MODE_PRIVATE).getString(KEY_GLM_CHAT_KEY, "").orEmpty()
        if (key.length <= 6) {
            return "（未配置 GLM Key）已收到你的消息：「$userText」\n\n" +
                    "本地模式不会上传任何内容。可在设置中填入 GLM Key 启用云端智能体回复。"
        }
        return try {
            val messages = JSONArray()
            messages.put(JSONObject().put("role", "system").put("content", system))
            history.takeLast(12).forEach { (role, content) ->
                messages.put(JSONObject().put("role", role).put("content", content))
            }
            messages.put(JSONObject().put("role", "user").put("content", userText))
            val body = JSONObject().apply {
                put("model", MODEL)
                put("messages", messages)
                put("temperature", 0.7)
            }.toString()
            val conn = URL(ENDPOINT).openConnection() as HttpURLConnection
            conn.requestMethod = "POST"
            conn.setRequestProperty("Authorization", "Bearer $key")
            conn.setRequestProperty("Content-Type", "application/json")
            conn.connectTimeout = 20000
            conn.readTimeout = 90000
            conn.doOutput = true
            conn.outputStream.use { it.write(body.toByteArray(Charsets.UTF_8)) }
            if (conn.responseCode !in 200..299) {
                return "请求失败（HTTP ${conn.responseCode}），请检查 Key 与网络。"
            }
            val raw = conn.inputStream.use { it.readBytes() }.toString(Charsets.UTF_8)
            val choices = JSONObject(raw).optJSONArray("choices") ?: return "（空响应）"
            if (choices.length() == 0) return "（空响应）"
            choices.getJSONObject(0).optJSONObject("message")?.optString("content") ?: "（空响应）"
        } catch (e: Exception) {
            "请求异常：${e.message}"
        }
    }
}
