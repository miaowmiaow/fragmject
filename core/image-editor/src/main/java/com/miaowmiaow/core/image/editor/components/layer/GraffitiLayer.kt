package com.miaowmiaow.core.image.editor.components.layer

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.PorterDuff
import androidx.annotation.ColorInt
import androidx.core.graphics.createBitmap
import com.miaowmiaow.core.image.editor.components.ImageEditorState

class GraffitiLayer(state: ImageEditorState) : StrokeLayer(state) {

    companion object {
        private const val DEFAULT_PAINT_SIZE = 25.0f
    }

    override val defaultPaintSize: Float = DEFAULT_PAINT_SIZE

    private lateinit var graffitiBitmap: Bitmap

    init {
        paint.isAntiAlias = true
        paint.isDither = true
        paint.strokeCap = Paint.Cap.ROUND
        paint.strokeJoin = Paint.Join.ROUND
        paint.style = Paint.Style.STROKE
        paint.strokeWidth = DEFAULT_PAINT_SIZE
    }

    fun setParentScale(scale: Float) = setPaintStrokeWidth(scale)

    fun setPaintColor(@ColorInt color: Int) {
        paint.color = color
    }

    fun undo(): Boolean = undoStroke { layerCanvas.drawColor(0, PorterDuff.Mode.CLEAR) }

    fun installPreparedBitmap(bitmap: Bitmap) {
        graffitiBitmap = bitmap
        bindCanvas(bitmap)
    }

    override fun onSizeChanged(
        viewWidth: Int,
        viewHeight: Int,
        bitmapWidth: Int,
        bitmapHeight: Int
    ) {
        graffitiBitmap = createBitmap(bitmapWidth, bitmapHeight)
        bindCanvas(graffitiBitmap)
    }

    override fun onDraw(canvas: Canvas) {
        canvas.drawBitmap(graffitiBitmap, 0f, 0f, null)
    }

    /** 回收本图层持有的涂鸦位图。 */
    fun release() {
        if (::graffitiBitmap.isInitialized) {
            layerCanvas.setBitmap(null)
            if (!graffitiBitmap.isRecycled) graffitiBitmap.recycle()
        }
        clear()
    }
}
