package com.hubery.byd.auto.voice

import android.content.Context
import java.util.concurrent.ConcurrentHashMap

/**
 * Backward-compatible facade delegating to [RealtimeWebSocketEngineManager].
 */
object StepFunVoiceEngineManager {
    fun interface StateListener {
        fun onSnapshotChanged(snapshot: VoiceUiSnapshot)
    }

    fun interface AmplitudeListener {
        fun onAmplitude(level: Float)
    }

    private val stateAdapters = ConcurrentHashMap<StateListener, RealtimeWebSocketEngineManager.StateListener>()
    private val amplitudeAdapters = ConcurrentHashMap<AmplitudeListener, RealtimeWebSocketEngineManager.AmplitudeListener>()

    val currentSnapshot: VoiceUiSnapshot
        get() = RealtimeWebSocketEngineManager.currentSnapshot

    fun addListener(listener: StateListener) {
        val adapter = RealtimeWebSocketEngineManager.StateListener { listener.onSnapshotChanged(it) }
        val prev = stateAdapters.putIfAbsent(listener, adapter)
        if (prev == null) {
            RealtimeWebSocketEngineManager.addListener(adapter)
        }
    }

    fun removeListener(listener: StateListener) {
        stateAdapters.remove(listener)?.let {
            RealtimeWebSocketEngineManager.removeListener(it)
        }
    }

    fun addAmplitudeListener(listener: AmplitudeListener) {
        val adapter = RealtimeWebSocketEngineManager.AmplitudeListener { listener.onAmplitude(it) }
        val prev = amplitudeAdapters.putIfAbsent(listener, adapter)
        if (prev == null) {
            RealtimeWebSocketEngineManager.addAmplitudeListener(adapter)
        }
    }

    fun removeAmplitudeListener(listener: AmplitudeListener) {
        amplitudeAdapters.remove(listener)?.let {
            RealtimeWebSocketEngineManager.removeAmplitudeListener(it)
        }
    }

    fun isSessionActive(): Boolean = RealtimeWebSocketEngineManager.isSessionActive()

    fun isAecReady(): Boolean = RealtimeWebSocketEngineManager.isAecReady()

    fun startSession(context: Context) {
        RealtimeWebSocketEngineManager.startSession(context, providerOverride = VoiceProvider.STEPFUN)
    }

    fun stopSession(reason: String = "") {
        RealtimeWebSocketEngineManager.stopSession(reason)
    }

    fun toggleMuteRecorder() {
        RealtimeWebSocketEngineManager.toggleMuteRecorder()
    }

    fun interruptResponse() {
        RealtimeWebSocketEngineManager.interruptResponse()
    }
}
