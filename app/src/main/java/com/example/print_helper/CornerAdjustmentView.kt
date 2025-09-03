package com.example.print_helper

import android.content.Context
import android.graphics.*
import android.util.AttributeSet
import android.view.MotionEvent
import android.view.View
import android.util.Log
import kotlin.math.abs
import kotlin.math.min

class CornerAdjustmentView @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null,
    defStyleAttr: Int = 0
) : View(context, attrs, defStyleAttr) {

    companion object {
        private const val TAG = "CornerAdjustmentView"
        private const val CORNER_RADIUS = 30f
        private const val CORNER_TOUCH_SLOP = 50f
        private const val MIN_CROP_SIZE = 100f
    }

    // Corner points (top-left, top-right, bottom-right, bottom-left)
    private val corners = mutableListOf<PointF>()
    
    // Currently selected corner for dragging
    private var selectedCorner: Int = -1
    
    // Paint objects for drawing
    private val cornerPaint = Paint().apply {
        color = Color.RED
        style = Paint.Style.FILL
        isAntiAlias = true
    }
    
    private val cornerBorderPaint = Paint().apply {
        color = Color.WHITE
        style = Paint.Style.STROKE
        strokeWidth = 4f
        isAntiAlias = true
    }
    
    private val cropLinePaint = Paint().apply {
        color = Color.GREEN
        style = Paint.Style.STROKE
        strokeWidth = 3f
        isAntiAlias = true
    }
    
    private val cropAreaPaint = Paint().apply {
        color = Color.argb(50, 0, 255, 0)
        style = Paint.Style.FILL
    }

    // Image dimensions and scale
    private var imageWidth: Int = 0
    private var imageHeight: Int = 0
    private var imageScale: Float = 1f
    private var imageOffsetX: Float = 0f
    private var imageOffsetY: Float = 0f

    init {
        // Initialize corners to default positions (will be set when image is loaded)
        resetCorners()
    }

    private fun resetCorners() {
        corners.clear()
        corners.add(PointF(0.1f, 0.1f))      // Top-left
        corners.add(PointF(0.9f, 0.1f))      // Top-right
        corners.add(PointF(0.9f, 0.9f))      // Bottom-right
        corners.add(PointF(0.1f, 0.9f))      // Bottom-left
    }

    fun setImageDimensions(width: Int, height: Int, scale: Float, offsetX: Float, offsetY: Float) {
        imageWidth = width
        imageHeight = height
        imageScale = scale
        imageOffsetX = offsetX
        imageOffsetY = offsetY
        
        // Update corner positions based on new image dimensions
        updateCornerPositions()
        invalidate()
    }

    private fun updateCornerPositions() {
        // Convert relative positions to actual pixel positions
        corners.forEachIndexed { index, corner ->
            val x = corner.x * imageWidth * imageScale + imageOffsetX
            val y = corner.y * imageHeight * imageScale + imageOffsetY
            corner.set(x, y)
        }
    }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        
        // Draw crop area
        drawCropArea(canvas)
        
        // Draw corner handles
        drawCornerHandles(canvas)
    }

    private fun drawCropArea(canvas: Canvas) {
        if (corners.size < 4) return
        
        val path = Path()
        path.moveTo(corners[0].x, corners[0].y)
        
        for (i in 1 until corners.size) {
            path.lineTo(corners[i].x, corners[i].y)
        }
        path.close()
        
        // Draw filled crop area
        canvas.drawPath(path, cropAreaPaint)
        
        // Draw crop lines
        for (i in corners.indices) {
            val start = corners[i]
            val end = corners[(i + 1) % corners.size]
            canvas.drawLine(start.x, start.y, end.x, end.y, cropLinePaint)
        }
    }

    private fun drawCornerHandles(canvas: Canvas) {
        corners.forEachIndexed { index, corner ->
            val isSelected = index == selectedCorner
            
            // Draw corner circle
            canvas.drawCircle(corner.x, corner.y, CORNER_RADIUS, cornerPaint)
            
            // Draw border
            canvas.drawCircle(corner.x, corner.y, CORNER_RADIUS, cornerBorderPaint)
            
            // Draw corner number for identification
            val textPaint = Paint().apply {
                color = Color.WHITE
                textSize = 16f
                textAlign = Paint.Align.CENTER
                isAntiAlias = true
            }
            
            val cornerLabel = when (index) {
                0 -> "TL"
                1 -> "TR"
                2 -> "BR"
                3 -> "BL"
                else -> ""
            }
            
            canvas.drawText(cornerLabel, corner.x, corner.y + 6f, textPaint)
        }
    }

    override fun onTouchEvent(event: MotionEvent): Boolean {
        val x = event.x
        val y = event.y
        
        when (event.action) {
            MotionEvent.ACTION_DOWN -> {
                selectedCorner = findCornerAt(x, y)
                return selectedCorner != -1
            }
            
            MotionEvent.ACTION_MOVE -> {
                if (selectedCorner != -1) {
                    // Constrain movement within image bounds
                    val newX = x.coerceIn(
                        imageOffsetX + MIN_CROP_SIZE,
                        imageOffsetX + imageWidth * imageScale - MIN_CROP_SIZE
                    )
                    val newY = y.coerceIn(
                        imageOffsetY + MIN_CROP_SIZE,
                        imageOffsetY + imageHeight * imageScale - MIN_CROP_SIZE
                    )
                    
                    corners[selectedCorner].set(newX, newY)
                    invalidate()
                    return true
                }
            }
            
            MotionEvent.ACTION_UP -> {
                selectedCorner = -1
                return true
            }
        }
        
        return super.onTouchEvent(event)
    }

    private fun findCornerAt(x: Float, y: Float): Int {
        corners.forEachIndexed { index, corner ->
            val distance = kotlin.math.sqrt((x - corner.x) * (x - corner.x) + (y - corner.y) * (y - corner.y))
            if (distance <= CORNER_TOUCH_SLOP) {
                return index
            }
        }
        return -1
    }

    fun getCornerPositions(): List<PointF> {
        // Convert pixel positions back to relative positions (0.0 to 1.0)
        return corners.map { corner ->
            val relativeX = (corner.x - imageOffsetX) / (imageWidth * imageScale)
            val relativeY = (corner.y - imageOffsetY) / (imageHeight * imageScale)
            PointF(relativeX, relativeY)
        }
    }

    fun setCornerPositions(positions: List<PointF>) {
        if (positions.size == 4) {
            corners.clear()
            corners.addAll(positions)
            updateCornerPositions()
            invalidate()
        }
    }

    fun resetToDefault() {
        resetCorners()
        updateCornerPositions()
        invalidate()
    }
}
