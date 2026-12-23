package com.miaowmiaow.core.image.editor.components.layer

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.PorterDuff
import android.graphics.PorterDuffXfermode
import android.graphics.RectF
import androidx.core.graphics.createBitmap
import com.miaowmiaow.core.image.editor.components.ImageEditorState

class MosaicLayer(state: ImageEditorState) : StrokeLayer(state) {

    companion object {
        private const val DEFAULT_PAINT_SIZE = 30.0f
    }

    override val defaultPaintSize: Float = DEFAULT_PAINT_SIZE

    private lateinit var mosaicBitmap: Bitmap
    private var parentBitmap: Bitmap? = null
    private val rectF = RectF()

    init {
        paint.alpha = 0
        paint.style = Paint.Style.STROKE
        paint.strokeJoin = Paint.Join.ROUND
        paint.strokeCap = Paint.Cap.ROUND
        paint.strokeWidth = DEFAULT_PAINT_SIZE
        paint.xfermode = PorterDuffXfermode(PorterDuff.Mode.DST_IN)
    }

    fun setParentScale(scale: Float) = setPaintStrokeWidth(scale)

    fun undo(): Boolean = undoStroke(::drawParentBitmap)

    private fun drawParentBitmap() {
        parentBitmap?.let {
            layerCanvas.drawBitmap(it, null, rectF, null)
        }
    }

    fun installPreparedBitmap(bitmap: Bitmap, sourceBitmap: Bitmap) {
        parentBitmap = sourceBitmap
        rectF.set(0f, 0f, sourceBitmap.width.toFloat(), sourceBitmap.height.toFloat())
        mosaicBitmap = bitmap
        bindCanvas(bitmap)
    }

    override fun onSizeChanged(
        viewWidth: Int,
        viewHeight: Int,
        bitmapWidth: Int,
        bitmapHeight: Int
    ) {
        rectF.set(0f, 0f, bitmapWidth.toFloat(), bitmapHeight.toFloat())
        mosaicBitmap = createBitmap(bitmapWidth, bitmapHeight)
        bindCanvas(mosaicBitmap) { drawParentBitmap() }
    }

    override fun onDraw(canvas: Canvas) {
        canvas.drawBitmap(mosaicBitmap, 0f, 0f, null)
    }

    /** 回收本图层创建的马赛克位图（parentBitmap 属调用方，不回收）。 */
    fun release() {
        if (::mosaicBitmap.isInitialized) {
            layerCanvas.setBitmap(null)
            if (!mosaicBitmap.isRecycled) mosaicBitmap.recycle()
        }
        parentBitmap = null
        clear()
    }
}
