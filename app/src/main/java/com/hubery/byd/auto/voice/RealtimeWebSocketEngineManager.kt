package com.hubery.byd.auto.voice

import android.Manifest
import android.annotation.SuppressLint
import android.content.Context
import android.content.pm.PackageManager
import android.media.AudioAttributes
import android.media.AudioFocusRequest
import android.media.AudioManager
import android.os.Handler
import android.os.HandlerThread
import android.os.Looper
import android.os.SystemClock
import androidx.core.content.ContextCompat
import com.hubery.byd.auto.manager.CarAppLauncher
import com.hubery.byd.auto.util.FileLogger
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.Response
import okhttp3.WebSocket
import okhttp3.WebSocketListener
import org.json.JSONObject
import java.util.UUID
import java.util.concurrent.CopyOnWriteArraySet
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicInteger
import java.util.concurrent.atomic.AtomicLong

@SuppressLint("StaticFieldLeak")
object RealtimeWebSocketEngineManager {
    private const val TAG = "RealtimeWsEngine"
    private const val END_SESSION_AUDIO_DELAY_MS = 350L
    private const val END_SESSION_FALLBACK_MS = 6_000L
    private const val POST_REPLY_AUDIO_DELAY_MS = 250L
    private const val SESSION_UPDATE_FALLBACK_MS = 1_500L
    private const val MAX_WS_QUEUE_BYTES = 1_048_576L
    private const val AMPLITUDE_DISPATCH_INTERVAL_MS = 33L
    private const val SPEECH_WATCHDOG_CHECK_INTERVAL_MS = 500L
    private const val SPEECH_WATCHDOG_MIN_DURATION_MS = 2_500L
    private const val SPEECH_WATCHDOG_SILENCE_MS = 1_800L
    private const val SPEECH_WATCHDOG_MAX_DURATION_MS = 15_000L
    private const val MIN_SPEECH_RMS_FLOOR = 0.025f
    private const val SPEECH_ABOVE_NOISE_FACTOR = 2.2f
    private const val LOCAL_FALLBACK_DELAY_MS = 250L

    fun interface StateListener {
        fun onSnapshotChanged(snapshot: VoiceUiSnapshot)
    }

    fun interface AmplitudeListener {
        fun onAmplitude(level: Float)
    }

    private val mainHandler = Handler(Looper.getMainLooper())
    private val workerThread = HandlerThread("RealtimeWsWorker").apply { start() }
    private val workerHandler = Handler(workerThread.looper)
    private val toolExecutor = Executors.newSingleThreadExecutor { runnable ->
        Thread(runnable, "RealtimeWsTool").apply { isDaemon = true }
    }
    private val httpClient = OkHttpClient.Builder()
        .pingInterval(30, TimeUnit.SECONDS)
        .build()

    private val listeners = CopyOnWriteArraySet<StateListener>()
    private val amplitudeListeners = CopyOnWriteArraySet<AmplitudeListener>()
    private val sessionToken = AtomicInteger(0)
    private val lastAmplitudeDispatchAt = AtomicLong(0L)

    @Volatile
    var currentSnapshot: VoiceUiSnapshot = VoiceUiSnapshot()
        private set

    private var appContext: Context? = null
    private var activeConfig: VoiceAssistantConfig? = null
    private var activeLabel: String = "StepFun"

    @Volatile
    private var webSocket: WebSocket? = null
    private var audioIo: PcmAudioIo? = null
    private var audioIoStarted = false
    private var intentionalClose = false
    private var sessionUpdateSent = false
    private var pendingSessionUpdateRunnable: Runnable? = null
    private var userSpeaking = false
    private var responseActive = false
    private var audioActive = false
    private var responseProducedAudio = false
    private var awaitingPostToolResponse = false
    private var postToolAllOk = true
    private val postToolExecutedNames = mutableListOf<String>()
    private val pendingCalls = linkedMapOf<String, VoiceToolCallRequest>()
    private val executedCalls = mutableSetOf<String>()
    private val responseToolCalls = mutableListOf<VoiceToolCallRequest>()
    private var lastCompletedResponseToolCalls: List<VoiceToolCallRequest> = emptyList()
    private var lastUserTranscript = ""
    private var localFallbackPending = false
    private var pendingLocalFallbackToken = 0
    private val localIntentFallbackRunnable = Runnable {
        val token = pendingLocalFallbackToken
        if (isTokenActive(token) && !responseActive) {
            maybeRunLocalFallback(token)
        }
    }
    private var pendingCloseAfterReply = false
    private val pendingPostCloseActions = mutableListOf<() -> Unit>()
    private var pendingReleaseAudioFocusAfterReply = false
    private val pendingPostReplyActions = mutableListOf<() -> Unit>()
    private var pendingPostReplyRunnable: Runnable? = null
    private var postReplyScheduled = false
    private var assistantDraftBuffer = StringBuilder()
    private var lastLoggedAssistantResponseId = ""
    private var lastLoggedAssistantText = ""
    private var audioManager: AudioManager? = null
    private var audioFocusRequest: AudioFocusRequest? = null

    @Volatile
    private var speechStartedAtMs = 0L

    @Volatile
    private var lastUplinkSpeechAtMs = 0L

    @Volatile
    private var uplinkNoiseFloorRms = 0.01f

    private val speechWatchdogRunnable = object : Runnable {
        override fun run() {
            val token = sessionToken.get()
            if (!isTokenActive(token) || !userSpeaking) return
            val started = speechStartedAtMs
            if (started <= 0L) return
            val now = SystemClock.elapsedRealtime()
            val elapsed = now - started
            val silentMs = now - lastUplinkSpeechAtMs
            if ((elapsed >= SPEECH_WATCHDOG_MIN_DURATION_MS && silentMs >= SPEECH_WATCHDOG_SILENCE_MS) ||
                elapsed >= SPEECH_WATCHDOG_MAX_DURATION_MS
            ) {
                FileLogger.w(
                    TAG,
                    "$activeLabel speech.stopped watchdog fired elapsed=${elapsed}ms silent=${silentMs}ms, clearing local speaking state"
                )
                userSpeaking = false
                speechStartedAtMs = 0L
                resetIdleTimer()
            } else {
                workerHandler.postDelayed(this, SPEECH_WATCHDOG_CHECK_INTERVAL_MS)
            }
        }
    }

    private val idleTimeoutRunnable = Runnable {
        val token = sessionToken.get()
        if (isTokenActive(token) && currentSnapshot.state != VoiceSessionState.IDLE) {
            FileLogger.i(TAG, "Idle timeout reached provider=${activeConfig?.provider?.id}, stopping voice session")
            stopSession("长时间无对话，已自动挂断")
        }
    }

    private val fallbackCloseRunnable = Runnable {
        val token = sessionToken.get()
        if (isTokenActive(token) && pendingCloseAfterReply) {
            stopSession("对话已结束")
        }
    }

    private val fallbackPostReplyRunnable = Runnable {
        val token = sessionToken.get()
        if (isTokenActive(token) && !pendingCloseAfterReply) {
            flushPendingPostReplyOnWorker(token)
        }
    }

    fun addListener(listener: StateListener) {
        listeners.add(listener)
        mainHandler.post { listener.onSnapshotChanged(currentSnapshot) }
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
        return currentSnapshot.state == VoiceSessionState.CONNECTING ||
            currentSnapshot.state == VoiceSessionState.LISTENING ||
            currentSnapshot.state == VoiceSessionState.SPEAKING ||
            currentSnapshot.state == VoiceSessionState.TOOL_EXECUTING
    }

    fun isAecReady(): Boolean = PcmAudioIo.isAecReady()

    fun startSession(context: Context, providerOverride: VoiceProvider? = null) {
        val ctx = context.applicationContext
        appContext = ctx
        val loaded = VoiceAssistantConfigStore.load(ctx)
        val config = if (providerOverride != null) loaded.copy(provider = providerOverride) else loaded
        val label = RealtimeWebSocketProtocol.providerShortName(config.provider)
        val apiKey = config.effectiveApiKeyForProvider(config.provider)
        if (apiKey.isEmpty()) {
            publishSnapshot(
                VoiceUiSnapshot(
                    state = VoiceSessionState.ERROR,
                    statusDetail = "尚未配置 $label API Key"
                )
            )
            return
        }
        if (ContextCompat.checkSelfPermission(ctx, Manifest.permission.RECORD_AUDIO) !=
            PackageManager.PERMISSION_GRANTED
        ) {
            publishSnapshot(VoiceUiSnapshot(state = VoiceSessionState.ERROR, statusDetail = "缺少麦克风录音权限"))
            return
        }
        val token = sessionToken.incrementAndGet()
        workerHandler.post { startSessionOnWorker(ctx, config, apiKey, label, token) }
    }

    fun stopSession(reason: String = "") {
        val token = sessionToken.incrementAndGet()
        workerHandler.post { stopSessionOnWorker(token, reason) }
    }

    fun toggleMuteRecorder() {
        workerHandler.post {
            val nextMuted = !currentSnapshot.isMuted
            audioIo?.setMuted(nextMuted)
            updateSnapshot { it.copy(isMuted = nextMuted) }
            resetIdleTimer()
        }
    }

    fun interruptResponse() {
        workerHandler.post {
            audioIo?.clearPlayback()
            if (responseActive) {
                webSocket?.send(
                    RealtimeWebSocketProtocol.buildResponseCancelPayload(
                        provider = activeConfig?.provider ?: VoiceProvider.STEPFUN
                    )
                )
            }
            audioActive = false
            responseActive = false
            updateSnapshot { it.copy(state = VoiceSessionState.LISTENING, statusDetail = "已打断播报") }
            resetIdleTimer()
        }
    }

    private fun startSessionOnWorker(
        ctx: Context,
        config: VoiceAssistantConfig,
        apiKey: String,
        label: String,
        token: Int
    ) {
        if (token != sessionToken.get()) return
        cleanupInternal()
        activeConfig = config
        activeLabel = label
        intentionalClose = false
        sessionUpdateSent = false
        userSpeaking = false
        responseActive = false
        audioActive = false
        responseProducedAudio = false
        lastLoggedAssistantResponseId = ""
        lastLoggedAssistantText = ""
        awaitingPostToolResponse = false
        postToolAllOk = true
        postToolExecutedNames.clear()
        pendingCalls.clear()
        executedCalls.clear()
        responseToolCalls.clear()
        lastCompletedResponseToolCalls = emptyList()
        lastUserTranscript = ""
        localFallbackPending = false
        workerHandler.removeCallbacks(localIntentFallbackRunnable)
        pendingLocalFallbackToken = 0
        pendingCloseAfterReply = false
        pendingPostCloseActions.clear()
        clearPendingPostReplyState()
        assistantDraftBuffer.setLength(0)
        requestAudioFocus(ctx)
        publishSnapshot(
            VoiceUiSnapshot(
                state = VoiceSessionState.CONNECTING,
                statusDetail = "正在连接 $label…",
                sessionId = UUID.randomUUID().toString()
            )
        )
        val spec = runCatching {
            RealtimeWebSocketProtocol.buildConnectionSpec(config, apiKey)
        }.getOrElse { error ->
            handleEngineErrorOnWorker(token, "$label 连接地址无效：${error.message}")
            return
        }
        val requestBuilder = Request.Builder().url(spec.url)
        if (!spec.authHeader.isNullOrBlank()) {
            requestBuilder.addHeader("Authorization", spec.authHeader)
        }
        webSocket = httpClient.newWebSocket(requestBuilder.build(), createListener(token, label))
        resetIdleTimer()
        FileLogger.i(
            TAG,
            "Realtime WS connecting provider=${config.provider.id} " +
                "rates=${spec.audioConfig.captureSampleRate}/${spec.audioConfig.playbackSampleRate} " +
                "authMode=${if (spec.authHeader != null) "bearer" else "query_token"}"
        )
    }

    private fun createListener(token: Int, label: String): WebSocketListener {
        return object : WebSocketListener() {
            override fun onOpen(webSocket: WebSocket, response: Response) {
                if (token != sessionToken.get()) return
                workerHandler.post {
                    pendingSessionUpdateRunnable?.let { workerHandler.removeCallbacks(it) }
                    val fallback = Runnable {
                        pendingSessionUpdateRunnable = null
                        sendSessionUpdateIfNeeded(token)
                    }
                    pendingSessionUpdateRunnable = fallback
                    workerHandler.postDelayed(fallback, SESSION_UPDATE_FALLBACK_MS)
                }
            }

            override fun onMessage(webSocket: WebSocket, text: String) {
                if (token != sessionToken.get()) return
                val type = runCatching { JSONObject(text).optString("type") }.getOrDefault("unknown")
                FileLogger.d(TAG, "$label downlink type=$type")
                if (type == RealtimeWebSocketProtocol.TYPE_ERROR) {
                    FileLogger.e(TAG, "$label error payload=$text")
                }
                if (type == RealtimeWebSocketProtocol.TYPE_RESPONSE_DONE) {
                    val status = runCatching {
                        JSONObject(text).optJSONObject("response")?.optString("status").orEmpty()
                    }.getOrDefault("")
                    if (status == "incomplete" || status == "cancelled") {
                        FileLogger.i(TAG, "$label response.done status=$status")
                    } else if (status.isNotBlank() && status != "completed") {
                        FileLogger.e(TAG, "$label response.done status=$status payload=$text")
                    }
                }
                workerHandler.post { handleTextOnWorker(token, text) }
            }

            override fun onFailure(webSocket: WebSocket, t: Throwable, response: Response?) {
                if (token != sessionToken.get() || intentionalClose) return
                workerHandler.post {
                    FileLogger.e(TAG, "$label WebSocket failure code=${response?.code} message=${t.message}")
                    val detail = "$label：${VoiceErrorFormatter.format(response?.code?.toString(), t.message)}"
                    handleEngineErrorOnWorker(token, detail)
                }
            }

            override fun onClosed(webSocket: WebSocket, code: Int, reason: String) {
                if (token != sessionToken.get() || intentionalClose) return
                workerHandler.post {
                    FileLogger.e(TAG, "$label WebSocket closed code=$code reason=$reason")
                    handleEngineErrorOnWorker(token, "$label：${VoiceErrorFormatter.format(code.toString(), reason)}")
                }
            }
        }
    }

    private fun handleTextOnWorker(token: Int, text: String) {
        if (token != sessionToken.get()) return
        val label = activeLabel
        val json = runCatching { JSONObject(text) }.getOrElse {
            handleEngineErrorOnWorker(token, "$label 返回了无效 JSON")
            return
        }
        if (RealtimeWebSocketProtocol.isAudioDeltaEvent(json)) {
            val audio = RealtimeWebSocketProtocol.extractAudioDeltaBytes(json)
            if (audio != null && audio.isNotEmpty()) {
                responseProducedAudio = true
                if (!audioActive) {
                    audioActive = true
                    updateSnapshot { it.copy(state = VoiceSessionState.SPEAKING) }
                }
                audioIo?.setPlaybackGated(true)
                audioIo?.appendPlayback(audio)
            }
            resetIdleTimer()
            return
        }
        when (val event = RealtimeWebSocketProtocol.parseDownlinkEvent(text)) {
            is StepFunDownlinkEvent.SessionCreated -> {
                FileLogger.i(TAG, "$label session.created id=${event.sessionId}")
                updateSnapshot { it.copy(sessionId = event.sessionId.ifBlank { it.sessionId }) }
                sendSessionUpdateIfNeeded(token)
            }
            is StepFunDownlinkEvent.SessionUpdated -> {
                val updatedSession = json.optJSONObject("session")
                val toolsCount = updatedSession?.optJSONArray("tools")?.length() ?: -1
                val vadType = updatedSession?.optJSONObject("turn_detection")?.optString("type").orEmpty()
                FileLogger.i(TAG, "$label session.updated id=${event.sessionId} tools=$toolsCount vad=$vadType")
                if (!audioIoStarted) startAudioIfNeeded(token)
                updateSnapshot {
                    it.copy(
                        state = VoiceSessionState.LISTENING,
                        statusDetail = "",
                        sessionId = event.sessionId.ifBlank { it.sessionId }
                    )
                }
                maybeSendGreeting()
                resetIdleTimer()
            }
            StepFunDownlinkEvent.SpeechStarted -> {
                logAecMetricsIfAvailable("barge_in")
                FileLogger.i(TAG, "$label speech.started")
                val provider = activeConfig?.provider ?: VoiceProvider.STEPFUN
                if (responseActive && RealtimeWebSocketProtocol.shouldSendCancelOnSpeechStarted(provider)) {
                    FileLogger.i(TAG, "$label sending response.cancel on barge-in")
                    webSocket?.send(
                        RealtimeWebSocketProtocol.buildResponseCancelPayload(
                            provider = provider
                        )
                    )
                }
                userSpeaking = true
                val nowMs = SystemClock.elapsedRealtime()
                speechStartedAtMs = nowMs
                lastUplinkSpeechAtMs = nowMs
                workerHandler.removeCallbacks(speechWatchdogRunnable)
                workerHandler.postDelayed(speechWatchdogRunnable, SPEECH_WATCHDOG_CHECK_INTERVAL_MS)
                audioIo?.clearPlayback()
                audioActive = false
                responseProducedAudio = false
                responseActive = false
                lastLoggedAssistantResponseId = ""
                lastLoggedAssistantText = ""
                awaitingPostToolResponse = false
                postToolAllOk = true
                postToolExecutedNames.clear()
                localFallbackPending = false
                updateSnapshot { it.copy(state = VoiceSessionState.LISTENING) }
                resetIdleTimer()
            }
            StepFunDownlinkEvent.SpeechStopped -> {
                FileLogger.i(TAG, "$label speech.stopped")
                userSpeaking = false
                cancelSpeechWatchdog()
                resetIdleTimer()
            }
            StepFunDownlinkEvent.SpeechCleared -> {
                FileLogger.i(TAG, "$label speech.cleared")
                userSpeaking = false
                cancelSpeechWatchdog()
                resetIdleTimer()
            }
            is StepFunDownlinkEvent.AsrCompleted -> {
                FileLogger.i(
                    TAG,
                    "$label ASR completed chars=${event.transcript.length} text=${logSafe(event.transcript)}"
                )
                cancelSpeechWatchdog()
                if (event.transcript.isNotBlank()) {
                    lastUserTranscript = event.transcript
                    localFallbackPending = true
                    updateSnapshot { it.copy(userText = event.transcript) }
                }
                resetIdleTimer()
            }
            is StepFunDownlinkEvent.AssistantTextDelta -> {
                assistantDraftBuffer.append(event.delta)
                updateSnapshot {
                    it.copy(
                        state = VoiceSessionState.SPEAKING,
                        assistantText = assistantDraftBuffer.toString()
                    )
                }
                resetIdleTimer()
            }
            is StepFunDownlinkEvent.AssistantTextDone -> {
                val finalText = event.text.ifBlank { assistantDraftBuffer.toString() }
                assistantDraftBuffer.setLength(0)
                if (finalText.isNotBlank() &&
                    !(finalText == lastLoggedAssistantText && event.responseId == lastLoggedAssistantResponseId)
                ) {
                    lastLoggedAssistantResponseId = event.responseId
                    lastLoggedAssistantText = finalText
                    FileLogger.i(TAG, "$label assistant reply text=${logSafe(finalText)}")
                    updateSnapshot { it.copy(assistantText = finalText) }
                }
                resetIdleTimer()
            }
            is StepFunDownlinkEvent.AssistantAudioDone -> {
                if (audioActive) {
                    audioIo?.markPlaybackDone { workerHandler.post { onPlaybackDrained(token) } }
                } else {
                    onPlaybackDrained(token)
                }
            }
            is StepFunDownlinkEvent.ResponseStarted -> {
                cancelSpeechWatchdog()
                responseProducedAudio = false
                responseActive = true
                lastLoggedAssistantResponseId = ""
                lastLoggedAssistantText = ""
                responseToolCalls.clear()
                resetIdleTimer()
            }
            is StepFunDownlinkEvent.FunctionCallsRequested -> handleFunctionCalls(token, event.items)
            is StepFunDownlinkEvent.ResponseDone -> {
                FileLogger.i(TAG, "$label response.done status=${event.status} calls=${event.calls.size}")
                cancelSpeechWatchdog()
                responseActive = false
                if (event.status == "failed" && event.calls.isEmpty()) {
                    FileLogger.e(
                        TAG,
                        "$label response failed code=${event.errorCode} msg=${event.errorMessage}"
                    )
                    if (!RealtimeWebSocketProtocol.isRecoverableError(event.errorCode, event.errorMessage)) {
                        handleEngineErrorOnWorker(
                            token,
                            "$label：${VoiceErrorFormatter.format(event.errorCode, event.errorMessage)}"
                        )
                        return
                    }
                    audioActive = false
                    updateSnapshot { it.copy(state = VoiceSessionState.LISTENING, statusDetail = "") }
                    resetIdleTimer()
                    return
                }
                if (event.calls.isNotEmpty()) handleFunctionCalls(token, event.calls)
                if (event.status == "completed") {
                    lastCompletedResponseToolCalls = responseToolCalls.toList()
                    scheduleLocalFallback(token)
                } else {
                    localFallbackPending = false
                }
                responseToolCalls.clear()
                onResponseFinished(token)
            }
            is StepFunDownlinkEvent.ErrorEvent -> {
                if (RealtimeWebSocketProtocol.isRecoverableError(event.code, event.message)) {
                    FileLogger.w(
                        TAG,
                        "$label recoverable error code=${event.code} msg=${event.message}"
                    )
                    val lower = "${event.code} ${event.message}".lowercase()
                    if (lower.contains("already has an active response")) {
                        responseActive = true
                    } else if (lower.contains("cancel_not_active") ||
                        lower.contains("no active response") ||
                        lower.contains("no ongoing response") ||
                        lower.contains("response_not_active") ||
                        lower.contains("cancellation failed") ||
                        lower.contains("context canceled") ||
                        lower.contains("context cancelled")
                    ) {
                        responseActive = false
                    }
                    if (!audioActive && pendingCalls.isEmpty()) {
                        updateSnapshot { it.copy(state = VoiceSessionState.LISTENING, statusDetail = "") }
                    }
                    resetIdleTimer()
                } else {
                    FileLogger.e(TAG, "$label fatal error code=${event.code} msg=${event.message}")
                    handleEngineErrorOnWorker(
                        token,
                        "$label：${VoiceErrorFormatter.format(event.code, event.message)}"
                    )
                }
            }
            is StepFunDownlinkEvent.Unknown -> {
                if (event.type.isNotBlank() && !event.type.endsWith(".delta")) {
                    FileLogger.i(TAG, "$label downlink event type=${event.type}")
                }
            }
        }
    }

    private fun startAudioIfNeeded(token: Int) {
        if (audioIoStarted || token != sessionToken.get()) return
        val provider = activeConfig?.provider ?: VoiceProvider.STEPFUN
        val audioConfig = RealtimeWebSocketProtocol.audioConfigFor(provider)
        val io = PcmAudioIo(
            config = audioConfig,
            onFrame = { frame ->
                if (!isTokenActive(token)) return@PcmAudioIo
                val rms = PcmAudioIo.computeRmsAmplitude(frame)
                if (userSpeaking) {
                    val speechThreshold = maxOf(MIN_SPEECH_RMS_FLOOR, uplinkNoiseFloorRms * SPEECH_ABOVE_NOISE_FACTOR)
                    if (rms >= speechThreshold) {
                        lastUplinkSpeechAtMs = SystemClock.elapsedRealtime()
                    }
                } else if (!audioActive) {
                    uplinkNoiseFloorRms = (uplinkNoiseFloorRms * 0.95f + rms * 0.05f).coerceIn(0.002f, 0.15f)
                }
                val socket = webSocket ?: return@PcmAudioIo
                if (socket.queueSize() > MAX_WS_QUEUE_BYTES) return@PcmAudioIo
                socket.send(RealtimeWebSocketProtocol.buildAudioAppendPayload(frame, provider = provider))
            },
            onAmplitude = { dispatchAmplitudeLevel(it) },
            onAecMetrics = { metrics, converged ->
                FileLogger.i(
                    TAG,
                    "$activeLabel AEC3 metrics reason=playback erl=${"%.1f".format(metrics.echoReturnLossDb)}dB " +
                        "erle=${"%.1f".format(metrics.echoReturnLossEnhancementDb)}dB " +
                        "delayMs=${metrics.delayMs} converged=$converged"
                )
            }
        )
        runCatching { io.start() }.onSuccess {
            audioIo = io
            audioIoStarted = true
            FileLogger.i(
                TAG,
                "$activeLabel PCM audio IO started rate=${audioConfig.captureSampleRate}/${audioConfig.playbackSampleRate} " +
                    "source=${io.audioSourceLabel} softwareAec=${io.isUsingSoftwareAec} mode=${PcmAudioIo.aecModeLabel()}"
            )
        }.onFailure { error ->
            handleEngineErrorOnWorker(token, "麦克风启动失败：${error.message}")
        }
    }

    private fun logAecMetricsIfAvailable(reason: String) {
        val io = audioIo ?: return
        val metrics = io.getAecMetrics() ?: return
        FileLogger.i(
            TAG,
            "$activeLabel AEC3 metrics reason=$reason erl=${"%.1f".format(metrics.echoReturnLossDb)}dB " +
                "erle=${"%.1f".format(metrics.echoReturnLossEnhancementDb)}dB " +
                "delayMs=${metrics.delayMs} converged=${io.isSoftwareAecConverged}"
        )
    }

    private fun cancelSpeechWatchdog() {
        workerHandler.removeCallbacks(speechWatchdogRunnable)
        speechStartedAtMs = 0L
    }

    private fun maybeSendGreeting() {
        val config = activeConfig ?: return
        if (!config.enableGreeting || config.greetingText.isBlank()) return
        if (config.provider == VoiceProvider.GLM) {
            // GLM 通过 session.update 的 beta_fields.greeting_config 由服务端触发开场白
            return
        }
        responseActive = true
        webSocket?.send(
            RealtimeWebSocketProtocol.buildResponseCreatePayload(
                instructions = "请你原样无修改地输出下面的话：${config.greetingText}",
                provider = config.provider
            )
        )
        updateSnapshot { it.copy(assistantText = config.greetingText) }
    }

    private fun handleFunctionCalls(token: Int, calls: List<VoiceToolCallRequest>) {
        val freshCalls = calls.filter { call ->
            call.callId.isNotBlank() && call.callId !in executedCalls && call.callId !in pendingCalls
        }
        if (freshCalls.isEmpty()) return
        FileLogger.i(TAG, "$activeLabel function calls=${freshCalls.map { it.name }}")
        freshCalls.forEach { pendingCalls[it.callId] = it }
        responseToolCalls.addAll(freshCalls)
        updateSnapshot {
            it.copy(state = VoiceSessionState.TOOL_EXECUTING, statusDetail = "正在执行指令…")
        }
        resetIdleTimer()
        val ctx = appContext ?: return
        val allowDoorLock = activeConfig?.allowDoorLockTool == true
        toolExecutor.execute {
            val executor = VoiceVehicleToolExecutor(BydVehicleControlBackend(ctx))
            val outcomes = freshCalls.map { call ->
                runCatching { executor.execute(call, allowDoorLock) }
                    .getOrElse { error ->
                        VoiceToolExecutionOutcome(
                            output = VoiceToolCallOutput(
                                callId = call.callId,
                                resultText = JSONObject()
                                    .put("ok", false)
                                    .put("detail", "执行异常：${error.message ?: "unknown"}")
                                    .toString()
                            ),
                            ok = false,
                            badgeText = "执行异常"
                        )
                    }
            }
            workerHandler.post {
                if (token != sessionToken.get()) return@post
                outcomes.forEach { outcome ->
                    executedCalls.add(outcome.output.callId)
                    pendingCalls.remove(outcome.output.callId)
                    webSocket?.send(
                        RealtimeWebSocketProtocol.buildToolOutputPayload(
                            outcome.output,
                            provider = activeConfig?.provider ?: VoiceProvider.STEPFUN
                        )
                    )
                }
                val allOk = outcomes.all { it.ok }
                val badgeText = outcomes.joinToString(" · ") { it.badgeText }
                updateSnapshot {
                    it.copy(
                        toolBadgeText = badgeText,
                        toolBadgeOk = allOk,
                        statusDetail = if (allOk) "" else badgeText
                    )
                }
                val shouldClose = outcomes.any { it.shouldCloseSessionAfterReply }
                val postCloseActions = outcomes.mapNotNull { it.postCloseAction }
                val shouldReleaseFocus = outcomes.any { it.shouldReleaseAudioFocusAfterReply }
                val postReplyActions = outcomes.mapNotNull { it.postReplyAction }
                if (shouldClose) {
                    clearPendingPostReplyState()
                    pendingCloseAfterReply = true
                    pendingPostCloseActions.addAll(postCloseActions)
                    pendingPostCloseActions.addAll(postReplyActions)
                    mainHandler.removeCallbacks(fallbackCloseRunnable)
                    mainHandler.postDelayed(fallbackCloseRunnable, END_SESSION_FALLBACK_MS)
                } else if (shouldReleaseFocus || postReplyActions.isNotEmpty()) {
                    pendingReleaseAudioFocusAfterReply = pendingReleaseAudioFocusAfterReply || shouldReleaseFocus
                    pendingPostReplyActions.addAll(postReplyActions)
                    workerHandler.removeCallbacks(fallbackPostReplyRunnable)
                    workerHandler.postDelayed(fallbackPostReplyRunnable, END_SESSION_FALLBACK_MS)
                }
                awaitingPostToolResponse = true
                postToolAllOk = postToolAllOk && allOk
                postToolExecutedNames.addAll(freshCalls.map { it.name })
                maybeStartPostToolResponse(token)
                finishResponseIfReady(token)
            }
        }
    }

    private fun scheduleLocalFallback(token: Int) {
        pendingLocalFallbackToken = token
        workerHandler.removeCallbacks(localIntentFallbackRunnable)
        workerHandler.postDelayed(localIntentFallbackRunnable, LOCAL_FALLBACK_DELAY_MS)
    }

    private fun maybeRunLocalFallback(token: Int) {
        if (!localFallbackPending) return
        localFallbackPending = false
        val transcript = lastUserTranscript
        if (transcript.isBlank()) return
        val intents = VoiceLocalIntentFallback.classifyAll(transcript)
        if (intents.isEmpty()) return
        val executedCalls = lastCompletedResponseToolCalls
        if (executedCalls.isEmpty()) {
            FileLogger.i(
                TAG,
                "$activeLabel no tool call for \"${logSafe(transcript)}\", local fallback=$intents"
            )
            runLocalIntents(token, intents)
            return
        }
        val missing = VoiceLocalIntentFallback.findMissingCarControlIntents(transcript, executedCalls)
        if (missing.isEmpty()) return
        FileLogger.i(
            TAG,
            "$activeLabel partial tool calls for \"${logSafe(transcript)}\", " +
                "executed=${executedCalls.map { it.name }}, local completion=$missing"
        )
        runLocalIntents(token, missing)
    }

    private fun runLocalIntents(token: Int, intents: List<VoiceLocalIntent>) {
        val ctx = appContext ?: return
        val calls = mutableListOf<VoiceToolCallRequest>()
        var endSession = false
        for (intent in intents) {
            when (intent) {
                VoiceLocalIntent.EndSession -> endSession = true
                is VoiceLocalIntent.OpenApp -> {
                    if (CarAppLauncher.resolveLaunchableApp(ctx, intent.appName) == null) {
                        FileLogger.i(
                            TAG,
                            "$activeLabel local fallback skip open_app query=${logSafe(intent.appName)}"
                        )
                    } else {
                        calls += buildLocalToolCall(
                            "open_app",
                            VoiceVehicleToolRegistry.TOOL_OPEN_APP,
                            JSONObject().put("app_name", intent.appName)
                        )
                    }
                }
                else -> {
                    val spec = VoiceLocalIntentFallback.toolSpecFor(intent) ?: continue
                    calls += buildLocalToolCall(spec.first, spec.first, spec.second)
                }
            }
        }
        if (endSession) {
            pendingCloseAfterReply = true
            mainHandler.removeCallbacks(fallbackCloseRunnable)
            mainHandler.postDelayed(fallbackCloseRunnable, END_SESSION_FALLBACK_MS)
            finishResponseIfReady(token)
        }
        if (calls.isEmpty()) return
        toolExecutor.execute {
            val executor = VoiceVehicleToolExecutor(BydVehicleControlBackend(ctx))
            val outcomes = calls.mapNotNull { call ->
                runCatching { executor.execute(call, allowDoorLock = false) }.getOrNull()
            }
            if (outcomes.isEmpty()) return@execute
            workerHandler.post {
                if (token != sessionToken.get()) return@post
                updateSnapshot {
                    it.copy(
                        toolBadgeText = outcomes.joinToString(" · ") { outcome -> outcome.badgeText },
                        toolBadgeOk = outcomes.all { outcome -> outcome.ok },
                        statusDetail = outcomes.firstOrNull { outcome -> !outcome.ok }?.badgeText.orEmpty()
                    )
                }
                resetIdleTimer()
            }
        }
    }

    private fun buildLocalToolCall(
        actionKey: String,
        toolName: String,
        args: JSONObject
    ): VoiceToolCallRequest {
        return VoiceToolCallRequest(
            callId = "local_${actionKey}_${UUID.randomUUID()}",
            name = toolName,
            argumentsJson = args.toString()
        )
    }

    private fun logSafe(text: String, maxChars: Int = 80): String {
        val singleLine = text.replace(Regex("\\s+"), " ").trim()
        return if (singleLine.length <= maxChars) singleLine else singleLine.take(maxChars) + "…"
    }

    private fun onPlaybackDrained(token: Int) {
        if (token != sessionToken.get()) return
        audioActive = false
        audioIo?.setPlaybackGated(false)
        maybeStartPostToolResponse(token)
        finishResponseIfReady(token)
    }

    private fun onResponseFinished(token: Int) {
        if (token != sessionToken.get()) return
        if (audioActive) return
        maybeStartPostToolResponse(token)
        finishResponseIfReady(token)
    }

    private fun sendSessionUpdateIfNeeded(token: Int) {
        if (sessionUpdateSent || !isTokenActive(token)) return
        val config = activeConfig ?: return
        pendingSessionUpdateRunnable?.let { workerHandler.removeCallbacks(it) }
        pendingSessionUpdateRunnable = null
        sessionUpdateSent = true
        val tools = if (config.enableVehicleTools) {
            RealtimeWebSocketProtocol.buildToolsJsonArray(config.provider, config.allowDoorLockTool)
        } else {
            null
        }
        val payload = RealtimeWebSocketProtocol.buildSessionUpdatePayload(config, tools)
        FileLogger.i(TAG, "$activeLabel sending session.update tools=${tools?.length() ?: 0} bytes=${payload.length}")
        webSocket?.send(payload)
    }

    private fun maybeStartPostToolResponse(token: Int) {
        if (token != sessionToken.get()) return
        if (!awaitingPostToolResponse || responseActive || audioActive || userSpeaking || pendingCalls.isNotEmpty()) return
        val provider = activeConfig?.provider ?: VoiceProvider.STEPFUN
        val needFollowup = RealtimeWebSocketProtocol.shouldRequestPostToolResponse(
            provider = provider,
            initialResponseProducedAudio = responseProducedAudio,
            allCallsSucceeded = postToolAllOk,
            executedToolNames = postToolExecutedNames
        )
        awaitingPostToolResponse = false
        postToolAllOk = true
        postToolExecutedNames.clear()
        if (!needFollowup) {
            FileLogger.i(
                TAG,
                "$activeLabel skipping redundant post-tool response.create (initial response already spoke)"
            )
            return
        }
        responseActive = true
        FileLogger.i(TAG, "$activeLabel sending post-tool response.create")
        webSocket?.send(
            RealtimeWebSocketProtocol.buildResponseCreatePayload(
                provider = provider
            )
        )
    }

    private fun finishResponseIfReady(token: Int) {
        if (token != sessionToken.get()) return
        if (responseActive || audioActive || awaitingPostToolResponse || pendingCalls.isNotEmpty()) return
        if (pendingCloseAfterReply) {
            mainHandler.removeCallbacks(fallbackCloseRunnable)
            mainHandler.postDelayed({
                if (isTokenActive(token) && pendingCloseAfterReply) stopSession("对话已结束")
            }, END_SESSION_AUDIO_DELAY_MS)
        } else {
            updateSnapshot { it.copy(state = VoiceSessionState.LISTENING, statusDetail = "") }
            if (!postReplyScheduled &&
                (pendingReleaseAudioFocusAfterReply || pendingPostReplyActions.isNotEmpty())
            ) {
                postReplyScheduled = true
                val runnable = Runnable {
                    pendingPostReplyRunnable = null
                    if (isTokenActive(token) && !pendingCloseAfterReply) flushPendingPostReplyOnWorker(token)
                }
                pendingPostReplyRunnable = runnable
                workerHandler.postDelayed(runnable, POST_REPLY_AUDIO_DELAY_MS)
            }
        }
        resetIdleTimer()
    }

    private fun stopSessionOnWorker(token: Int, reason: String) {
        if (token != sessionToken.get()) return
        val postCloseActions = pendingPostCloseActions.toList()
        cleanupInternal()
        publishSnapshot(VoiceUiSnapshot(state = VoiceSessionState.IDLE, statusDetail = reason))
        postCloseActions.forEach { action -> runCatching(action) }
    }

    private fun cleanupInternal() {
        intentionalClose = true
        mainHandler.removeCallbacks(idleTimeoutRunnable)
        mainHandler.removeCallbacks(fallbackCloseRunnable)
        workerHandler.removeCallbacks(fallbackPostReplyRunnable)
        pendingSessionUpdateRunnable?.let { workerHandler.removeCallbacks(it) }
        pendingSessionUpdateRunnable = null
        pendingPostReplyRunnable?.let { workerHandler.removeCallbacks(it) }
        pendingPostReplyRunnable = null
        postReplyScheduled = false
        sessionUpdateSent = false
        userSpeaking = false
        cancelSpeechWatchdog()
        uplinkNoiseFloorRms = 0.01f
        runCatching { webSocket?.close(1000, "client_stop") }
        webSocket = null
        logAecMetricsIfAvailable("session_end")
        runCatching { audioIo?.stop() }
        audioIo = null
        audioIoStarted = false
        abandonAudioFocus()
        responseActive = false
        audioActive = false
        responseProducedAudio = false
        lastLoggedAssistantResponseId = ""
        lastLoggedAssistantText = ""
        awaitingPostToolResponse = false
        postToolAllOk = true
        postToolExecutedNames.clear()
        pendingCalls.clear()
        pendingCloseAfterReply = false
        pendingPostCloseActions.clear()
        pendingReleaseAudioFocusAfterReply = false
        pendingPostReplyActions.clear()
    }

    private fun handleEngineErrorOnWorker(token: Int, detail: String) {
        if (token != sessionToken.get()) return
        sessionToken.compareAndSet(token, token + 1)
        FileLogger.e(TAG, detail)
        cleanupInternal()
        publishSnapshot(VoiceUiSnapshot(state = VoiceSessionState.ERROR, statusDetail = detail))
    }

    private fun clearPendingPostReplyState() {
        workerHandler.removeCallbacks(fallbackPostReplyRunnable)
        pendingPostReplyRunnable?.let { workerHandler.removeCallbacks(it) }
        pendingPostReplyRunnable = null
        postReplyScheduled = false
    }

    private fun flushPendingPostReplyOnWorker(token: Int) {
        if (!isTokenActive(token)) return
        postReplyScheduled = false
        if (pendingReleaseAudioFocusAfterReply) {
            abandonAudioFocus()
            pendingReleaseAudioFocusAfterReply = false
        }
        val actions = pendingPostReplyActions.toList()
        pendingPostReplyActions.clear()
        actions.forEach { action -> runCatching(action) }
    }

    private fun requestAudioFocus(context: Context) {
        val manager = context.getSystemService(Context.AUDIO_SERVICE) as? AudioManager ?: return
        audioManager = manager
        val attributes = AudioAttributes.Builder()
            .setUsage(AudioAttributes.USAGE_ASSISTANT)
            .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH)
            .build()
        val request = AudioFocusRequest.Builder(AudioManager.AUDIOFOCUS_GAIN_TRANSIENT)
            .setAudioAttributes(attributes)
            .build()
        audioFocusRequest = request
        manager.requestAudioFocus(request)
    }

    private fun abandonAudioFocus() {
        val manager = audioManager ?: return
        val request = audioFocusRequest ?: return
        runCatching { manager.abandonAudioFocusRequest(request) }
        audioFocusRequest = null
    }

    private fun resetIdleTimer() {
        mainHandler.removeCallbacks(idleTimeoutRunnable)
        val timeout = activeConfig?.clampedIdleTimeoutSeconds()
            ?: VoiceAssistantConfig.DEFAULT_IDLE_TIMEOUT_SECONDS
        mainHandler.postDelayed(idleTimeoutRunnable, timeout * 1000L)
    }

    private fun isTokenActive(token: Int): Boolean {
        return token != 0 && token == sessionToken.get()
    }

    private fun dispatchAmplitudeLevel(level: Float) {
        if (amplitudeListeners.isEmpty()) return
        val now = SystemClock.elapsedRealtime()
        val last = lastAmplitudeDispatchAt.get()
        if (now - last < AMPLITUDE_DISPATCH_INTERVAL_MS) return
        if (!lastAmplitudeDispatchAt.compareAndSet(last, now)) return
        amplitudeListeners.forEach { it.onAmplitude(level) }
    }

    private fun updateSnapshot(transform: (VoiceUiSnapshot) -> VoiceUiSnapshot) {
        publishSnapshot(transform(currentSnapshot))
    }

    private fun publishSnapshot(snapshot: VoiceUiSnapshot) {
        currentSnapshot = snapshot
        listeners.forEach { it.onSnapshotChanged(snapshot) }
    }
}
