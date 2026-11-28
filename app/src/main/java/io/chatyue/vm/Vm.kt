package io.chatyue.vm

import android.app.Activity
import android.content.Context
import android.graphics.Bitmap
import android.graphics.PixelFormat
import android.os.Handler
import android.os.Looper
import android.util.DisplayMetrics
import android.view.KeyEvent
import android.view.MotionEvent
import android.view.SurfaceHolder
import android.view.SurfaceView
import android.view.WindowManager
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import io.twoyi.Renderer
import io.twoyi.TwoyiStatusManager
import io.twoyi.utils.RomManager
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import java.io.File
import java.lang.ref.WeakReference
import java.util.concurrent.TimeUnit
import kotlin.coroutines.resume

enum class VmState { IDLE, EXTRACTING, BOOTING, RUNNING, SUSPENDED, FAILED }

object Vm {
    var state by mutableStateOf(VmState.IDLE)
        private set
    var status by mutableStateOf("容器未启动")
        private set
    var error by mutableStateOf("")
        private set
    var surfaceSize by mutableStateOf(IntArray(2))
        private set

    /** 本次进程内是否已经成功开过一次机；决定新 Surface 是 init 还是 resetWindow。 */
    var bootedOnce by mutableStateOf(false)
        private set

    private var surfaceRef: WeakReference<VmSurfaceView>? = null
    private val main = Handler(Looper.getMainLooper())

    fun bind(view: VmSurfaceView) {
        surfaceRef = WeakReference(view)
        surfaceSize = intArrayOf(view.width, view.height)
    }

    fun unbind(view: VmSurfaceView) {
        if (surfaceRef?.get() === view) surfaceRef = null
    }

    fun onSurfaceReady(w: Int, h: Int) {
        surfaceSize = intArrayOf(w, h)
        if (state == VmState.BOOTING) {
            status = "容器启动中，首次开机约一分钟"
        }
    }

    fun keepAwake(activity: Activity) {
        activity.window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
    }

    fun allowSleep(activity: Activity) {
        activity.window.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
    }

    fun resetError() {
        error = ""
    }

    private fun romReady(c: Context) = RomManager.romExist(c)

    /** 解压 ROM（仅首次或升级）并准备启动文件。 */
    suspend fun prepare(ctx: Context): Boolean = withContext(Dispatchers.IO) {
        try {
            state = VmState.EXTRACTING
            error = ""
            status = if (romReady(ctx)) "检查容器镜像…" else "首次启动：正在解压 200MB 系统镜像…"
            val exist = RomManager.romExist(ctx)
            val upgrade = RomManager.needsUpgrade(ctx)
            if (!exist || upgrade) {
                RomManager.extractRootfs(ctx, exist, upgrade, false)
            }
            status = "写入容器启动配置…"
            RomManager.initRootfs(ctx)
            RomManager.ensureBootFiles(ctx)
            if (!RomManager.romExist(ctx)) {
                state = VmState.FAILED
                error = "镜像解压后仍找不到容器入口，请重试或清理后重新解压。"
                return@withContext false
            }
            true
        } catch (t: Throwable) {
            state = VmState.FAILED
            error = "准备容器失败：" + (t.message ?: t.javaClass.simpleName)
            false
        }
    }

    fun markBooting() {
        TwoyiStatusManager.getInstance().reset()
        state = VmState.BOOTING
        status = "容器启动中"
        error = ""
    }

    /** 由 SurfaceView 在 surfaceCreated 后调用，触发 native 引擎。 */
    fun initRenderer(holder: SurfaceHolder, ctx: Context, xdpi: Float, ydpi: Float) {
        try {
            Renderer.init(holder.surface, RomManager.getLoaderPath(ctx), xdpi, ydpi, 45)
        } catch (t: Throwable) {
            state = VmState.FAILED
            error = "引擎初始化失败：" + (t.message ?: t.javaClass.simpleName)
        }
    }

    suspend fun awaitBoot(seconds: Long): Boolean = withContext(Dispatchers.IO) {
        val ok = try {
            TwoyiStatusManager.getInstance().waitBoot(seconds, TimeUnit.SECONDS)
        } catch (t: Throwable) {
            false
        }
        if (ok) {
            bootedOnce = true
            state = VmState.RUNNING
            status = "容器运行中"
            error = ""
        } else {
            state = VmState.FAILED
            error = "开机超时。可在下方查看容器日志，或清理镜像后重试。"
        }
        ok
    }

    fun markDetached() {
        if (state == VmState.RUNNING || state == VmState.BOOTING) {
            state = if (bootedOnce) VmState.SUSPENDED else VmState.IDLE
            status = if (bootedOnce) "容器在后台运行" else "容器未启动"
        }
    }

    /** 从后台接回画面：容器没死就只重新绑定窗口，不再 init 一次。 */
    fun resume() {
        state = if (bootedOnce && TwoyiStatusManager.getInstance().isStarted) {
            VmState.RUNNING
        } else {
            VmState.IDLE
        }
        status = if (state == VmState.RUNNING) "容器运行中" else "容器未启动"
        error = ""
    }

    fun reset() {
        if (state == VmState.RUNNING || state == VmState.BOOTING) return
        state = VmState.IDLE
        status = "容器未启动"
        error = ""
    }

    /** 释放容器进程：渲染窗口销毁后，容器进程也要收掉，下次启动才是干净的一次开机。 */
    fun shutdownContainer(ctx: Context) {
        Thread {
            try {
                io.twoyi.utils.ShellUtil.newSh().newJob()
                    .add("ps -A -o PID,NAME | grep loader64 | grep -v grep | awk '{print \$1}' | xargs -r kill -9")
                    .exec()
            } catch (_: Throwable) {
            }
            try {
                io.twoyi.utils.ShellUtil.newSh().newJob()
                    .add("ps -A -o PID,NAME | grep -E 'libloader|rootfs' | grep -v grep | awk '{print \$1}' | xargs -r kill -9")
                    .exec()
            } catch (_: Throwable) {
            }
            TwoyiStatusManager.getInstance().reset()
        }.start()
    }

    fun logTail(ctx: Context, lines: Int = 40): String {
        val files = listOf(File(ctx.dataDir, "last_kmsg"), File(ctx.dataDir, "kmsg"))
        for (f in files) {
            if (f.exists()) {
                return try {
                    f.readLines().takeLast(lines).joinToString("\n")
                } catch (_: Throwable) {
                    ""
                }
            }
        }
        return ""
    }

    /** 从 SurfaceView 读回一帧。PixelCopy 是系统真实取帧，不是渲染伪造。 */
    suspend fun capture(): Bitmap? {
        val view = surfaceRef?.get() ?: return null
        if (view.width <= 0 || view.height <= 0) return null
        return withContext(Dispatchers.Main) {
            suspendCancellableCoroutine { cont ->
                val bmp = Bitmap.createBitmap(view.width, view.height, Bitmap.Config.ARGB_8888)
                try {
                    android.view.PixelCopy.request(view, bmp, { result ->
                        if (result == android.view.PixelCopy.SUCCESS) cont.resume(bmp)
                        else {
                            bmp.recycle()
                            cont.resume(null)
                        }
                    }, main)
                } catch (t: Throwable) {
                    bmp.recycle()
                    cont.resume(null)
                }
            }
        }
    }
}

class VmSurfaceView(context: Context) : SurfaceView(context), SurfaceHolder.Callback {
    private var initialized = false

    init {
        holder.addCallback(this)
        holder.setFormat(PixelFormat.RGBA_8888)
        isFocusable = true
        isFocusableInTouchMode = true
        setOnTouchListener { _, event ->
            if (Vm.state == VmState.RUNNING || Vm.state == VmState.BOOTING) {
                Renderer.handleTouch(event)
            }
            true
        }
    }

    override fun surfaceCreated(holder: SurfaceHolder) {
        val wm = context.getSystemService(Context.WINDOW_SERVICE) as WindowManager
        val metrics = DisplayMetrics()
        @Suppress("DEPRECATION")
        wm.defaultDisplay.getRealMetrics(metrics)
        if (!initialized) {
            initialized = true
            if (!Vm.bootedOnce || !TwoyiStatusManager.getInstance().isStarted) {
                Vm.initRenderer(holder, context.applicationContext, metrics.xdpi, metrics.ydpi)
            }
        }
        Vm.bind(this)
        Vm.onSurfaceReady(width, height)
        requestFocus()
    }

    override fun surfaceChanged(holder: SurfaceHolder, format: Int, width: Int, height: Int) {
        if (width > 0 && height > 0) {
            Renderer.resetWindow(holder.surface, 0, 0, width, height)
        }
        Vm.bind(this)
        Vm.onSurfaceReady(width, height)
        if (Vm.bootedOnce && TwoyiStatusManager.getInstance().isStarted &&
            Vm.state != VmState.RUNNING && Vm.state != VmState.BOOTING
        ) {
            Vm.resume()
        }
    }

    override fun surfaceDestroyed(holder: SurfaceHolder) {
        try {
            Renderer.removeWindow(holder.surface)
        } catch (_: Throwable) {
        }
        initialized = false
        Vm.unbind(this)
        Vm.markDetached()
    }
}

/** 真实输入注入：MotionEvent / keycode 直接进 native 渲染器。 */
object VmInput {
    private val main = Handler(Looper.getMainLooper())

    fun tap(x: Float, y: Float, holdMs: Long = 70) {
        main.post {
            val now = android.os.SystemClock.uptimeMillis()
            val down = MotionEvent.obtain(now, now, MotionEvent.ACTION_DOWN, x, y, 0)
            Renderer.handleTouch(down)
            down.recycle()
            main.postDelayed({
                val t = android.os.SystemClock.uptimeMillis()
                val up = MotionEvent.obtain(t, t, MotionEvent.ACTION_UP, x, y, 0)
                Renderer.handleTouch(up)
                up.recycle()
            }, holdMs)
        }
    }

    fun swipe(x1: Float, y1: Float, x2: Float, y2: Float, durationMs: Long = 320) {
        main.post {
            val start = android.os.SystemClock.uptimeMillis()
            val down = MotionEvent.obtain(start, start, MotionEvent.ACTION_DOWN, x1, y1, 0)
            Renderer.handleTouch(down)
            down.recycle()
            val steps = 14
            for (i in 1..steps) {
                val p = i / steps.toFloat()
                val x = x1 + (x2 - x1) * p
                val y = y1 + (y2 - y1) * p
                val ev = MotionEvent.obtain(start, start + (durationMs * p).toLong(), MotionEvent.ACTION_MOVE, x, y, 0)
                Renderer.handleTouch(ev)
                ev.recycle()
            }
            val end = android.os.SystemClock.uptimeMillis()
            val up = MotionEvent.obtain(end, end, MotionEvent.ACTION_UP, x2, y2, 0)
            Renderer.handleTouch(up)
            up.recycle()
        }
    }

    fun key(code: Int) {
        main.post { Renderer.sendKeycode(code) }
    }

    fun home() = key(KeyEvent.KEYCODE_HOME)
    fun back() = key(KeyEvent.KEYCODE_BACK)
    fun recents() = key(KeyEvent.KEYCODE_APP_SWITCH)
    fun enter() = key(KeyEvent.KEYCODE_ENTER)
}
