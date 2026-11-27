package io.chatyue.data

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject

data class ChatMessage(
    val id: Long = System.currentTimeMillis(),
    val agentId: String,
    val role: String, // user / assistant
    val content: String,
    val ts: Long = System.currentTimeMillis()
)

/** 本地聊天仓库：所有消息仅落本地 SharedPreferences，绝不上传云端。 */
object ChatStore {
    private const val PREF = "chatyue_chat"
    private const val KEY = "messages"

    fun load(c: Context): MutableList<ChatMessage> {
        val raw = c.getSharedPreferences(PREF, Context.MODE_PRIVATE).getString(KEY, "").orEmpty()
        val out = mutableListOf<ChatMessage>()
        if (raw.isEmpty()) return out
        try {
            val arr = JSONArray(raw)
            for (i in 0 until arr.length()) {
                arr.optJSONObject(i)?.let { o ->
                    out.add(ChatMessage(
                        o.optLong("id"), o.optString("agentId"),
                        o.optString("role"), o.optString("content"), o.optLong("ts")
                    ))
                }
            }
        } catch (_: Throwable) {
        }
        return out
    }

    fun save(c: Context, list: List<ChatMessage>) {
        val arr = JSONArray()
        list.forEach { m ->
            arr.put(JSONObject().apply {
                put("id", m.id); put("agentId", m.agentId)
                put("role", m.role); put("content", m.content); put("ts", m.ts)
            })
        }
        c.getSharedPreferences(PREF, Context.MODE_PRIVATE).edit().putString(KEY, arr.toString()).apply()
    }

    fun append(c: Context, msg: ChatMessage) {
        val list = load(c)
        list.add(msg)
        save(c, list)
    }

    fun clearAgent(c: Context, agentId: String) {
        save(c, load(c).filterNot { it.agentId == agentId })
    }

    fun historyFor(c: Context, agentId: String): List<ChatMessage> = load(c).filter { it.agentId == agentId }
}
