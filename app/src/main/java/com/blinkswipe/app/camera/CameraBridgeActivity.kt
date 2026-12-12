package com.blinkswipe.app.camera

import android.os.Bundle
import android.os.Handler
import android.os.Looper
import androidx.appcompat.app.AppCompatActivity

/**
 * Brief transparent activity used as a fallback when Samsung/Android blocks
 * opening the front camera directly from a background service while YouTube/IG is on screen.
 */
class CameraBridgeActivity : AppCompatActivity() {

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        BlinkCameraService.start(this, allowBridgeFallback = false)
        Handler(Looper.getMainLooper()).postDelayed({
            finish()
            @Suppress("DEPRECATION")
            overridePendingTransition(0, 0)
        }, 250L)
    }
}
