package com.hubery.byd.auto.voice

import android.app.Application
import android.content.Context
import android.os.Handler
import android.os.Looper
import java.util.concurrent.CopyOnWriteArraySet
import java.util.concurrent.atomic.AtomicLong

object VoiceEngineManager {
    fun interface StateListener {
        fun onSnapshotChanged(snapshot: VoiceUiSnapshot)
    }

    fun interface AmplitudeListener {
        fun onAmplitude(level: Float)
    }

    private val listeners = CopyOnWriteArraySet<StateListener>()
    private val amplitudeListeners = CopyOnWriteArraySet<AmplitudeListener>()
    private val mainHandler = Handler(Looper.getMainLooper())
    private val snapshotGeneration = AtomicLong(0L)

    @Volatile
    var currentSnapshot: VoiceUiSnapshot = VoiceUiSnapshot()
        private set

    @Volatile
    private var activeProvider: VoiceProvider? = null

    private val doubaoStateListener = DoubaoVoiceEngineManager.StateListener {
        publishSnapshot(VoiceProvider.DOUBAO, it)
    }
    private val qwenAoqStateListener = QwenAoqVoiceEngineManager.StateListener {
        publishSnapshot(VoiceProvider.QWEN, it)
    }
    private val realtimeWsStateListener = RealtimeWebSocketEngineManager.StateListener {
        val target = activeProvider?.takeIf { p -> p.isWebSocketRealtime } ?: VoiceProvider.STEPFUN
        publishSnapshot(target, it)
    }
    private val doubaoAmplitudeListener = DoubaoVoiceEngineManager.AmplitudeListener {
        publishAmplitude(VoiceProvider.DOUBAO, it)
    }
    private val qwenAoqAmplitudeListener = QwenAoqVoiceEngineManager.AmplitudeListener {
        publishAmplitude(VoiceProvider.QWEN, it)
    }
    private val realtimeWsAmplitudeListener = RealtimeWebSocketEngineManager.AmplitudeListener {
        val target = activeProvider?.takeIf { p -> p.isWebSocketRealtime } ?: VoiceProvider.STEPFUN
        publishAmplitude(target, it)
    }

    init {
        DoubaoVoiceEngineManager.addListener(doubaoStateListener)
        QwenAoqVoiceEngineManager.addListener(qwenAoqStateListener)
        RealtimeWebSocketEngineManager.addListener(realtimeWsStateListener)
        DoubaoVoiceEngineManager.addAmplitudeListener(doubaoAmplitudeListener)
        QwenAoqVoiceEngineManager.addAmplitudeListener(qwenAoqAmplitudeListener)
        RealtimeWebSocketEngineManager.addAmplitudeListener(realtimeWsAmplitudeListener)
    }

    fun prepareEnvironment(application: Application) {
        DoubaoVoiceEngineManager.prepareEnvironment(application)
    }

    fun addListener(listener: StateListener) {
        listeners.add(listener)
        val snapshot = currentSnapshot
        mainHandler.post { listener.onSnapshotChanged(snapshot) }
    }

    fun removeListener(listener: StateListener) {
        listeners.remove(listener)
    }

    fun addAmplitudeListener(listener: AmplitudeListener) {
        amplitudeListeners.add(listener)
    }

    fun removeAmplitudeListener(listener: AmplitudeListener) {
        amplitudeListeners.remove(listener)
    }

    fun isSessionActive(): Boolean {
        return DoubaoVoiceEngineManager.isSessionActive() ||
            QwenAoqVoiceEngineManager.isSessionActive() ||
            RealtimeWebSocketEngineManager.isSessionActive()
    }

    fun isAecModelReady(
        context: Context,
        provider: VoiceProvider = VoiceAssistantConfigStore.load(context).provider
    ): Boolean {
        return when (provider) {
            VoiceProvider.DOUBAO -> DoubaoVoiceEngineManager.isAecModelReady(context)
            VoiceProvider.QWEN -> QwenAoqVoiceEngineManager.isSdkReady()
            VoiceProvider.STEPFUN, VoiceProvider.GLM, VoiceProvider.BAIDU ->
                RealtimeWebSocketEngineManager.isAecReady()
        }
    }

    fun startSession(context: Context) {
        appContext = context.applicationContext
        val config = VoiceAssistantConfigStore.load(context)
        activeProvider = config.provider
        when (config.provider) {
            VoiceProvider.DOUBAO -> {
                QwenAoqVoiceEngineManager.stopSession("")
                RealtimeWebSocketEngineManager.stopSession("")
                DoubaoVoiceEngineManager.startSession(context)
            }
            VoiceProvider.QWEN -> {
                DoubaoVoiceEngineManager.stopSession("")
                RealtimeWebSocketEngineManager.stopSession("")
                QwenAoqVoiceEngineManager.startSession(context)
            }
            VoiceProvider.STEPFUN, VoiceProvider.GLM, VoiceProvider.BAIDU -> {
                DoubaoVoiceEngineManager.stopSession("")
                QwenAoqVoiceEngineManager.stopSession("")
                RealtimeWebSocketEngineManager.startSession(context)
            }
        }
    }

    fun stopSession(reason: String = "") {
        activeProvider = null
        DoubaoVoiceEngineManager.stopSession(reason)
        QwenAoqVoiceEngineManager.stopSession(reason)
        RealtimeWebSocketEngineManager.stopSession(reason)
        val snapshot = VoiceUiSnapshot(state = VoiceSessionState.IDLE, statusDetail = reason)
        postSnapshot(null, snapshot)
    }

    fun toggleMuteRecorder() {
        val context = appContext ?: return
        val provider = activeProvider ?: VoiceAssistantConfigStore.load(context).provider
        when (provider) {
            VoiceProvider.DOUBAO -> DoubaoVoiceEngineManager.toggleMuteRecorder()
            VoiceProvider.QWEN -> QwenAoqVoiceEngineManager.toggleMuteRecorder()
            VoiceProvider.STEPFUN, VoiceProvider.GLM, VoiceProvider.BAIDU ->
                RealtimeWebSocketEngineManager.toggleMuteRecorder()
        }
    }

    fun interruptResponse() {
        val context = appContext ?: return
        val provider = activeProvider ?: VoiceAssistantConfigStore.load(context).provider
        when (provider) {
            VoiceProvider.DOUBAO -> DoubaoVoiceEngineManager.interruptResponse()
            VoiceProvider.QWEN -> QwenAoqVoiceEngineManager.interruptResponse()
            VoiceProvider.STEPFUN, VoiceProvider.GLM, VoiceProvider.BAIDU ->
                RealtimeWebSocketEngineManager.interruptResponse()
        }
    }

    private var appContext: Context? = null

    fun bindContext(context: Context) {
        appContext = context.applicationContext
    }

    private fun publishSnapshot(provider: VoiceProvider, snapshot: VoiceUiSnapshot) {
        val active = activeProvider
        if (active != null && provider != active) return
        postSnapshot(provider, snapshot)
    }

    private fun publishAmplitude(provider: VoiceProvider, level: Float) {
        val active = activeProvider
        if (active != null && provider != active) return
        val deliver = Runnable {
            val current = activeProvider
            if (current != null && provider != current) return@Runnable
            amplitudeListeners.forEach { it.onAmplitude(level) }
        }
        if (Looper.myLooper() == Looper.getMainLooper()) {
            deliver.run()
        } else {
            mainHandler.post(deliver)
        }
    }

    private fun postSnapshot(provider: VoiceProvider?, snapshot: VoiceUiSnapshot) {
        currentSnapshot = snapshot
        val generation = snapshotGeneration.incrementAndGet()
        val deliver = Runnable {
            if (generation != snapshotGeneration.get()) return@Runnable
            val active = activeProvider
            if (provider != null && active != null && provider != active) return@Runnable
            listeners.forEach { it.onSnapshotChanged(snapshot) }
        }
        if (Looper.myLooper() == Looper.getMainLooper()) {
            deliver.run()
        } else {
            mainHandler.post(deliver)
        }
    }
}
