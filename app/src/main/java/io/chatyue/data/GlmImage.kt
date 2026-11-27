package io.chatyue.data

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Shader
import org.json.JSONObject
import java.io.File
import java.io.FileOutputStream
import java.net.HttpURLConnection
import java.net.URL
import java.util.concurrent.Executors

/**
 * 智能体头像：优先 GLM 免费图片模型 cogview-3-flash；无 Key 时本地 Canvas 绘制落盘兜底。
 * Key 只从用户设置读取，绝不硬编码。保证每个智能体都有图片。
 */
object GlmImage {
    const val KEY_GLM_IMAGE_KEY = "glm_image_key"
    private val io = Executors.newCachedThreadPool()
    private val cache = HashMap<String, Bitmap>()

    interface Callback { fun onDone(path: String?, source: String, bitmap: Bitmap?) }

    private fun pathFor(c: Context, a: ChatAgent) = File(File(c.filesDir, "avatars").apply { mkdirs() }, "${a.id}.png")

    fun existingPath(c: Context, a: ChatAgent): String? {
        val f = pathFor(c, a)
        return if (f.exists() && f.length() > 0) f.absolutePath else null
    }

    fun load(c: Context, a: ChatAgent): Bitmap? {
        cache[a.id]?.let { if (!it.isRecycled) return it }
        val f = pathFor(c, a)
        if (f.exists()) {
            try {
                BitmapFactory.decodeFile(f.absolutePath)?.let { cache[a.id] = it; return it }
            } catch (_: Throwable) {
            }
        }
        val bmp = drawLocal(a)
        cache[a.id] = bmp
        return bmp
    }

    fun generate(c: Context, a: ChatAgent, cb: Callback) {
        io.execute {
            val key = c.getSharedPreferences("chatyue", Context.MODE_PRIVATE).getString(KEY_GLM_IMAGE_KEY, "").orEmpty()
            var bmp: Bitmap? = null
            var path: String? = null
            var source = "local"
            if (key.length > 6) {
                try {
                    val url = requestGlm(key, a)
                    if (!url.isNullOrEmpty()) bmp = download(url)
                    if (bmp != null) {
                        path = save(c, a, bmp)
                        source = "glm"
                    }
                } catch (_: Throwable) {
                }
            }
            if (bmp == null) {
                bmp = drawLocal(a)
                path = save(c, a, bmp)
            }
            cache[a.id] = bmp
            android.os.Handler(android.os.Looper.getMainLooper()).post { cb.onDone(path, source, bmp) }
        }
    }

    fun ensureCloudAvatars(c: Context, clouds: List<ChatAgent>) {
        io.execute {
            for (a in clouds) {
                if (existingPath(c, a) != null) continue
                val bmp = drawLocal(a)
                save(c, a, bmp)
                cache[a.id] = bmp
            }
        }
    }

    private fun requestGlm(key: String, a: ChatAgent): String? {
        val conn = URL("https://open.bigmodel.cn/api/paas/v4/images/generations").openConnection() as HttpURLConnection
        conn.requestMethod = "POST"
        conn.setRequestProperty("Authorization", "Bearer $key")
        conn.setRequestProperty("Content-Type", "application/json")
        conn.connectTimeout = 20000
        conn.readTimeout = 60000
        conn.doOutput = true
        val body = JSONObject().apply {
            put("model", "cogview-3-flash")
            put("prompt", "A friendly professional assistant avatar portrait for ${a.name}, ${a.desc}, flat modern illustration, soft gradient background, centered, high quality")
            put("size", "512x512")
        }.toString()
        conn.outputStream.use { it.write(body.toByteArray(Charsets.UTF_8)) }
        if (conn.responseCode !in 200..299) return null
        val arr = JSONObject(conn.inputStream.use { it.readBytes() }.toString(Charsets.UTF_8)).optJSONArray("data") ?: return null
        if (arr.length() == 0) return null
        return arr.getJSONObject(0).optString("url").ifEmpty { null }
    }

    private fun download(url: String): Bitmap? {
        val conn = URL(url).openConnection() as HttpURLConnection
        conn.connectTimeout = 20000
        conn.readTimeout = 60000
        val bytes = conn.inputStream.use { it.readBytes() }
        return BitmapFactory.decodeByteArray(bytes, 0, bytes.size)
    }

    private fun save(c: Context, a: ChatAgent, bmp: Bitmap): String? = try {
        FileOutputStream(pathFor(c, a)).use { bmp.compress(Bitmap.CompressFormat.PNG, 100, it) }
        pathFor(c, a).absolutePath
    } catch (_: Throwable) {
        null
    }

    private fun drawLocal(a: ChatAgent): Bitmap {
        val size = 320
        val bmp = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bmp)
        val seed = kotlin.math.abs(a.id.hashCode())
        val h1 = (seed % 360).toFloat()
        val h2 = ((seed / 7) % 360).toFloat()
        val p = Paint(Paint.ANTI_ALIAS_FLAG)
        p.shader = LinearGradient(0f, 0f, size.toFloat(), size.toFloat(),
            Color.HSVToColor(floatArrayOf(h1, 0.55f, 0.95f)),
            Color.HSVToColor(floatArrayOf(h2, 0.6f, 0.72f)), Shader.TileMode.CLAMP)
        canvas.drawCircle(size / 2f, size / 2f, size / 2f, p)
        p.shader = null
        p.color = Color.WHITE
        p.textAlign = Paint.Align.CENTER
        p.textSize = 140f
        p.isFakeBoldText = true
        val ch = a.name.take(1).ifEmpty { "Y" }
        val fm = p.fontMetrics
        canvas.drawText(ch, size / 2f, size / 2f - (fm.ascent + fm.descent) / 2f, p)
        return bmp
    }
}
