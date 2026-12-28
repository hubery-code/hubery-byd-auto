package com.hubery.byd.auto.voice

import android.app.Application
import android.content.Context
import java.util.concurrent.CopyOnWriteArraySet

object VoiceEngineManager {
    fun interface StateListener {
        fun onSnapshotChanged(snapshot: VoiceUiSnapshot)
    }

    fun interface AmplitudeListener {
        fun onAmplitude(level: Float)
    }

    private val listeners = CopyOnWriteArraySet<StateListener>()
    private val amplitudeListeners = CopyOnWriteArraySet<AmplitudeListener>()

    @Volatile
    var currentSnapshot: VoiceUiSnapshot = VoiceUiSnapshot()
        private set

    @Volatile
    private var activeProvider: VoiceProvider? = null

    private val doubaoStateListener = DoubaoVoiceEngineManager.StateListener {
        publishSnapshot(VoiceProvider.DOUBAO, it)
    }
    private val stepFunStateListener = StepFunVoiceEngineManager.StateListener {
        publishSnapshot(VoiceProvider.STEPFUN, it)
    }
    private val doubaoAmplitudeListener = DoubaoVoiceEngineManager.AmplitudeListener {
        publishAmplitude(VoiceProvider.DOUBAO, it)
    }
    private val stepFunAmplitudeListener = StepFunVoiceEngineManager.AmplitudeListener {
        publishAmplitude(VoiceProvider.STEPFUN, it)
    }

    init {
        DoubaoVoiceEngineManager.addListener(doubaoStateListener)
        StepFunVoiceEngineManager.addListener(stepFunStateListener)
        DoubaoVoiceEngineManager.addAmplitudeListener(doubaoAmplitudeListener)
        StepFunVoiceEngineManager.addAmplitudeListener(stepFunAmplitudeListener)
    }

    fun prepareEnvironment(application: Application) {
        DoubaoVoiceEngineManager.prepareEnvironment(application)
    }

    fun addListener(listener: StateListener) {
        listeners.add(listener)
        listener.onSnapshotChanged(currentSnapshot)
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
        return DoubaoVoiceEngineManager.isSessionActive() || StepFunVoiceEngineManager.isSessionActive()
    }

    fun isAecModelReady(context: Context): Boolean {
        val provider = VoiceAssistantConfigStore.load(context).provider
        return if (provider == VoiceProvider.STEPFUN) {
            StepFunVoiceEngineManager.isAecReady()
        } else {
            DoubaoVoiceEngineManager.isAecModelReady(context)
        }
    }

    fun startSession(context: Context) {
        appContext = context.applicationContext
        val config = VoiceAssistantConfigStore.load(context)
        activeProvider = config.provider
        when (config.provider) {
            VoiceProvider.DOUBAO -> {
                StepFunVoiceEngineManager.stopSession("")
                DoubaoVoiceEngineManager.startSession(context)
            }
            VoiceProvider.STEPFUN -> {
                DoubaoVoiceEngineManager.stopSession("")
                StepFunVoiceEngineManager.startSession(context)
            }
        }
    }

    fun stopSession(reason: String = "") {
        activeProvider = null
        DoubaoVoiceEngineManager.stopSession(reason)
        StepFunVoiceEngineManager.stopSession(reason)
        val snapshot = VoiceUiSnapshot(state = VoiceSessionState.IDLE, statusDetail = reason)
        currentSnapshot = snapshot
        listeners.forEach { it.onSnapshotChanged(snapshot) }
    }

    fun toggleMuteRecorder() {
        val context = appContext ?: return
        val provider = activeProvider ?: VoiceAssistantConfigStore.load(context).provider
        when (provider) {
            VoiceProvider.DOUBAO -> DoubaoVoiceEngineManager.toggleMuteRecorder()
            VoiceProvider.STEPFUN -> StepFunVoiceEngineManager.toggleMuteRecorder()
        }
    }

    fun interruptResponse() {
        val context = appContext ?: return
        val provider = activeProvider ?: VoiceAssistantConfigStore.load(context).provider
        when (provider) {
            VoiceProvider.DOUBAO -> DoubaoVoiceEngineManager.interruptResponse()
            VoiceProvider.STEPFUN -> StepFunVoiceEngineManager.interruptResponse()
        }
    }

    private var appContext: Context? = null

    fun bindContext(context: Context) {
        appContext = context.applicationContext
    }

    private fun publishSnapshot(provider: VoiceProvider, snapshot: VoiceUiSnapshot) {
        val active = activeProvider
        if (active != null && provider != active) return
        currentSnapshot = snapshot
        listeners.forEach { it.onSnapshotChanged(snapshot) }
    }

    private fun publishAmplitude(provider: VoiceProvider, level: Float) {
        val active = activeProvider
        if (active != null && provider != active) return
        amplitudeListeners.forEach { it.onAmplitude(level) }
    }
}
