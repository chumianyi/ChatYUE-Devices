package io.chatyue.net

import android.util.Base64
import io.chatyue.BuildConfig
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.withTimeout
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.Response
import okhttp3.WebSocket
import okhttp3.WebSocketListener
import org.json.JSONArray
import org.json.JSONObject
import java.util.UUID
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.TimeUnit

class CloudException(val code: String, message: String) : Exception(message)

data class Session(val cookie: String, val name: String, val userId: Long)

data class CloudAgent(
    val id: String,
    val name: String,
    val tagline: String,
    val prompt: String,
    val accent: Long,
    val model: String
)

data class ChatReply(val conversationId: String, val text: String, val reasoning: String)

/**
 * 云端通道：WebSocket 文本帧，一层 JSON 信封。
 * 地址由构建期注入，界面不展示；所有请求 id 独立复用，事件按 id 回流。
 */
object Cloud {
    private const val V = 3

    private val http = OkHttpClient.Builder()
        .connectTimeout(20, TimeUnit.SECONDS)
        .readTimeout(0, TimeUnit.SECONDS)
        .pingInterval(25, TimeUnit.SECONDS)
        .retryOnConnectionFailure(true)
        .build()

    private val channels = ConcurrentHashMap<String, Channel<JSONObject>>()
    @Volatile private var socket: WebSocket? = null
    @Volatile private var connecting: CompletableDeferred<Boolean>? = null
    @Volatile private var isOpen = false

    private val url: String
        get() = "ws://" + BuildConfig.CLOUD_HOST + "/chatyue"

    private val listener = object : WebSocketListener() {
        override fun onOpen(webSocket: WebSocket, response: Response) {
            isOpen = true
            connecting?.complete(true)
            connecting = null
        }

        override fun onMessage(webSocket: WebSocket, text: String) {
            val obj = try {
                JSONObject(text)
            } catch (_: Throwable) {
                return
            }
            val id = obj.optString("id", "")
            if (id.isEmpty()) return
            channels[id]?.trySend(obj)
        }

        override fun onFailure(webSocket: WebSocket, t: Throwable, response: Response?) {
            isOpen = false
            socket = null
            connecting?.complete(false)
            connecting = null
            failAll(t.message ?: "网络连接中断")
        }

        override fun onClosed(webSocket: WebSocket, code: Int, reason: String) {
            isOpen = false
            socket = null
            failAll("连接已关闭")
        }
    }

    private fun failAll(reason: String) {
        val ids = channels.keys.toList()
        ids.forEach { id ->
            channels.remove(id)?.trySend(JSONObject().put("id", id).put("type", "error")
                .put("data", JSONObject().put("code", "disconnected").put("message", reason)))
        }
    }

    suspend fun ensureConnected() {
        if (isOpen && socket != null) return
        val deferred = synchronized(this) {
            if (isOpen && socket != null) return
            val d = connecting ?: CompletableDeferred<Boolean>().also { connecting = it }
            if (socket == null) {
                val request = Request.Builder().url(url).build()
                socket = http.newWebSocket(request, listener)
            }
            d
        }
        val ok = try {
            withTimeout(15_000) { deferred.await() }
        } catch (_: Throwable) {
            false
        }
        if (!ok) {
            socket?.cancel()
            socket = null
            throw CloudException("offline", "连接云端失败，请检查网络")
        }
    }

    fun close() {
        isOpen = false
        socket?.close(1000, "bye")
        socket = null
    }

    private suspend fun raw(
        type: String,
        data: JSONObject,
        terminal: Set<String>,
        timeoutMs: Long = 90_000,
        onEvent: ((JSONObject) -> Unit)? = null
    ): JSONObject {
        ensureConnected()
        val id = UUID.randomUUID().toString().take(8)
        val ch = Channel<JSONObject>(Channel.UNLIMITED)
        channels[id] = ch
        val payload = JSONObject()
            .put("v", V)
            .put("id", id)
            .put("type", type)
            .put("data", data)
        val sent = socket?.send(payload.toString()) ?: false
        if (!sent) {
            channels.remove(id)
            throw CloudException("offline", "连接已断开，请重试")
        }
        try {
            while (true) {
                val obj = withTimeout(timeoutMs) { ch.receive() }
                val t = obj.optString("type")
                if (t in terminal) {
                    if (t == "error") {
                        val d = obj.optJSONObject("data") ?: JSONObject()
                        throw CloudException(d.optString("code", "error"), d.optString("message", "请求失败"))
                    }
                    return obj
                }
                if (t.endsWith(".error")) {
                    val d = obj.optJSONObject("data") ?: JSONObject()
                    throw CloudException(d.optString("code", "error"), d.optString("message", "请求失败"))
                }
                onEvent?.invoke(obj)
            }
        } finally {
            channels.remove(id)
        }
    }

    // ------------------------------------------------------------ 账号

    private fun sessionOf(obj: JSONObject): Session {
        val d = obj.optJSONObject("data") ?: JSONObject()
        val user = d.optJSONObject("user") ?: JSONObject()
        return Session(
            d.optString("cookie"),
            user.optString("nickname").ifEmpty { user.optString("username") },
            user.optLong("id")
        )
    }

    suspend fun register(username: String, password: String, nickname: String): Session {
        val data = JSONObject().put("username", username).put("password", password)
        if (nickname.isNotBlank()) data.put("nickname", nickname)
        return sessionOf(raw("register", data, setOf("auth.ok")))
    }

    suspend fun login(username: String, password: String): Session =
        sessionOf(raw("login", JSONObject().put("username", username).put("password", password), setOf("auth.ok")))

    suspend fun resume(cookie: String): Session {
        val obj = raw("resume", JSONObject().put("cookie", cookie), setOf("auth.ok"))
        val s = sessionOf(obj)
        return if (s.cookie.isBlank()) Session(cookie, s.name, s.userId) else s
    }

    suspend fun logout(cookie: String) {
        try {
            raw("logout", JSONObject().put("cookie", cookie), setOf("logout.ok"), 15_000)
        } catch (_: Throwable) {
        }
    }

    // ------------------------------------------------------------ 智能体

    suspend fun agents(cookie: String): List<CloudAgent> {
        val obj = raw("agents.list", JSONObject().put("cookie", cookie), setOf("agents.ok"), 30_000)
        val arr = obj.optJSONObject("data")?.optJSONArray("agents") ?: JSONArray()
        val out = ArrayList<CloudAgent>(arr.length())
        for (i in 0 until arr.length()) {
            val o = arr.optJSONObject(i) ?: continue
            val accent = try {
                java.lang.Long.parseLong(o.optString("accent").removePrefix("FF").removePrefix("0x"), 16) or 0xFF000000L
            } catch (_: Throwable) {
                0xFF2E4B4AL
            }
            out.add(
                CloudAgent(
                    id = o.optString("id"),
                    name = o.optString("name"),
                    tagline = o.optString("tagline"),
                    prompt = o.optString("system_prompt"),
                    accent = accent,
                    model = o.optString("model", "thinking")
                )
            )
        }
        return out
    }

    suspend fun avatar(cookie: String, id: String): ByteArray {
        val obj = raw("avatar.get", JSONObject().put("cookie", cookie).put("id", id), setOf("avatar.ok"), 60_000)
        val b64 = obj.optJSONObject("data")?.optString("b64").orEmpty()
        if (b64.isEmpty()) throw CloudException("image_error", "头像为空")
        return Base64.decode(b64, Base64.DEFAULT)
    }

    suspend fun generateImage(cookie: String, prompt: String): ByteArray {
        val obj = raw(
            "image.generate",
            JSONObject().put("cookie", cookie).put("prompt", prompt),
            setOf("image.ok"),
            120_000
        )
        val b64 = obj.optJSONObject("data")?.optString("b64").orEmpty()
        if (b64.isEmpty()) throw CloudException("image_error", "图片为空")
        return Base64.decode(b64, Base64.DEFAULT)
    }

    // ------------------------------------------------------------ 对话

    suspend fun chatCloud(
        cookie: String,
        agentId: String,
        content: String,
        conversationId: String?,
        onReasoning: (String) -> Unit,
        onDelta: (String) -> Unit
    ): ChatReply {
        val data = JSONObject()
            .put("cookie", cookie)
            .put("agent_id", agentId)
            .put("content", content)
            .put("search", false)
        if (!conversationId.isNullOrBlank()) data.put("conversation_id", conversationId)
        val answer = StringBuilder()
        val reason = StringBuilder()
        val done = raw("agent.chat", data, setOf("chat.done"), 240_000) { ev ->
            when (ev.optString("type")) {
                "chat.reasoning" -> {
                    val piece = ev.optJSONObject("data")?.optString("content").orEmpty()
                    if (piece.isNotEmpty()) {
                        reason.append(piece)
                        onReasoning(piece)
                    }
                }
                "chat.delta" -> {
                    val piece = ev.optJSONObject("data")?.optString("content").orEmpty()
                    if (piece.isNotEmpty()) {
                        answer.append(piece)
                        onDelta(piece)
                    }
                }
            }
        }
        val d = done.optJSONObject("data") ?: JSONObject()
        return ChatReply(
            d.optString("conversation_id"),
            d.optString("content").ifEmpty { answer.toString() },
            d.optString("reasoning").ifEmpty { reason.toString() }
        )
    }

    suspend fun chatLocal(
        cookie: String,
        system: String,
        history: List<Pair<String, String>>,
        content: String,
        mode: String,
        onReasoning: (String) -> Unit,
        onDelta: (String) -> Unit
    ): ChatReply {
        val arr = JSONArray()
        history.takeLast(20).forEach { (role, text) ->
            arr.put(JSONObject().put("role", role).put("content", text))
        }
        val data = JSONObject()
            .put("cookie", cookie)
            .put("system", system)
            .put("messages", arr)
            .put("content", content)
            .put("mode", mode)
        val answer = StringBuilder()
        val reason = StringBuilder()
        val done = raw("local.chat", data, setOf("chat.done"), 240_000) { ev ->
            when (ev.optString("type")) {
                "chat.reasoning" -> {
                    val piece = ev.optJSONObject("data")?.optString("content").orEmpty()
                    if (piece.isNotEmpty()) {
                        reason.append(piece)
                        onReasoning(piece)
                    }
                }
                "chat.delta" -> {
                    val piece = ev.optJSONObject("data")?.optString("content").orEmpty()
                    if (piece.isNotEmpty()) {
                        answer.append(piece)
                        onDelta(piece)
                    }
                }
            }
        }
        val d = done.optJSONObject("data") ?: JSONObject()
        return ChatReply("", d.optString("content").ifEmpty { answer.toString() },
            d.optString("reasoning").ifEmpty { reason.toString() })
    }

    // ------------------------------------------------------------ 手机操控

    data class PhoneDecision(val action: JSONObject, val thought: String)

    /** 本机识别出的可点元素，[box] 为 [x1,y1,x2,y2]（截图像素）。 */
    data class Element(val id: Int, val text: String, val box: IntArray)

    suspend fun phoneAct(
        cookie: String,
        task: String,
        jpegBase64: String,
        width: Int,
        height: Int,
        step: Int,
        history: List<String>,
        elements: List<Element> = emptyList()
    ): PhoneDecision {
        val arr = JSONArray()
        history.takeLast(8).forEach { arr.put(it) }
        val els = JSONArray()
        elements.take(48).forEach { e ->
            val b = JSONArray()
            e.box.forEach { b.put(it) }
            els.put(JSONObject().put("id", e.id).put("text", e.text).put("box", b))
        }
        val data = JSONObject()
            .put("cookie", cookie)
            .put("task", task)
            .put("image", jpegBase64)
            .put("width", width)
            .put("height", height)
            .put("step", step)
            .put("history", arr)
            .put("elements", els)
        val obj = raw("phone.act", data, setOf("phone.action"), 120_000)
        val d = obj.optJSONObject("data") ?: JSONObject()
        val action = d.optJSONObject("action") ?: JSONObject().put("type", "wait").put("ms", 800)
        return PhoneDecision(action, d.optString("thought"))
    }
}
