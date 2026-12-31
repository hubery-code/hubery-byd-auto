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
import com.alibaba.aoq.clientsdk.AoqClientEngine
import com.alibaba.aoq.clientsdk.AoqClientListener
import com.hubery.byd.auto.util.FileLogger
import okhttp3.Call
import okhttp3.Callback
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import okhttp3.Response
import org.json.JSONObject
import java.io.File
import java.io.IOException
import java.nio.charset.StandardCharsets
import java.util.UUID
import java.util.concurrent.CopyOnWriteArraySet
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicInteger
import java.util.concurrent.atomic.AtomicLong

@SuppressLint("StaticFieldLeak")
object QwenAoqVoiceEngineManager {
    private const val TAG = "QwenAoqEngine"
    private const val END_SESSION_AUDIO_DELAY_MS = 350L
    private const val END_SESSION_FALLBACK_MS = 6_000L
    private const val POST_REPLY_AUDIO_DELAY_MS = 250L
    private const val AMPLITUDE_DISPATCH_INTERVAL_MS = 33L
    private val JSON_MEDIA_TYPE = "application/json; charset=utf-8".toMediaType()

    fun interface StateListener {
        fun onSnapshotChanged(snapshot: VoiceUiSnapshot)
    }

    fun interface AmplitudeListener {
        fun onAmplitude(level: Float)
    }

    private val mainHandler = Handler(Looper.getMainLooper())
    private val workerThread = HandlerThread("QwenAoqWorker").apply { start() }
    private val workerHandler = Handler(workerThread.looper)
    private val toolExecutor = Executors.newSingleThreadExecutor { runnable ->
        Thread(runnable, "QwenAoqTool").apply { isDaemon = true }
    }
    private val httpClient = OkHttpClient.Builder()
        .connectTimeout(15, TimeUnit.SECONDS)
        .readTimeout(15, TimeUnit.SECONDS)
        .writeTimeout(15, TimeUnit.SECONDS)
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
    private var allocateCall: Call? = null
    private var engine: AoqClientEngine? = null
    private var engineCreated = false
    private var intentionalClose = false
    private var sessionUpdateSent = false
    private var sessionReady = false
    private var userSpeaking = false
    private var responseActive = false
    private var awaitingPostToolResponse = false
    private var pendingCloseAfterReply = false
    private var pendingReleaseAudioFocusAfterReply = false
    private var postReplyScheduled = false
    private var pendingPostReplyRunnable: Runnable? = null
    private val pendingCalls = linkedMapOf<String, VoiceToolCallRequest>()
    private val executedCalls = mutableSetOf<String>()
    private val pendingPostCloseActions = mutableListOf<() -> Unit>()
    private val pendingPostReplyActions = mutableListOf<() -> Unit>()
    private val assistantDraftBuffer = StringBuilder()
    private var audioManager: AudioManager? = null
    private var audioFocusRequest: AudioFocusRequest? = null

    private val idleTimeoutRunnable = Runnable {
        val token = sessionToken.get()
        if (isTokenActive(token) && currentSnapshot.state != VoiceSessionState.IDLE) {
            FileLogger.i(TAG, "Idle timeout reached, stopping Qwen AOQ session")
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

    fun isSdkReady(): Boolean {
        return runCatching {
            val clazz = Class.forName("com.alibaba.aoq.clientsdk.AoqClientEngine")
            val version = clazz.getMethod("getVersion").invoke(null) as? String
            version != null && version.isNotBlank()
        }.getOrDefault(false)
    }

    fun startSession(context: Context) {
        val ctx = context.applicationContext
        appContext = ctx
        val config = VoiceAssistantConfigStore.load(ctx).copy(provider = VoiceProvider.QWEN)
        val apiKey = config.effectiveQwenApiKey()
        if (apiKey.isEmpty()) {
            publishSnapshot(
                VoiceUiSnapshot(
                    state = VoiceSessionState.ERROR,
                    statusDetail = "尚未配置 阿里云百炼 API Key"
                )
            )
            return
        }
        if (ContextCompat.checkSelfPermission(ctx, Manifest.permission.RECORD_AUDIO) !=
            PackageManager.PERMISSION_GRANTED
        ) {
            publishSnapshot(
                VoiceUiSnapshot(
                    state = VoiceSessionState.ERROR,
                    statusDetail = "缺少麦克风录音权限"
                )
            )
            return
        }
        val token = sessionToken.incrementAndGet()
        workerHandler.post { startSessionOnWorker(ctx, config, apiKey, token) }
    }

    fun stopSession(reason: String = "") {
        val token = sessionToken.incrementAndGet()
        workerHandler.post { stopSessionOnWorker(token, reason) }
    }

    fun toggleMuteRecorder() {
        workerHandler.post {
            val currentEngine = engine ?: return@post
            val nextMuted = !currentSnapshot.isMuted
            val ret = runCatching { currentEngine.muteAudioCapture(nextMuted) }.getOrDefault(-1)
            if (ret == 0) {
                updateSnapshot { it.copy(isMuted = nextMuted) }
                FileLogger.i(TAG, "AOQ mute toggled muted=$nextMuted")
            } else {
                FileLogger.w(TAG, "AOQ muteAudioCapture failed ret=$ret")
            }
            resetIdleTimer()
        }
    }

    fun interruptResponse() {
        workerHandler.post {
            val currentEngine = engine ?: return@post
            runCatching {
                currentEngine.interruptAudioPlayer(AoqClientEngine.AoqTrackType.AoqTrackTypeAudio, 0)
            }
            if (responseActive) {
                sendDataEvent(currentEngine, QwenAoqProtocol.buildResponseCancelPayload())
            }
            responseActive = false
            updateSnapshot { it.copy(state = VoiceSessionState.LISTENING, statusDetail = "已打断播报") }
            resetIdleTimer()
        }
    }

    private fun startSessionOnWorker(
        ctx: Context,
        config: VoiceAssistantConfig,
        apiKey: String,
        token: Int
    ) {
        if (!isTokenActive(token)) return
        cleanupInternal()
        activeConfig = config
        intentionalClose = false
        sessionUpdateSent = false
        sessionReady = false
        userSpeaking = false
        responseActive = false
        awaitingPostToolResponse = false
        pendingCalls.clear()
        executedCalls.clear()
        pendingCloseAfterReply = false
        pendingPostCloseActions.clear()
        clearPendingPostReplyState()
        assistantDraftBuffer.setLength(0)

        val allocateUrl = runCatching {
            QwenAoqProtocol.resolveAllocateUrl(config.qwenUrl, config.qwenModel)
        }.getOrElse { error ->
            handleEngineErrorOnWorker(token, error.message ?: "阿里云 AOQ 地址无效")
            return
        }

        requestAudioFocus(ctx)
        publishSnapshot(
            VoiceUiSnapshot(
                state = VoiceSessionState.CONNECTING,
                statusDetail = "正在申请 Qwen-Audio 3.1 AOQ 凭证…",
                sessionId = UUID.randomUUID().toString()
            )
        )
        resetIdleTimer()
        FileLogger.i(TAG, "Requesting AOQ ticket model=${config.qwenModel} url=${allocateUrl.substringBefore("?")}")

        val request = Request.Builder()
            .url(allocateUrl)
            .addHeader("Authorization", "Bearer $apiKey")
            .addHeader("Content-Type", "application/json")
            .addHeader(QwenAoqProtocol.HEADER_TRANSPORT, QwenAoqProtocol.TRANSPORT_MOQ)
            .post("{}".toRequestBody(JSON_MEDIA_TYPE))
            .build()

        val call = httpClient.newCall(request)
        allocateCall = call
        call.enqueue(object : Callback {
            override fun onFailure(call: Call, e: IOException) {
                if (!isTokenActive(token) || intentionalClose) return
                workerHandler.post {
                    FileLogger.e(TAG, "AOQ ticket request failed message=${e.message}")
                    handleEngineErrorOnWorker(
                        token,
                        "阿里云 Qwen 3.1：${VoiceErrorFormatter.format(null, e.message)}"
                    )
                }
            }

            override fun onResponse(call: Call, response: Response) {
                val body = runCatching { response.body?.string().orEmpty() }.getOrDefault("")
                val code = response.code
                val ok = response.isSuccessful
                response.close()
                if (!isTokenActive(token) || intentionalClose) return
                workerHandler.post {
                    allocateCall = null
                    if (!ok) {
                        FileLogger.e(TAG, "AOQ ticket HTTP error code=$code body=$body")
                        handleEngineErrorOnWorker(
                            token,
                            "阿里云 Qwen 3.1：${VoiceErrorFormatter.format(code.toString(), body)}"
                        )
                        return@post
                    }
                    val ticket = runCatching {
                        QwenAoqProtocol.parseAllocateResponse(body)
                    }.getOrElse { error ->
                        FileLogger.e(TAG, "AOQ ticket parse error: ${error.message}")
                        handleEngineErrorOnWorker(token, "阿里云 AOQ 凭证解析失败：${error.message}")
                        return@post
                    }
                    connectAoqOnWorker(ctx, ticket, token)
                }
            }
        })
    }

    private fun connectAoqOnWorker(ctx: Context, ticket: QwenAoqTicket, token: Int) {
        if (!isTokenActive(token)) return
        destroyEngineInternal()

        publishSnapshot(
            currentSnapshot.copy(
                state = VoiceSessionState.CONNECTING,
                statusDetail = "正在建立 Qwen-Audio 3.1 AOQ 连接…",
                sessionId = ticket.sid
            )
        )

        val aoqListener = createAoqListener(token)
        val createConfig = AoqClientEngine.AoqCreateConfig().apply {
            workDir = File(ctx.filesDir, "aoq").apply { mkdirs() }.absolutePath
            pauseByOtherAppCall = true
            enableDumpAudio = false
        }

        val createdEngine = try {
            AoqClientEngine.createEngine(ctx, createConfig, aoqListener)
        } catch (error: Throwable) {
            FileLogger.e(TAG, "AoqClientEngine.createEngine failed", error)
            handleEngineErrorOnWorker(token, "AOQ SDK 初始化失败：${error.message}")
            return
        }
        if (createdEngine == null) {
            handleEngineErrorOnWorker(token, "AOQ SDK 创建引擎失败")
            return
        }

        engine = createdEngine
        engineCreated = true

        // Uplink 16kHz Opus, downlink 24kHz Opus matching qwen-audio-3.1-realtime-flash.
        val encoderConfig = AoqClientEngine.AoqAudioCodecConfig().apply {
            trackType = AoqClientEngine.AoqTrackType.AoqTrackTypeAudio
            codecType = AoqClientEngine.AoqEncoderType.AoqEncoderTypeAudioOpus
            sampleRate = 16000
            channel = 1
            bitrate = 32000
        }
        createdEngine.setAudioEncoderConfig(encoderConfig)

        val decoderConfig = AoqClientEngine.AoqAudioCodecConfig().apply {
            trackType = AoqClientEngine.AoqTrackType.AoqTrackTypeAudio
            codecType = AoqClientEngine.AoqEncoderType.AoqEncoderTypeAudioOpus
            sampleRate = 24000
            channel = 1
        }
        createdEngine.setAudioDecoderConfig(decoderConfig)

        val captureConfig = AoqClientEngine.AoqAudioCaptureConfig().apply {
            channel = 1
            isVoipMode = true
            isExternal = false
        }
        createdEngine.startAudioCapture(captureConfig)

        val playbackConfig = AoqClientEngine.AoqAudioPlaybackConfig().apply {
            channel = 1
            isVoipMode = true
            isDefaultSpeaker = true
            isExternal = false
        }
        createdEngine.startAudioPlayer(playbackConfig)

        val volumeConfig = AoqClientEngine.AoqAudioVolumeIndicationConfig().apply {
            reportSpeech = true
            interval = 50
            smooth = 3
            sensitivity = 3
        }
        createdEngine.enableLocalAudioVolumeIndication(volumeConfig)

        val audioTrack = AoqClientEngine.AoqTrackParam().apply {
            trackType = AoqClientEngine.AoqTrackType.AoqTrackTypeAudio
        }
        val dataTrack = AoqClientEngine.AoqTrackParam().apply {
            trackType = AoqClientEngine.AoqTrackType.AoqTrackTypeData
        }

        val connectConfig = AoqClientEngine.AoqConnectConfig().apply {
            this.token = ticket.token
            sid = ticket.sid
            certFingerprint = ticket.certFingerprint
            workspaceIdHash = ticket.workspaceIdHash
            relayEndpoints = ArrayList(ticket.relayEndpoints.map { item ->
                AoqClientEngine.AoqRelayEndpoint().apply {
                    routeIndex = item.routeIndex
                    endpoint = item.endpoint
                    port = item.port
                    tcpPort = item.tcpPort
                }
            })
            publishTracks = arrayListOf(audioTrack, dataTrack)
            subscribeTracks = arrayListOf(audioTrack, dataTrack)
        }

        // Keep uplink audio muted until session.updated confirms session config & smart_turn_v2.
        createdEngine.enableSendMediaStream(AoqClientEngine.AoqTrackType.AoqTrackTypeAudio, false)
        val ret = createdEngine.connect(connectConfig)
        if (ret != 0) {
            FileLogger.e(TAG, "AOQ connect returned error ret=$ret")
            handleEngineErrorOnWorker(token, "AOQ 连接启动失败（码 $ret）")
            return
        }
        FileLogger.i(TAG, "AOQ connect initiated sid=${ticket.sid} relays=${ticket.relayEndpoints.size}")
        resetIdleTimer()
    }

    private fun createAoqListener(token: Int): AoqClientListener {
        return object : AoqClientListener() {
            override fun onConnectionStatusChange(status: AoqClientEngine.AoqConnectionStatus) {
                workerHandler.post {
                    if (!isTokenActive(token)) return@post
                    FileLogger.i(TAG, "AOQ connection status=$status")
                    when (status) {
                        AoqClientEngine.AoqConnectionStatus.AoqConnectionStatusConnected -> {
                            sendSessionUpdateIfNeeded(token)
                        }
                        AoqClientEngine.AoqConnectionStatus.AoqConnectionStatusFailed -> {
                            if (!intentionalClose) {
                                handleEngineErrorOnWorker(token, "阿里云 AOQ 连接失败，请检查网络与业务空间域名")
                            }
                        }
                        AoqClientEngine.AoqConnectionStatus.AoqConnectionStatusDisconnected -> {
                            if (!intentionalClose) {
                                handleEngineErrorOnWorker(token, "阿里云 AOQ 连接已断开")
                            }
                        }
                        else -> Unit
                    }
                }
            }

            override fun onDataMsg(msg: AoqClientEngine.AoqDataMsg) {
                val data = msg.data ?: return
                val text = String(data, StandardCharsets.UTF_8)
                workerHandler.post {
                    if (!isTokenActive(token)) return@post
                    handleDataEventOnWorker(token, text)
                }
            }

            override fun onError(errorCode: Int, errorMessage: String?) {
                workerHandler.post {
                    if (!isTokenActive(token) || intentionalClose) return@post
                    FileLogger.e(TAG, "AOQ SDK error code=$errorCode msg=$errorMessage")
                    handleEngineErrorOnWorker(
                        token,
                        "阿里云 AOQ 错误（$errorCode）：${errorMessage.orEmpty().ifBlank { "未知错误" }}"
                    )
                }
            }

            override fun onWarning(warningCode: Int, warningMessage: String?) {
                FileLogger.w(TAG, "AOQ SDK warning code=$warningCode msg=$warningMessage")
            }

            override fun onLocalAudioVolumeIndication(volume: AoqClientEngine.AoqAudioVolume) {
                if (!isTokenActive(token)) return
                if (currentSnapshot.state == VoiceSessionState.LISTENING) {
                    dispatchAmplitudeLevel((volume.volume / 100f).coerceIn(0f, 1f))
                }
            }

            override fun onStats(stats: AoqClientEngine.AoqStats) {
                if (!isTokenActive(token)) return
                if (currentSnapshot.state == VoiceSessionState.SPEAKING) {
                    val playVolume = stats.audioSubscribeStats?.firstOrNull()?.playVolume ?: return
                    dispatchAmplitudeLevel((playVolume / 100f).coerceIn(0f, 1f))
                }
            }
        }
    }

    private fun handleDataEventOnWorker(token: Int, text: String) {
        if (!isTokenActive(token)) return
        when (val event = QwenAoqProtocol.parseDownlinkEvent(text)) {
            is QwenAoqDownlinkEvent.SessionCreated -> {
                FileLogger.i(TAG, "Qwen AOQ session.created id=${event.sessionId}")
                updateSnapshot { it.copy(sessionId = event.sessionId.ifBlank { it.sessionId }) }
                sendSessionUpdateIfNeeded(token)
            }
            is QwenAoqDownlinkEvent.SessionUpdated -> {
                FileLogger.i(TAG, "Qwen AOQ session.updated id=${event.sessionId}")
                if (!sessionReady) {
                    sessionReady = true
                    engine?.enableSendMediaStream(AoqClientEngine.AoqTrackType.AoqTrackTypeAudio, true)
                }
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
            QwenAoqDownlinkEvent.SpeechStarted -> {
                FileLogger.i(TAG, "Qwen AOQ speech.started (barge-in)")
                userSpeaking = true
                runCatching {
                    engine?.interruptAudioPlayer(AoqClientEngine.AoqTrackType.AoqTrackTypeAudio, 0)
                }
                responseActive = false
                awaitingPostToolResponse = false
                updateSnapshot { it.copy(state = VoiceSessionState.LISTENING) }
                resetIdleTimer()
            }
            is QwenAoqDownlinkEvent.SpeechStopped -> {
                FileLogger.i(TAG, "Qwen AOQ speech.stopped invalidTurn=${event.invalidTurn}")
                userSpeaking = false
                resetIdleTimer()
            }
            is QwenAoqDownlinkEvent.AsrDelta -> {
                val display = "${event.text}${event.stash}"
                if (display.isNotBlank()) {
                    updateSnapshot { it.copy(userText = display) }
                }
                resetIdleTimer()
            }
            is QwenAoqDownlinkEvent.AsrCompleted -> {
                FileLogger.i(TAG, "Qwen AOQ ASR completed chars=${event.transcript.length}")
                if (event.transcript.isNotBlank()) {
                    updateSnapshot { it.copy(userText = event.transcript) }
                }
                resetIdleTimer()
            }
            is QwenAoqDownlinkEvent.AssistantTextDelta -> {
                assistantDraftBuffer.append(event.delta)
                updateSnapshot {
                    it.copy(
                        state = VoiceSessionState.SPEAKING,
                        assistantText = assistantDraftBuffer.toString()
                    )
                }
                resetIdleTimer()
            }
            is QwenAoqDownlinkEvent.AssistantTextDone -> {
                val finalText = event.text.ifBlank { assistantDraftBuffer.toString() }
                assistantDraftBuffer.setLength(0)
                if (finalText.isNotBlank()) {
                    updateSnapshot { it.copy(assistantText = finalText) }
                }
                resetIdleTimer()
            }
            is QwenAoqDownlinkEvent.AssistantAudioDone -> {
                resetIdleTimer()
            }
            is QwenAoqDownlinkEvent.ResponseStarted -> {
                responseActive = true
                assistantDraftBuffer.setLength(0)
                resetIdleTimer()
            }
            is QwenAoqDownlinkEvent.FunctionCallsRequested -> handleFunctionCalls(token, event.items)
            is QwenAoqDownlinkEvent.ResponseDone -> {
                FileLogger.i(
                    TAG,
                    "Qwen AOQ response.done status=${event.status} reason=${event.cancelReason} calls=${event.calls.size}"
                )
                responseActive = false
                if (event.status == "failed" && event.calls.isEmpty()) {
                    if (!QwenAoqProtocol.isRecoverableError(null, event.errorCode, event.errorMessage)) {
                        handleEngineErrorOnWorker(
                            token,
                            "阿里云 Qwen 3.1：${VoiceErrorFormatter.format(event.errorCode, event.errorMessage)}"
                        )
                        return
                    }
                    updateSnapshot { it.copy(state = VoiceSessionState.LISTENING, statusDetail = "") }
                    resetIdleTimer()
                    return
                }
                if (event.calls.isNotEmpty()) {
                    handleFunctionCalls(token, event.calls)
                }
                maybeStartPostToolResponse(token)
                finishResponseIfReady(token)
            }
            is QwenAoqDownlinkEvent.ErrorEvent -> {
                if (QwenAoqProtocol.isRecoverableError(event.errorType, event.code, event.message)) {
                    FileLogger.w(
                        TAG,
                        "Qwen AOQ recoverable error type=${event.errorType} code=${event.code} msg=${event.message}"
                    )
                    val lower = "${event.code} ${event.message}".lowercase()
                    if (lower.contains("another response is in progress")) {
                        responseActive = true
                    } else if (lower.contains("no active response") || lower.contains("cancel")) {
                        responseActive = false
                    }
                    if (pendingCalls.isEmpty()) {
                        updateSnapshot { it.copy(state = VoiceSessionState.LISTENING, statusDetail = "") }
                    }
                    resetIdleTimer()
                } else {
                    FileLogger.e(
                        TAG,
                        "Qwen AOQ fatal error type=${event.errorType} code=${event.code} msg=${event.message}"
                    )
                    handleEngineErrorOnWorker(
                        token,
                        "阿里云 Qwen 3.1：${VoiceErrorFormatter.format(event.code, event.message)}"
                    )
                }
            }
            is QwenAoqDownlinkEvent.Ignored -> Unit
        }
    }

    private fun sendSessionUpdateIfNeeded(token: Int) {
        if (sessionUpdateSent || !isTokenActive(token)) return
        val currentEngine = engine ?: return
        val config = activeConfig ?: return
        sessionUpdateSent = true
        val tools = if (config.enableVehicleTools) {
            VoiceVehicleToolRegistry.buildStepFunToolsJsonArray(config.allowDoorLockTool)
        } else {
            null
        }
        val payload = QwenAoqProtocol.buildSessionUpdatePayload(config, tools)
        FileLogger.i(TAG, "Qwen AOQ sending session.update tools=${tools?.length() ?: 0} voice=${config.qwenVoiceId}")
        sendDataEvent(currentEngine, payload)
    }

    private fun maybeSendGreeting() {
        val config = activeConfig ?: return
        val currentEngine = engine ?: return
        if (!config.enableGreeting || config.greetingText.isBlank()) return
        responseActive = true
        sendDataEvent(currentEngine, QwenAoqProtocol.buildGreetingUserItemPayload(config.greetingText))
        sendDataEvent(currentEngine, QwenAoqProtocol.buildResponseCreatePayload())
        updateSnapshot { it.copy(assistantText = config.greetingText) }
    }

    private fun handleFunctionCalls(token: Int, calls: List<VoiceToolCallRequest>) {
        val freshCalls = calls.filter { call ->
            call.callId.isNotBlank() && call.callId !in executedCalls && call.callId !in pendingCalls
        }
        if (freshCalls.isEmpty()) return
        FileLogger.i(TAG, "Qwen AOQ function calls=${freshCalls.map { it.name }}")
        freshCalls.forEach { pendingCalls[it.callId] = it }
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
                if (!isTokenActive(token)) return@post
                val currentEngine = engine ?: return@post
                outcomes.forEach { outcome ->
                    executedCalls.add(outcome.output.callId)
                    pendingCalls.remove(outcome.output.callId)
                    sendDataEvent(currentEngine, QwenAoqProtocol.buildToolOutputPayload(outcome.output))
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
                maybeStartPostToolResponse(token)
            }
        }
    }

    private fun maybeStartPostToolResponse(token: Int) {
        if (!isTokenActive(token)) return
        val currentEngine = engine ?: return
        if (!awaitingPostToolResponse || responseActive || userSpeaking || pendingCalls.isNotEmpty()) return
        awaitingPostToolResponse = false
        responseActive = true
        FileLogger.i(TAG, "Qwen AOQ sending post-tool response.create")
        sendDataEvent(currentEngine, QwenAoqProtocol.buildResponseCreatePayload())
    }

    private fun finishResponseIfReady(token: Int) {
        if (!isTokenActive(token)) return
        if (responseActive || awaitingPostToolResponse || pendingCalls.isNotEmpty()) return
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

    private fun sendDataEvent(targetEngine: AoqClientEngine, jsonPayload: String) {
        val msg = AoqClientEngine.AoqDataMsg().apply {
            data = jsonPayload.toByteArray(StandardCharsets.UTF_8)
        }
        val ret = runCatching { targetEngine.sendDataMsg(msg) }.getOrDefault(-1)
        if (ret != 0) {
            FileLogger.w(TAG, "AOQ sendDataMsg failed ret=$ret")
        }
    }

    private fun stopSessionOnWorker(token: Int, reason: String) {
        if (!isTokenActive(token)) return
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
        pendingPostReplyRunnable?.let { workerHandler.removeCallbacks(it) }
        pendingPostReplyRunnable = null
        postReplyScheduled = false
        sessionUpdateSent = false
        sessionReady = false
        userSpeaking = false
        runCatching { allocateCall?.cancel() }
        allocateCall = null
        destroyEngineInternal()
        abandonAudioFocus()
        responseActive = false
        awaitingPostToolResponse = false
        pendingCalls.clear()
        pendingCloseAfterReply = false
        pendingPostCloseActions.clear()
        pendingReleaseAudioFocusAfterReply = false
        pendingPostReplyActions.clear()
    }

    private fun destroyEngineInternal() {
        val currentEngine = engine
        engine = null
        val wasCreated = engineCreated
        engineCreated = false
        if (currentEngine != null) {
            runCatching { currentEngine.disconnect() }
        }
        if (wasCreated) {
            runCatching { AoqClientEngine.destroy() }
        }
    }

    private fun handleEngineErrorOnWorker(token: Int, detail: String) {
        if (!isTokenActive(token)) return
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
