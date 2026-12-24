/*
 * Copyright (c) 2026 LiquidFiles contributors
 * All Rights Reserved.
 */

package me.zhanghai.android.files.filetools

import android.Manifest
import android.annotation.SuppressLint
import android.app.Activity
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Color
import android.net.Uri
import android.os.Bundle
import android.provider.Settings
import android.util.Log
import android.util.Size
import android.view.HapticFeedbackConstants
import android.view.MotionEvent
import android.view.ScaleGestureDetector
import android.view.View
import android.view.WindowManager
import android.widget.ImageView
import android.widget.TextView
import androidx.activity.OnBackPressedCallback
import androidx.activity.result.contract.ActivityResultContract
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.viewModels
import androidx.appcompat.app.AlertDialog
import androidx.camera.core.Camera
import androidx.camera.core.CameraSelector
import androidx.camera.core.FocusMeteringAction
import androidx.camera.core.ImageCapture
import androidx.camera.core.ImageCaptureException
import androidx.camera.core.Preview
import androidx.camera.core.resolutionselector.AspectRatioStrategy
import androidx.camera.core.resolutionselector.ResolutionSelector
import androidx.camera.core.resolutionselector.ResolutionStrategy
import androidx.camera.lifecycle.ProcessCameraProvider
import androidx.camera.view.PreviewView
import androidx.camera.view.RotationProvider
import androidx.core.content.ContextCompat
import androidx.core.view.WindowCompat
import androidx.core.view.isInvisible
import androidx.core.view.isVisible
import androidx.lifecycle.lifecycleScope
import com.google.android.material.button.MaterialButton
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import java8.nio.file.Paths
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import me.zhanghai.android.files.R
import me.zhanghai.android.files.app.AppActivity
import me.zhanghai.android.files.util.getQuantityString
import me.zhanghai.android.files.util.showToast
import me.zhanghai.android.files.util.startActivitySafe
import me.zhanghai.android.files.viewer.image.ImageViewerActivity
import java.io.File
import java.text.DecimalFormat
import java.util.UUID
import kotlin.math.abs

/** Takes any number of photos of pages before it is left with one button. */
class ScanCameraActivity : AppActivity() {
    private val viewModel: ScanCameraViewModel by viewModels()

    private val requestPermission =
        registerForActivityResult(ActivityResultContracts.RequestPermission()) { isGranted ->
            if (isGranted) {
                startCamera()
            } else {
                showPermissionMessage()
            }
        }

    private lateinit var directory: File

    private lateinit var preview: PreviewView
    private lateinit var blink: View
    private lateinit var message: View
    private lateinit var messageText: TextView
    private lateinit var messageButton: MaterialButton
    private lateinit var thumbnail: ImageView
    private lateinit var countText: TextView
    private lateinit var shutter: View
    private lateinit var doneButton: View

    private lateinit var lensButton: View
    private lateinit var zoomButtons: List<TextView>

    private var camera: Camera? = null
    private var provider: ProcessCameraProvider? = null
    private var isPinching = false
    private var imageCapture: ImageCapture? = null
    private var isStarting = false
    private var thumbnailJob: Job? = null
    private var dialog: AlertDialog? = null

    private lateinit var rotationProvider: RotationProvider

    // It may be told before the camera has started, and then not again.
    private var rotation: Int? = null
    private val rotationListener = RotationProvider.Listener {
        rotation = it
        imageCapture?.targetRotation = it
    }

    private val backCallback = object : OnBackPressedCallback(false) {
        override fun handleOnBackPressed() {
            confirmDiscard()
        }
    }

    @SuppressLint("ClickableViewAccessibility")
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        val path = intent.getStringExtra(EXTRA_DIRECTORY)
        if (path == null) {
            finish()
            return
        }
        directory = File(path)

        setContentView(R.layout.scan_camera_activity)
        @Suppress("DEPRECATION")
        window.statusBarColor = Color.BLACK
        @Suppress("DEPRECATION")
        window.navigationBarColor = Color.BLACK
        WindowCompat.getInsetsController(window, window.decorView).apply {
            isAppearanceLightStatusBars = false
            isAppearanceLightNavigationBars = false
        }
        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        preview = findViewById(R.id.scanCameraPreview)
        blink = findViewById(R.id.scanCameraBlink)
        message = findViewById(R.id.scanCameraMessage)
        messageText = findViewById(R.id.scanCameraMessageText)
        messageButton = findViewById(R.id.scanCameraMessageButton)
        thumbnail = findViewById(R.id.scanCameraThumbnail)
        countText = findViewById(R.id.scanCameraCount)
        shutter = findViewById(R.id.scanCameraShutter)
        doneButton = findViewById(R.id.scanCameraDone)

        // The whole photo is visible, so that no edge of the page is outside unnoticed.
        preview.scaleType = PreviewView.ScaleType.FIT_CENTER
        val pinch = ScaleGestureDetector(
            this,
            object : ScaleGestureDetector.SimpleOnScaleGestureListener() {
                override fun onScaleBegin(detector: ScaleGestureDetector): Boolean {
                    isPinching = true
                    return true
                }

                override fun onScale(detector: ScaleGestureDetector): Boolean {
                    val zoom = camera?.cameraInfo?.zoomState?.value ?: return false
                    setZoom(zoom.zoomRatio * detector.scaleFactor)
                    return true
                }
            }
        )
        preview.setOnTouchListener { _, event ->
            if (event.actionMasked == MotionEvent.ACTION_DOWN) {
                isPinching = false
            }
            pinch.onTouchEvent(event)
            if (event.actionMasked == MotionEvent.ACTION_UP && !isPinching) {
                focus(event.x, event.y)
            }
            true
        }
        zoomButtons = listOf(
            findViewById(R.id.scanCameraZoomWide),
            findViewById(R.id.scanCameraZoomNormal),
            findViewById(R.id.scanCameraZoomClose)
        )
        lensButton = findViewById(R.id.scanCameraLens)
        lensButton.setOnClickListener { switchLens() }
        thumbnail.setOnClickListener { reviewPhotos() }
        thumbnail.clipToOutline = true
        shutter.setOnClickListener { takePhoto() }
        doneButton.setOnClickListener { finishWithPhotos() }
        findViewById<View>(R.id.scanCameraClose).setOnClickListener {
            onBackPressedDispatcher.onBackPressed()
        }
        onBackPressedDispatcher.addCallback(this, backCallback)
        rotationProvider = RotationProvider(this)

        viewModel.photos.observe(this) { onPhotosChanged(it) }
        viewModel.isSaving.observe(this) { updateButtons() }
        if (!hasPermission() && savedInstanceState == null) {
            requestPermission.launch(Manifest.permission.CAMERA)
        }
    }

    override fun onStart() {
        super.onStart()

        if (!this::rotationProvider.isInitialized) {
            return
        }
        rotationProvider.addListener(ContextCompat.getMainExecutor(this), rotationListener)
        // Also after it was allowed in the settings.
        if (hasPermission()) {
            startCamera()
        } else {
            showPermissionMessage()
        }
    }

    override fun onResume() {
        super.onResume()

        viewModel.removeMissing()
    }

    override fun onStop() {
        super.onStop()

        if (this::rotationProvider.isInitialized) {
            rotationProvider.removeListener(rotationListener)
        }
    }

    override fun onDestroy() {
        super.onDestroy()

        dialog?.dismiss()
        dialog = null
    }

    private fun hasPermission(): Boolean =
        ContextCompat.checkSelfPermission(this, Manifest.permission.CAMERA) ==
            PackageManager.PERMISSION_GRANTED

    /** Asks again as long as the system still shows its question, then leads to the settings. */
    private fun showPermissionMessage() {
        val canAsk = shouldShowRequestPermissionRationale(Manifest.permission.CAMERA)
        showMessage(
            R.string.scan_camera_permission,
            if (canAsk) R.string.scan_camera_allow else R.string.open_settings
        ) {
            if (canAsk) {
                requestPermission.launch(Manifest.permission.CAMERA)
            } else {
                startActivitySafe(
                    Intent(
                        Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
                        Uri.fromParts("package", packageName, null)
                    )
                )
            }
        }
    }

    private fun showMessage(textRes: Int, buttonRes: Int, onClick: () -> Unit) {
        messageText.setText(textRes)
        messageButton.setText(buttonRes)
        messageButton.setOnClickListener { onClick() }
        message.isVisible = true
    }

    private fun startCamera() {
        if (imageCapture != null || isStarting) {
            return
        }
        isStarting = true
        message.isVisible = false
        val future = ProcessCameraProvider.getInstance(this)
        future.addListener({
            isStarting = false
            if (isDestroyed) {
                return@addListener
            }
            try {
                bind(future.get())
            } catch (e: Exception) {
                Log.e(FILE_TOOLS_TAG, "Starting the camera failed", e)
                showMessage(R.string.scan_camera_unavailable, R.string.scan_camera_retry) {
                    startCamera()
                }
            }
            updateButtons()
        }, ContextCompat.getMainExecutor(this))
    }

    private fun bind(provider: ProcessCameraProvider) {
        this.provider = provider
        val backCameras = backCameras(provider)
        if (viewModel.lens >= backCameras.size) {
            viewModel.lens = 0
        }
        lensButton.isVisible = backCameras.size > 1
        val selector = when {
            // The first is the main camera, which the default also picks.
            viewModel.lens > 0 -> {
                val info = backCameras[viewModel.lens]
                CameraSelector.Builder().addCameraFilter { listOf(info) }.build()
            }
            provider.hasCamera(CameraSelector.DEFAULT_BACK_CAMERA) ->
                CameraSelector.DEFAULT_BACK_CAMERA
            else -> CameraSelector.DEFAULT_FRONT_CAMERA
        }
        // The same shape for both, so that the photo is what the preview shows.
        val previewUseCase = Preview.Builder()
            .setResolutionSelector(
                ResolutionSelector.Builder()
                    .setAspectRatioStrategy(AspectRatioStrategy.RATIO_4_3_FALLBACK_AUTO_STRATEGY)
                    .build()
            )
            .build()
        val captureUseCase = ImageCapture.Builder()
            .setCaptureMode(ImageCapture.CAPTURE_MODE_MAXIMIZE_QUALITY)
            .setResolutionSelector(
                ResolutionSelector.Builder()
                    .setAspectRatioStrategy(AspectRatioStrategy.RATIO_4_3_FALLBACK_AUTO_STRATEGY)
                    .setResolutionStrategy(
                        ResolutionStrategy(
                            LARGEST_PHOTO,
                            ResolutionStrategy.FALLBACK_RULE_CLOSEST_LOWER_THEN_HIGHER
                        )
                    )
                    .build()
            )
            .build()
        previewUseCase.setSurfaceProvider(preview.surfaceProvider)
        provider.unbindAll()
        val boundCamera =
            provider.bindToLifecycle(this, selector, previewUseCase, captureUseCase)
        camera = boundCamera
        boundCamera.cameraInfo.zoomState.observe(this) {
            showZoom(it.zoomRatio, it.minZoomRatio, it.maxZoomRatio)
        }
        rotation?.let { captureUseCase.targetRotation = it }
        imageCapture = captureUseCase
    }

    private fun backCameras(provider: ProcessCameraProvider) =
        provider.availableCameraInfos.filter {
            it.lensFacing == CameraSelector.LENS_FACING_BACK
        }

    private fun switchLens() {
        val provider = provider ?: return
        if (viewModel.isSaving.value == true) {
            return
        }
        camera?.cameraInfo?.zoomState?.removeObservers(this)
        viewModel.lens = (viewModel.lens + 1) % backCameras(provider).size.coerceAtLeast(1)
        try {
            bind(provider)
        } catch (e: Exception) {
            // Not every camera that is listed can take photos.
            Log.e(FILE_TOOLS_TAG, "Switching the camera failed", e)
            showToast(R.string.scan_camera_lens_failed)
            viewModel.lens = 0
            bind(provider)
        }
    }

    private fun setZoom(ratio: Float) {
        val camera = camera ?: return
        val zoom = camera.cameraInfo.zoomState.value ?: return
        camera.cameraControl.setZoomRatio(
            ratio.coerceIn(zoom.minZoomRatio, zoom.maxZoomRatio)
        )
    }

    /** The button at or below the zoom is lit and tells how far it is. */
    private fun showZoom(ratio: Float, minRatio: Float, maxRatio: Float) {
        val levels = listOf(minRatio.takeIf { it < 0.95f }, 1f, 2f.takeIf { maxRatio >= 2f })
        val selected = levels.indexOfLast { it != null && ratio >= it - 0.05f }
        zoomButtons.forEachIndexed { index, button ->
            val level = levels[index]
            button.isVisible = level != null
            if (level == null) {
                return@forEachIndexed
            }
            button.isSelected = index == selected
            val shown = if (index == selected && abs(ratio - level) > 0.05f) ratio else level
            button.text = getString(R.string.scan_camera_zoom, DecimalFormat("0.#").format(shown))
            button.setOnClickListener { setZoom(level) }
        }
    }

    private fun reviewPhotos() {
        val photos = viewModel.photos.value.orEmpty()
        if (photos.isEmpty() || viewModel.isSaving.value == true) {
            return
        }
        val intent = Intent(this, ImageViewerActivity::class.java)
        ImageViewerActivity.putExtras(intent, photos.map { Paths.get(it) }, photos.lastIndex)
        startActivitySafe(intent)
    }

    private fun focus(x: Float, y: Float) {
        val camera = camera ?: return
        val point = preview.meteringPointFactory.createPoint(x, y)
        camera.cameraControl.startFocusAndMetering(FocusMeteringAction.Builder(point).build())
    }

    private fun takePhoto() {
        val imageCapture = imageCapture ?: return
        if (viewModel.isSaving.value == true) {
            return
        }
        // The system may have cleared the cache.
        directory.mkdirs()
        val file = File(directory, "${UUID.randomUUID()}.jpg")
        viewModel.onCaptureStarted()
        shutter.performHapticFeedback(HapticFeedbackConstants.VIRTUAL_KEY)
        val viewModel = viewModel
        try {
            imageCapture.takePicture(
                ImageCapture.OutputFileOptions.Builder(file).build(),
                ContextCompat.getMainExecutor(this),
                object : ImageCapture.OnImageSavedCallback {
                    override fun onCaptureStarted() {
                        showBlink()
                    }

                    override fun onImageSaved(results: ImageCapture.OutputFileResults) {
                        viewModel.onCaptureFinished(file)
                    }

                    override fun onError(exception: ImageCaptureException) {
                        onPhotoFailed(file, exception)
                    }
                }
            )
        } catch (e: IllegalStateException) {
            onPhotoFailed(file, e)
        }
    }

    private fun onPhotoFailed(file: File, error: Exception) {
        Log.e(FILE_TOOLS_TAG, "Taking a photo failed", error)
        file.delete()
        viewModel.onCaptureFinished(null)
        // Also when rotating ended the capture, so that the page is not missed unnoticed.
        if (!isFinishing) {
            showToast(R.string.scan_camera_failed)
        }
    }

    private fun showBlink() {
        blink.animate().cancel()
        blink.alpha = 0.6f
        blink.animate().alpha(0f).setDuration(BLINK_MILLIS).start()
    }

    private fun onPhotosChanged(photos: List<String>) {
        val count = photos.size
        countText.isInvisible = count == 0
        countText.text = getQuantityString(R.plurals.file_tool_page_count, count, count)
        updateButtons()
        val last = photos.lastOrNull()
        thumbnail.isInvisible = last == null
        thumbnailJob?.cancel()
        if (last != null) {
            thumbnailJob = lifecycleScope.launch {
                val bitmap = withContext(Dispatchers.IO) {
                    try {
                        ImageTools.load(Paths.get(last), THUMBNAIL_SIDE)
                    } catch (e: Exception) {
                        Log.e(FILE_TOOLS_TAG, "Showing a photo failed", e)
                        null
                    }
                }
                thumbnail.setImageBitmap(bitmap)
            }
        }
    }

    private fun updateButtons() {
        val isSaving = viewModel.isSaving.value == true
        val hasPhotos = !viewModel.photos.value.isNullOrEmpty()
        backCallback.isEnabled = isSaving || hasPhotos
        setEnabled(shutter, imageCapture != null && !isSaving)
        setEnabled(doneButton, !isSaving && hasPhotos)
    }

    private fun setEnabled(view: View, isEnabled: Boolean) {
        view.isEnabled = isEnabled
        view.alpha = if (isEnabled) 1f else 0.4f
    }

    private fun confirmDiscard() {
        dialog?.dismiss()
        dialog = MaterialAlertDialogBuilder(this)
            .setMessage(R.string.scan_camera_discard_message)
            .setPositiveButton(R.string.file_tool_discard) { _, _ ->
                viewModel.photos.value.orEmpty().forEach { File(it).delete() }
                finish()
            }
            .setNegativeButton(android.R.string.cancel, null)
            .show()
    }

    private fun finishWithPhotos() {
        val photos = ArrayList(viewModel.photos.value.orEmpty())
        setResult(RESULT_OK, Intent().putStringArrayListExtra(EXTRA_PHOTOS, photos))
        finish()
    }

    /** From the directory for the photos to the files in it, none when it was cancelled. */
    class Contract : ActivityResultContract<File, List<String>>() {
        override fun createIntent(context: Context, input: File): Intent =
            Intent(context, ScanCameraActivity::class.java).putExtra(EXTRA_DIRECTORY, input.path)

        override fun parseResult(resultCode: Int, intent: Intent?): List<String> =
            if (resultCode == Activity.RESULT_OK) {
                intent?.getStringArrayListExtra(EXTRA_PHOTOS).orEmpty()
            } else {
                emptyList()
            }
    }

    private companion object {
        const val EXTRA_DIRECTORY = "directory"
        const val EXTRA_PHOTOS = "photos"

        // 16 megapixels, more than enough for a page and easy on the memory.
        val LARGEST_PHOTO = Size(4640, 3480)
        const val THUMBNAIL_SIDE = 320
        const val BLINK_MILLIS = 180L
    }
}
