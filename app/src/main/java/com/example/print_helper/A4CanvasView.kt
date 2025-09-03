package com.example.print_helper

import android.content.Context
import android.graphics.*
import android.util.AttributeSet
import android.view.MotionEvent
import android.view.ScaleGestureDetector
import android.view.View

class A4CanvasView @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null,
    defStyleAttr: Int = 0
) : View(context, attrs, defStyleAttr) {

    private var documentBitmap: Bitmap? = null
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG)

    // A4 aspect ratio (1 : 1.414)
    private val a4Ratio = 1f / 1.414f

    // Transform state
    private var scale = 1f
    private var rotationDeg = 0f
    private var translateX = 0f
    private var translateY = 0f

    private val matrix = Matrix()
    private val inverseMatrix = Matrix()

    // A4 geometry cache (updated in onDraw)
    private var a4Left = 0f
    private var a4Top = 0f
    private var a4Width = 0f
    private var a4Height = 0f
    private var a4CenterX = 0f
    private var a4CenterY = 0f
    private var lastFitScale = 1f
    private var baseVerticalOffset = 0f
    private var hasInitPlacement = false

    // Corner resize
    private var documentRect = RectF()
    private var isResizing = false
    private var activeHandle = -1 // 0=TL,1=TR,2=BL,3=BR
    private val handleSize = 40f
    private var maintainAspect = true
    private var showHandles = true
    // Resize baselines captured on ACTION_DOWN for stability across the whole drag
    private var resizeBaseScale = 1f
    private var resizeBaseLen = 1f
    private var resizeBaseCx = 0f
    private var resizeBaseCy = 0f
    private val handlePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.WHITE }
    private val handleStrokePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.BLACK
        style = Paint.Style.STROKE
        strokeWidth = 2f
    }

    private val scaleDetector = ScaleGestureDetector(context, object : ScaleGestureDetector.SimpleOnScaleGestureListener() {
        override fun onScaleBegin(detector: ScaleGestureDetector): Boolean {
            // Capture baseline to keep pinch focus stable and avoid jumps
            resizeBaseScale = scale
            resizeBaseCx = detector.focusX
            resizeBaseCy = detector.focusY
            return true
        }

        override fun onScale(detector: ScaleGestureDetector): Boolean {
            // Scale around pinch focus and adjust translation so focus remains stable
            val prevScale = scale
            scale = (scale * detector.scaleFactor).coerceIn(0.2f, 10f)

            val s = scale / prevScale
            // Translate relative to A4 center + current translate to keep pinch focus in place
            translateX = (translateX - (resizeBaseCx - a4CenterX)) * s + (resizeBaseCx - a4CenterX)
            translateY = (translateY - (resizeBaseCy - a4CenterY - baseVerticalOffset)) * s + (resizeBaseCy - a4CenterY - baseVerticalOffset)

            invalidate()
            return true
        }
    })

    private var lastX = 0f
    private var lastY = 0f
    private var isPanning = false
    private var rotationBaseAngle = 0f
    private var rotationBaseValue = 0f

    fun setDocumentBitmap(bitmap: Bitmap?) {
        documentBitmap = bitmap
        // Reset transforms to smart defaults when a new bitmap arrives
        resetPlacement()
        hasInitPlacement = false
        baseVerticalOffset = 0f
        invalidate()
    }

    fun setShowHandles(show: Boolean) {
        showHandles = show
        invalidate()
    }

    fun isShowingHandles(): Boolean = showHandles

    private fun resetPlacement() {
        scale = 1f
        rotationDeg = 0f
        translateX = 0f
        translateY = 0f
    }

    fun getCurrentBitmap(): Bitmap? = documentBitmap

    fun getTransform(): Transform = Transform(scale, rotationDeg, translateX, translateY)

    data class Transform(
        val scale: Float,
        val rotationDeg: Float,
        val translateX: Float,
        val translateY: Float
    )

    override fun onTouchEvent(event: MotionEvent): Boolean {
        scaleDetector.onTouchEvent(event)
        if (isResizing) {
            when (event.actionMasked) {
                MotionEvent.ACTION_MOVE -> {
                    resizeDocument(activeHandle, event.x, event.y)
                    invalidate()
                }
                MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                    isResizing = false
                    activeHandle = -1
                }
            }
        } else if (event.pointerCount == 2) {
            when (event.actionMasked) {
                MotionEvent.ACTION_POINTER_DOWN, MotionEvent.ACTION_DOWN -> {
                    if (event.pointerCount == 2) {
                        val dx = event.getX(1) - event.getX(0)
                        val dy = event.getY(1) - event.getY(0)
                        rotationBaseAngle = (Math.toDegrees(Math.atan2(dy.toDouble(), dx.toDouble()))).toFloat()
                        rotationBaseValue = rotationDeg
                        isPanning = false
                    }
                }
                MotionEvent.ACTION_MOVE -> {
                    if (event.pointerCount == 2) {
                        val dx = event.getX(1) - event.getX(0)
                        val dy = event.getY(1) - event.getY(0)
                        val angleNow = (Math.toDegrees(Math.atan2(dy.toDouble(), dx.toDouble()))).toFloat()
                        val delta = angleNow - rotationBaseAngle
                        val threshold = 10f
                        if (kotlin.math.abs(delta) > threshold) {
                            rotationDeg = rotationBaseValue + delta
                            invalidate()
                        }
                    }
                }
            }
        } else {
            when (event.actionMasked) {
                MotionEvent.ACTION_DOWN -> {
                    activeHandle = getHandleAt(event.x, event.y)
                    if (activeHandle >= 0) {
                        isResizing = true
                        // Capture baselines for proportional scaling
                        resizeBaseScale = scale
                        resizeBaseCx = a4CenterX + translateX
                        resizeBaseCy = a4CenterY + translateY
                        val cornerX = when (activeHandle) { 0,2 -> documentRect.left; else -> documentRect.right }
                        val cornerY = when (activeHandle) { 0,1 -> documentRect.top; else -> documentRect.bottom }
                        resizeBaseLen = kotlin.math.hypot((cornerX - resizeBaseCx).toDouble(), (cornerY - resizeBaseCy).toDouble()).toFloat().coerceAtLeast(1f)
                    } else {
                        lastX = event.x
                        lastY = event.y
                        isPanning = true
                    }
                }
                MotionEvent.ACTION_MOVE -> {
                    if (isPanning) {
                        val dx = event.x - lastX
                        val dy = event.y - lastY
                        translateX += dx
                        translateY += dy
                        lastX = event.x
                        lastY = event.y
                        invalidate()
                    }
                }
                MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                    isPanning = false
                }
            }
        }

        return true
    }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)

        // Draw white A4 background centered
        val widthF = width.toFloat()
        val heightF = height.toFloat()

        val targetWidth: Float
        val targetHeight: Float
        if (widthF * 1.414f <= heightF) {
            targetWidth = widthF
            targetHeight = widthF * 1.414f
        } else {
            targetHeight = heightF
            targetWidth = heightF * a4Ratio
        }

        val left = (widthF - targetWidth) / 2f
        val top = (heightF - targetHeight) / 2f
        a4Left = left
        a4Top = top
        a4Width = targetWidth
        a4Height = targetHeight
        a4CenterX = left + targetWidth / 2f
        a4CenterY = top + targetHeight / 2f
        paint.color = Color.WHITE
        canvas.drawRect(left, top, left + targetWidth, top + targetHeight, paint)

        // Draw placed bitmap with transforms, centered on A4 with smart initial scale/position
        documentBitmap?.let { bmp ->
            val cx = a4CenterX
            val cy = a4CenterY

            // Compute initial fit scale once per draw if at defaults
            val bmpFitScale = minOf(targetWidth / bmp.width, targetHeight / bmp.height)
            lastFitScale = bmpFitScale

            // Initialize a one-time vertical offset to place small images toward top without changing during interactions
            if (!hasInitPlacement) {
                val fittedHeight = bmp.height * bmpFitScale
                baseVerticalOffset = if (fittedHeight < targetHeight * 0.33f) {
                    -(targetHeight / 2f) + (fittedHeight / 2f) + 32f
                } else 0f
                hasInitPlacement = true
            }

            matrix.reset()
            matrix.postTranslate(-bmp.width / 2f, -bmp.height / 2f)
            matrix.postScale(bmpFitScale * scale, bmpFitScale * scale)
            matrix.postRotate(rotationDeg)

            // Apply fixed base vertical offset (does not change with user scaling) and user translation
            matrix.postTranslate(cx + translateX, cy + translateY + baseVerticalOffset)

            canvas.drawBitmap(bmp, matrix, paint)

            // Update current document rect for handles/hit-test
            val src = RectF(0f, 0f, bmp.width.toFloat(), bmp.height.toFloat())
            documentRect.set(src)
            matrix.mapRect(documentRect)

            if (showHandles) {
                drawResizeHandles(canvas)
            }
        }
    }

    override fun onMeasure(widthMeasureSpec: Int, heightMeasureSpec: Int) {
        // Fit A4 (1:1.414) entirely within available width and height, fully visible and centered
        val maxW = MeasureSpec.getSize(widthMeasureSpec)
        val maxH = MeasureSpec.getSize(heightMeasureSpec)
        val modeW = MeasureSpec.getMode(widthMeasureSpec)
        val modeH = MeasureSpec.getMode(heightMeasureSpec)

        var availW = if (modeW == MeasureSpec.UNSPECIFIED) Int.MAX_VALUE else maxW
        var availH = if (modeH == MeasureSpec.UNSPECIFIED) Int.MAX_VALUE else maxH

        // Compute size that fits A4 ratio within available bounds
        val a4HforW = (availW * 1.414f)
        val a4WforH = (availH / 1.414f)

        val finalW: Int
        val finalH: Int
        if (a4HforW <= availH) {
            finalW = availW
            finalH = a4HforW.toInt()
        } else {
            finalH = availH
            finalW = a4WforH.toInt()
        }

        setMeasuredDimension(finalW, finalH)
    }

    private fun drawResizeHandles(canvas: Canvas) {
        val handles = arrayOf(
            PointF(documentRect.left, documentRect.top),
            PointF(documentRect.right, documentRect.top),
            PointF(documentRect.left, documentRect.bottom),
            PointF(documentRect.right, documentRect.bottom)
        )
        for (h in handles) {
            canvas.drawCircle(h.x, h.y, handleSize / 2f, handlePaint)
            canvas.drawCircle(h.x, h.y, handleSize / 2f, handleStrokePaint)
        }
    }

    private fun getHandleAt(x: Float, y: Float): Int {
        val handles = arrayOf(
            PointF(documentRect.left, documentRect.top),
            PointF(documentRect.right, documentRect.top),
            PointF(documentRect.left, documentRect.bottom),
            PointF(documentRect.right, documentRect.bottom)
        )
        for (i in handles.indices) {
            val dx = x - handles[i].x
            val dy = y - handles[i].y
            val dist2 = dx * dx + dy * dy
            if (dist2 <= (handleSize * handleSize)) return i
        }
        return -1
    }

    private fun resizeDocument(handle: Int, touchX: Float, touchY: Float) {
        documentBitmap ?: return

        // Proportional scaling about center based on baseline captured at ACTION_DOWN
        val desiredLen = kotlin.math.hypot((touchX - resizeBaseCx).toDouble(), (touchY - resizeBaseCy).toDouble()).toFloat().coerceAtLeast(1f)
        var newScale = (resizeBaseScale * (desiredLen / resizeBaseLen)).coerceIn(0.2f, 10f)

        // Clamp step per frame for smoothness
        val maxStep = 1.08f
        val minStep = 0.92f
        val step = (newScale / scale).coerceIn(minStep, maxStep)
        newScale = (scale * step).coerceIn(0.2f, 10f)
        scale = newScale

        // Adjust translate so the dragged corner stays under the finger (prevents perceived jump)
        val bmp = documentBitmap ?: return
        val m = Matrix()
        m.postTranslate(-bmp.width / 2f, -bmp.height / 2f)
        m.postScale(lastFitScale * scale, lastFitScale * scale)
        m.postRotate(rotationDeg)
        m.postTranslate(a4CenterX + translateX, a4CenterY + translateY + baseVerticalOffset)

        val newRect = RectF(0f, 0f, bmp.width.toFloat(), bmp.height.toFloat())
        m.mapRect(newRect)
        val newCorner = when (handle) {
            0 -> PointF(newRect.left, newRect.top)
            1 -> PointF(newRect.right, newRect.top)
            2 -> PointF(newRect.left, newRect.bottom)
            else -> PointF(newRect.right, newRect.bottom)
        }
        val adjustX = touchX - newCorner.x
        val adjustY = touchY - newCorner.y
        translateX += adjustX
        translateY += adjustY
    }
}


