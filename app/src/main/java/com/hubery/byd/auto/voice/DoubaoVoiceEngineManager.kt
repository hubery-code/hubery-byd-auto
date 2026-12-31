package com.hubery.byd.auto.voice

import android.Manifest
import android.annotation.SuppressLint
import android.app.Application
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
import com.bytedance.speech.speechengine.SpeechEngine
import com.bytedance.speech.speechengine.SpeechEngineDefines
import com.bytedance.speech.speechengine.SpeechEngineGenerator
import com.hubery.byd.auto.util.FileLogger
import org.json.JSONObject
import java.io.File
import java.nio.charset.StandardCharsets
import java.util.UUID
import java.util.concurrent.CopyOnWriteArraySet
import java.util.concurrent.Executors
import java.util.concurrent.atomic.AtomicInteger
import java.util.concurrent.atomic.AtomicLong
import kotlin.math.sqrt

enum class VoiceSessionState {
    IDLE,
    CONNECTING,
    LISTENING,
    SPEAKING,
    TOOL_EXECUTING,
    ERROR
}

data class VoiceUiSnapshot(
    val state: VoiceSessionState = VoiceSessionState.IDLE,
    val isMuted: Boolean = false,
    val userText: String = "",
    val assistantText: String = "",
    val toolBadgeText: String = "",
    val toolBadgeOk: Boolean = true,
    val statusDetail: String = "",
    val sessionId: String = "",
    val logId: String = ""
)

@SuppressLint("StaticFieldLeak")
object DoubaoVoiceEngineManager {

    private const val TAG = "DoubaoVoiceEngine"
    private const val AEC_ASSET_NAME = "aec.model"
    private const val AEC_FILE_SUBPATH = "voice/aec.model"
    private const val ENGINE_UID = "hubery_byd_auto_car"
    private const val END_SESSION_AUDIO_DELAY_MS = 350L
    private const val END_SESSION_FALLBACK_MS = 6_000L
    private const val POST_CLOSE_ACTION_DELAY_MS = 120L
    private const val POST_REPLY_AUDIO_DELAY_MS = 250L

    fun interface StateListener {
        fun onSnapshotChanged(snapshot: VoiceUiSnapshot)
    }

    fun interface AmplitudeListener {
        fun onAmplitude(level: Float)
    }

    private val mainHandler = Handler(Looper.getMainLooper())
    private val workerThread = HandlerThread("DoubaoVoiceWorker").apply { start() }
    private val workerHandler = Handler(workerThread.looper)
    private val toolExecutor = Executors.newSingleThreadExecutor { runnable ->
        Thread(runnable, "DoubaoVoiceTool").apply { isDaemon = true }
    }

    private val listeners = CopyOnWriteArraySet<StateListener>()
    private val amplitudeListeners = CopyOnWriteArraySet<AmplitudeListener>()
    private val sessionToken = AtomicInteger(0)
    private val lastAmplitudeDispatchAt = AtomicLong(0L)
    private const val AMPLITUDE_DISPATCH_INTERVAL_MS = 33L

    @Volatile
    var environmentPrepared: Boolean = false
        private set

    @Volatile
    var environmentErrorCode: Int? = null
        private set

    @Volatile
    var lastLogId: String = ""
        private set

    @Volatile
    var lastSessionId: String = ""
        private set

    @Volatile
    var currentSnapshot: VoiceUiSnapshot = VoiceUiSnapshot()
        private set

    private var appContext: Context? = null
    private var speechEngine: SpeechEngine? = null
    private var activeConfig: VoiceAssistantConfig? = null
    private var currentToken: Int = 0
    private var engineRunning: Boolean = false
    private var pendingCloseAfterReply: Boolean = false
    private val pendingPostCloseActions = mutableListOf<() -> Unit>()
    private var pendingReleaseAudioFocusAfterReply: Boolean = false
    private val pendingPostReplyActions = mutableListOf<() -> Unit>()
    private var pendingPostReplyRunnable: Runnable? = null

    private var userDraftBuffer = StringBuilder()
    private var assistantDraftBuffer = StringBuilder()
    private var lastConfirmedUserText = ""
    private var lastConfirmedAssistantText = ""

    private var audioManager: AudioManager? = null
    private var audioFocusRequest: AudioFocusRequest? = null

    private val idleTimeoutRunnable = Runnable {
        val token = currentToken
        if (isTokenActive(token) && currentSnapshot.state != VoiceSessionState.IDLE) {
            FileLogger.i(TAG, "Idle timeout reached, stopping voice session")
            stopSession("长时间无对话，已自动挂断")
        }
    }

    private val fallbackCloseRunnable = Runnable {
        val token = currentToken
        if (isTokenActive(token) && pendingCloseAfterReply) {
            FileLogger.i(TAG, "End-session fallback timer fired")
            stopSession("对话已结束")
        }
    }

    private val fallbackPostReplyRunnable = Runnable {
        val token = currentToken
        if (isTokenActive(token) && !pendingCloseAfterReply) {
            FileLogger.i(TAG, "Post-reply fallback timer fired")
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

    fun isAecModelReady(context: Context): Boolean {
        val file = File(context.applicationContext.filesDir, AEC_FILE_SUBPATH)
        if (file.exists() && file.length() > 0L) return true
        return try {
            context.applicationContext.assets.open(AEC_ASSET_NAME).use { it.available() > 0 }
        } catch (_: Exception) {
            false
        }
    }

    /**
     * Initializes TTNet/Frontier global environment on the main thread during Application.onCreate.
     */
    fun prepareEnvironment(application: Application) {
        appContext = application.applicationContext
        if (environmentPrepared) return
        val config = VoiceAssistantConfigStore.load(application)
        val frontierJson = JSONObject()
            .put("url", config.frontierUrl)
            .put("headers", JSONObject())
            .toString()
        runCatching {
            SpeechEngineGenerator.PrepareEnvironment(
                application.applicationContext,
                application,
                frontierJson,
                false
            )
        }.onSuccess { code ->
            environmentErrorCode = code
            environmentPrepared = code == SpeechEngineDefines.ERR_NO_ERROR
            if (environmentPrepared) {
                FileLogger.i(TAG, "PrepareEnvironment succeeded url=${config.frontierUrl}")
            } else {
                FileLogger.w(TAG, "PrepareEnvironment failed code=$code url=${config.frontierUrl}")
            }
        }.onFailure { error ->
            environmentErrorCode = -1
            environmentPrepared = false
            FileLogger.e(TAG, "PrepareEnvironment threw exception", error)
        }
    }

    fun startSession(context: Context) {
        val ctx = context.applicationContext
        appContext = ctx

        val config = VoiceAssistantConfigStore.load(ctx)
        val apiKey = config.effectiveApiKey()
        if (apiKey.isEmpty()) {
            publishSnapshot(
                VoiceUiSnapshot(
                    state = VoiceSessionState.ERROR,
                    statusDetail = "尚未配置 API Key"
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
        workerHandler.post {
            startSessionOnWorker(ctx, config, apiKey, token)
        }
    }

    fun stopSession(reason: String = "") {
        val closingToken = sessionToken.incrementAndGet()
        workerHandler.post {
            stopSessionOnWorker(reason, closingToken)
        }
    }

    fun toggleMuteRecorder() {
        workerHandler.post {
            val engine = speechEngine ?: return@post
            if (!engineRunning) return@post
            val nextMuted = !currentSnapshot.isMuted
            val directive = if (nextMuted) {
                SpeechEngineDefines.DIRECTIVE_PAUSE_RECORDER
            } else {
                SpeechEngineDefines.DIRECTIVE_RESUME_RECORDER
            }
            val ret = engine.sendDirective(directive, "")
            if (ret == SpeechEngineDefines.ERR_NO_ERROR) {
                updateSnapshot { it.copy(isMuted = nextMuted) }
                FileLogger.i(TAG, "Recorder mute toggled muted=$nextMuted")
            } else {
                FileLogger.w(TAG, "Toggle recorder mute failed ret=$ret")
            }
            resetIdleTimer()
        }
    }

    fun interruptResponse() {
        workerHandler.post {
            val engine = speechEngine ?: return@post
            if (!engineRunning) return@post
            val payload = SeeduplexProtocol.buildResponseCancelPayload()
            val ret = engine.sendDirective(SpeechEngineDefines.DIRECTIVE_SEND_UPLINK_EVENT, payload)
            if (ret == SpeechEngineDefines.ERR_NO_ERROR) {
                updateSnapshot {
                    it.copy(
                        state = VoiceSessionState.LISTENING,
                        statusDetail = "已打断播报"
                    )
                }
                FileLogger.i(TAG, "Sent response.cancel")
            } else {
                FileLogger.w(TAG, "Send response.cancel failed ret=$ret")
            }
            resetIdleTimer()
        }
    }

    private fun startSessionOnWorker(
        ctx: Context,
        config: VoiceAssistantConfig,
        apiKey: String,
        token: Int,
        statusDetail: String = "正在建立全双工语音连接…"
    ) {
        if (token != sessionToken.get()) return
        destroyEngineInternal()

        activeConfig = config
        currentToken = token
        pendingCloseAfterReply = false
        pendingPostCloseActions.clear()
        clearPendingPostReplyState()
        userDraftBuffer.setLength(0)
        assistantDraftBuffer.setLength(0)
        lastConfirmedUserText = ""
        lastConfirmedAssistantText = ""

        if (config.useQuicTransport && !environmentPrepared) {
            (ctx as? Application)?.let { prepareEnvironment(it) }
            if (!environmentPrepared) {
                FileLogger.w(
                    TAG,
                    "Frontier environment not ready (code=$environmentErrorCode); continuing may fail in QUIC mode"
                )
            }
        }

        val sessionId = UUID.randomUUID().toString()
        lastSessionId = sessionId
        requestAudioFocus(ctx)

        publishSnapshot(
            VoiceUiSnapshot(
                state = VoiceSessionState.CONNECTING,
                statusDetail = statusDetail,
                sessionId = sessionId
            )
        )

        val engine = try {
            SpeechEngineGenerator.getInstance()
        } catch (error: Throwable) {
            FileLogger.e(TAG, "Failed to get SpeechEngine instance", error)
            handleEngineErrorOnWorker(token, "语音引擎加载失败：${error.message}")
            return
        }

        val handle = engine.createEngine()
        if (handle == 0L || handle == -1L) {
            runCatching { engine.destroyEngine() }
            handleEngineErrorOnWorker(token, "创建语音引擎句柄失败")
            return
        }

        speechEngine = engine
        engine.setContext(ctx)

        val targetAddress = VoiceAssistantConfigStore.resolveDialogAddress(config)
        val transportType = if (config.useQuicTransport) {
            SpeechEngineDefines.TRANSPORT_TYPE_QUIC
        } else {
            SpeechEngineDefines.TRANSPORT_TYPE_WEBSOCKET
        }

        // Required configuration
        engine.setOptionString(SpeechEngineDefines.PARAMS_KEY_API_KEY_STRING, apiKey)
        engine.setOptionInt(
            SpeechEngineDefines.PARAMS_KEY_PROTOCOL_TYPE_INT,
            SpeechEngineDefines.PROTOCOL_TYPE_SEED_DUPLEX
        )
        engine.setOptionInt(
            SpeechEngineDefines.PARAMS_KEY_TRANSPORT_TYPE_INT,
            transportType
        )
        engine.setOptionString(
            SpeechEngineDefines.PARAMS_KEY_ENGINE_NAME_STRING,
            SpeechEngineDefines.DIALOG_ENGINE
        )
        engine.setOptionString(SpeechEngineDefines.PARAMS_KEY_UID_STRING, ENGINE_UID)
        engine.setOptionString(
            SpeechEngineDefines.PARAMS_KEY_DIALOG_ADDRESS_STRING,
            targetAddress
        )
        engine.setOptionString(
            SpeechEngineDefines.PARAMS_KEY_DIALOG_URI_STRING,
            config.dialogUri
        )

        // Optional audio & logging configuration
        engine.setOptionString(
            SpeechEngineDefines.PARAMS_KEY_LOG_LEVEL_STRING,
            SpeechEngineDefines.LOG_LEVEL_WARN
        )
        engine.setOptionString(
            SpeechEngineDefines.PARAMS_KEY_RECORDER_TYPE_STRING,
            SpeechEngineDefines.RECORDER_TYPE_RECORDER
        )
        engine.setOptionBoolean(
            SpeechEngineDefines.PARAMS_KEY_DIALOG_ENABLE_PLAYER_BOOL,
            true
        )
        engine.setOptionBoolean(
            SpeechEngineDefines.PARAMS_KEY_DIALOG_ENABLE_RECORDER_AUDIO_CALLBACK_BOOL,
            true
        )
        engine.setOptionBoolean(
            SpeechEngineDefines.PARAMS_KEY_DIALOG_ENABLE_PLAYER_AUDIO_CALLBACK_BOOL,
            true
        )

        val aecPath = ensureAecModelFile(ctx)
        if (!aecPath.isNullOrEmpty()) {
            engine.setOptionBoolean(SpeechEngineDefines.PARAMS_KEY_ENABLE_AEC_BOOL, true)
            engine.setOptionString(SpeechEngineDefines.PARAMS_KEY_AEC_MODEL_PATH_STRING, aecPath)
        } else {
            engine.setOptionBoolean(SpeechEngineDefines.PARAMS_KEY_ENABLE_AEC_BOOL, false)
            FileLogger.w(TAG, "AEC model unavailable; software AEC disabled")
        }

        val initRet = engine.initEngine()
        if (initRet != SpeechEngineDefines.ERR_NO_ERROR) {
            FileLogger.e(TAG, "initEngine failed ret=$initRet")
            handleEngineErrorOnWorker(token, "引擎初始化失败（码 $initRet）")
            return
        }

        engine.setContext(ctx)
        engine.setListener(createListener(token))

        val tools = if (config.enableVehicleTools) {
            VoiceVehicleToolRegistry.buildToolsJsonArray(allowDoorLock = config.allowDoorLockTool)
        } else {
            null
        }
        val sessionCreateJson = SeeduplexProtocol.buildSessionCreatePayload(
            sessionId = sessionId,
            config = config,
            tools = tools
        )

        val startRet = engine.sendDirective(
            SpeechEngineDefines.DIRECTIVE_START_ENGINE,
            sessionCreateJson
        )
        if (startRet != SpeechEngineDefines.ERR_NO_ERROR) {
            FileLogger.e(TAG, "DIRECTIVE_START_ENGINE failed ret=$startRet")
            handleEngineErrorOnWorker(token, "启动语音会话失败（码 $startRet）")
            return
        }

        engineRunning = true
        resetIdleTimer()
        FileLogger.i(
            TAG,
            "Voice session start directive sent session=$sessionId" +
                " transport=${if (config.useQuicTransport) "QUIC" else "WS"}" +
                " address=$targetAddress uri=${config.dialogUri}" +
                " key=${VoiceAssistantConfigStore.maskedApiKey(apiKey)}" +
                " tools=${config.enableVehicleTools}"
        )
    }

    private fun handleVoiceServiceErrorOnWorker(token: Int, code: String?, message: String?) {
        if (token != sessionToken.get()) return
        val config = activeConfig
        val ctx = appContext
        if (config != null && ctx != null && config.useQuicTransport &&
            VoiceErrorFormatter.isTransportFailure(code, message)
        ) {
            val fallbackToken = token + 1
            if (!sessionToken.compareAndSet(token, fallbackToken)) return
            val fallbackConfig = config.copy(
                useQuicTransport = false,
                dialogAddress = VoiceAssistantConfig.DEFAULT_DIALOG_ADDRESS
            )
            FileLogger.w(TAG, "QUIC failed, falling back to WebSocket code=${code.orEmpty()}")
            startSessionOnWorker(
                ctx = ctx,
                config = fallbackConfig,
                apiKey = config.effectiveApiKey(),
                token = fallbackToken,
                statusDetail = "QUIC 通道连接失败，已切换 WebSocket，正在重连…"
            )
            return
        }
        handleEngineErrorOnWorker(token, VoiceErrorFormatter.format(code, message))
    }

    private fun stopSessionOnWorker(reason: String, closingToken: Int) {
        if (closingToken != sessionToken.get()) return
        mainHandler.removeCallbacks(idleTimeoutRunnable)
        mainHandler.removeCallbacks(fallbackCloseRunnable)
        val wasPendingClose = pendingCloseAfterReply
        pendingCloseAfterReply = false
        val postReplyActions = pendingPostReplyActions.toList()
        clearPendingPostReplyState()
        val deferredActions = buildList {
            if (wasPendingClose && pendingPostCloseActions.isNotEmpty()) {
                addAll(pendingPostCloseActions)
            }
            if (postReplyActions.isNotEmpty()) {
                addAll(postReplyActions)
            }
        }
        pendingPostCloseActions.clear()
        currentToken = 0

        destroyEngineInternal()
        abandonAudioFocus()

        if (deferredActions.isNotEmpty()) {
            workerHandler.postDelayed({
                if (closingToken != sessionToken.get()) return@postDelayed
                deferredActions.forEach { action ->
                    runCatching { action() }
                        .onFailure { error ->
                            FileLogger.w(TAG, "Post-close action failed: ${error.message}")
                        }
                }
            }, POST_CLOSE_ACTION_DELAY_MS)
        }

        publishSnapshot(
            VoiceUiSnapshot(
                state = VoiceSessionState.IDLE,
                statusDetail = reason,
                sessionId = lastSessionId,
                logId = lastLogId
            )
        )
        FileLogger.i(TAG, "Voice session stopped reason=$reason")
    }

    private fun destroyEngineInternal() {
        val engine = speechEngine
        speechEngine = null
        val wasRunning = engineRunning
        engineRunning = false
        if (engine != null) {
            if (wasRunning) {
                runCatching {
                    engine.sendDirective(
                        SpeechEngineDefines.DIRECTIVE_SYNC_STOP_ENGINE,
                        SeeduplexProtocol.buildSessionClosePayload()
                    )
                }.onFailure { error ->
                    FileLogger.w(TAG, "SYNC_STOP_ENGINE failed: ${error.message}")
                }
            }
            runCatching {
                engine.destroyEngine()
            }.onFailure { error ->
                FileLogger.w(TAG, "destroyEngine failed: ${error.message}")
            }
        }
    }

    private fun handleEngineErrorOnWorker(token: Int, detail: String) {
        if (token != sessionToken.get()) return
        mainHandler.removeCallbacks(idleTimeoutRunnable)
        mainHandler.removeCallbacks(fallbackCloseRunnable)
        pendingCloseAfterReply = false
        pendingPostCloseActions.clear()
        clearPendingPostReplyState()
        destroyEngineInternal()
        abandonAudioFocus()
        publishSnapshot(
            VoiceUiSnapshot(
                state = VoiceSessionState.ERROR,
                statusDetail = detail,
                sessionId = lastSessionId,
                logId = lastLogId
            )
        )
    }

    private fun createListener(token: Int): SpeechEngine.SpeechListener {
        return object : SpeechEngine.SpeechListener {
            override fun onSpeechMessage(type: Int, data: ByteArray?, len: Int) {
                if (type == SpeechEngineDefines.MESSAGE_TYPE_DIALOG_RECORDER_AUDIO ||
                    type == SpeechEngineDefines.MESSAGE_TYPE_DIALOG_PLAYER_AUDIO
                ) {
                    if (token == sessionToken.get() && data != null && len >= 2) {
                        handleAudioAmplitudeFast(type, data, len)
                    }
                    return
                }
                val payload = if (data != null && len > 0) {
                    String(data, 0, len.coerceAtMost(data.size), StandardCharsets.UTF_8)
                } else {
                    ""
                }
                // Never call SDK directives synchronously on the callback thread.
                workerHandler.post {
                    handleSpeechMessageOnWorker(token, type, payload)
                }
            }

            override fun onSpeechLogid(logid: String?) {
                if (!logid.isNullOrBlank()) {
                    lastLogId = logid
                    FileLogger.d(TAG, "SDK logid=$logid")
                }
            }
        }
    }

    private fun handleSpeechMessageOnWorker(token: Int, type: Int, payload: String) {
        if (token != sessionToken.get()) return
        when (type) {
            SpeechEngineDefines.MESSAGE_TYPE_ENGINE_START -> {
                FileLogger.i(TAG, "Callback ENGINE_START")
                engineRunning = true
            }
            SpeechEngineDefines.MESSAGE_TYPE_ENGINE_STOP -> {
                FileLogger.i(TAG, "Callback ENGINE_STOP")
                if (currentSnapshot.state != VoiceSessionState.ERROR) {
                    stopSessionOnWorker("", sessionToken.incrementAndGet())
                }
            }
            SpeechEngineDefines.MESSAGE_TYPE_ENGINE_ERROR -> {
                FileLogger.e(TAG, "Callback ENGINE_ERROR payload=${payload.take(500)}")
                handleVoiceServiceErrorOnWorker(token, "", payload)
            }
            SpeechEngineDefines.MESSAGE_TYPE_DIALOG_DOWNLINK_EVENT -> {
                handleDownlinkEventOnWorker(token, payload)
            }
            else -> Unit
        }
    }

    private fun handleDownlinkEventOnWorker(token: Int, payload: String) {
        if (token != sessionToken.get()) return
        when (val event = SeeduplexProtocol.parseDownlinkEvent(payload)) {
            is SeeduplexDownlinkEvent.SessionCreated -> {
                if (event.sessionId.isNotEmpty()) lastSessionId = event.sessionId
                if (event.logId.isNotEmpty()) lastLogId = event.logId
                FileLogger.i(TAG, "session.created id=$lastSessionId logId=$lastLogId")
                updateSnapshot {
                    it.copy(
                        state = VoiceSessionState.LISTENING,
                        statusDetail = "",
                        sessionId = lastSessionId,
                        logId = lastLogId
                    )
                }
                resetIdleTimer()
                val cfg = activeConfig
                if (cfg != null && cfg.enableGreeting && cfg.greetingText.isNotBlank()) {
                    val greetJson = SeeduplexProtocol.buildSpeechTextCommitPayload(cfg.greetingText)
                    speechEngine?.sendDirective(
                        SpeechEngineDefines.DIRECTIVE_SEND_UPLINK_EVENT,
                        greetJson
                    )
                    lastConfirmedAssistantText = cfg.greetingText
                    updateSnapshot { it.copy(assistantText = cfg.greetingText) }
                }
            }
            is SeeduplexDownlinkEvent.SessionClosed -> {
                FileLogger.i(TAG, "session.closed received")
                stopSessionOnWorker("", sessionToken.incrementAndGet())
            }
            is SeeduplexDownlinkEvent.AsrStarted -> {
                userDraftBuffer.setLength(0)
                resetIdleTimer()
            }
            is SeeduplexDownlinkEvent.AsrDelta -> {
                // Seeduplex ASR delta contains the current utterance text snapshot.
                userDraftBuffer.setLength(0)
                userDraftBuffer.append(event.text)
                updateSnapshot { it.copy(userText = event.text) }
                resetIdleTimer()
            }
            is SeeduplexDownlinkEvent.AsrCompleted -> {
                val text = event.transcript.ifEmpty { userDraftBuffer.toString() }
                userDraftBuffer.setLength(0)
                lastConfirmedUserText = text
                if (text.isNotEmpty()) {
                    updateSnapshot { it.copy(userText = text) }
                }
                resetIdleTimer()
            }
            is SeeduplexDownlinkEvent.AsrFailed -> {
                FileLogger.w(TAG, "ASR failed: ${event.message}")
            }
            is SeeduplexDownlinkEvent.AssistantTextDelta -> {
                assistantDraftBuffer.append(event.delta)
                updateSnapshot {
                    it.copy(
                        state = VoiceSessionState.SPEAKING,
                        assistantText = assistantDraftBuffer.toString()
                    )
                }
                resetIdleTimer()
            }
            is SeeduplexDownlinkEvent.AssistantTextDone -> {
                val finalText = event.text.ifEmpty { assistantDraftBuffer.toString() }
                assistantDraftBuffer.setLength(0)
                lastConfirmedAssistantText = finalText
                if (finalText.isNotEmpty()) {
                    updateSnapshot { it.copy(assistantText = finalText) }
                }
                resetIdleTimer()
            }
            is SeeduplexDownlinkEvent.AssistantAudioStarted -> {
                assistantDraftBuffer.setLength(0)
                updateSnapshot { it.copy(state = VoiceSessionState.SPEAKING) }
                resetIdleTimer()
            }
            is SeeduplexDownlinkEvent.AssistantAudioDone -> {
                if (pendingCloseAfterReply) {
                    mainHandler.removeCallbacks(fallbackCloseRunnable)
                    mainHandler.postDelayed({
                        if (isTokenActive(token) && pendingCloseAfterReply) {
                            stopSession("对话已结束")
                        }
                    }, END_SESSION_AUDIO_DELAY_MS)
                } else {
                    updateSnapshot {
                        it.copy(
                            state = VoiceSessionState.LISTENING,
                            statusDetail = ""
                        )
                    }
                    resetIdleTimer()
                    if (pendingReleaseAudioFocusAfterReply || pendingPostReplyActions.isNotEmpty()) {
                        workerHandler.removeCallbacks(fallbackPostReplyRunnable)
                        pendingPostReplyRunnable?.let { workerHandler.removeCallbacks(it) }
                        val runnable = Runnable {
                            pendingPostReplyRunnable = null
                            if (isTokenActive(token) && !pendingCloseAfterReply) {
                                flushPendingPostReplyOnWorker(token)
                            }
                        }
                        pendingPostReplyRunnable = runnable
                        workerHandler.postDelayed(runnable, POST_REPLY_AUDIO_DELAY_MS)
                    }
                }
            }
            is SeeduplexDownlinkEvent.FunctionCallRequested -> {
                handleFunctionCalls(token, event.items)
            }
            is SeeduplexDownlinkEvent.ResponseCanceled -> {
                assistantDraftBuffer.setLength(0)
                updateSnapshot { it.copy(state = VoiceSessionState.LISTENING) }
                resetIdleTimer()
                if (!pendingCloseAfterReply && (pendingReleaseAudioFocusAfterReply || pendingPostReplyActions.isNotEmpty())) {
                    flushPendingPostReplyOnWorker(token)
                }
            }
            is SeeduplexDownlinkEvent.ErrorEvent -> {
                FileLogger.e(TAG, "Downlink error code=${event.code} msg=${event.message}")
                handleVoiceServiceErrorOnWorker(token, event.code, event.message)
            }
            is SeeduplexDownlinkEvent.SessionUpdated,
            is SeeduplexDownlinkEvent.ResponseDone,
            is SeeduplexDownlinkEvent.Unknown -> Unit
        }
    }

    private fun handleFunctionCalls(token: Int, calls: List<VoiceToolCallRequest>) {
        if (calls.isEmpty()) return
        val ctx = appContext ?: return
        val allowDoorLock = activeConfig?.allowDoorLockTool == true
        FileLogger.i(TAG, "Function calls requested count=${calls.size} names=${calls.map { it.name }}")

        updateSnapshot {
            it.copy(
                state = VoiceSessionState.TOOL_EXECUTING,
                statusDetail = "正在执行指令…"
            )
        }
        resetIdleTimer()

        toolExecutor.execute {
            val executor = VoiceVehicleToolExecutor(BydVehicleControlBackend(ctx))
            val outcomes = calls.map { call ->
                runCatching { executor.execute(call, allowDoorLock) }
                    .getOrElse { error ->
                        FileLogger.e(TAG, "Tool execution crashed name=${call.name}", error)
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

            val allOk = outcomes.all { it.ok }
            val badgeText = outcomes.joinToString(" · ") { it.badgeText }
            val shouldClose = outcomes.any { it.shouldCloseSessionAfterReply }
            val postCloseActions = outcomes.mapNotNull { it.postCloseAction }
            val shouldReleaseFocus = outcomes.any { it.shouldReleaseAudioFocusAfterReply }
            val postReplyActions = outcomes.mapNotNull { it.postReplyAction }
            val payload = SeeduplexProtocol.buildToolOutputCreatePayload(outcomes.map { it.output })

            workerHandler.post {
                if (token != sessionToken.get()) return@post
                updateSnapshot {
                    it.copy(
                        toolBadgeText = badgeText,
                        toolBadgeOk = allOk,
                        statusDetail = if (allOk) "" else badgeText
                    )
                }
                if (shouldClose) {
                    clearPendingPostReplyState()
                    pendingCloseAfterReply = true
                    if (postCloseActions.isNotEmpty()) {
                        pendingPostCloseActions.addAll(postCloseActions)
                    }
                    if (postReplyActions.isNotEmpty()) {
                        pendingPostCloseActions.addAll(postReplyActions)
                    }
                    mainHandler.removeCallbacks(fallbackCloseRunnable)
                    mainHandler.postDelayed(fallbackCloseRunnable, END_SESSION_FALLBACK_MS)
                } else if (shouldReleaseFocus || postReplyActions.isNotEmpty()) {
                    pendingReleaseAudioFocusAfterReply = pendingReleaseAudioFocusAfterReply || shouldReleaseFocus
                    if (postReplyActions.isNotEmpty()) {
                        pendingPostReplyActions.addAll(postReplyActions)
                    }
                    workerHandler.removeCallbacks(fallbackPostReplyRunnable)
                    workerHandler.postDelayed(fallbackPostReplyRunnable, END_SESSION_FALLBACK_MS)
                }
                val engine = speechEngine
                if (engine != null && engineRunning) {
                    val ret = engine.sendDirective(
                        SpeechEngineDefines.DIRECTIVE_SEND_UPLINK_EVENT,
                        payload
                    )
                    FileLogger.i(TAG, "Sent tool outputs count=${outcomes.size} ret=$ret")
                }
            }
        }
    }

    private fun ensureAecModelFile(context: Context): String? {
        return try {
            val outFile = File(context.filesDir, AEC_FILE_SUBPATH)
            if (outFile.exists() && outFile.length() > 0L) {
                return outFile.absolutePath
            }
            outFile.parentFile?.mkdirs()
            context.assets.open(AEC_ASSET_NAME).use { input ->
                outFile.outputStream().use { output ->
                    input.copyTo(output)
                }
            }
            if (outFile.length() > 0L) {
                FileLogger.i(TAG, "Extracted AEC model bytes=${outFile.length()}")
                outFile.absolutePath
            } else {
                null
            }
        } catch (error: Exception) {
            FileLogger.e(TAG, "Failed to extract AEC model", error)
            null
        }
    }

    private fun requestAudioFocus(ctx: Context) {
        val manager = ctx.getSystemService(Context.AUDIO_SERVICE) as? AudioManager ?: return
        audioManager = manager
        val attrs = AudioAttributes.Builder()
            .setUsage(AudioAttributes.USAGE_ASSISTANT)
            .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH)
            .build()
        val req = AudioFocusRequest.Builder(AudioManager.AUDIOFOCUS_GAIN_TRANSIENT_EXCLUSIVE)
            .setAudioAttributes(attrs)
            .setAcceptsDelayedFocusGain(false)
            .setOnAudioFocusChangeListener { /* keep simple */ }
            .build()
        audioFocusRequest = req
        runCatching { manager.requestAudioFocus(req) }
    }

    private fun clearPendingPostReplyState() {
        workerHandler.removeCallbacks(fallbackPostReplyRunnable)
        pendingPostReplyRunnable?.let { workerHandler.removeCallbacks(it) }
        pendingPostReplyRunnable = null
        pendingReleaseAudioFocusAfterReply = false
        pendingPostReplyActions.clear()
    }

    private fun flushPendingPostReplyOnWorker(token: Int) {
        if (!isTokenActive(token)) return
        workerHandler.removeCallbacks(fallbackPostReplyRunnable)
        pendingPostReplyRunnable?.let { workerHandler.removeCallbacks(it) }
        pendingPostReplyRunnable = null

        val shouldReleaseFocus = pendingReleaseAudioFocusAfterReply
        pendingReleaseAudioFocusAfterReply = false
        val actions = if (pendingPostReplyActions.isNotEmpty()) {
            pendingPostReplyActions.toList()
        } else {
            emptyList()
        }
        pendingPostReplyActions.clear()

        if (shouldReleaseFocus) {
            abandonAudioFocus()
            FileLogger.i(TAG, "Released audio focus after reply while keeping voice session active")
        }
        if (actions.isNotEmpty()) {
            val delayMs = if (shouldReleaseFocus) POST_CLOSE_ACTION_DELAY_MS else 0L
            workerHandler.postDelayed({
                if (sessionToken.get() != token && currentToken != 0) return@postDelayed
                actions.forEach { action ->
                    runCatching { action() }
                        .onFailure { error ->
                            FileLogger.w(TAG, "Post-reply action failed: ${error.message}")
                        }
                }
            }, delayMs)
        }
    }

    private fun abandonAudioFocus() {
        val manager = audioManager ?: return
        val req = audioFocusRequest ?: return
        runCatching { manager.abandonAudioFocusRequest(req) }
        audioFocusRequest = null
    }

    private fun resetIdleTimer() {
        val timeoutMs = (activeConfig?.clampedIdleTimeoutSeconds()
            ?: VoiceAssistantConfig.DEFAULT_IDLE_TIMEOUT_SECONDS) * 1000L
        mainHandler.removeCallbacks(idleTimeoutRunnable)
        if (isSessionActive()) {
            mainHandler.postDelayed(idleTimeoutRunnable, timeoutMs)
        }
    }

    private fun isTokenActive(token: Int): Boolean {
        return token != 0 && token == sessionToken.get()
    }

    private fun updateSnapshot(transform: (VoiceUiSnapshot) -> VoiceUiSnapshot) {
        publishSnapshot(transform(currentSnapshot))
    }

    private fun publishSnapshot(snapshot: VoiceUiSnapshot) {
        currentSnapshot = snapshot
        FloatVoiceBallManager.updateState(snapshot.state)
        mainHandler.post {
            listeners.forEach { it.onSnapshotChanged(snapshot) }
        }
    }

    /**
     * Computes a lightweight normalized RMS level (0f..1f) directly from PCM 16-bit LE bytes
     * without allocating strings or touching the worker queue.
     */
    private fun handleAudioAmplitudeFast(type: Int, data: ByteArray, len: Int) {
        if (amplitudeListeners.isEmpty()) return
        val currentState = currentSnapshot.state
        val isPlayerFrame = type == SpeechEngineDefines.MESSAGE_TYPE_DIALOG_PLAYER_AUDIO
        if (isPlayerFrame && currentState != VoiceSessionState.SPEAKING) return
        if (!isPlayerFrame && currentState != VoiceSessionState.LISTENING) return

        val now = SystemClock.elapsedRealtime()
        val prev = lastAmplitudeDispatchAt.get()
        if (now - prev < AMPLITUDE_DISPATCH_INTERVAL_MS) return
        if (!lastAmplitudeDispatchAt.compareAndSet(prev, now)) return

        val safeLen = len.coerceAtMost(data.size)
        var sumSquares = 0.0
        var count = 0
        // Sample every 4th 16-bit sample (stride = 8 bytes) to keep CPU negligible.
        var i = 0
        while (i + 1 < safeLen) {
            val lo = data[i].toInt() and 0xFF
            val hi = data[i + 1].toInt()
            val sample = (hi shl 8) or lo
            sumSquares += sample.toDouble() * sample.toDouble()
            count++
            i += 8
        }
        if (count == 0) return
        val rms = sqrt(sumSquares / count) / 32768.0
        // Boost typical speech RMS (~0.02..0.25) into visually expressive 0..1 range.
        val normalized = (rms * 4.5).toFloat().coerceIn(0f, 1f)
        mainHandler.post {
            amplitudeListeners.forEach { it.onAmplitude(normalized) }
        }
    }
}
