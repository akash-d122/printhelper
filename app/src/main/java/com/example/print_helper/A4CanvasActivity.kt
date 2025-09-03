package com.example.print_helper

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.Uri
import android.os.Bundle
import android.util.Log
import android.widget.Button
import android.widget.ImageView
import android.widget.Toast
import androidx.appcompat.app.AppCompatActivity

class A4CanvasActivity : AppCompatActivity() {

    private lateinit var canvasView: A4CanvasView
    private lateinit var btnExport: Button

    private var processedImageUri: Uri? = null
    private var processedBitmap: Bitmap? = null

    companion object {
        private const val TAG = "A4CanvasActivity"
        const val EXTRA_PROCESSED_IMAGE_URI = "extra_processed_image_uri"
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_a4_canvas)

        canvasView = findViewById(R.id.canvasView)
        btnExport = findViewById(R.id.btnExport)

        loadProcessedImage()

        btnExport.setOnClickListener { exportToPdfAndShare() }
        val btnHome: Button? = findViewById(R.id.btnHome)
        btnHome?.setOnClickListener {
            // Launch MainActivity in scanner-only mode (no old home UI)
            val intent = android.content.Intent(this, MainActivity::class.java).apply {
                putExtra(MainActivity.EXTRA_LAUNCH_SCANNER, true)
                addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK or android.content.Intent.FLAG_ACTIVITY_CLEAR_TASK)
            }
            startActivity(intent)
        }
    }

    private fun loadProcessedImage() {
        try {
            @Suppress("DEPRECATION")
            processedImageUri = if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.TIRAMISU) {
                intent.getParcelableExtra(EXTRA_PROCESSED_IMAGE_URI, Uri::class.java)
            } else {
                intent.getParcelableExtra(EXTRA_PROCESSED_IMAGE_URI)
            }

        processedImageUri?.let { uri ->
            contentResolver.openInputStream(uri)?.use { input ->
                processedBitmap = BitmapFactory.decodeStream(input)
                canvasView.setDocumentBitmap(processedBitmap)
            }
        } ?: run {
            Toast.makeText(this, "No image to display", Toast.LENGTH_SHORT).show()
            finish()
        }
        } catch (e: Exception) {
            Log.e(TAG, "Error loading processed image", e)
            Toast.makeText(this, "Error loading image", Toast.LENGTH_SHORT).show()
            finish()
        }
    }

    override fun onDestroy() {
        super.onDestroy()
        processedBitmap?.recycle()
        processedBitmap = null
    }

    private fun exportToPdfAndShare() {
        try {
            val viewBitmap = renderA4Bitmap()
            if (viewBitmap == null) {
                Toast.makeText(this, "Nothing to export", Toast.LENGTH_SHORT).show()
                return
            }

            val pdfFile = PdfExporter.createSinglePageA4Pdf(this, viewBitmap)
            if (pdfFile != null) {
                ShareUtils.sharePdf(this, pdfFile)
            } else {
                Toast.makeText(this, "Failed to create PDF", Toast.LENGTH_SHORT).show()
            }
        } catch (e: Exception) {
            Log.e(TAG, "Error exporting PDF", e)
            Toast.makeText(this, "Export failed", Toast.LENGTH_SHORT).show()
        }
    }

    private fun renderA4Bitmap(): Bitmap? {
        // Render the current canvasView into a bitmap
        return try {
            val bmp = Bitmap.createBitmap(canvasView.width, canvasView.height, Bitmap.Config.ARGB_8888)
            val c = android.graphics.Canvas(bmp)
            val prev = canvasView.isShowingHandles()
            canvasView.setShowHandles(false)
            canvasView.draw(c)
            canvasView.setShowHandles(prev)
            bmp
        } catch (_: Exception) {
            null
        }
    }
}


