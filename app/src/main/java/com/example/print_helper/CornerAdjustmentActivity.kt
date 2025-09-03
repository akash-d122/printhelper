package com.example.print_helper

import android.content.Intent
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.PointF
import android.net.Uri
import android.os.Bundle
import android.util.Log
import android.widget.Button
import android.widget.ImageView
import android.widget.TextView
import android.widget.Toast
import androidx.appcompat.app.AppCompatActivity
import java.io.File

class CornerAdjustmentActivity : AppCompatActivity() {

    private lateinit var imageView: ImageView
    private lateinit var cornerAdjustmentView: CornerAdjustmentView
    private lateinit var btnResetCorners: Button
    private lateinit var btnPrevious: Button
    private lateinit var btnNext: Button
    private lateinit var tvStatus: TextView

    private var scannedImageUri: Uri? = null
    private var scannedImageBitmap: Bitmap? = null
    private var originalCornerPositions: List<PointF> = emptyList()

    companion object {
        private const val TAG = "CornerAdjustmentActivity"
        const val EXTRA_SCANNED_IMAGE_URI = "scanned_image_uri"
        const val EXTRA_CORNER_POSITIONS = "corner_positions"
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_corner_adjustment)

        setupViews()
        setupUI()
        loadScannedImage()
    }

    private fun setupViews() {
        imageView = findViewById(R.id.imageView)
        cornerAdjustmentView = findViewById(R.id.cornerAdjustmentView)
        btnResetCorners = findViewById(R.id.btnResetCorners)
        btnPrevious = findViewById(R.id.btnPrevious)
        btnNext = findViewById(R.id.btnNext)
        tvStatus = findViewById(R.id.tvStatus)
    }

    private fun setupUI() {
        // Reset corners button
        btnResetCorners.setOnClickListener {
            resetCornersToDefault()
        }

        // Previous button (go back to main activity)
        btnPrevious.setOnClickListener {
            finish()
        }

        // Next button (proceed to A4 canvas)
        btnNext.setOnClickListener {
            proceedToA4Canvas()
        }

        // Update status
        updateStatus(getString(R.string.drag_corners_to_adjust))
    }

    private fun loadScannedImage() {
        // Get the scanned image URI from intent
        @Suppress("DEPRECATION")
        scannedImageUri = if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.TIRAMISU) {
            intent.getParcelableExtra(EXTRA_SCANNED_IMAGE_URI, Uri::class.java)
        } else {
            intent.getParcelableExtra(EXTRA_SCANNED_IMAGE_URI)
        }
        
        if (scannedImageUri != null) {
            try {
                // Load and display the scanned image
                val bitmap = loadImageFromUri(scannedImageUri!!)
                bitmap?.let {
                    scannedImageBitmap = it
                    imageView.setImageBitmap(it)
                    
                    // Set up corner adjustment view with image dimensions
                    setupCornerAdjustmentView(it)
                    
                    // Get original corner positions if available
                    @Suppress("DEPRECATION")
                    val corners = if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.TIRAMISU) {
                        intent.getParcelableArrayListExtra(EXTRA_CORNER_POSITIONS, PointF::class.java)
                    } else {
                        intent.getParcelableArrayListExtra(EXTRA_CORNER_POSITIONS)
                    }
                    if (corners != null && corners.size == 4) {
                        originalCornerPositions = corners
                        cornerAdjustmentView.setCornerPositions(corners)
                    }
                    
                    Log.d(TAG, "Scanned image loaded successfully: $scannedImageUri")
                    updateStatus(getString(R.string.drag_corners_to_adjust))
                }
            } catch (e: Exception) {
                Log.e(TAG, "Error loading scanned image", e)
                Toast.makeText(this, getString(R.string.error_loading_image), Toast.LENGTH_SHORT).show()
                updateStatus(getString(R.string.error_loading_image))
            }
        } else {
            Log.e(TAG, "No scanned image URI provided")
            Toast.makeText(this, "No image to adjust", Toast.LENGTH_SHORT).show()
            updateStatus("No image to adjust")
            finish()
        }
    }

    private fun setupCornerAdjustmentView(bitmap: Bitmap) {
        // Calculate image dimensions and positioning
        val imageWidth = bitmap.width
        val imageHeight = bitmap.height
        
        // Get the ImageView dimensions
        val viewWidth = imageView.width.toFloat()
        val viewHeight = imageView.height.toFloat()
        
        // Calculate scale to fit image in ImageView
        val scaleX = viewWidth / imageWidth
        val scaleY = viewHeight / imageHeight
        val scale = minOf(scaleX, scaleY)
        
        // Calculate offset to center the image
        val scaledWidth = imageWidth * scale
        val scaledHeight = imageHeight * scale
        val offsetX = (viewWidth - scaledWidth) / 2
        val offsetY = (viewHeight - scaledHeight) / 2
        
        // Set dimensions in corner adjustment view
        cornerAdjustmentView.setImageDimensions(
            imageWidth, imageHeight, scale, offsetX, offsetY
        )
        
        Log.d(TAG, "Corner adjustment view configured: ${imageWidth}x${imageHeight}, scale: $scale, offset: ($offsetX, $offsetY)")
    }

    private fun loadImageFromUri(uri: Uri): Bitmap? {
        return try {
            val inputStream = contentResolver.openInputStream(uri)
            inputStream?.use {
                BitmapFactory.decodeStream(it)
            }
        } catch (e: Exception) {
            Log.e(TAG, "Error loading image from URI", e)
            null
        }
    }

    private fun resetCornersToDefault() {
        cornerAdjustmentView.resetToDefault()
        updateStatus("Corners reset to default positions")
        Toast.makeText(this, "Corners reset", Toast.LENGTH_SHORT).show()
    }

    private fun proceedToA4Canvas() {
        try {
            // Get current corner positions
            val cornerPositions = cornerAdjustmentView.getCornerPositions()
            
            // Validate corner positions
            if (cornerPositions.size == 4) {
                // TODO: Launch A4 Canvas Activity (Task 7)
                // For now, show a message
                Toast.makeText(this, "A4 Canvas placement - Coming in Task 7!", Toast.LENGTH_LONG).show()
                updateStatus("Ready for A4 canvas placement")
                
                // Log corner positions for debugging
                cornerPositions.forEachIndexed { index, corner ->
                    Log.d(TAG, "Corner $index: (${corner.x}, ${corner.y})")
                }
            } else {
                Toast.makeText(this, "Invalid corner positions", Toast.LENGTH_SHORT).show()
                updateStatus("Invalid corner positions")
            }
        } catch (e: Exception) {
            Log.e(TAG, "Error proceeding to A4 canvas", e)
            Toast.makeText(this, "Error preparing for A4 canvas", Toast.LENGTH_SHORT).show()
            updateStatus("Error preparing for A4 canvas")
        }
    }

    private fun updateStatus(message: String) {
        tvStatus.text = message
    }

    override fun onDestroy() {
        super.onDestroy()
        // Clean up bitmap to free memory
        scannedImageBitmap?.recycle()
        scannedImageBitmap = null
    }
}
