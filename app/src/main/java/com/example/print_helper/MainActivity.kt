package com.example.print_helper

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.Uri
import android.os.Bundle
import android.provider.MediaStore
import android.util.Log
import android.widget.Button
import android.widget.ImageView
import android.widget.TextView
import android.widget.Toast
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AppCompatActivity
import androidx.core.app.ActivityCompat
import androidx.core.content.ContextCompat
import androidx.core.content.FileProvider
import com.google.mlkit.vision.documentscanner.GmsDocumentScanner
import com.google.mlkit.vision.documentscanner.GmsDocumentScannerOptions
import com.google.mlkit.vision.documentscanner.GmsDocumentScanning
import com.google.mlkit.vision.documentscanner.GmsDocumentScanningResult
import java.io.File
import java.io.FileOutputStream
import java.io.IOException

class MainActivity : AppCompatActivity() {

    private lateinit var imageView: ImageView
    private lateinit var btnImportGallery: Button
    private lateinit var btnNext: Button
    private lateinit var tvStatus: TextView
    
    private var currentImageUri: Uri? = null
    private var currentImageBitmap: Bitmap? = null
    private var scannedImageUri: Uri? = null
    private var scannedImageBitmap: Bitmap? = null
    
    // ML Kit Document Scanner
    private lateinit var documentScanner: GmsDocumentScanner
    
    companion object {
        private const val TAG = "MainActivity"
        private const val PERMISSION_REQUEST_CODE = 100
        private const val IMAGE_CACHE_DIR = "shared_images"
        private const val SCANNED_IMAGES_DIR = "scanned_images"
        const val EXTRA_LAUNCH_SCANNER = "extra_launch_scanner"
    }

    private var hasLaunchedScannerThisSession: Boolean = false

    // Activity result launcher for gallery picker
    private val galleryLauncher = registerForActivityResult(
        ActivityResultContracts.GetContent()
    ) { uri: Uri? ->
        uri?.let { handleImageSelection(it) }
    }

    // Activity result launcher for permission request
    private val permissionLauncher = registerForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { isGranted: Boolean ->
        if (isGranted) {
            openGallery()
        } else {
            Toast.makeText(this, "Permission required to access gallery", Toast.LENGTH_SHORT).show()
        }
    }

    // Activity result launcher for ML Kit Document Scanner
    private val scannerLauncher = registerForActivityResult(
        ActivityResultContracts.StartIntentSenderForResult()
    ) { result ->
        if (result.resultCode == RESULT_OK) {
            val scanResult = GmsDocumentScanningResult.fromActivityResultIntent(result.data)
            scanResult?.let { handleDocumentScannerResult(it) }
        } else {
            Log.d(TAG, "Document scanner cancelled or failed")
            updateStatus("Document scanning cancelled")
            Toast.makeText(this, "Document scanning cancelled", Toast.LENGTH_SHORT).show()
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        val launchScannerDirect = intent?.getBooleanExtra(EXTRA_LAUNCH_SCANNER, false) == true

        if (launchScannerDirect) {
            // Headless path: go straight to ML Kit scanner without showing old UI
            setupDocumentScanner()
            hasLaunchedScannerThisSession = false
            launchScannerOnce()
            return
        }

        setContentView(R.layout.activity_main)

        setupViews()
        setupDocumentScanner()
        setupUI()
        handleIncomingIntent(intent)

        // If app launched normally (no ACTION_SEND), open scanner immediately once
        if (intent?.action == Intent.ACTION_MAIN && savedInstanceState == null) {
            launchScannerOnce()
        }
    }

    private fun setupViews() {
        imageView = findViewById(R.id.imageView)
        btnImportGallery = findViewById(R.id.btnImportGallery)
        btnNext = findViewById(R.id.btnNext)
        tvStatus = findViewById(R.id.tvStatus)
    }

    private fun setupDocumentScanner() {
        // Configure ML Kit Document Scanner options
        val options = GmsDocumentScannerOptions.Builder()
            .setScannerMode(GmsDocumentScannerOptions.SCANNER_MODE_FULL)
            .setGalleryImportAllowed(true)
            .setPageLimit(1) // Single page for now
            .setResultFormats(
                GmsDocumentScannerOptions.RESULT_FORMAT_JPEG,
                GmsDocumentScannerOptions.RESULT_FORMAT_PDF
            )
            .build()

        // Initialize the document scanner
        documentScanner = GmsDocumentScanning.getClient(options)
    }

    override fun onNewIntent(intent: Intent?) {
        super.onNewIntent(intent)
        handleIncomingIntent(intent)
    }

    private fun setupUI() {
        // Import from Gallery button
        btnImportGallery.setOnClickListener {
            checkPermissionAndOpenGallery()
        }

        // Next button (initially disabled)
        btnNext.setOnClickListener {
            // Launch ML Kit Document Scanner for both camera and imported images
            launchDocumentScanner()
        }

        // Update status
        updateStatus(getString(R.string.select_image_to_start))
    }

    private fun launchScannerOnce() {
        if (!hasLaunchedScannerThisSession) {
            hasLaunchedScannerThisSession = true
            launchDocumentScanner()
            Toast.makeText(this, "Tip: Tap Import to pick from gallery", Toast.LENGTH_SHORT).show()
        }
    }

    private fun launchDocumentScanner() {
        try {
            // Check if we have an imported image
            val hasImportedImage = currentImageUri != null
            // NOTE: ML Kit's GMS Document Scanner does not support seeding a preselected image.
            // We always launch the scanner UI (with gallery import allowed). Users can import
            // the existing image within the scanner to use ML Kit's crop/filters.
            if (hasImportedImage) {
                Toast.makeText(this, "Opening scanner. Use Import to edit selected image.", Toast.LENGTH_SHORT).show()
            }
            updateStatus("Launching ML Kit scanner...")

            // Launch the document scanner using the modern API (camera UI)
            documentScanner.getStartScanIntent(this)
                .addOnSuccessListener { intentSender ->
                    val request = androidx.activity.result.IntentSenderRequest.Builder(intentSender).build()
                    scannerLauncher.launch(request)
                    updateStatus(getString(R.string.processing_image))
                }
                .addOnFailureListener { e ->
                    Log.e(TAG, "Error launching document scanner", e)
                    Toast.makeText(this, "Error launching document scanner", Toast.LENGTH_SHORT).show()
                    updateStatus("Error launching scanner")
                }
        } catch (e: Exception) {
            Log.e(TAG, "Error launching document scanner", e)
            Toast.makeText(this, "Error launching document scanner", Toast.LENGTH_SHORT).show()
            updateStatus("Error launching scanner")
        }
    }

    private fun handleDocumentScannerResult(result: GmsDocumentScanningResult) {
        try {
            result.pages?.let { pages ->
                if (pages.isNotEmpty()) {
                    val page = pages[0]
                    
                    // Get the scanned image
                    val imageUri = page.imageUri
                    if (imageUri != null) {
                        // Save the scanned image to our cache
                        val savedUri = saveScannedImage(imageUri)
                        savedUri?.let { uri ->
                            Log.d(TAG, "Document scanned successfully: $uri")
                            // Go directly to A4 canvas screen
                            val intent = Intent(this, A4CanvasActivity::class.java).apply {
                                putExtra(A4CanvasActivity.EXTRA_PROCESSED_IMAGE_URI, uri)
                            }
                            startActivity(intent)
                            // Remove MainActivity from back stack to avoid returning to a home screen
                            finish()
                            updateStatus("Opening A4 canvas...")
                        }
                    } else {
                        Log.e(TAG, "No image URI in scanner result")
                        updateStatus("Error: No image from scanner")
                        Toast.makeText(this, "No image received from scanner", Toast.LENGTH_SHORT).show()
                    }
                    
                    // TODO: Handle PDF result for export (Task 8)
                    Log.d(TAG, "Page processed successfully")
                } else {
                    Log.e(TAG, "No pages in scanner result")
                    updateStatus("Error: No pages from scanner")
                    Toast.makeText(this, "No document detected", Toast.LENGTH_SHORT).show()
                }
            } ?: run {
                Log.e(TAG, "Pages list is null")
                updateStatus("Error: Invalid scanner result")
                Toast.makeText(this, "Invalid scanner result", Toast.LENGTH_SHORT).show()
            }
        } catch (e: Exception) {
            Log.e(TAG, "Error handling document scanner result", e)
            Toast.makeText(this, "Error processing scanned document", Toast.LENGTH_SHORT).show()
            updateStatus("Error processing result")
        }
    }

    private fun saveScannedImage(originalUri: Uri): Uri? {
        return try {
            // Create scanned images directory if it doesn't exist
            val scannedDir = File(externalCacheDir, SCANNED_IMAGES_DIR)
            if (!scannedDir.exists()) {
                scannedDir.mkdirs()
            }

            // Generate unique filename
            val fileName = "scanned_document_${System.currentTimeMillis()}.jpg"
            val destFile = File(scannedDir, fileName)

            // Copy the scanned image
            contentResolver.openInputStream(originalUri)?.use { input ->
                FileOutputStream(destFile).use { output ->
                    input.copyTo(output)
                }
            }

            // Return the new URI
            FileProvider.getUriForFile(
                this,
                "${packageName}.fileprovider",
                destFile
            )
        } catch (e: Exception) {
            Log.e(TAG, "Error saving scanned image", e)
            null
        }
    }

    private fun handleScannedImage(uri: Uri) {
        try {
            // Load and display the scanned image
            val bitmap = loadImageFromUri(uri)
            bitmap?.let {
                scannedImageUri = uri
                scannedImageBitmap = it
                imageView.setImageBitmap(it)
                
                Log.d(TAG, "Scanned image loaded successfully: $uri")
            }
        } catch (e: Exception) {
            Log.e(TAG, "Error loading scanned image", e)
            Toast.makeText(this, getString(R.string.error_loading_image), Toast.LENGTH_SHORT).show()
        }
    }

    private fun enableNextStep() { /* no-op: Corner screen removed */ }

    private fun handleIncomingIntent(intent: Intent?) {
        intent?.let {
            when (it.action) {
                Intent.ACTION_SEND -> {
                    if (it.type?.startsWith("image/") == true) {
                        // Handle shared image from WhatsApp or other apps
                        @Suppress("DEPRECATION")
                        val sharedImageUri = if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.TIRAMISU) {
                            it.getParcelableExtra(Intent.EXTRA_STREAM, Uri::class.java)
                        } else {
                            it.getParcelableExtra(Intent.EXTRA_STREAM)
                        }
                        sharedImageUri?.let { uri ->
                            Log.d(TAG, "Received shared image: $uri")
                            handleSharedImage(uri)
                        }
                    }
                }
                Intent.ACTION_MAIN -> {
                    // App launched normally, show gallery picker
                    Log.d(TAG, "App launched normally")
                }
            }
        }
    }

    private fun handleSharedImage(uri: Uri) {
        try {
            // Create a copy of the shared image in our app's cache
            val copiedUri = copySharedImageToCache(uri)
            copiedUri?.let {
                handleImageSelection(it)
                updateStatus(getString(R.string.image_imported))
                // Launch ML Kit immediately so user lands in editor; avoid home screen
                launchDocumentScanner()
            }
        } catch (e: Exception) {
            Log.e(TAG, "Error handling shared image", e)
            Toast.makeText(this, getString(R.string.error_loading_image), Toast.LENGTH_SHORT).show()
            updateStatus(getString(R.string.error_loading_image))
        }
    }

    private fun copySharedImageToCache(uri: Uri): Uri? {
        return try {
            // Create cache directory if it doesn't exist
            val cacheDir = File(externalCacheDir, IMAGE_CACHE_DIR)
            if (!cacheDir.exists()) {
                cacheDir.mkdirs()
            }

            // Generate unique filename
            val fileName = "shared_image_${System.currentTimeMillis()}.jpg"
            val destFile = File(cacheDir, fileName)

            // Copy the image
            contentResolver.openInputStream(uri)?.use { input ->
                FileOutputStream(destFile).use { output ->
                    input.copyTo(output)
                }
            }

            // Return the new URI
            FileProvider.getUriForFile(
                this,
                "${packageName}.fileprovider",
                destFile
            )
        } catch (e: Exception) {
            Log.e(TAG, "Error copying shared image", e)
            null
        }
    }

    private fun handleImageSelection(uri: Uri) {
        try {
            // Load and display the image
            val bitmap = loadImageFromUri(uri)
            bitmap?.let {
                currentImageUri = uri
                currentImageBitmap = it
                imageView.setImageBitmap(it)
                
                // Enable next button - this will now launch ML Kit scanner for imported images
                btnNext.isEnabled = true
                
                // Update status
                updateStatus(getString(R.string.image_imported))
                
                Log.d(TAG, "Image loaded successfully: $uri")
            }
        } catch (e: Exception) {
            Log.e(TAG, "Error loading image", e)
            Toast.makeText(this, getString(R.string.error_loading_image), Toast.LENGTH_SHORT).show()
            updateStatus(getString(R.string.error_loading_image))
        }
    }

    private fun loadImageFromUri(uri: Uri): Bitmap? {
        return try {
            // First try to load as a regular image
            val inputStream = contentResolver.openInputStream(uri)
            inputStream?.use {
                BitmapFactory.decodeStream(it)
            }
        } catch (e: Exception) {
            Log.e(TAG, "Error loading image from URI", e)
            null
        }
    }

    private fun checkPermissionAndOpenGallery() {
        val permission = getReadImagesPermission()
        when {
            ContextCompat.checkSelfPermission(this, permission) == PackageManager.PERMISSION_GRANTED -> {
                openGallery()
            }
            ActivityCompat.shouldShowRequestPermissionRationale(this, permission) -> {
                Toast.makeText(this, "Gallery access is required to select images", Toast.LENGTH_LONG).show()
                permissionLauncher.launch(permission)
            }
            else -> {
                permissionLauncher.launch(permission)
            }
        }
    }

    private fun getReadImagesPermission(): String {
        return if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.TIRAMISU) {
            Manifest.permission.READ_MEDIA_IMAGES
        } else {
            Manifest.permission.READ_EXTERNAL_STORAGE
        }
    }

    private fun openGallery() {
        galleryLauncher.launch("image/*")
    }

    private fun updateStatus(message: String) {
        tvStatus.text = message
    }

    override fun onDestroy() {
        super.onDestroy()
        // Clean up bitmaps to free memory
        currentImageBitmap?.recycle()
        currentImageBitmap = null
        scannedImageBitmap?.recycle()
        scannedImageBitmap = null
    }
}