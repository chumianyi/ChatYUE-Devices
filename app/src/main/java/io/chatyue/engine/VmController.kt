package io.chatyue.engine

import android.os.Handler
import android.os.Looper
import android.view.KeyEvent
import android.view.MotionEvent
import io.twoyi.Renderer
import io.twoyi.TwoyiMessenger
import io.twoyi.TwoyiStatusManager
import kotlinx.coroutines.suspendCancellableCoroutine
import java.util.concurrent.TimeUnit
import kotlin.coroutines.resume

/**
 * 虚拟机控制器：把「AI 操作手机」的高级动作翻译成 twoyi native 引擎的输入注入。
 * 所有动作最终走 Renderer.handleTouch / Renderer.sendKeycode，是真引擎调用，不是模拟 UI。
 */
object VmController {
    private val main = Handler(Looper.getMainLooper())

    val isRunning: Boolean get() = TwoyiStatusManager.getInstance().isStarted

    suspend fun waitBoot(timeoutSec: Long = 20): Boolean = suspendCancellableCoroutine { cont ->
        Thread {
            val ok = try {
                TwoyiStatusManager.getInstance().waitBoot(timeoutSec, TimeUnit.SECONDS)
            } catch (_: Throwable) {
                false
            }
            main.post { cont.resume(ok) }
        }.start()
    }

    fun ping() = TwoyiMessenger.getInstance().send(TwoyiMessenger.PING)

    /** 点击容器内坐标 (x, y)。 */
    fun tap(x: Float, y: Float) {
        main.post {
            val now = System.currentTimeMillis()
            val down = MotionEvent.obtain(now, now, MotionEvent.ACTION_DOWN, x, y, 0)
            val up = MotionEvent.obtain(now, now + 60, MotionEvent.ACTION_UP, x, y, 0)
            try {
                Renderer.handleTouch(down)
                Renderer.handleTouch(up)
            } finally {
                down.recycle()
                up.recycle()
            }
        }
    }

    /** 从 (x1,y1) 滑动到 (x2,y2)，steps 步。 */
    fun swipe(x1: Float, y1: Float, x2: Float, y2: Float, steps: Int = 12, durationMs: Long = 300) {
        main.post {
            val start = System.currentTimeMillis()
            val down = MotionEvent.obtain(start, start, MotionEvent.ACTION_DOWN, x1, y1, 0)
            Renderer.handleTouch(down)
            down.recycle()
            for (i in 1..steps) {
                val t = i / steps.toFloat()
                val x = x1 + (x2 - x1) * t
                val y = y1 + (y2 - y1) * t
                val ev = MotionEvent.obtain(start, start + (durationMs * t).toLong(),
                    MotionEvent.ACTION_MOVE, x, y, 0)
                Renderer.handleTouch(ev)
                ev.recycle()
            }
            val up = MotionEvent.obtain(start, start + durationMs, MotionEvent.ACTION_UP, x2, y2, 0)
            Renderer.handleTouch(up)
            up.recycle()
        }
    }

    /** 发送单个按键。 */
    fun key(keycode: Int) {
        main.post { Renderer.sendKeycode(keycode) }
    }

    fun home() = key(KeyEvent.KEYCODE_HOME)
    fun back() = key(KeyEvent.KEYCODE_BACK)
    fun recents() = key(KeyEvent.KEYCODE_APP_SWITCH)
    fun power() = key(KeyEvent.KEYCODE_POWER)

    /** 输入文本：逐字符映射为 keycode。ASCII 可精确输入，中文由智能体经剪贴板路径处理。 */
    fun inputText(text: String) {
        main.post {
            for (ch in text) {
                val code = charToKeycode(ch)
                if (code != 0) Renderer.sendKeycode(code)
            }
        }
    }

    private fun charToKeycode(ch: Char): Int = when (ch) {
        ' ' -> KeyEvent.KEYCODE_SPACE
        '\n' -> KeyEvent.KEYCODE_ENTER
        in 'a'..'z' -> KeyEvent.KEYCODE_A + (ch - 'a')
        in 'A'..'Z' -> KeyEvent.KEYCODE_A + (ch - 'A')
        in '0'..'9' -> KeyEvent.KEYCODE_0 + (ch - '0')
        '.' -> KeyEvent.KEYCODE_PERIOD
        ',' -> KeyEvent.KEYCODE_COMMA
        '@' -> KeyEvent.KEYCODE_AT
        '-' -> KeyEvent.KEYCODE_MINUS
        else -> 0
    }

    /** AI 结构化动作执行：JSON 由智能体返回，App 层翻译成引擎调用。 */
    fun executeAction(action: VmAction) {
        when (action) {
            is VmAction.Tap -> tap(action.x, action.y)
            is VmAction.Swipe -> swipe(action.x1, action.y1, action.x2, action.y2)
            is VmAction.Key -> key(action.code)
            is VmAction.Text -> inputText(action.text)
            VmAction.Home -> home()
            VmAction.Back -> back()
            VmAction.Recents -> recents()
        }
    }
}

sealed interface VmAction {
    data class Tap(val x: Float, val y: Float) : VmAction
    data class Swipe(val x1: Float, val y1: Float, val x2: Float, val y2: Float) : VmAction
    data class Key(val code: Int) : VmAction
    data class Text(val text: String) : VmAction
    data object Home : VmAction
    data object Back : VmAction
    data object Recents : VmAction
}
