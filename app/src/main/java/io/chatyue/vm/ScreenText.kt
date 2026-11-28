package io.chatyue.vm

import android.graphics.Bitmap
import android.graphics.Rect
import com.google.mlkit.vision.common.InputImage
import com.google.mlkit.vision.text.TextRecognition
import com.google.mlkit.vision.text.chinese.ChineseTextRecognizerOptions
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlin.coroutines.resume

/** 屏幕上识别到的一块文字，坐标是截图像素。 */
data class UiElem(
    val id: Int,
    val text: String,
    val box: Rect
) {
    val cx: Float get() = box.exactCenterX()
    val cy: Float get() = box.exactCenterY()
}

/**
 * 本机文字识别。容器画面是一张图，识别出带位置的文字后，
 * 智能体只需要挑「第几块」，坐标由本机算出，落点比让模型估坐标准得多。
 */
object ScreenText {

    private val recognizer by lazy {
        TextRecognition.getClient(ChineseTextRecognizerOptions.Builder().build())
    }

    suspend fun read(bmp: Bitmap, limit: Int = 40): List<UiElem> =
        suspendCancellableCoroutine { cont ->
            val image = InputImage.fromBitmap(bmp, 0)
            recognizer.process(image)
                .addOnSuccessListener { result ->
                    val out = ArrayList<UiElem>()
                    for (block in result.textBlocks) {
                        for (line in block.lines) {
                            val t = line.text.trim()
                            if (t.isEmpty()) continue
                            val b = line.boundingBox ?: continue
                            if (b.width() <= 0 || b.height() <= 0) continue
                            out.add(UiElem(0, t.take(40), b))
                        }
                    }
                    val cleaned = out
                        .filter { it.box.width() >= 8 && it.box.height() >= 8 }
                        .distinctBy { "${it.text}|${it.box.left / 12}|${it.box.top / 12}" }
                        .sortedWith(compareBy({ it.box.top / 40 }, { it.box.left }))
                        .take(limit)
                        .mapIndexed { i, e -> e.copy(id = i + 1) }
                    if (cont.isActive) cont.resume(cleaned)
                }
                .addOnFailureListener {
                    if (cont.isActive) cont.resume(emptyList())
                }
        }

    fun close() {
        runCatching { recognizer.close() }
    }
}
