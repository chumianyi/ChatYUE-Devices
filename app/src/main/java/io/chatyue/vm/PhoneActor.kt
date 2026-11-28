package io.chatyue.vm

import android.content.Context
import android.graphics.Bitmap
import android.util.Base64
import io.chatyue.core.Store
import io.chatyue.net.Cloud
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import org.json.JSONObject
import java.io.ByteArrayOutputStream

data class PhoneStep(
    val index: Int,
    val thought: String,
    val action: String,
    val thumb: Bitmap?,
    val error: String = ""
)

/**
 * 手机操作循环：取帧 → 视觉模型决策 → 注入真实触摸 → 再取帧。
 * 每一步都落一条记录，界面同步显示动作与当时的画面缩略图。
 */
class PhoneActor(
    private val ctx: Context,
    private val scope: CoroutineScope,
    private val onStep: (PhoneStep) -> Unit,
    private val onBusy: (String) -> Unit,
    private val onDone: (String, Boolean) -> Unit
) {
    private var job: Job? = null
    val running: Boolean get() = job?.isActive == true

    fun stop() {
        job?.cancel()
        job = null
        onBusy("")
    }

    fun start(task: String, maxSteps: Int = 16) {
        if (running) return
        job = scope.launch(Dispatchers.IO) {
            if (Vm.state != VmState.RUNNING) {
                onDone("容器还没启动完成，无法操作。", false)
                return@launch
            }
            val cookie = Store.cookie(ctx)
            if (cookie == null) {
                onDone("需要先在「设置」里登录，视觉模型走云端通道。", false)
                return@launch
            }
            val history = ArrayList<String>()
            var finished = false
            var prevTexts: List<String> = emptyList()
            var prevLabel: String? = null
            var softFails = 0
            for (i in 0 until maxSteps) {
                if (!isActive) return@launch
                onBusy("正在读屏幕…")
                val shot = Vm.capture()
                if (shot == null) {
                    onStep(PhoneStep(i, "读取画面失败", "无法从容器取帧", null, "PixelCopy 返回空"))
                    onDone("无法读取容器画面，请确认容器正在前台运行。", false)
                    return@launch
                }
                val scaled = scaleToWidth(shot, 720)
                val b64 = jpegBase64(scaled)
                onBusy(if (i == 0) "正在读屏幕…" else "正在识别元素…")
                val elems = ScreenText.read(scaled)
                val texts = elems.map { it.text }
                // 上一步点完画面没有任何变化，说明没点中，直接把这件事告诉模型
                if (prevLabel != null && prevTexts.isNotEmpty() && texts == prevTexts && history.isNotEmpty()) {
                    history[history.lastIndex] = "$prevLabel，但画面没有变化"
                }
                prevTexts = texts
                val payload = elems.map { e ->
                    Cloud.Element(
                        e.id, e.text,
                        intArrayOf(e.box.left, e.box.top, e.box.right, e.box.bottom)
                    )
                }
                onBusy(if (i == 0) "正在看屏幕…" else "正在判断下一步…")
                val decision = try {
                    Cloud.phoneAct(cookie, task, b64, scaled.width, scaled.height, i, history, payload)
                } catch (t: Throwable) {
                    // 单次没拿到可用动作不算终局，连续失败才停下
                    softFails++
                    onStep(PhoneStep(i, "这一步没有拿到可用动作", "重试", thumb(shot), t.message ?: "请求失败"))
                    if (softFails >= 3) {
                        onDone("视觉模型连续三次没有给出可用动作：" + (t.message ?: "未知错误"), false)
                        return@launch
                    }
                    delay(600)
                    continue
                }
                softFails = 0
                if (!isActive) return@launch
                val action = decision.action
                val type = action.optString("type")
                var label = describe(action)
                val note = action.optString("note")
                if (note.isNotBlank()) label = "$label（$note）"
                val executed = execute(action, scaled.width, scaled.height)
                onStep(PhoneStep(i, decision.thought, label, thumb(shot), if (executed) "" else "动作未执行"))
                history.add(label)
                prevLabel = label
                when (type) {
                    "done" -> {
                        finished = true
                        onDone(action.optString("summary").ifBlank { "任务结束" }, true)
                        break
                    }
                    "wait" -> delay(action.optLong("ms", 800).coerceIn(200, 4000))
                    else -> delay(900)
                }
                if (finished) break
            }
            if (!finished && isActive) {
                onDone("已执行 $maxSteps 步仍未结束，可继续下达更具体的指令。", false)
            }
        }
    }

    private fun execute(action: JSONObject, shotW: Int, shotH: Int): Boolean {
        val view = Vm.surfaceSize
        val vw = if (view[0] > 0) view[0].toFloat() else shotW.toFloat()
        val vh = if (view[1] > 0) view[1].toFloat() else shotH.toFloat()
        fun sx(v: Double) = (v * vw / shotW).toFloat().coerceIn(0f, vw - 1)
        fun sy(v: Double) = (v * vh / shotH).toFloat().coerceIn(0f, vh - 1)
        return when (action.optString("type")) {
            "tap" -> {
                VmInput.tap(sx(action.optDouble("x")), sy(action.optDouble("y")))
                true
            }
            "long_press" -> {
                VmInput.tap(sx(action.optDouble("x")), sy(action.optDouble("y")), 700)
                true
            }
            "swipe" -> {
                VmInput.swipe(
                    sx(action.optDouble("x1")), sy(action.optDouble("y1")),
                    sx(action.optDouble("x2")), sy(action.optDouble("y2"))
                )
                true
            }
            "key" -> {
                when (action.optString("name")) {
                    "home" -> VmInput.home()
                    "back" -> VmInput.back()
                    "recents" -> VmInput.recents()
                    "enter" -> VmInput.enter()
                }
                true
            }
            "wait" -> true
            "done" -> true
            else -> false
        }
    }

    private fun describe(action: JSONObject): String {
        val target = action.optString("target").takeIf { it.isNotBlank() }
        return when (action.optString("type")) {
            "tap" -> if (target != null) "点击「$target」" else "点击 (${action.optInt("x")}, ${action.optInt("y")})"
            "long_press" -> if (target != null) "长按「$target」" else "长按 (${action.optInt("x")}, ${action.optInt("y")})"
            "swipe" -> "滑动 (${action.optInt("x1")}, ${action.optInt("y1")}) → (${action.optInt("x2")}, ${action.optInt("y2")})"
            "key" -> when (action.optString("name")) {
                "home" -> "回到主屏"
                "back" -> "返回"
                "recents" -> "多任务"
                else -> "确认键"
            }
            "wait" -> "等待 ${action.optLong("ms", 800)} 毫秒"
            "done" -> "结束：" + action.optString("summary")
            else -> "未知动作"
        }
    }

    private fun scaleToWidth(src: Bitmap, width: Int): Bitmap {
        if (src.width <= width) return src
        val h = (src.height.toFloat() * width / src.width).toInt().coerceAtLeast(1)
        return Bitmap.createScaledBitmap(src, width, h, true)
    }

    private fun thumb(src: Bitmap): Bitmap {
        val w = 240
        val h = (src.height.toFloat() * w / src.width).toInt().coerceAtLeast(1)
        return Bitmap.createScaledBitmap(src, w, h, true)
    }

    private fun jpegBase64(bmp: Bitmap): String {
        val out = ByteArrayOutputStream()
        bmp.compress(Bitmap.CompressFormat.JPEG, 72, out)
        return Base64.encodeToString(out.toByteArray(), Base64.NO_WRAP)
    }
}
