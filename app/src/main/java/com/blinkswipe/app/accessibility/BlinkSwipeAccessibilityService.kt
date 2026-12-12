package com.blinkswipe.app.accessibility

import android.Manifest
import android.accessibilityservice.AccessibilityService
import android.accessibilityservice.GestureDescription
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.PackageManager
import android.graphics.Color
import android.graphics.Path
import android.graphics.PixelFormat
import android.graphics.drawable.GradientDrawable
import android.os.Handler
import android.os.Looper
import android.util.DisplayMetrics
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.view.WindowManager
import android.view.accessibility.AccessibilityEvent
import android.widget.LinearLayout
import android.widget.TextView
import android.widget.Toast
import androidx.core.content.ContextCompat
import com.blinkswipe.app.BlinkEventBus
import com.blinkswipe.app.Prefs
import com.blinkswipe.app.camera.BlinkCameraService
import kotlin.math.abs
import kotlin.random.Random

class BlinkSwipeAccessibilityService : AccessibilityService(), BlinkEventBus.Listener {

    companion object {
        @Volatile
        var isServiceConnected: Boolean = false
            private set
    }

    private val mainHandler = Handler(Looper.getMainLooper())
    private var windowManager: WindowManager? = null
    private var overlayView: LinearLayout? = null
    private var statusDot: View? = null
    private var labelView: TextView? = null
    private var overlayParams: WindowManager.LayoutParams? = null

    private var isInShortFeed = false
    private var lastCheckMs = 0L
    private val checkDebounceMs = 350L
    private var screenWidth = 1080
    private var screenHeight = 2400

    private val screenOffReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context?, intent: Intent?) {
            if (intent?.action == Intent.ACTION_SCREEN_OFF) {
                stopBlinkMode()
                hideOverlay()
            }
        }
    }

    override fun onServiceConnected() {
        super.onServiceConnected()
        isServiceConnected = true
        windowManager = getSystemService(WINDOW_SERVICE) as WindowManager
        updateScreenMetrics()
        BlinkEventBus.register(this)

        registerReceiver(screenOffReceiver, IntentFilter(Intent.ACTION_SCREEN_OFF))
    }

    override fun onAccessibilityEvent(event: AccessibilityEvent?) {
        if (event == null) return
        val pkg = event.packageName?.toString() ?: return

        // Ignore our own overlay/app, SystemUI (Android 12+ green camera dot / notifications), and system dialogs
        if (pkg == packageName || pkg == "com.android.systemui" || pkg == "android") return

        // If user actually switched to another app, verify root window package too before stopping
        if (pkg != ShortsDetector.PKG_YOUTUBE && pkg != ShortsDetector.PKG_INSTAGRAM) {
            val activePkg = rootInActiveWindow?.packageName?.toString()
            if (activePkg == ShortsDetector.PKG_YOUTUBE || activePkg == ShortsDetector.PKG_INSTAGRAM) {
                return
            }
            if (isInShortFeed && event.eventType == AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED) {
                isInShortFeed = false
                hideOverlay()
                stopBlinkMode()
            }
            return
        }

        val now = System.currentTimeMillis()
        if (now - lastCheckMs < checkDebounceMs) return
        lastCheckMs = now

        val inShorts = ShortsDetector.isInShortVideoFeed(
            root = rootInActiveWindow,
            packageName = pkg,
            allowYouTube = Prefs.isYouTubeEnabled(this),
            allowInstagram = Prefs.isInstagramEnabled(this)
        )

        if (inShorts && !isInShortFeed) {
            isInShortFeed = true
            showOverlay()
        } else if (!inShorts && isInShortFeed) {
            isInShortFeed = false
            hideOverlay()
            stopBlinkMode()
        }
    }

    override fun onInterrupt() {
        stopBlinkMode()
        hideOverlay()
    }

    override fun onDestroy() {
        super.onDestroy()
        isServiceConnected = false
        BlinkEventBus.unregister(this)
        try {
            unregisterReceiver(screenOffReceiver)
        } catch (_: Exception) {
        }
        stopBlinkMode()
        hideOverlay()
    }

    // --- BlinkEventBus Callbacks ---

    override fun onCameraStateChanged(state: BlinkEventBus.CameraState) {
        mainHandler.post {
            updateOverlayAppearance(state)
        }
    }

    override fun onBlinkTriggered() {
        mainHandler.post {
            performSwipeUp()
        }
    }

    // --- Floating Popup (TYPE_ACCESSIBILITY_OVERLAY) ---

    private fun showOverlay() {
        if (overlayView != null) return
        val wm = windowManager ?: return

        val density = resources.displayMetrics.density
        val padH = (14 * density).toInt()
        val padV = (9 * density).toInt()
        val dotSize = (10 * density).toInt()

        val pillBg = GradientDrawable().apply {
            shape = GradientDrawable.RECTANGLE
            cornerRadius = 24 * density
            setColor(Color.parseColor("#E6161B22"))
            setStroke((1.5f * density).toInt(), Color.parseColor("#4422D3EE"))
        }

        val dot = View(this).apply {
            layoutParams = LinearLayout.LayoutParams(dotSize, dotSize).apply {
                marginEnd = (8 * density).toInt()
            }
            background = GradientDrawable().apply {
                shape = GradientDrawable.OVAL
                setColor(Color.parseColor("#8B949E"))
            }
        }

        val text = TextView(this).apply {
            this.text = if (BlinkEventBus.isCameraRunning) "Blink ON" else "BlinkSwipe"
            setTextColor(Color.parseColor("#F0F6FC"))
            textSize = 13f
            isSingleLine = true
        }

        val container = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(padH, padV, padH, padV)
            background = pillBg
            elevation = 8 * density
            addView(dot)
            addView(text)
        }

        val params = WindowManager.LayoutParams(
            WindowManager.LayoutParams.WRAP_CONTENT,
            WindowManager.LayoutParams.WRAP_CONTENT,
            WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
                WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN,
            PixelFormat.TRANSLUCENT
        ).apply {
            gravity = Gravity.TOP or Gravity.END
            x = (12 * density).toInt()
            y = (screenHeight * 0.22f).toInt()
        }

        attachDragAndTapListener(container, params)

        try {
            wm.addView(container, params)
            overlayView = container
            statusDot = dot
            labelView = text
            overlayParams = params
            updateOverlayAppearance(
                if (BlinkEventBus.isCameraRunning) BlinkEventBus.CameraState.SEARCHING_FACE
                else BlinkEventBus.CameraState.STOPPED
            )
        } catch (_: Exception) {
        }
    }

    private fun hideOverlay() {
        val view = overlayView ?: return
        try {
            windowManager?.removeViewImmediate(view)
        } catch (_: Exception) {
        }
        overlayView = null
        statusDot = null
        labelView = null
        overlayParams = null
    }

    private fun attachDragAndTapListener(view: View, params: WindowManager.LayoutParams) {
        var initialY = 0
        var initialTouchY = 0f
        var moved = false

        view.setOnTouchListener { _, event ->
            when (event.action) {
                MotionEvent.ACTION_DOWN -> {
                    initialY = params.y
                    initialTouchY = event.rawY
                    moved = false
                    true
                }
                MotionEvent.ACTION_MOVE -> {
                    val dy = (event.rawY - initialTouchY).toInt()
                    if (abs(dy) > 10) {
                        moved = true
                        params.y = (initialY + dy).coerceIn(80, screenHeight - 250)
                        try {
                            windowManager?.updateViewLayout(view, params)
                        } catch (_: Exception) {
                        }
                    }
                    true
                }
                MotionEvent.ACTION_UP -> {
                    if (!moved) {
                        toggleBlinkMode()
                    }
                    true
                }
                else -> false
            }
        }
    }

    private fun toggleBlinkMode() {
        if (BlinkEventBus.isCameraRunning) {
            stopBlinkMode()
        } else {
            val hasCamera = ContextCompat.checkSelfPermission(
                this,
                Manifest.permission.CAMERA
            ) == PackageManager.PERMISSION_GRANTED

            if (!hasCamera) {
                Toast.makeText(
                    this,
                    "Open BlinkSwipe app to grant Camera permission first",
                    Toast.LENGTH_SHORT
                ).show()
                return
            }
            BlinkCameraService.start(this)
        }
    }

    private fun stopBlinkMode() {
        if (BlinkEventBus.isCameraRunning) {
            BlinkCameraService.stop(this)
        }
    }

    private fun updateOverlayAppearance(state: BlinkEventBus.CameraState) {
        val dotBg = statusDot?.background as? GradientDrawable ?: return
        val label = labelView ?: return

        when (state) {
            BlinkEventBus.CameraState.STOPPED -> {
                dotBg.setColor(Color.parseColor("#8B949E"))
                label.text = "BlinkSwipe"
            }
            BlinkEventBus.CameraState.SEARCHING_FACE -> {
                dotBg.setColor(Color.parseColor("#F59E0B"))
                label.text = "Looking..."
            }
            BlinkEventBus.CameraState.FACE_TRACKING -> {
                dotBg.setColor(Color.parseColor("#10B981"))
                label.text = "Blink ON"
            }
            BlinkEventBus.CameraState.BLINK_TRIGGERED -> {
                dotBg.setColor(Color.parseColor("#22D3EE"))
                label.text = "Swiped!"
                mainHandler.postDelayed({
                    if (BlinkEventBus.isCameraRunning) {
                        updateOverlayAppearance(BlinkEventBus.CameraState.FACE_TRACKING)
                    }
                }, 600)
            }
        }
    }

    // --- Gesture Dispatch ---

    private fun performSwipeUp() {
        updateScreenMetrics()
        val xJitter = Random.nextInt(-20, 21)
        val x = (screenWidth * 0.5f) + xJitter
        val startY = screenHeight * 0.72f
        val endY = screenHeight * 0.26f

        val path = Path().apply {
            moveTo(x, startY)
            lineTo(x, endY)
        }

        val duration = Prefs.getSwipeDurationMs(this)
        val gesture = GestureDescription.Builder()
            .addStroke(GestureDescription.StrokeDescription(path, 0L, duration))
            .build()

        dispatchGesture(gesture, null, null)
    }

    private fun updateScreenMetrics() {
        val metrics = DisplayMetrics()
        @Suppress("DEPRECATION")
        windowManager?.defaultDisplay?.getRealMetrics(metrics)
        if (metrics.widthPixels > 0 && metrics.heightPixels > 0) {
            screenWidth = metrics.widthPixels
            screenHeight = metrics.heightPixels
        }
    }
}
