package com.blinkswipe.app

import kotlin.math.abs

/**
 * Hysteresis-based blink & wink state machine designed to eliminate false triggers
 * from normal involuntary blinks (~100-150ms) or head turns.
 */
class BlinkDetector(
    private var mode: TriggerMode = TriggerMode.DOUBLE_BLINK,
    private var closeThreshold: Float = 0.28f
) {
    private val openThreshold: Float
        get() = (closeThreshold + 0.30f).coerceAtMost(0.75f)

    private var lastTriggerTimeMs = 0L
    private val cooldownMs = 1200L

    // Double-blink / slow-blink state
    private var eyesClosedStartMs = 0L
    private var areEyesClosed = false
    private var firstBlinkEndMs = 0L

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
        winkStartMs = 0L
        isWinking = false
    }

    /**
     * Returns true when an intentional blink/wink gesture is completed.
     */
    fun process(
        leftOpen: Float?,
        rightOpen: Float?,
        headEulerY: Float,
        headEulerX: Float,
        nowMs: Long = System.currentTimeMillis()
    ): Boolean {
        if (leftOpen == null || rightOpen == null) return false

        // Ignore when user looks away (reduces false positives when turning head)
        if (abs(headEulerY) > 28f || abs(headEulerX) > 25f) {
            reset()
            return false
        }

        if (nowMs - lastTriggerTimeMs < cooldownMs) {
            return false
        }

        val triggered = when (mode) {
            TriggerMode.DOUBLE_BLINK -> processDoubleBlink(leftOpen, rightOpen, nowMs)
            TriggerMode.SLOW_BLINK -> processSlowBlink(leftOpen, rightOpen, nowMs)
            TriggerMode.RIGHT_WINK -> processWink(
                targetEye = rightOpen,
                otherEye = leftOpen,
                nowMs = nowMs
            )
            TriggerMode.LEFT_WINK -> processWink(
                targetEye = leftOpen,
                otherEye = rightOpen,
                nowMs = nowMs
            )
        }

        if (triggered) {
            lastTriggerTimeMs = nowMs
            reset()
        }
        return triggered
    }

    private fun processDoubleBlink(leftOpen: Float, rightOpen: Float, nowMs: Long): Boolean {
        val bothClosed = leftOpen < closeThreshold && rightOpen < closeThreshold
        val bothOpen = leftOpen > openThreshold && rightOpen > openThreshold

        if (!areEyesClosed && bothClosed) {
            areEyesClosed = true
            eyesClosedStartMs = nowMs
        } else if (areEyesClosed && bothOpen) {
            val closedDuration = nowMs - eyesClosedStartMs
            areEyesClosed = false

            // Valid intentional blink: 60ms..480ms
            if (closedDuration in 60L..480L) {
                if (firstBlinkEndMs > 0L && (nowMs - firstBlinkEndMs) in 80L..950L) {
                    return true
                }
                firstBlinkEndMs = nowMs
            } else {
                firstBlinkEndMs = 0L
            }
        }

        // Expire first blink if user didn't blink a second time within window
        if (firstBlinkEndMs > 0L && !areEyesClosed && (nowMs - firstBlinkEndMs) > 950L) {
            firstBlinkEndMs = 0L
        }
        return false
    }

    private fun processSlowBlink(leftOpen: Float, rightOpen: Float, nowMs: Long): Boolean {
        val bothClosed = leftOpen < closeThreshold && rightOpen < closeThreshold
        val bothOpen = leftOpen > openThreshold && rightOpen > openThreshold

        if (!areEyesClosed && bothClosed) {
            areEyesClosed = true
            eyesClosedStartMs = nowMs
        } else if (areEyesClosed && bothOpen) {
            val closedDuration = nowMs - eyesClosedStartMs
            areEyesClosed = false
            // Deliberate slow blink: 360ms..1200ms (normal involuntary blink is ~120ms)
            return closedDuration in 360L..1200L
        }
        return false
    }

    private fun processWink(targetEye: Float, otherEye: Float, nowMs: Long): Boolean {
        val winkingNow = targetEye < closeThreshold && otherEye > openThreshold
        val bothOpen = targetEye > openThreshold && otherEye > openThreshold

        if (!isWinking && winkingNow) {
            isWinking = true
            winkStartMs = nowMs
        } else if (isWinking && bothOpen) {
            val winkDuration = nowMs - winkStartMs
            isWinking = false
            return winkDuration in 140L..900L
        } else if (isWinking && targetEye < closeThreshold && otherEye < closeThreshold) {
            // Both eyes closed -> normal blink, cancel wink
            isWinking = false
        }
        return false
    }
}
