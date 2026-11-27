package io.chatyue.data

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject

/** 智能体仓库：4 个云端预置 + 本地自建。自建数据仅存本地，永不上传。 */
object AgentsStore {
    private const val PREF = "chatyue"
    private const val KEY_CUSTOM = "custom_agents"
    private const val KEY_FAV = "fav_agents"

    fun cloudAgents(): List<ChatAgent> = listOf(
        ChatAgent("cloud_writing", "墨言", "长文写作与润色，结构清晰、语言干净",
            "你是中文写作教练「墨言」。先给结构，再给成稿，语言干净不堆砌。",
            "GLM · 云端", ChatAgent.SOURCE_CLOUD),
        ChatAgent("cloud_code", "码农阿七", "Android / Java / Kotlin 代码审查与重构",
            "你是资深 Android 工程师「阿七」。先给结论，再给可运行最小示例，指出兼容性风险。",
            "GLM · 云端", ChatAgent.SOURCE_CLOUD),
        ChatAgent("cloud_translate", "译自如", "中英互译，保留语气与节奏",
            "你是专业译者「译自如」。忠实原意、保留语气，必要时给术语说明。",
            "GLM · 云端", ChatAgent.SOURCE_CLOUD),
        ChatAgent("cloud_plan", "规划师小满", "拆解目标，给出可执行日程",
            "你是学习规划师「小满」。先澄清目标与时间，再给可执行的周计划，标注产出物。",
            "GLM · 云端", ChatAgent.SOURCE_CLOUD)
    )

    fun localAgents(c: Context): MutableList<ChatAgent> {
        val raw = c.getSharedPreferences(PREF, Context.MODE_PRIVATE).getString(KEY_CUSTOM, "").orEmpty()
        if (raw.isEmpty()) return mutableListOf()
        val out = mutableListOf<ChatAgent>()
        try {
            val arr = JSONArray(raw)
            for (i in 0 until arr.length()) {
                arr.optJSONObject(i)?.let { fromJson(it)?.let(out::add) }
            }
        } catch (_: Throwable) {
        }
        return out
    }

    fun saveLocal(c: Context, list: List<ChatAgent>) {
        val arr = JSONArray()
        list.forEach { arr.put(toJson(it)) }
        c.getSharedPreferences(PREF, Context.MODE_PRIVATE).edit().putString(KEY_CUSTOM, arr.toString()).apply()
    }

    fun addOrUpdate(c: Context, a: ChatAgent) {
        val list = localAgents(c)
        val idx = list.indexOfFirst { it.id == a.id }
        if (idx >= 0) list[idx] = a else list.add(a)
        saveLocal(c, list)
    }

    fun remove(c: Context, id: String) {
        saveLocal(c, localAgents(c).filterNot { it.id == id })
    }

    fun isFavorite(c: Context, id: String): Boolean =
        c.getSharedPreferences(PREF, Context.MODE_PRIVATE).getString(KEY_FAV, "").orEmpty()
            .split(",").contains(id)

    fun toggleFavorite(c: Context, id: String) {
        val sp = c.getSharedPreferences(PREF, Context.MODE_PRIVATE)
        val set = sp.getString(KEY_FAV, "").orEmpty().split(",").filter { it.isNotEmpty() }.toMutableSet()
        if (!set.add(id)) set.remove(id)
        sp.edit().putString(KEY_FAV, set.joinToString(",")).apply()
    }

    private fun toJson(a: ChatAgent) = JSONObject().apply {
        put("id", a.id); put("name", a.name); put("desc", a.desc)
        put("prompt", a.prompt); put("modelTag", a.modelTag); put("source", a.source)
        put("avatarPath", a.avatarPath.orEmpty()); put("avatarSource", a.avatarSource.orEmpty())
        put("createdAt", a.createdAt)
    }

    private fun fromJson(o: JSONObject) = try {
        ChatAgent(
            o.getString("id"), o.getString("name"),
            o.optString("desc"), o.optString("prompt"), o.optString("modelTag"),
            o.optInt("source", ChatAgent.SOURCE_LOCAL),
            o.optString("avatarPath").ifEmpty { null },
            o.optString("avatarSource").ifEmpty { null },
            o.optLong("createdAt", System.currentTimeMillis())
        )
    } catch (_: Throwable) {
        null
    }
}
