package com.blinkswipe.app

import android.Manifest
import android.annotation.SuppressLint
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.PowerManager
import android.provider.Settings
import android.widget.Toast
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AppCompatActivity
import androidx.core.content.ContextCompat
import com.blinkswipe.app.accessibility.BlinkSwipeAccessibilityService
import com.blinkswipe.app.camera.BlinkCameraService
import com.blinkswipe.app.databinding.ActivityMainBinding
import java.util.Locale

class MainActivity : AppCompatActivity(), BlinkEventBus.Listener {

    private lateinit var binding: ActivityMainBinding
    private var testBlinkCount = 0

    private val permissionLauncher = registerForActivityResult(
        ActivityResultContracts.RequestMultiplePermissions()
    ) {
        refreshStatusUI()
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        binding = ActivityMainBinding.inflate(layoutInflater)
        setContentView(binding.root)

        setupControls()
    }

    override fun onResume() {
        super.onResume()
        BlinkEventBus.register(this)
        refreshStatusUI()
    }

    override fun onPause() {
        super.onPause()
        BlinkEventBus.unregister(this)
    }

    private fun setupControls() {
        binding.btnCameraPerm.setOnClickListener {
            val perms = mutableListOf(Manifest.permission.CAMERA)
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                perms.add(Manifest.permission.POST_NOTIFICATIONS)
            }
            permissionLauncher.launch(perms.toTypedArray())
        }

        binding.btnAccessibility.setOnClickListener {
            startActivity(Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS))
            Toast.makeText(
                this,
                "Find 'BlinkSwipe Hands-Free' under Installed Apps and turn it ON",
                Toast.LENGTH_LONG
            ).show()
        }

        binding.btnBatteryOpt.setOnClickListener {
            @SuppressLint("BatteryLife")
            val intent = Intent(Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS).apply {
                data = Uri.parse("package:$packageName")
            }
            startActivity(intent)
        }

        // Trigger Mode
        when (Prefs.getTriggerMode(this)) {
            TriggerMode.DOUBLE_BLINK -> binding.rbDoubleBlink.isChecked = true
            TriggerMode.SLOW_BLINK -> binding.rbSlowBlink.isChecked = true
            TriggerMode.SINGLE_BLINK -> binding.rbSingleBlink.isChecked = true
            TriggerMode.RIGHT_WINK -> binding.rbRightWink.isChecked = true
            TriggerMode.LEFT_WINK -> binding.rbLeftWink.isChecked = true
        }

        binding.rgTriggerMode.setOnCheckedChangeListener { _, checkedId ->
            val mode = when (checkedId) {
                R.id.rbSlowBlink -> TriggerMode.SLOW_BLINK
                R.id.rbSingleBlink -> TriggerMode.SINGLE_BLINK
                R.id.rbRightWink -> TriggerMode.RIGHT_WINK
                R.id.rbLeftWink -> TriggerMode.LEFT_WINK
                else -> TriggerMode.DOUBLE_BLINK
            }
            Prefs.setTriggerMode(this, mode)
            BlinkCameraService.reloadConfig(this)
        }

        // Sensitivity Slider
        val currentThresh = Prefs.getCloseThreshold(this).coerceIn(0.22f, 0.52f)
        binding.sliderSensitivity.value = currentThresh
        binding.tvSensitivityLabel.text = "Blink Sensitivity: ${(currentThresh * 100).toInt()}% (higher = easier trigger)"
        binding.sliderSensitivity.addOnChangeListener { _, value, fromUser ->
            if (fromUser) {
                Prefs.setCloseThreshold(this, value)
                binding.tvSensitivityLabel.text = "Blink Sensitivity: ${(value * 100).toInt()}% (higher = easier trigger)"
                BlinkCameraService.reloadConfig(this)
            }
        }

        // App toggles
        binding.switchYouTube.isChecked = Prefs.isYouTubeEnabled(this)
        binding.switchYouTube.setOnCheckedChangeListener { _, isChecked ->
            Prefs.setYouTubeEnabled(this, isChecked)
        }

        binding.switchInstagram.isChecked = Prefs.isInstagramEnabled(this)
        binding.switchInstagram.setOnCheckedChangeListener { _, isChecked ->
            Prefs.setInstagramEnabled(this, isChecked)
        }

        // Live Test
        binding.btnTestBlink.setOnClickListener {
            if (BlinkEventBus.isCameraRunning) {
                BlinkCameraService.stop(this)
                binding.btnTestBlink.text = "Start Live Blink Test"
            } else {
                if (!hasCameraPermission()) {
                    Toast.makeText(this, "Grant Camera permission first", Toast.LENGTH_SHORT).show()
                    return@setOnClickListener
                }
                testBlinkCount = 0
                BlinkCameraService.start(this)
                binding.btnTestBlink.text = "Stop Live Blink Test"
            }
        }

        binding.btnGitHub.setOnClickListener {
            startActivity(Intent(Intent.ACTION_VIEW, Uri.parse("https://github.com/gauravrajpurohit110-star")))
        }

        binding.btnLinkedIn.setOnClickListener {
            startActivity(Intent(Intent.ACTION_VIEW, Uri.parse("https://www.linkedin.com/in/gaurav-rajpurohit-2795a53b7")))
        }
    }

    private fun refreshStatusUI() {
        val camOk = hasCameraPermission()
        binding.btnCameraPerm.text = if (camOk) "1. Camera Permission: GRANTED" else "1. Grant Camera Permission"
        binding.btnCameraPerm.isEnabled = !camOk

        val accOk = BlinkSwipeAccessibilityService.isServiceConnected
        binding.btnAccessibility.text = if (accOk) "2. Accessibility Service: ACTIVE" else "2. Enable BlinkSwipe Accessibility"

        val pm = getSystemService(POWER_SERVICE) as PowerManager
        val batOk = pm.isIgnoringBatteryOptimizations(packageName)
        binding.btnBatteryOpt.text = if (batOk) "3. Battery Optimization: EXEMPTED" else "3. Exempt Battery Optimization (Samsung)"
        binding.btnBatteryOpt.isEnabled = !batOk

        binding.btnTestBlink.text = if (BlinkEventBus.isCameraRunning) {
            "Stop Live Blink Test"
        } else {
            "Start Live Blink Test"
        }
    }

    private fun hasCameraPermission(): Boolean =
        ContextCompat.checkSelfPermission(this, Manifest.permission.CAMERA) ==
            PackageManager.PERMISSION_GRANTED

    override fun onCameraStateChanged(state: BlinkEventBus.CameraState) {
        runOnUiThread {
            if (state == BlinkEventBus.CameraState.STOPPED) {
                binding.btnTestBlink.text = "Start Live Blink Test"
                binding.tvTestStatus.text = "Camera stopped. Swipes triggered in test: $testBlinkCount"
            } else if (state == BlinkEventBus.CameraState.SEARCHING_FACE) {
                binding.tvTestStatus.text = "Searching for face... Look at the front camera."
            }
        }
    }

    override fun onEyeProbabilities(leftOpen: Float, rightOpen: Float) {
        runOnUiThread {
            binding.tvTestStatus.text = String.format(
                Locale.US,
                "Tracking • Left Eye: %.0f%% | Right Eye: %.0f%% | Swipes: %d",
                leftOpen * 100f,
                rightOpen * 100f,
                testBlinkCount
            )
        }
    }

    override fun onBlinkTriggered() {
        runOnUiThread {
            testBlinkCount++
            Toast.makeText(this, "Blink Swipe Triggered! (#$testBlinkCount)", Toast.LENGTH_SHORT).show()
        }
    }
}
