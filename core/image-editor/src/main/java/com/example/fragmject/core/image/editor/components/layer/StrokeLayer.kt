package com.example.fragmject.core.image.editor.components.layer

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Path
import android.view.MotionEvent
import com.example.fragmject.core.image.editor.components.ImageEditorState
import com.example.fragmject.core.image.editor.model.PaintPath
import java.util.Stack
import kotlin.math.abs

/**
 * 笔画图层的公共状态与触摸绘制逻辑。
 *
 * 涂鸦与马赛克只在「画布如何铺底 / 重绘」「Paint 初始化参数」上不同，其余
 * （路径采样、撤销/重做栈、清空、落笔与重绘路径）完全一致，收敛在这里避免两份漂移。
 */
abstract class StrokeLayer(protected val state: ImageEditorState) : ILayer {

    protected val paint = Paint()
    protected val path = Path()
    protected val layerCanvas = Canvas()
    private val paintPaths = Stack<PaintPath>()
    private val redoPaths = Stack<PaintPath>()
    private var touchX = 0f
    private var touchY = 0f
    var isEnabled = false

    protected abstract val defaultPaintSize: Float

    protected fun setPaintStrokeWidth(scale: Float) {
        paint.strokeWidth = defaultPaintSize / scale
    }

    /** 清空所有笔画（换源图时调用，避免旧笔画叠加到已合成过它们的新图上）。 */
    fun clear() {
        paintPaths.clear()
        redoPaths.clear()
        path.reset()
        state.invalidate()
    }

    protected fun undoStroke(restoreBackground: () -> Unit): Boolean {
        if (paintPaths.isNotEmpty()) {
            path.reset()
            restoreBackground()
            redoPaths.push(paintPaths.pop())
            redrawPaths()
            state.invalidate()
        }
        return paintPaths.isNotEmpty()
    }

    protected fun redoStroke(restoreBackground: () -> Unit): Boolean {
        if (redoPaths.isNotEmpty()) {
            path.reset()
            restoreBackground()
            paintPaths.push(redoPaths.pop())
            redrawPaths()
            state.invalidate()
        }
        return redoPaths.isNotEmpty()
    }

    /** 绑定新的画布位图，先铺底色再重放已有笔画。 */
    protected fun bindCanvas(bitmap: Bitmap, drawBackground: () -> Unit = {}) {
        layerCanvas.setBitmap(bitmap)
        drawBackground()
        redrawPaths()
        if (paintPaths.isNotEmpty()) state.invalidate()
    }

    private fun redrawPaths() {
        paintPaths.forEach { layerCanvas.drawPath(it.path, it.paint) }
    }

    override fun onTouchEvent(event: MotionEvent): Boolean {
        if (isEnabled) {
            when (event.action) {
                MotionEvent.ACTION_DOWN -> {
                    path.reset()
                    path.moveTo(event.x, event.y)
                    touchX = event.x
                    touchY = event.y
                }

                MotionEvent.ACTION_MOVE -> {
                    val dx = abs(event.x - touchX)
                    val dy = abs(event.y - touchY)
                    if (dx >= TOUCH_TOLERANCE || dy >= TOUCH_TOLERANCE) {
                        val x = (event.x + touchX) * 0.5f
                        val y = (event.y + touchY) * 0.5f
                        path.quadTo(touchX, touchY, x, y)
                        touchX = event.x
                        touchY = event.y
                    }
                }

                MotionEvent.ACTION_UP -> {
                    path.lineTo(event.x, event.y)
                    paintPaths.push(PaintPath(path, paint))
                }
            }
            layerCanvas.drawPath(path, paint)
            state.invalidate()
        }
        return isEnabled
    }

    private companion object {
        const val TOUCH_TOLERANCE = 4f
    }
}
