package io.chatyue.engine

import android.content.Context
import android.util.DisplayMetrics
import android.view.MotionEvent
import android.view.SurfaceHolder
import android.view.SurfaceView
import android.view.WindowManager
import io.twoyi.Renderer
import io.twoyi.utils.RomManager

/**
 * 承载 twoyi native 渲染的 SurfaceView。
 * Renderer.init 在 surfaceCreated 时调用，loader 路径由 RomManager 提供。
 */
class VmSurface(context: Context) : SurfaceView(context), SurfaceHolder.Callback {
    var onReady: (() -> Unit)? = null

    init {
        holder.addCallback(this)
        setOnTouchListener { _, event ->
            Renderer.handleTouch(event)
            true
        }
        isFocusable = true
        requestFocus()
    }

    override fun surfaceCreated(holder: SurfaceHolder) {
        val wm = context.getSystemService(Context.WINDOW_SERVICE) as WindowManager
        val metrics = DisplayMetrics()
        @Suppress("DEPRECATION")
        wm.defaultDisplay.getRealMetrics(metrics)
        Renderer.init(
            holder.surface,
            RomManager.getLoaderPath(context),
            metrics.xdpi,
            metrics.ydpi,
            45
        )
        onReady?.invoke()
    }

    override fun surfaceChanged(holder: SurfaceHolder, format: Int, width: Int, height: Int) {
        Renderer.resetWindow(holder.surface, 0, 0, width, height)
    }

    override fun surfaceDestroyed(holder: SurfaceHolder) {
        Renderer.removeWindow(holder.surface)
    }

    override fun dispatchGenericMotionEvent(event: MotionEvent): Boolean {
        Renderer.handleTouch(event)
        return true
    }
}
