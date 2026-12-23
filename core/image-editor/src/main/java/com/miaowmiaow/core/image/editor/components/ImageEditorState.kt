package com.miaowmiaow.core.image.editor.components

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Matrix
import android.graphics.Paint
import android.graphics.RectF
import android.net.Uri
import android.view.MotionEvent
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.unit.IntSize
import androidx.core.graphics.createBitmap
import androidx.core.graphics.scale
import androidx.core.graphics.values
import com.miaowmiaow.core.android.platform.media.getBitmapFromPath
import com.miaowmiaow.core.android.platform.media.getBitmapFromUri
import com.miaowmiaow.core.image.editor.R
import com.miaowmiaow.core.image.editor.components.layer.GraffitiLayer
import com.miaowmiaow.core.image.editor.components.layer.MosaicLayer
import com.miaowmiaow.core.image.editor.components.layer.OnStickerClickListener
import com.miaowmiaow.core.image.editor.components.layer.StickerLayer
import com.miaowmiaow.core.image.editor.model.StickerAttrs
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.util.Stack
import kotlin.math.abs
import kotlin.math.max

enum class ImageEditorMode { GRAFFITI, MOSAIC, STICKER }

@Stable
class ImageEditorState {
    var viewSize by mutableStateOf(IntSize.Zero)
    private var _mode by mutableStateOf(ImageEditorMode.STICKER)
    var isBin by mutableStateOf(false)
    var refreshTrigger by mutableLongStateOf(0L)

    private data class PreparedBitmapLayers(
        val mosaicPreview: Bitmap,
        val mosaicBase: Bitmap,
        val graffitiBase: Bitmap,
    )

    private val bitmapMatrix = Matrix()
    private val bitmapRectF = RectF()
    private var mosaicBitmap: Bitmap? = null
    val mosaicLayer = MosaicLayer(this)
    val graffitiLayer = GraffitiLayer(this)
    val stickerLayers = Stack<StickerLayer>()
    private var stickerLayerIndex = INVALID_ID

    private val binIcon: Bitmap
    private val binPaint = Paint()
    private val binRectF = RectF()
    private val binIconRectF = RectF()
    private val binTextPaint = Paint()
    private var binTextWidth = 0f
    private var binTextSize = BIN_TEXT_SIZE
    private var binTextBaselineY = 0f
    private var binTextX = 0f
    private var binTextY = 0f

    private var isDoubleTap = false
    private var lastTapTime = 0L
    private var initScaleX = 1f
    private var initScaleY = 1f

    private var bitmapPath: String? = null
    private var bitmapUri: Uri? = null

    private val loadScope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private var loadJob: Job? = null

    val context: Context

    constructor(context: Context) {
        this.context = context
        binIcon = BitmapFactory.decodeResource(context.resources, R.drawable.pe_bin)
        binPaint.style = Paint.Style.FILL
        binTextPaint.color = Color.WHITE
        binTextPaint.textSize = binTextSize
        binTextPaint.style = Paint.Style.STROKE
        binTextWidth = binTextPaint.measureText(BIN_TEXT)
        binTextBaselineY = abs(binTextPaint.ascent() + binTextPaint.descent()) * 0.5f
    }

    fun invalidate() {
        refreshTrigger++
    }

    fun currScaleX() = bitmapMatrix.values()[0]
    fun currScaleY() = bitmapMatrix.values()[4]
    fun currTranslateX() = bitmapMatrix.values()[2]
    fun currTranslateY() = bitmapMatrix.values()[5]

    fun setBitmapPathOrUri(path: String?, uri: Uri?) {
        this.bitmapPath = path
        this.bitmapUri = uri
        // 换源图（进入编辑器 / 裁剪回写）时丢弃旧图层：裁剪产物已经把文字、涂鸦、马赛克
        // 烧进像素，若保留图层会被再叠加一次，表现为「裁剪后文字变成两份」。
        clearLayers()
        if (viewSize.width > 0) initBitmap()
    }

    private fun clearLayers() {
        stickerLayers.clear()
        stickerLayerIndex = INVALID_ID
        isBin = false
        graffitiLayer.clear()
        mosaicLayer.clear()
    }

    fun setMode(mode: ImageEditorMode) {
        this._mode = mode
        graffitiLayer.isEnabled = mode == ImageEditorMode.GRAFFITI
        mosaicLayer.isEnabled = mode == ImageEditorMode.MOSAIC
        stickerLayers.forEach { it.isEnabled = mode == ImageEditorMode.STICKER }
    }

    fun setGraffitiColor(color: Int) {
        graffitiLayer.setPaintColor(color)
    }

    fun graffitiUndo() {
        graffitiLayer.undo()
    }

    fun mosaicUndo() {
        mosaicLayer.undo()
    }

    private fun syncStickerLayersParentMatrix() {
        stickerLayers.forEach { it.updateParentMatrix(bitmapMatrix) }
    }

    private fun clearStickerSelection() {
        stickerLayers.forEach { it.setSelected(false) }
    }

    private fun selectSticker(index: Int) {
        stickerLayers.forEachIndexed { stickerIndex, layer ->
            layer.setSelected(stickerIndex == index)
        }
    }

    fun setSticker(attrs: StickerAttrs, listener: OnStickerClickListener? = null) {
        val layer = StickerLayer(this, attrs, object : OnStickerClickListener {
            override fun onClick(attrs: StickerAttrs) {
                // 没有编辑/替换回调时不能移除：此时点击只应选中，静默删除是历史 bug
                val onEdit = listener ?: return
                if (stickerLayerIndex != INVALID_ID) {
                    stickerLayers.remove(stickerLayers[stickerLayerIndex])
                    stickerLayerIndex = INVALID_ID
                }
                onEdit.onClick(attrs)
            }
        })
        clearStickerSelection()
        layer.setSelected(true)
        layer.updateParentMatrix(bitmapMatrix)
        layer.onSizeChanged(
            viewSize.width,
            viewSize.height,
            bitmapRectF.width().toInt(),
            bitmapRectF.height().toInt()
        )
        stickerLayers.push(layer)
        invalidate()
    }

    /**
     * 合成当前编辑结果。
     *
     * 返回真实 Bitmap：原图未加载时返回 null，
     * 后续的尺寸校验、编码与落盘交由 ImageSaveCoordinator 处理。
     *
     * **不改写 [bitmapMatrix]**：本方法在后台线程执行（全尺寸合成是 CPU 重活），
     * 若沿用「临时把矩阵置为单位矩阵、绘制完再恢复」的写法，就会与 UI 线程的 [draw]
     * 争用同一份矩阵，画出错位的一帧。
     */
    fun saveBitmap(): Bitmap? {
        // 原图未加载（mosaicBitmap 为 null）时不产出无效位图，避免保存 1×1 透明图。
        if (mosaicBitmap == null) return null
        val width = max(bitmapRectF.width().toInt(), 1)
        val height = max(bitmapRectF.height().toInt(), 1)
        val bitmap = createBitmap(width, height)
        val canvas = Canvas(bitmap)
        canvas.drawColor(Color.TRANSPARENT)
        // 合成按单位矩阵 1:1 输出，与视图当前缩放/位移无关
        canvas.setMatrix(Matrix())
        drawContent(canvas)
        return bitmap
    }

    fun draw(canvas: Canvas) {
        canvas.setMatrix(bitmapMatrix)
        drawContent(canvas)
    }

    /** 内容绘制：矩阵由调用方设置（视图绘制用视图矩阵，合成保存用单位矩阵）。 */
    private fun drawContent(canvas: Canvas) {
        mosaicBitmap?.let { bitmap ->
            canvas.drawBitmap(bitmap, null, bitmapRectF, null)
            mosaicLayer.onDraw(canvas)
            graffitiLayer.onDraw(canvas)
            stickerLayers.forEach { it.onDraw(canvas) }
        }
        if (isBin) {
            val round = BIN_ROUND / currScaleX()
            canvas.drawRoundRect(binRectF, round, round, binPaint)
            canvas.drawBitmap(binIcon, null, binIconRectF, null)
            binTextPaint.textSize = binTextSize
            canvas.drawText(BIN_TEXT, binTextX, binTextY, binTextPaint)
        }
    }

    fun handleTouchEvent(event: MotionEvent): Boolean {
        val layerEvent = event.toLayerEvent()
        if (stickerLayerIndex == INVALID_ID) {
            hitTestStickerLayer(event, layerEvent)
        }
        val handled = handleStickerTouch(layerEvent) || handleDrawingTouch(layerEvent)
        if (!handled) {
            finishTouchIfReleased(event, layerEvent)
        }
        layerEvent.recycle()
        return handled
    }

    /** 把视图坐标换算成图层坐标，图层只认识自己的坐标系。 */
    private fun MotionEvent.toLayerEvent(): MotionEvent = MotionEvent.obtain(this).apply {
        setLocation(
            (x - currTranslateX()) / currScaleX(),
            (y - currTranslateY()) / currScaleY(),
        )
    }

    private fun hitTestStickerLayer(event: MotionEvent, layerEvent: MotionEvent) {
        for (index in stickerLayers.indices.reversed()) {
            if (stickerLayers[index].inStickerBounds(layerEvent.x, layerEvent.y)) {
                stickerLayerIndex = index
                break
            }
        }
        if (event.actionMasked != MotionEvent.ACTION_DOWN) return
        if (stickerLayerIndex != INVALID_ID) {
            selectSticker(stickerLayerIndex)
        } else {
            clearStickerSelection()
            invalidate()
        }
    }

    private fun handleStickerTouch(layerEvent: MotionEvent): Boolean {
        if (stickerLayerIndex == INVALID_ID) return false
        val sticker = stickerLayers[stickerLayerIndex]
        if (!sticker.onTouchEvent(layerEvent)) return false
        isBin = sticker.shouldShowDeleteBin()
        if (isBin) {
            computeBinRectF()
            val r = if (binRectF.contains(layerEvent.x, layerEvent.y)) 255 else 0
            binPaint.setARGB(127, r, 0, 0)
        }
        invalidate()
        return true
    }

    private fun handleDrawingTouch(layerEvent: MotionEvent): Boolean {
        if (mosaicLayer.onTouchEvent(layerEvent)) {
            mosaicLayer.setParentScale(currScaleX())
            invalidate()
            return true
        }
        if (graffitiLayer.onTouchEvent(layerEvent)) {
            graffitiLayer.setParentScale(currScaleX())
            invalidate()
            return true
        }
        return false
    }

    private fun finishTouchIfReleased(event: MotionEvent, layerEvent: MotionEvent) {
        if (event.actionMasked != MotionEvent.ACTION_UP) return
        if (isBin && stickerLayerIndex != INVALID_ID && binRectF.contains(layerEvent.x, layerEvent.y)) {
            stickerLayers.remove(stickerLayers[stickerLayerIndex])
        }
        isBin = false
        stickerLayerIndex = INVALID_ID
    }

    fun handleScroll(dx: Float, dy: Float) {
        val currBitmapWidth = bitmapRectF.width() * currScaleX()
        val currBitmapHeight = bitmapRectF.height() * currScaleY()
        var changed = false
        if (currTranslateX() + dx <= 0 && currTranslateX() + dx >= viewSize.width - currBitmapWidth) {
            bitmapMatrix.postTranslate(dx, 0f)
            changed = true
        }
        if (currTranslateY() + dy <= 0 && currTranslateY() + dy >= viewSize.height - currBitmapHeight) {
            bitmapMatrix.postTranslate(0f, dy)
            changed = true
        }
        if (changed) {
            syncStickerLayersParentMatrix()
            invalidate()
        }
    }

    fun handleScale(scaleFactor: Float, focusX: Float, focusY: Float) {
        val sx =
            if (currScaleX() * scaleFactor > initScaleX) scaleFactor else initScaleX / currScaleX()
        val sy =
            if (currScaleY() * scaleFactor > initScaleY) scaleFactor else initScaleY / currScaleY()
        bitmapMatrix.postScale(sx, sy, focusX, focusY)
        resetScaleOffset()
        syncStickerLayersParentMatrix()
        invalidate()
    }

    fun handleDoubleTap(x: Float, y: Float) {
        val now = System.currentTimeMillis()
        if (now - lastTapTime < DOUBLE_TAP_TIMEOUT) {
            if (isDoubleTap) {
                handleScale(1 / initScaleY / currScaleX(), x, y)
            } else {
                val currBitmapWidth = bitmapRectF.width() * currScaleX()
                handleScale(viewSize.width / currBitmapWidth, x, y)
            }
            isDoubleTap = !isDoubleTap
            lastTapTime = 0L
        } else {
            lastTapTime = now
        }
    }

    private fun resetScaleOffset() {
        val currBitmapWidth = bitmapRectF.width() * currScaleX()
        val currBitmapHeight = bitmapRectF.height() * currScaleY()
        bitmapMatrix.postTranslate(
            axisOffset(currBitmapWidth, currTranslateX(), viewSize.width.toFloat()),
            axisOffset(currBitmapHeight, currTranslateY(), viewSize.height.toFloat()),
        )
    }

    private fun axisOffset(contentSize: Float, translate: Float, viewExtent: Float): Float =
        if (contentSize < viewExtent) {
            (viewExtent - contentSize) * 0.5f - translate
        } else {
            when {
                translate > 0f -> -translate
                translate + contentSize < viewExtent -> viewExtent - contentSize - translate
                else -> 0f
            }
        }

    /**
     * 取消在途解码：页面离开组合时调用，避免在途解码协程泄漏。
     *
     * 只取消 [loadJob]、**不** cancel [loadScope]：后者 cancel 后不可重启，而本 View 的 state
     * 会被复用（编辑器 → 预览 → 返回），此后 [initBitmap] 的 launch 会立即被取消，表现为画布空白。
     * 避免泄漏的目的由 loadJob.cancel() 达成；loadScope 是 view 级作用域，随 view 一起回收。
     */
    fun release() {
        loadJob?.cancel()
        loadJob = null
        // 只在 release 阶段回收本状态自己持有的位图；调用方传入的源图 / 贴纸位图不回收
        mosaicBitmap?.takeIf { !it.isRecycled }?.recycle()
        mosaicBitmap = null
        mosaicLayer.release()
        graffitiLayer.release()
        stickerLayers.clear()
        if (binIcon.isRecycled.not()) binIcon.recycle()
    }

    fun initBitmap() {
        val w = viewSize.width
        val h = viewSize.height
        if (w == 0 || h == 0) return
        // 串行加载：新尺寸到来时取消上一次解码，避免旧位图覆盖新结果
        loadJob?.cancel()
        loadJob = loadScope.launch {
            // 先取快照再解码：两者都是可变属性，直接判空后用 `!!` 会在协程恢复时
            // 重新读属性，既拿不到智能转换也不保证是同一个值。
            val path = bitmapPath
            val uri = bitmapUri
            val bitmap = withContext(Dispatchers.IO) {
                when {
                    path != null -> context.getBitmapFromPath(path, w)
                    uri != null -> context.getBitmapFromUri(uri, w)
                    else -> null
                }
            } ?: return@launch
            val preparedLayers = withContext(Dispatchers.Default) { prepareBitmapLayers(bitmap) }
            setupBitmap(bitmap, preparedLayers, w, h)
        }
    }

    private fun prepareBitmapLayers(bitmap: Bitmap): PreparedBitmapLayers {
        val mosaicPreview = bitmap.scale(
            max(bitmap.width / MOSAIC_COEFFICIENT, 1),
            max(bitmap.height / MOSAIC_COEFFICIENT, 1),
            false,
        )
        val mosaicBase = createBitmap(bitmap.width, bitmap.height)
        Canvas(mosaicBase).drawBitmap(bitmap, 0f, 0f, null)
        val graffitiBase = createBitmap(bitmap.width, bitmap.height)
        return PreparedBitmapLayers(mosaicPreview, mosaicBase, graffitiBase)
    }

    private fun setupBitmap(bitmap: Bitmap, preparedLayers: PreparedBitmapLayers, w: Int, h: Int) {
        bitmapMatrix.reset()
        initScaleX = 1f
        initScaleY = 1f
        isDoubleTap = false
        lastTapTime = 0L
        bitmapRectF.set(0f, 0f, bitmap.width.toFloat(), bitmap.height.toFloat())
        val currBitmapWidth = bitmapRectF.width() * currScaleX()
        if (currBitmapWidth < w) {
            bitmapMatrix.postTranslate((w - currBitmapWidth) * 0.5f - currTranslateX(), 0f)
        } else {
            val scale = w.toFloat() / bitmap.width.toFloat()
            initScaleX = scale
            initScaleY = scale
            bitmapMatrix.postScale(scale, scale)
        }
        val currBitmapHeight = bitmapRectF.height() * currScaleY()
        if (currBitmapHeight < h) {
            bitmapMatrix.postTranslate(0f, (h - currBitmapHeight) * 0.5f - currTranslateY())
        }
        mosaicBitmap = preparedLayers.mosaicPreview
        mosaicLayer.installPreparedBitmap(preparedLayers.mosaicBase, bitmap)
        graffitiLayer.installPreparedBitmap(preparedLayers.graffitiBase)
        syncStickerLayersParentMatrix()
        computeBinRectF()
        invalidate()
    }

    private fun computeBinRectF() {
        if (viewSize == IntSize.Zero) return
        val density = context.resources.displayMetrics.density
        val reservedBottom = BIN_BOTTOM_RESERVED_DP * density
        val bottomGap = BIN_BOTTOM_GAP_DP * density
        val binLeft = ((viewSize.width - BIN_WIDTH) * 0.5f - currTranslateX()) / currScaleX()
        val binTop = (viewSize.height - reservedBottom - bottomGap - BIN_HEIGHT - currTranslateY()) / currScaleY()
        val binRight = binLeft + BIN_WIDTH / currScaleX()
        val binBottom = binTop + BIN_HEIGHT / currScaleY()
        binRectF.set(binLeft, binTop, binRight, binBottom)
        binIconRectF.set(
            binRectF.centerX() - (BIN_ICON_WIDTH / currScaleX()) * 0.5f,
            binRectF.top + BIN_ROUND / currScaleX(),
            binRectF.centerX() + (BIN_ICON_WIDTH / currScaleX()) * 0.5f,
            binRectF.top + (BIN_ROUND + BIN_ICON_WIDTH) / currScaleY()
        )
        binTextX = binRectF.centerX() - (binTextWidth / currScaleX()) * 0.5f
        binTextY = binRectF.bottom - BIN_ROUND / currScaleY()
        binTextSize = BIN_TEXT_SIZE / currScaleX()
    }

    companion object {
        private const val INVALID_ID = -1
        private const val MOSAIC_COEFFICIENT = 36
        private const val DOUBLE_TAP_TIMEOUT = 300L
        private const val BIN_WIDTH = 300
        private const val BIN_HEIGHT = 200
        private const val BIN_ROUND = 30
        private const val BIN_ICON_WIDTH = 70
        private const val BIN_TEXT_SIZE = 30f
        private const val BIN_BOTTOM_RESERVED_DP = 160f
        private const val BIN_BOTTOM_GAP_DP = 16f
        private const val BIN_TEXT = "拖动到此处删除"
    }
}
