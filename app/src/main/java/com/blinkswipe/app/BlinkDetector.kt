package com.blinkswipe.app

import kotlin.math.abs

/**
 * Adaptive, instant-trigger blink & wink detector.
 *
 * Key improvements over fixed-threshold detectors:
 * 1. Tracks an EMA baseline of open-eye probability so dim lighting / looking down still works.
 * 2. Triggers IMMEDIATELY on the confirming close/hold frame instead of waiting for eye re-open.
 * 3. Allows natural downward head tilt (headEulerX down to -42 deg) when holding a phone.
 */
class BlinkDetector(
    private var mode: TriggerMode = TriggerMode.DOUBLE_BLINK,
    private var closeThreshold: Float = 0.38f
) {
    private var lastTriggerTimeMs = 0L
    private val cooldownMs = 1000L

    // Adaptive open-eye baseline
    private var openBaseline = 0.85f

    // Blink state
    private var eyesClosedStartMs = 0L
    private var areEyesClosed = false
    private var firstBlinkEndMs = 0L
    private var waitingForSecondOpen = false

    // Wink state
    private var winkStartMs = 0L
    private var isWinking = false

    fun updateConfig(mode: TriggerMode, closeThreshold: Float) {
        if (this.mode != mode) {
            reset()
        }
        this.mode = mode
        this.closeThreshold = closeThreshold
    }

    fun reset() {
        eyesClosedStartMs = 0L
        areEyesClosed = false
        firstBlinkEndMs = 0L
        waitingForSecondOpen = false
        winkStartMs = 0L
        isWinking = false
    }

    fun process(
        leftOpen: Float?,
        rightOpen: Float?,
        headEulerY: Float,
        headEulerX: Float,
        nowMs: Long = System.currentTimeMillis()
    ): Boolean {
        if (leftOpen == null || rightOpen == null) return false

        // Allow natural downward tilt (-42..+30 deg) and moderate yaw (-35..+35 deg)
        if (abs(headEulerY) > 35f || headEulerX < -42f || headEulerX > 30f) {
            return false
        }

        val avgOpen = (leftOpen + rightOpen) * 0.5f

        // Update open-eye baseline slowly when eyes are clearly open
        if (leftOpen > 0.58f && rightOpen > 0.58f) {
            openBaseline = openBaseline * 0.92f + avgOpen * 0.08f
        }

        if (nowMs - lastTriggerTimeMs < cooldownMs) {
            return false
        }

        val effectiveClose = maxOf(closeThreshold, openBaseline * 0.50f).coerceIn(0.25f, 0.52f)
        val effectiveOpen = (effectiveClose + 0.15f).coerceAtMost(0.75f)

        val triggered = when (mode) {
            TriggerMode.DOUBLE_BLINK -> processDoubleBlink(avgOpen, effectiveClose, effectiveOpen, nowMs)
            TriggerMode.SLOW_BLINK -> processSlowBlink(avgOpen, effectiveClose, effectiveOpen, nowMs)
            TriggerMode.SINGLE_BLINK -> processSingleBlink(avgOpen, effectiveClose, effectiveOpen, nowMs)
            TriggerMode.RIGHT_WINK -> processWink(rightOpen, leftOpen, effectiveClose, effectiveOpen, nowMs)
            TriggerMode.LEFT_WINK -> processWink(leftOpen, rightOpen, effectiveClose, effectiveOpen, nowMs)
        }

        if (triggered) {
            lastTriggerTimeMs = nowMs
            reset()
        }
        return triggered
    }

    private fun processDoubleBlink(
        avgOpen: Float,
        closeThresh: Float,
        openThresh: Float,
        nowMs: Long
    ): Boolean {
        val isClosed = avgOpen < closeThresh
        val isOpen = avgOpen > openThresh

        if (!areEyesClosed && isClosed) {
            areEyesClosed = true
            eyesClosedStartMs = nowMs

            // Instant trigger on the 2nd blink close!
            if (firstBlinkEndMs > 0L && (nowMs - firstBlinkEndMs) in 50L..900L) {
                return true
            }
        } else if (areEyesClosed && isOpen) {
            val closedDuration = nowMs - eyesClosedStartMs
            areEyesClosed = false

            // First blink completed (40ms..500ms)
            if (closedDuration in 40L..500L) {
                firstBlinkEndMs = nowMs
            } else {
                firstBlinkEndMs = 0L
            }
        }

        if (firstBlinkEndMs > 0L && !areEyesClosed && (nowMs - firstBlinkEndMs) > 900L) {
            firstBlinkEndMs = 0L
        }
        return false
    }

    private fun processSlowBlink(
        avgOpen: Float,
        closeThresh: Float,
        openThresh: Float,
        nowMs: Long
    ): Boolean {
        val isClosed = avgOpen < closeThresh
        val isOpen = avgOpen > openThresh

        if (!areEyesClosed && isClosed) {
            areEyesClosed = true
            eyesClosedStartMs = nowMs
        } else if (areEyesClosed && isClosed) {
            // Instant trigger as soon as hold duration (300ms) is reached!
            if (nowMs - eyesClosedStartMs >= 300L) {
                return true
            }
        } else if (areEyesClosed && isOpen) {
            areEyesClosed = false
        }
        return false
    }

    private fun processSingleBlink(
        avgOpen: Float,
        closeThresh: Float,
        openThresh: Float,
        nowMs: Long
    ): Boolean {
        val isClosed = avgOpen < closeThresh
        val isOpen = avgOpen > openThresh

        if (!areEyesClosed && isClosed) {
            areEyesClosed = true
            eyesClosedStartMs = nowMs
            // Trigger immediately on confirmed close
            return true
        } else if (areEyesClosed && isOpen) {
            areEyesClosed = false
        }
        return false
    }

    private fun processWink(
        targetEye: Float,
        otherEye: Float,
        closeThresh: Float,
        openThresh: Float,
        nowMs: Long
    ): Boolean {
        val winkingNow = targetEye < closeThresh && otherEye > openThresh
        val bothOpen = targetEye > openThresh && otherEye > openThresh

        if (!isWinking && winkingNow) {
            isWinking = true
            winkStartMs = nowMs
        } else if (isWinking && winkingNow) {
            // Instant trigger as soon as wink is held >= 100ms
            if (nowMs - winkStartMs >= 100L) {
                return true
            }
        } else if (isWinking && (bothOpen || (targetEye < closeThresh && otherEye < closeThresh))) {
            isWinking = false
        }
        return false
    }
}
