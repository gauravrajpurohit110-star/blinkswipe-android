package com.blinkswipe.app

import java.util.concurrent.CopyOnWriteArraySet

object BlinkEventBus {

    enum class CameraState {
        STOPPED,
        SEARCHING_FACE,
        FACE_TRACKING,
        BLINK_TRIGGERED
    }

    interface Listener {
        fun onCameraStateChanged(state: CameraState) {}
        fun onBlinkTriggered() {}
        fun onEyeProbabilities(leftOpen: Float, rightOpen: Float) {}
    }

    private val listeners = CopyOnWriteArraySet<Listener>()

    @Volatile
    var isCameraRunning: Boolean = false
        private set

    fun register(listener: Listener) {
        listeners.add(listener)
    }

    fun unregister(listener: Listener) {
        listeners.remove(listener)
    }

    fun notifyCameraRunning(running: Boolean) {
        isCameraRunning = running
        if (!running) {
            notifyState(CameraState.STOPPED)
        }
    }

    fun notifyState(state: CameraState) {
        for (listener in listeners) {
            listener.onCameraStateChanged(state)
        }
    }

    fun notifyBlinkTriggered() {
        for (listener in listeners) {
            listener.onBlinkTriggered()
        }
    }

    fun notifyEyeProbabilities(leftOpen: Float, rightOpen: Float) {
        for (listener in listeners) {
            listener.onEyeProbabilities(leftOpen, rightOpen)
        }
    }
}
