package com.blinkswipe.app.camera

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.util.Size
import android.widget.Toast
import androidx.annotation.OptIn
import androidx.camera.core.CameraSelector
import androidx.camera.core.CameraState
import androidx.camera.core.ExperimentalGetImage
import androidx.camera.core.ImageAnalysis
import androidx.camera.core.ImageProxy
import androidx.camera.core.resolutionselector.ResolutionSelector
import androidx.camera.core.resolutionselector.ResolutionStrategy
import androidx.camera.lifecycle.ProcessCameraProvider
import androidx.core.app.NotificationCompat
import androidx.core.content.ContextCompat
import androidx.lifecycle.LifecycleService
import com.blinkswipe.app.BlinkDetector
import com.blinkswipe.app.BlinkEventBus
import com.blinkswipe.app.MainActivity
import com.blinkswipe.app.Prefs
import com.blinkswipe.app.R
import com.google.mlkit.vision.common.InputImage
import com.google.mlkit.vision.face.FaceDetection
import com.google.mlkit.vision.face.FaceDetector
import com.google.mlkit.vision.face.FaceDetectorOptions
import java.util.concurrent.ExecutorService
import java.util.concurrent.Executors

class BlinkCameraService : LifecycleService() {

    companion object {
        private const val CHANNEL_ID = "blinkswipe_camera_channel"
        private const val NOTIFICATION_ID = 4102
        const val ACTION_START = "com.blinkswipe.app.ACTION_START_CAMERA"
        const val ACTION_STOP = "com.blinkswipe.app.ACTION_STOP_CAMERA"
        const val ACTION_RELOAD_CONFIG = "com.blinkswipe.app.ACTION_RELOAD_CONFIG"
        private const val EXTRA_ALLOW_BRIDGE = "allow_bridge"

        private const val ACTIVE_INTERVAL_MS = 30L      // ~25-30 FPS when face is tracked
        private const val IDLE_INTERVAL_MS = 250L       // ~4 FPS when searching for face
        private const val IDLE_THRESHOLD_MS = 3_500L
        private const val AUTO_SLEEP_MS = 60_000L       // Auto-stop after 60s without face

        fun start(context: Context, allowBridgeFallback: Boolean = true) {
            val intent = Intent(context, BlinkCameraService::class.java).apply {
                action = ACTION_START
                putExtra(EXTRA_ALLOW_BRIDGE, allowBridgeFallback)
            }
            ContextCompat.startForegroundService(context, intent)
        }

        fun stop(context: Context) {
            val intent = Intent(context, BlinkCameraService::class.java).apply {
                action = ACTION_STOP
            }
            context.startService(intent)
        }

        fun reloadConfig(context: Context) {
            if (!BlinkEventBus.isCameraRunning) return
            val intent = Intent(context, BlinkCameraService::class.java).apply {
                action = ACTION_RELOAD_CONFIG
            }
            context.startService(intent)
        }
    }

    private val mainHandler = Handler(Looper.getMainLooper())
    private lateinit var cameraExecutor: ExecutorService
    private lateinit var faceDetector: FaceDetector
    private lateinit var blinkDetector: BlinkDetector
    private var cameraProvider: ProcessCameraProvider? = null
    private var cameraBound = false
    private var allowBridgeFallback = true
    private var bridgeLaunched = false

    @Volatile
    private var isProcessingFrame = false
    private var lastProcessedMs = 0L
    private var lastFaceSeenMs = 0L
    private var isCurrentlyTrackingFace = false

    override fun onCreate() {
        super.onCreate()
        createNotificationChannel()

        cameraExecutor = Executors.newSingleThreadExecutor()
        val options = FaceDetectorOptions.Builder()
            .setPerformanceMode(FaceDetectorOptions.PERFORMANCE_MODE_FAST)
            .setClassificationMode(FaceDetectorOptions.CLASSIFICATION_MODE_ALL)
            .setMinFaceSize(0.20f)
            .build()
        faceDetector = FaceDetection.getClient(options)

        blinkDetector = BlinkDetector(
            mode = Prefs.getTriggerMode(this),
            closeThreshold = Prefs.getCloseThreshold(this)
        )
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        super.onStartCommand(intent, flags, startId)
        when (intent?.action) {
            ACTION_STOP -> {
                stopSelf()
                return START_NOT_STICKY
            }
            ACTION_RELOAD_CONFIG -> {
                blinkDetector.updateConfig(
                    mode = Prefs.getTriggerMode(this),
                    closeThreshold = Prefs.getCloseThreshold(this)
                )
                return START_NOT_STICKY
            }
        }

        allowBridgeFallback = intent?.getBooleanExtra(EXTRA_ALLOW_BRIDGE, true) ?: true

        blinkDetector.updateConfig(
            mode = Prefs.getTriggerMode(this),
            closeThreshold = Prefs.getCloseThreshold(this)
        )

        if (!cameraBound) {
            bridgeLaunched = false
            val notification = buildNotification()
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                startForeground(
                    NOTIFICATION_ID,
                    notification,
                    ServiceInfo.FOREGROUND_SERVICE_TYPE_CAMERA
                )
            } else {
                startForeground(NOTIFICATION_ID, notification)
            }

            lastFaceSeenMs = System.currentTimeMillis()
            BlinkEventBus.notifyCameraRunning(true)
            BlinkEventBus.notifyState(BlinkEventBus.CameraState.SEARCHING_FACE)
            startCamera()
        }

        return START_NOT_STICKY
    }

    private fun startCamera() {
        val providerFuture = ProcessCameraProvider.getInstance(this)
        providerFuture.addListener({
            val provider = providerFuture.get()
            cameraProvider = provider

            val resolutionSelector = ResolutionSelector.Builder()
                .setResolutionStrategy(
                    ResolutionStrategy(
                        Size(480, 360),
                        ResolutionStrategy.FALLBACK_RULE_CLOSEST_HIGHER_THEN_LOWER
                    )
                )
                .build()

            val imageAnalysis = ImageAnalysis.Builder()
                .setResolutionSelector(resolutionSelector)
                .setBackpressureStrategy(ImageAnalysis.STRATEGY_KEEP_ONLY_LATEST)
                .build()

            imageAnalysis.setAnalyzer(cameraExecutor) { imageProxy ->
                analyzeFrame(imageProxy)
            }

            try {
                provider.unbindAll()
                val camera = provider.bindToLifecycle(
                    this,
                    CameraSelector.DEFAULT_FRONT_CAMERA,
                    imageAnalysis
                )
                cameraBound = true

                camera.cameraInfo.cameraState.observe(this) { state ->
                    val err = state.error
                    if (err != null) {
                        handleCameraError("Camera error ${err.code}")
                    }
                }
            } catch (e: Exception) {
                handleCameraError(e.message ?: e.javaClass.simpleName)
            }
        }, ContextCompat.getMainExecutor(this))
    }

    private fun handleCameraError(reason: String) {
        if (allowBridgeFallback && !bridgeLaunched) {
            bridgeLaunched = true
            cameraBound = false
            val bridgeIntent = Intent(this, CameraBridgeActivity::class.java).apply {
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_NO_ANIMATION)
            }
            startActivity(bridgeIntent)
            return
        }
        Toast.makeText(this, "BlinkSwipe: $reason", Toast.LENGTH_SHORT).show()
        stopSelf()
    }

    @OptIn(ExperimentalGetImage::class)
    private fun analyzeFrame(imageProxy: ImageProxy) {
        if (isProcessingFrame) {
            imageProxy.close()
            return
        }

        val now = System.currentTimeMillis()
        val timeSinceFace = now - lastFaceSeenMs

        if (timeSinceFace > AUTO_SLEEP_MS) {
            imageProxy.close()
            mainHandler.post { stopSelf() }
            return
        }

        val targetInterval = if (timeSinceFace > IDLE_THRESHOLD_MS) {
            IDLE_INTERVAL_MS
        } else {
            ACTIVE_INTERVAL_MS
        }

        if (now - lastProcessedMs < targetInterval) {
            imageProxy.close()
            return
        }

        val mediaImage = imageProxy.image
        if (mediaImage == null) {
            imageProxy.close()
            return
        }

        isProcessingFrame = true
        lastProcessedMs = now
        val inputImage = InputImage.fromMediaImage(mediaImage, imageProxy.imageInfo.rotationDegrees)

        faceDetector.process(inputImage)
            .addOnSuccessListener { faces ->
                val face = faces.maxByOrNull { it.boundingBox.width() * it.boundingBox.height() }
                if (face == null) {
                    if (isCurrentlyTrackingFace) {
                        isCurrentlyTrackingFace = false
                        BlinkEventBus.notifyState(BlinkEventBus.CameraState.SEARCHING_FACE)
                    }
                    return@addOnSuccessListener
                }

                lastFaceSeenMs = System.currentTimeMillis()
                if (!isCurrentlyTrackingFace) {
                    isCurrentlyTrackingFace = true
                    BlinkEventBus.notifyState(BlinkEventBus.CameraState.FACE_TRACKING)
                }

                val leftOpen = face.leftEyeOpenProbability
                val rightOpen = face.rightEyeOpenProbability
                if (leftOpen != null && rightOpen != null) {
                    BlinkEventBus.notifyEyeProbabilities(leftOpen, rightOpen)
                }

                val triggered = blinkDetector.process(
                    leftOpen = leftOpen,
                    rightOpen = rightOpen,
                    headEulerY = face.headEulerAngleY,
                    headEulerX = face.headEulerAngleX
                )

                if (triggered) {
                    BlinkEventBus.notifyState(BlinkEventBus.CameraState.BLINK_TRIGGERED)
                    BlinkEventBus.notifyBlinkTriggered()
                }
            }
            .addOnCompleteListener {
                isProcessingFrame = false
                imageProxy.close()
            }
    }

    override fun onDestroy() {
        super.onDestroy()
        cameraBound = false
        BlinkEventBus.notifyCameraRunning(false)
        cameraProvider?.unbindAll()
        faceDetector.close()
        cameraExecutor.shutdown()
    }

    private fun createNotificationChannel() {
        val manager = getSystemService(NotificationManager::class.java)
        val channel = NotificationChannel(
            CHANNEL_ID,
            "BlinkSwipe Camera",
            NotificationManager.IMPORTANCE_LOW
        ).apply {
            description = "Active while detecting eye blinks in Shorts/Reels"
            setShowBadge(false)
        }
        manager.createNotificationChannel(channel)
    }

    private fun buildNotification(): Notification {
        val openIntent = PendingIntent.getActivity(
            this,
            0,
            Intent(this, MainActivity::class.java),
            PendingIntent.FLAG_IMMUTABLE
        )

        val stopIntent = PendingIntent.getService(
            this,
            1,
            Intent(this, BlinkCameraService::class.java).apply { action = ACTION_STOP },
            PendingIntent.FLAG_IMMUTABLE
        )

        return NotificationCompat.Builder(this, CHANNEL_ID)
            .setContentTitle("BlinkSwipe Active")
            .setContentText("Watching for eye blinks • Tap Stop to pause")
            .setSmallIcon(R.drawable.ic_eye)
            .setOngoing(true)
            .setSilent(true)
            .setContentIntent(openIntent)
            .addAction(0, "Stop", stopIntent)
            .build()
    }
}
