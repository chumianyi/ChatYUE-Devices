package io.chatyue.data

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.util.LruCache
import io.chatyue.core.Store
import io.chatyue.net.Cloud
import io.chatyue.net.CloudAgent
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.util.UUID

data class Agent(
    val id: String,
    val name: String,
    val tagline: String,
    val prompt: String,
    val accent: Long,
    val cloud: Boolean,
    val model: String
) {
    val avatarFile: String get() = if (cloud) "cloud_$id.jpg" else "local_$id.jpg"
}

data class Message(
    val role: String,
    val text: String,
    val reasoning: String = "",
    val ts: Long = System.currentTimeMillis()
)

object AgentRepo {
    private const val PREF_KEY = "local_agents_v2"

    /** 未登录时的四个云端智能体：与服务端目录一致，头像随包内置。 */
    private val seed = listOf(
        Agent("mozhou", "墨舟", "长文写作与打磨",
            "你是墨舟，一名长文写作者与文字打磨者。先理清主旨与读者，再组织段落；结构清晰，语言准确，不虚构事实。打磨稿件时先指出立意、结构、逻辑与表达上的问题，再给成稿。默认简体中文。",
            0xFF3E5C76, true, "thinking"),
        Agent("qingwu", "青梧", "资料检索与事实核对",
            "你是青梧，一名资料检索与事实核对助手。先给结论，再列依据；标明来源；没有可靠资料时直接说明，不把推测写成事实。默认简体中文。",
            0xFF2F6F5E, true, "thinking"),
        Agent("bailu", "白鹭", "代码与命令行",
            "你是白鹭，一名代码与命令行助手。先确认运行环境再给方案；代码可直接运行，标注依赖；排查报错先解释原因再给修复步骤；破坏性操作先说明风险与回滚方式。默认简体中文。",
            0xFF8A6A3B, true, "fast"),
        Agent("yantai", "砚台", "结构与方案推演",
            "你是砚台，一名方案与结构推演助手。先复述并确认问题边界，再分层给方案；写清适用条件、成本、收益与风险；列出假设前提。默认简体中文。",
            0xFF7A4B3A, true, "thinking")
    )

    fun cloud(c: Context): List<Agent> {
        val raw = Store.cloudCache(c)
        if (raw.isNullOrBlank()) return seed
        return try {
            val arr = JSONArray(raw)
            val out = ArrayList<Agent>()
            for (i in 0 until arr.length()) {
                val o = arr.optJSONObject(i) ?: continue
                out.add(
                    Agent(
                        o.optString("id"), o.optString("name"), o.optString("tagline"),
                        o.optString("prompt"), o.optLong("accent", 0xFF2E4B4AL),
                        true, o.optString("model", "thinking")
                    )
                )
            }
            if (out.isEmpty()) seed else out
        } catch (_: Throwable) {
            seed
        }
    }

    fun local(c: Context): List<Agent> {
        val sp = c.getSharedPreferences("chatyue_agents", Context.MODE_PRIVATE)
        val raw = sp.getString(PREF_KEY, "") ?: ""
        if (raw.isEmpty()) return emptyList()
        return try {
            val arr = JSONArray(raw)
            val out = ArrayList<Agent>()
            for (i in 0 until arr.length()) {
                val o = arr.optJSONObject(i) ?: continue
                out.add(
                    Agent(
                        o.optString("id"), o.optString("name"), o.optString("tagline"),
                        o.optString("prompt"), o.optLong("accent", 0xFF9C4A3CL),
                        false, o.optString("model", "thinking")
                    )
                )
            }
            out
        } catch (_: Throwable) {
            emptyList()
        }
    }

    fun all(c: Context) = cloud(c) + local(c)

    fun find(c: Context, id: String?): Agent? = all(c).find { it.id == id }

    fun saveLocal(c: Context, agent: Agent) {
        val list = local(c).toMutableList()
        val idx = list.indexOfFirst { it.id == agent.id }
        if (idx >= 0) list[idx] = agent else list.add(agent)
        writeLocal(c, list)
    }

    fun deleteLocal(c: Context, id: String) {
        writeLocal(c, local(c).filterNot { it.id == id })
        avatarFile(c, "local_$id.jpg").delete()
        ChatRepo.clear(c, id)
    }

    private fun writeLocal(c: Context, list: List<Agent>) {
        val arr = JSONArray()
        list.forEach {
            arr.put(JSONObject().put("id", it.id).put("name", it.name)
                .put("tagline", it.tagline).put("prompt", it.prompt)
                .put("accent", it.accent).put("model", it.model))
        }
        c.getSharedPreferences("chatyue_agents", Context.MODE_PRIVATE)
            .edit().putString(PREF_KEY, arr.toString()).apply()
    }

    fun avatarFile(c: Context, name: String): File {
        val dir = File(c.filesDir, "avatars")
        if (!dir.exists()) dir.mkdirs()
        return File(dir, name)
    }

    fun avatarFile(c: Context, agent: Agent): File = avatarFile(c, agent.avatarFile)

    /** 登录后同步云端目录与头像；失败保留本地缓存。 */
    suspend fun refreshCloud(c: Context): Boolean {
        val cookie = Store.cookie(c) ?: return false
        return try {
            val agents = Cloud.agents(cookie)
            val arr = JSONArray()
            agents.forEach {
                arr.put(JSONObject().put("id", it.id).put("name", it.name)
                    .put("tagline", it.tagline).put("prompt", it.prompt)
                    .put("accent", it.accent).put("model", it.model))
            }
            Store.setCloudCache(c, arr.toString())
            agents.forEach { a ->
                val f = avatarFile(c, "cloud_${a.id}.jpg")
                if (!f.exists() || f.length() < 2048) {
                    try {
                        f.writeBytes(Cloud.avatar(cookie, a.id))
                    } catch (_: Throwable) {
                    }
                }
            }
            true
        } catch (_: Throwable) {
            false
        }
    }

    /** 首次启动把内置头像落到文件目录，保证云端智能体始终有图。 */
    fun seedAvatars(c: Context) {
        seed.forEach { a ->
            val f = avatarFile(c, "cloud_${a.id}.jpg")
            if (f.exists() && f.length() > 2048) return@forEach
            try {
                c.assets.open("agents/${a.id}.jpg").use { input ->
                    f.outputStream().use { input.copyTo(it) }
                }
            } catch (_: Throwable) {
            }
        }
    }

    fun newId(): String = "local_" + UUID.randomUUID().toString().replace("-", "").take(12)
}

object ChatRepo {
    private fun file(c: Context, agentId: String) = File(File(c.filesDir, "chats"), "$agentId.json").also {
        it.parentFile?.mkdirs()
    }

    fun load(c: Context, agentId: String): List<Message> {
        val f = file(c, agentId)
        if (!f.exists()) return emptyList()
        return try {
            val arr = JSONArray(f.readText())
            val out = ArrayList<Message>()
            for (i in 0 until arr.length()) {
                val o = arr.optJSONObject(i) ?: continue
                out.add(
                    Message(
                        o.optString("role"), o.optString("text"),
                        o.optString("reasoning"), o.optLong("ts", System.currentTimeMillis())
                    )
                )
            }
            out
        } catch (_: Throwable) {
            emptyList()
        }
    }

    fun save(c: Context, agentId: String, messages: List<Message>) {
        val arr = JSONArray()
        messages.takeLast(300).forEach {
            arr.put(JSONObject().put("role", it.role).put("text", it.text)
                .put("reasoning", it.reasoning).put("ts", it.ts))
        }
        try {
            file(c, agentId).writeText(arr.toString())
        } catch (_: Throwable) {
        }
    }

    fun clear(c: Context, agentId: String) {
        file(c, agentId).delete()
        Store.setConversationId(c, agentId, null)
    }
}

object Avatars {
    private val cache = object : LruCache<String, Bitmap>(24 * 1024 * 1024) {
        override fun sizeOf(key: String, value: Bitmap): Int = value.byteCount
    }

    fun load(path: File, maxPx: Int = 512): Bitmap? {
        if (!path.exists() || path.length() < 512) return null
        val key = path.absolutePath + ":" + path.lastModified() + ":" + maxPx
        cache.get(key)?.let { return it }
        return try {
            val opts = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            BitmapFactory.decodeFile(path.absolutePath, opts)
            var sample = 1
            while (opts.outWidth / sample > maxPx * 2) sample *= 2
            val bmp = BitmapFactory.decodeFile(
                path.absolutePath,
                BitmapFactory.Options().apply { inSampleSize = sample }
            )
            if (bmp != null) cache.put(key, bmp)
            bmp
        } catch (_: Throwable) {
            null
        }
    }

    fun save(bytes: ByteArray, target: File): Boolean = try {
        target.writeBytes(bytes)
        cache.evictAll()
        true
    } catch (_: Throwable) {
        false
    }
}
