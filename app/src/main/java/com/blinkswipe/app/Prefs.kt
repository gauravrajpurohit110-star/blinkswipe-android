package com.blinkswipe.app

import android.content.Context
import android.content.SharedPreferences

enum class TriggerMode(val label: String, val description: String) {
    DOUBLE_BLINK("Double Blink", "Two quick blinks • Swipes instantly on 2nd blink"),
    SLOW_BLINK("Slow Blink", "Hold eyes closed ~0.3s • Swipes instantly"),
    SINGLE_BLINK("Single Blink (Instant)", "Swipes immediately on a single blink"),
    RIGHT_WINK("Right Wink", "Wink your right eye • Swipes instantly"),
    LEFT_WINK("Left Wink", "Wink your left eye • Swipes instantly");

    companion object {
        fun fromName(name: String?): TriggerMode =
            entries.firstOrNull { it.name == name } ?: DOUBLE_BLINK
    }
}

object Prefs {
    private const val PREF_NAME = "blinkswipe_prefs"
    private const val KEY_TRIGGER_MODE = "trigger_mode"
    private const val KEY_ENABLE_YT = "enable_youtube"
    private const val KEY_ENABLE_IG = "enable_instagram"
    private const val KEY_CLOSE_THRESHOLD = "close_threshold"
    private const val KEY_SWIPE_DURATION = "swipe_duration_ms"

    private fun prefs(context: Context): SharedPreferences =
        context.applicationContext.getSharedPreferences(PREF_NAME, Context.MODE_PRIVATE)

    fun getTriggerMode(context: Context): TriggerMode =
        TriggerMode.fromName(prefs(context).getString(KEY_TRIGGER_MODE, TriggerMode.DOUBLE_BLINK.name))

    fun setTriggerMode(context: Context, mode: TriggerMode) {
        prefs(context).edit().putString(KEY_TRIGGER_MODE, mode.name).apply()
    }

    fun isYouTubeEnabled(context: Context): Boolean =
        prefs(context).getBoolean(KEY_ENABLE_YT, true)

    fun setYouTubeEnabled(context: Context, enabled: Boolean) {
        prefs(context).edit().putBoolean(KEY_ENABLE_YT, enabled).apply()
    }

    fun isInstagramEnabled(context: Context): Boolean =
        prefs(context).getBoolean(KEY_ENABLE_IG, true)

    fun setInstagramEnabled(context: Context, enabled: Boolean) {
        prefs(context).edit().putBoolean(KEY_ENABLE_IG, enabled).apply()
    }

    fun getCloseThreshold(context: Context): Float =
        prefs(context).getFloat(KEY_CLOSE_THRESHOLD, 0.38f)

    fun setCloseThreshold(context: Context, value: Float) {
        prefs(context).edit().putFloat(KEY_CLOSE_THRESHOLD, value.coerceIn(0.20f, 0.55f)).apply()
    }

    fun getSwipeDurationMs(context: Context): Long =
        prefs(context).getLong(KEY_SWIPE_DURATION, 135L)
}
