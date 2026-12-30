package com.hubery.byd.auto.voice

import android.Manifest
import android.annotation.SuppressLint
import android.content.Context
import android.content.pm.PackageManager
import android.graphics.Color
import android.graphics.PixelFormat
import android.os.Handler
import android.os.Looper
import android.provider.Settings
import android.view.ContextThemeWrapper
import android.view.Gravity
import android.view.LayoutInflater
import android.view.View
import android.view.WindowManager
import android.widget.TextView
import android.widget.Toast
import androidx.core.content.ContextCompat
import com.hubery.byd.auto.R
import com.hubery.byd.auto.manager.PermissionAutoGrantManager
import com.hubery.byd.auto.util.FileLogger

/**
 * Full-width, borderless bottom-edge glowing audio-wave overlay anchored directly above the nav bar,
 * plus a separate subtitle window whose position is decided by [VoiceSubtitlePlacement]
 * (follows the floating ball when it is showing, otherwise the 9-grid anchor from settings).
 * Automatically fades out when the session returns to IDLE or shortly after an ERROR.
 */
@SuppressLint("StaticFieldLeak")
object FloatVoiceAssistantManager {

    private const val TAG = "FloatVoiceAssistant"
    private const val ERROR_AUTO_DISMISS_MS = 3_500L
    private const val FADE_IN_MS = 200L
    private const val FADE_OUT_MS = 240L

    /** 字幕离屏幕左右边缘的最小距离（九宫格左右两列 / 跟随悬浮球时的夹边） */
    private const val SUBTITLE_SIDE_MARGIN_DP = 16
    /** 九宫格顶行：再往下留一点，别贴着状态栏安全区 */
    private const val SUBTITLE_TOP_GAP_DP = 8
    /** 九宫格底行：与历史位置一致，药丸在音波条上再内缩 16dp */
    private const val SUBTITLE_BOTTOM_INSET_DP = 16
    /** 跟随悬浮球时字幕与球之间的间距 */
    private const val SUBTITLE_BALL_GAP_DP = 8

    private val handler = Handler(Looper.getMainLooper())

    private var windowManager: WindowManager? = null
    private var rootView: View? = null
    private var waveView: VoiceWaveView? = null
    private var tvToolBadge: TextView? = null
    private var tvSubtitle: TextView? = null
    private var subtitleView: View? = null
    private var subtitleParams: WindowManager.LayoutParams? = null
    private var appContext: Context? = null
    private var isDismissing: Boolean = false
    private var hasEnteredActiveSession: Boolean = false

    @Volatile
    var isShowing: Boolean = false
        private set

    private val autoDismissErrorRunnable = Runnable {
        if (isShowing) {
            FileLogger.i(TAG, "Auto-dismissing voice overlay after error/notice")
            fadeOutAndHide()
        }
    }

    private val stateListener = DoubaoVoiceEngineManager.StateListener { snapshot ->
        if (isShowing) {
            renderSnapshot(snapshot)
        }
    }

    private val amplitudeListener = DoubaoVoiceEngineManager.AmplitudeListener { level ->
        if (isShowing) {
            waveView?.setAmplitude(level)
        }
    }

    /** 悬浮球拖动 / 贴边 / 显示隐藏时，字幕跟着重排 */
    private val ballPositionListener: () -> Unit = { relayoutSubtitle() }

    fun toggle(context: Context) {
        val ctx = context.applicationContext
        if (Looper.myLooper() != Looper.getMainLooper()) {
            handler.post { toggle(ctx) }
            return
        }
        if (isShowing || DoubaoVoiceEngineManager.isSessionActive()) {
            dismissAndStop()
        } else {
            showAndStart(ctx)
        }
    }

    fun showAndStart(context: Context) {
        val ctx = context.applicationContext
        if (Looper.myLooper() != Looper.getMainLooper()) {
            handler.post { showAndStart(ctx) }
            return
        }
        appContext = ctx
        handler.removeCallbacks(autoDismissErrorRunnable)
        hasEnteredActiveSession = false
        isDismissing = false

        if (!Settings.canDrawOverlays(ctx)) {
            Toast.makeText(ctx, "请先授予悬浮窗权限以呼出豆包语音", Toast.LENGTH_SHORT).show()
            return
        }

        if (!showOverlay(ctx)) {
            return
        }

        val config = VoiceAssistantConfigStore.load(ctx)
        applyWaveStyle(config.waveStyle)
        val hasKey = config.effectiveApiKey().isNotEmpty()
        val hasMic = ContextCompat.checkSelfPermission(
            ctx,
            Manifest.permission.RECORD_AUDIO
        ) == PackageManager.PERMISSION_GRANTED

        if (!hasKey) {
            renderBriefNotice(ctx.getString(R.string.voice_hint_need_key))
            return
        }

        if (!hasMic) {
            PermissionAutoGrantManager.startAutoGrantProcess(ctx)
            renderBriefNotice(ctx.getString(R.string.voice_hint_need_mic))
            return
        }

        DoubaoVoiceEngineManager.startSession(ctx)
    }

    fun dismissAndStop() {
        if (Looper.myLooper() != Looper.getMainLooper()) {
            handler.post { dismissAndStop() }
            return
        }
        handler.removeCallbacks(autoDismissErrorRunnable)
        DoubaoVoiceEngineManager.stopSession("")
        fadeOutAndHide()
    }

    fun applyWaveStyle(style: VoiceWaveStyle) {
        if (Looper.myLooper() != Looper.getMainLooper()) {
            handler.post { applyWaveStyle(style) }
            return
        }
        waveView?.setWaveStyle(style)
    }

    private fun showOverlay(ctx: Context): Boolean {
        if (isShowing) {
            rootView?.animate()?.cancel()
            rootView?.alpha = 1f
            subtitleView?.animate()?.cancel()
            subtitleView?.alpha = 1f
            return true
        }
        return try {
            val themedContext = ContextThemeWrapper(ctx, R.style.Theme_Hubery_Car)
            val inflater = LayoutInflater.from(themedContext)
            val view = inflater.inflate(R.layout.layout_float_voice_assistant, null)
            val subtitle = inflater.inflate(R.layout.layout_float_voice_subtitle, null)
            bindViews(view, subtitle)

            val bottomMarginPx = computeBottomMarginPx(ctx)
            val params = WindowManager.LayoutParams(
                WindowManager.LayoutParams.MATCH_PARENT,
                WindowManager.LayoutParams.WRAP_CONTENT,
                WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
                WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
                    WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN,
                PixelFormat.TRANSLUCENT
            ).apply {
                gravity = Gravity.BOTTOM or Gravity.FILL_HORIZONTAL
                y = bottomMarginPx
                x = 0
                windowAnimations = 0
            }

            val wm = ctx.getSystemService(Context.WINDOW_SERVICE) as WindowManager
            windowManager = wm
            rootView = view
            view.alpha = 0f
            wm.addView(view, params)

            val subtitleLayoutParams = WindowManager.LayoutParams(
                WindowManager.LayoutParams.WRAP_CONTENT,
                WindowManager.LayoutParams.WRAP_CONTENT,
                WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
                WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
                    WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN,
                PixelFormat.TRANSLUCENT
            ).apply {
                windowAnimations = 0
            }
            subtitleView = subtitle
            subtitleParams = subtitleLayoutParams
            applySubtitlePlacement(subtitle, subtitleLayoutParams, force = true)
            subtitle.alpha = 0f
            wm.addView(subtitle, subtitleLayoutParams)

            // 音波条和字幕都是会话开始后才加的窗口，会盖住悬浮球；球被盖住就拖不动、
            // "字幕跟随球"也就无从谈起。所以两个窗口都加完后，再把球提到最上层。
            FloatVoiceBallManager.bringToTop()

            isShowing = true
            FloatVoiceBallManager.addPositionListener(ballPositionListener)

            view.animate()
                .alpha(1f)
                .setDuration(FADE_IN_MS)
                .start()
            subtitle.animate()
                .alpha(1f)
                .setDuration(FADE_IN_MS)
                .start()

            DoubaoVoiceEngineManager.addListener(stateListener)
            DoubaoVoiceEngineManager.addAmplitudeListener(amplitudeListener)
            waveView?.setWaveStyle(VoiceAssistantConfigStore.load(ctx).waveStyle)
            renderSnapshot(DoubaoVoiceEngineManager.currentSnapshot)
            FileLogger.i(TAG, "Glowing voice wave overlay shown bottomMargin=$bottomMarginPx")
            true
        } catch (error: Exception) {
            FileLogger.e(TAG, "Failed to show voice wave overlay", error)
            // 两个窗口任何一个加失败都要把已加上去的摘掉，否则会留下一条点不掉的音波条
            val wm = windowManager
            listOfNotNull(subtitleView, rootView).forEach { attached ->
                if (attached.parent != null) {
                    runCatching { wm?.removeViewImmediate(attached) }
                }
            }
            FloatVoiceBallManager.removePositionListener(ballPositionListener)
            clearReferences()
            false
        }
    }

    private fun fadeOutAndHide() {
        val view = rootView
        if (view == null || !isShowing) {
            hideOverlayImmediate()
            return
        }
        if (isDismissing) return
        isDismissing = true
        handler.removeCallbacks(autoDismissErrorRunnable)
        view.animate().cancel()
        subtitleView?.animate()?.cancel()
        view.animate()
            .alpha(0f)
            .setDuration(FADE_OUT_MS)
            .withEndAction { hideOverlayImmediate() }
            .start()
        subtitleView
            ?.takeIf { it.parent != null }
            ?.animate()
            ?.alpha(0f)
            ?.setDuration(FADE_OUT_MS)
            ?.start()
    }

    private fun hideOverlayImmediate() {
        handler.removeCallbacks(autoDismissErrorRunnable)
        DoubaoVoiceEngineManager.removeListener(stateListener)
        DoubaoVoiceEngineManager.removeAmplitudeListener(amplitudeListener)
        FloatVoiceBallManager.removePositionListener(ballPositionListener)
        val wm = windowManager
        listOfNotNull(subtitleView, rootView).forEach { view ->
            if (view.parent != null) {
                runCatching { wm?.removeViewImmediate(view) }
                    .onFailure { runCatching { wm?.removeView(view) } }
            }
        }
        isShowing = false
        isDismissing = false
        hasEnteredActiveSession = false
        clearReferences()
    }

    private fun bindViews(root: View, subtitle: View) {
        waveView = root.findViewById(R.id.voice_wave_view)
        tvToolBadge = subtitle.findViewById(R.id.tv_voice_tool_badge)
        tvSubtitle = subtitle.findViewById(R.id.tv_voice_subtitle)

        // Tap anywhere on the wave strip or the subtitle to stop & dismiss cleanly (no cluttered buttons).
        val dismiss = View.OnClickListener { dismissAndStop() }
        root.setOnClickListener(dismiss)
        subtitle.setOnClickListener(dismiss)
    }

    private fun renderBriefNotice(message: String) {
        waveView?.setSessionState(VoiceSessionState.ERROR)
        tvToolBadge?.visibility = View.GONE
        tvSubtitle?.text = message
        tvSubtitle?.setTextColor(Color.parseColor("#FFC66D"))
        relayoutSubtitle()
        handler.removeCallbacks(autoDismissErrorRunnable)
        handler.postDelayed(autoDismissErrorRunnable, ERROR_AUTO_DISMISS_MS)
    }

    private fun renderSnapshot(snapshot: VoiceUiSnapshot) {
        val ctx = appContext ?: return

        when (snapshot.state) {
            VoiceSessionState.CONNECTING,
            VoiceSessionState.LISTENING,
            VoiceSessionState.SPEAKING,
            VoiceSessionState.TOOL_EXECUTING -> {
                hasEnteredActiveSession = true
                handler.removeCallbacks(autoDismissErrorRunnable)
                isDismissing = false
                rootView?.alpha = 1f
                subtitleView?.alpha = 1f
            }
            VoiceSessionState.IDLE -> {
                // Auto-dismiss smoothly once the session finishes or is closed.
                if (hasEnteredActiveSession) {
                    fadeOutAndHide()
                    return
                }
            }
            VoiceSessionState.ERROR -> {
                waveView?.setSessionState(VoiceSessionState.ERROR)
                tvToolBadge?.visibility = View.GONE
                tvSubtitle?.text = snapshot.statusDetail.ifBlank { ctx.getString(R.string.voice_status_error) }
                tvSubtitle?.setTextColor(Color.parseColor("#FF8E97"))
                relayoutSubtitle()
                handler.removeCallbacks(autoDismissErrorRunnable)
                handler.postDelayed(autoDismissErrorRunnable, ERROR_AUTO_DISMISS_MS)
                return
            }
        }

        waveView?.setSessionState(snapshot.state)

        if (snapshot.toolBadgeText.isNotBlank()) {
            tvToolBadge?.visibility = View.VISIBLE
            tvToolBadge?.text = if (snapshot.toolBadgeOk) "✓ ${snapshot.toolBadgeText}" else "! ${snapshot.toolBadgeText}"
            tvToolBadge?.setTextColor(
                Color.parseColor(if (snapshot.toolBadgeOk) "#7CEAC7" else "#FFC66D")
            )
            tvToolBadge?.setBackgroundResource(
                if (snapshot.toolBadgeOk) R.drawable.bg_voice_action_chip else R.drawable.bg_cockpit_pill_amber
            )
        } else {
            tvToolBadge?.visibility = View.GONE
        }

        val subtitle = when {
            snapshot.state == VoiceSessionState.CONNECTING ->
                ctx.getString(R.string.voice_status_connecting)
            snapshot.state == VoiceSessionState.TOOL_EXECUTING ->
                ctx.getString(R.string.voice_status_tool_executing)
            snapshot.state == VoiceSessionState.SPEAKING && snapshot.assistantText.isNotBlank() ->
                snapshot.assistantText
            snapshot.state == VoiceSessionState.LISTENING && snapshot.isMuted ->
                ctx.getString(R.string.voice_status_muted)
            snapshot.state == VoiceSessionState.LISTENING && snapshot.userText.isNotBlank() ->
                snapshot.userText
            snapshot.assistantText.isNotBlank() ->
                snapshot.assistantText
            snapshot.state == VoiceSessionState.LISTENING ->
                ctx.getString(R.string.voice_status_listening)
            else -> ctx.getString(R.string.voice_status_connecting)
        }
        tvSubtitle?.text = subtitle
        tvSubtitle?.setTextColor(
            when (snapshot.state) {
                VoiceSessionState.SPEAKING -> Color.parseColor("#E6FFF6")
                VoiceSessionState.TOOL_EXECUTING -> Color.parseColor("#CFEAFF")
                else -> Color.WHITE
            }
        )
        // 跟随悬浮球时字幕高度会随文字行数变化，每次文案更新后重新落点
        relayoutSubtitle()
    }

    /**
     * 按当前状态重算字幕落点：悬浮球显示中就跟随球，否则按设置页九宫格。
     * 文字变化、球拖动、球显示/隐藏都会走到这里；落点没变就不动窗口。
     */
    private fun relayoutSubtitle() {
        val view = subtitleView ?: return
        val params = subtitleParams ?: return
        if (!isShowing) return
        applySubtitlePlacement(view, params, force = false)
    }

    private fun applySubtitlePlacement(
        view: View,
        params: WindowManager.LayoutParams,
        force: Boolean
    ) {
        val ctx = appContext ?: return
        val density = ctx.resources.displayMetrics.density
        val sideMarginPx = (SUBTITLE_SIDE_MARGIN_DP * density).toInt()
        val ballBounds = FloatVoiceBallManager.currentBounds().takeIf { FloatVoiceBallManager.isShowing }
        val placement: VoiceSubtitlePlacement.Placement = if (ballBounds != null) {
            val screenWidth = ctx.resources.displayMetrics.widthPixels
            // 跟随模式要先量出字幕当前尺寸（文字行数、角标显隐都会改变高度）
            view.measure(
                View.MeasureSpec.makeMeasureSpec(screenWidth, View.MeasureSpec.AT_MOST),
                View.MeasureSpec.makeMeasureSpec(0, View.MeasureSpec.UNSPECIFIED)
            )
            VoiceSubtitlePlacement.forBall(
                pillWidthPx = view.measuredWidth,
                pillHeightPx = view.measuredHeight,
                ballLeftPx = ballBounds.left,
                ballTopPx = ballBounds.top,
                ballSizePx = ballBounds.width(),
                screenWidthPx = screenWidth,
                topLimitPx = FloatVoiceBallManager.topLimitPx(ctx),
                bottomLimitPx = VoiceOverlayBounds.computeNavBarTopPx(ctx),
                gapPx = (SUBTITLE_BALL_GAP_DP * density).toInt(),
                sideMarginPx = sideMarginPx
            )
        } else {
            VoiceSubtitlePlacement.forGrid(
                anchor = VoiceAssistantConfigStore.load(ctx).subtitlePosition,
                sideMarginPx = sideMarginPx,
                topInsetPx = FloatVoiceBallManager.topLimitPx(ctx) +
                    (SUBTITLE_TOP_GAP_DP * density).toInt(),
                bottomInsetPx = computeBottomMarginPx(ctx) +
                    (SUBTITLE_BOTTOM_INSET_DP * density).toInt()
            )
        }

        if (!force &&
            params.gravity == placement.gravity &&
            params.x == placement.x &&
            params.y == placement.y
        ) {
            return
        }
        params.gravity = placement.gravity
        params.x = placement.x
        params.y = placement.y
        FileLogger.i(
            TAG,
            "Subtitle placed followBall=${ballBounds != null} gravity=${placement.gravity} " +
                "x=${placement.x} y=${placement.y}"
        )
        if (view.parent != null) {
            runCatching { windowManager?.updateViewLayout(view, params) }
        }
    }

    private fun computeBottomMarginPx(ctx: Context): Int {
        return VoiceOverlayBounds.computeBottomOverlayMarginPx(ctx)
    }

    private fun clearReferences() {
        rootView = null
        subtitleView = null
        subtitleParams = null
        windowManager = null
        waveView = null
        tvToolBadge = null
        tvSubtitle = null
    }
}
