package com.hubery.byd.auto.voice

import android.animation.ObjectAnimator
import android.animation.PropertyValuesHolder
import android.animation.ValueAnimator
import android.annotation.SuppressLint
import android.content.Context
import android.graphics.PixelFormat
import android.graphics.Rect
import android.os.Handler
import android.os.Looper
import android.provider.Settings
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.view.ViewConfiguration
import android.view.WindowManager
import android.view.animation.AccelerateDecelerateInterpolator
import android.view.animation.DecelerateInterpolator
import android.widget.FrameLayout
import android.widget.ImageView
import com.hubery.byd.auto.R
import com.hubery.byd.auto.util.FileLogger
import kotlin.math.abs

/**
 * Draggable, edge-snapping floating orb that invokes Doubao Voice without squeezing the bottom nav bar.
 */
@SuppressLint("StaticFieldLeak")
object FloatVoiceBallManager {

    private const val TAG = "FloatVoiceBall"
    private const val BALL_SIZE_DP = 72
    private const val ICON_SIZE_DP = 44
    private const val EDGE_MARGIN_DP = 6
    private const val TOP_SAFE_MARGIN_DP = 32
    private const val NAV_CLEARANCE_DP = 2
    private const val IDLE_ALPHA = 0.94f
    private const val ACTIVE_ALPHA = 1.0f

    private val handler = Handler(Looper.getMainLooper())
    private var windowManager: WindowManager? = null
    private var ballView: FrameLayout? = null
    private var iconView: ImageView? = null
    private var layoutParams: WindowManager.LayoutParams? = null
    private var pulseAnimator: ObjectAnimator? = null
    private var snapAnimator: ValueAnimator? = null
    private var lastRenderedState: VoiceSessionState? = null
    private var ballSizePx: Int = 0
    private val positionListeners = mutableListOf<() -> Unit>()

    @Volatile
    var isShowing: Boolean = false
        private set

    /** 当前悬浮球矩形，坐标系与其窗口一致（TOP|START）；未显示时为 null */
    fun currentBounds(): Rect? {
        val params = layoutParams ?: return null
        if (ballSizePx <= 0) return null
        return Rect(params.x, params.y, params.x + ballSizePx, params.y + ballSizePx)
    }

    /** 球允许到达的最上沿（避开状态栏），字幕跟随时作为上方安全边界 */
    fun topLimitPx(ctx: Context): Int = minY(ctx)

    /** 悬浮球位置变化（拖动、贴边动画、显示/隐藏）时回调；字幕用它跟随重排 */
    fun addPositionListener(listener: () -> Unit) {
        positionListeners.add(listener)
    }

    fun removePositionListener(listener: () -> Unit) {
        positionListeners.remove(listener)
    }

    /**
     * 把球重新加到最上层。字幕条 / 字幕是会话开始后才加的窗口，默认会盖住球；
     * 球被盖住就拖不动，字幕"跟随悬浮球"也就无从谈起，所以每次字幕出现时把球提到最上面。
     */
    fun bringToTop() {
        if (Looper.myLooper() != Looper.getMainLooper()) {
            handler.post { bringToTop() }
            return
        }
        val view = ballView ?: return
        val wm = windowManager ?: return
        val params = layoutParams ?: return
        if (view.parent == null) return
        runCatching { wm.removeViewImmediate(view) }
        runCatching { wm.addView(view, params) }
            .onFailure {
                FileLogger.e(TAG, "Failed to bring floating voice ball to top", it)
                isShowing = false
                clearReferences()
                // 球没了：让字幕按九宫格重新落点，别停在"跟随"坐标上
                notifyPositionChanged()
            }
    }

    private fun notifyPositionChanged() {
        positionListeners.toList().forEach { it() }
    }

    fun ensureShown(context: Context) {
        val ctx = context.applicationContext
        if (Looper.myLooper() != Looper.getMainLooper()) {
            handler.post { ensureShown(ctx) }
            return
        }
        val config = VoiceAssistantConfigStore.load(ctx)
        if (!config.showFloatingBall) {
            hide()
            return
        }
        if (!Settings.canDrawOverlays(ctx)) {
            return
        }
        show(ctx)
    }

    fun setEnabled(context: Context, enabled: Boolean) {
        if (enabled) {
            ensureShown(context)
        } else {
            hide()
        }
    }

    @SuppressLint("ClickableViewAccessibility")
    fun show(context: Context) {
        val ctx = context.applicationContext
        if (Looper.myLooper() != Looper.getMainLooper()) {
            handler.post { show(ctx) }
            return
        }
        if (isShowing) return
        if (!Settings.canDrawOverlays(ctx)) {
            return
        }

        try {
            val density = ctx.resources.displayMetrics.density
            val ballSizePx = (BALL_SIZE_DP * density).toInt()
            val iconSizePx = (ICON_SIZE_DP * density).toInt()
            val edgeMarginPx = (EDGE_MARGIN_DP * density).toInt()

            val container = FrameLayout(ctx).apply {
                setBackgroundResource(R.drawable.bg_voice_orb_idle)
                alpha = IDLE_ALPHA
                elevation = 10 * density
            }
            val icon = ImageView(ctx).apply {
                setImageResource(R.drawable.nav_voice_assistant_idle)
                scaleType = ImageView.ScaleType.FIT_CENTER
                contentDescription = ctx.getString(R.string.voice_title)
            }
            container.addView(
                icon,
                FrameLayout.LayoutParams(iconSizePx, iconSizePx, Gravity.CENTER)
            )

            val metrics = ctx.resources.displayMetrics
            val savedPos = VoiceAssistantConfigStore.loadBallPosition(ctx)
            val defaultY = maxY(ctx, ballSizePx)
            val initialEdgeRight = savedPos?.edgeRight ?: false
            val initialY = (savedPos?.yPx ?: defaultY).coerceIn(minY(ctx), maxY(ctx, ballSizePx))
            val initialX = if (initialEdgeRight) {
                metrics.widthPixels - ballSizePx - edgeMarginPx
            } else {
                edgeMarginPx
            }

            val params = WindowManager.LayoutParams(
                ballSizePx,
                ballSizePx,
                WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
                WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
                    WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN,
                PixelFormat.TRANSLUCENT
            ).apply {
                gravity = Gravity.TOP or Gravity.START
                x = initialX
                y = initialY
                windowAnimations = 0
            }

            container.setOnTouchListener(createDragTouchListener(ctx, params, ballSizePx, edgeMarginPx))

            val wm = ctx.getSystemService(Context.WINDOW_SERVICE) as WindowManager
            wm.addView(container, params)
            windowManager = wm
            ballView = container
            iconView = icon
            layoutParams = params
            this.ballSizePx = ballSizePx
            isShowing = true
            lastRenderedState = null
            updateState(DoubaoVoiceEngineManager.currentSnapshot.state)
            FileLogger.i(TAG, "Floating voice ball shown x=$initialX y=$initialY edgeRight=$initialEdgeRight")
            notifyPositionChanged()
        } catch (error: Exception) {
            FileLogger.e(TAG, "Failed to show floating voice ball", error)
            clearReferences()
        }
    }

    fun hide() {
        if (Looper.myLooper() != Looper.getMainLooper()) {
            handler.post { hide() }
            return
        }
        snapAnimator?.cancel()
        snapAnimator = null
        stopPulse()
        val view = ballView
        if (view != null && view.parent != null) {
            runCatching { windowManager?.removeViewImmediate(view) }
                .onFailure { runCatching { windowManager?.removeView(view) } }
        }
        isShowing = false
        notifyPositionChanged()
        clearReferences()
    }

    fun updateState(state: VoiceSessionState) {
        if (Looper.myLooper() != Looper.getMainLooper()) {
            handler.post { updateState(state) }
            return
        }
        val container = ballView ?: return
        val icon = iconView ?: return
        if (lastRenderedState == state) return
        lastRenderedState = state

        when (state) {
            VoiceSessionState.CONNECTING,
            VoiceSessionState.LISTENING,
            VoiceSessionState.TOOL_EXECUTING -> {
                container.setBackgroundResource(R.drawable.bg_voice_orb_listening)
                icon.setImageResource(R.drawable.nav_voice_assistant_active)
                container.alpha = ACTIVE_ALPHA
                startPulse(container, 1.08f, 950L)
            }
            VoiceSessionState.SPEAKING -> {
                container.setBackgroundResource(R.drawable.bg_voice_orb_speaking)
                icon.setImageResource(R.drawable.nav_voice_assistant_active)
                container.alpha = ACTIVE_ALPHA
                startPulse(container, 1.12f, 520L)
            }
            VoiceSessionState.IDLE,
            VoiceSessionState.ERROR -> {
                container.setBackgroundResource(R.drawable.bg_voice_orb_idle)
                icon.setImageResource(R.drawable.nav_voice_assistant_idle)
                container.alpha = IDLE_ALPHA
                stopPulse()
            }
        }
    }

    private fun createDragTouchListener(
        ctx: Context,
        params: WindowManager.LayoutParams,
        ballSizePx: Int,
        edgeMarginPx: Int
    ): View.OnTouchListener {
        val touchSlop = ViewConfiguration.get(ctx).scaledTouchSlop
        var downRawX = 0f
        var downRawY = 0f
        var startX = 0
        var startY = 0
        var isDragging = false

        return View.OnTouchListener { view, event ->
            val wm = windowManager ?: return@OnTouchListener false
            when (event.actionMasked) {
                MotionEvent.ACTION_DOWN -> {
                    snapAnimator?.cancel()
                    downRawX = event.rawX
                    downRawY = event.rawY
                    startX = params.x
                    startY = params.y
                    isDragging = false
                    view.alpha = ACTIVE_ALPHA
                    true
                }
                MotionEvent.ACTION_MOVE -> {
                    val dx = (event.rawX - downRawX).toInt()
                    val dy = (event.rawY - downRawY).toInt()
                    if (!isDragging && (abs(dx) > touchSlop || abs(dy) > touchSlop)) {
                        isDragging = true
                    }
                    if (isDragging) {
                        val screenWidth = ctx.resources.displayMetrics.widthPixels
                        params.x = (startX + dx).coerceIn(0, (screenWidth - ballSizePx).coerceAtLeast(0))
                        params.y = (startY + dy).coerceIn(minY(ctx), maxY(ctx, ballSizePx))
                        runCatching { wm.updateViewLayout(view, params) }
                        notifyPositionChanged()
                    }
                    true
                }
                MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                    if (!isDragging && event.actionMasked == MotionEvent.ACTION_UP) {
                        FloatVoiceAssistantManager.toggle(ctx)
                    } else if (isDragging) {
                        snapToNearestEdge(ctx, view, params, ballSizePx, edgeMarginPx)
                    } else if (!DoubaoVoiceEngineManager.isSessionActive()) {
                        view.alpha = IDLE_ALPHA
                    }
                    true
                }
                else -> false
            }
        }
    }

    private fun snapToNearestEdge(
        ctx: Context,
        view: View,
        params: WindowManager.LayoutParams,
        ballSizePx: Int,
        edgeMarginPx: Int
    ) {
        val screenWidth = ctx.resources.displayMetrics.widthPixels
        val centerX = params.x + ballSizePx / 2
        val edgeRight = centerX > screenWidth / 2
        val targetX = if (edgeRight) {
            (screenWidth - ballSizePx - edgeMarginPx).coerceAtLeast(0)
        } else {
            edgeMarginPx
        }
        val finalY = params.y.coerceIn(minY(ctx), maxY(ctx, ballSizePx))
        params.y = finalY

        VoiceAssistantConfigStore.saveBallPosition(ctx, edgeRight, finalY)

        snapAnimator?.cancel()
        snapAnimator = ValueAnimator.ofInt(params.x, targetX).apply {
            duration = 220L
            interpolator = DecelerateInterpolator()
            addUpdateListener { animator ->
                val v = ballView ?: return@addUpdateListener
                val wm = windowManager ?: return@addUpdateListener
                params.x = animator.animatedValue as Int
                if (v.parent != null) {
                    runCatching { wm.updateViewLayout(v, params) }
                }
                notifyPositionChanged()
            }
            start()
        }

        if (!DoubaoVoiceEngineManager.isSessionActive()) {
            view.alpha = IDLE_ALPHA
        }
    }

    private fun minY(ctx: Context): Int {
        return (TOP_SAFE_MARGIN_DP * ctx.resources.displayMetrics.density).toInt()
    }

    private fun maxY(ctx: Context, ballSizePx: Int): Int {
        val clearancePx = (NAV_CLEARANCE_DP * ctx.resources.displayMetrics.density).toInt()
        return VoiceOverlayBounds.computeBallMaxY(
            ctx = ctx,
            minYPx = minY(ctx),
            ballSizePx = ballSizePx,
            clearancePx = clearancePx
        )
    }

    private fun startPulse(target: View, scale: Float, durationMs: Long) {
        stopPulse()
        val sx = PropertyValuesHolder.ofFloat(View.SCALE_X, 1f, scale)
        val sy = PropertyValuesHolder.ofFloat(View.SCALE_Y, 1f, scale)
        pulseAnimator = ObjectAnimator.ofPropertyValuesHolder(target, sx, sy).apply {
            duration = durationMs
            repeatMode = ValueAnimator.REVERSE
            repeatCount = ValueAnimator.INFINITE
            interpolator = AccelerateDecelerateInterpolator()
            start()
        }
    }

    private fun stopPulse() {
        pulseAnimator?.cancel()
        pulseAnimator = null
        ballView?.scaleX = 1f
        ballView?.scaleY = 1f
    }

    private fun clearReferences() {
        ballView = null
        iconView = null
        windowManager = null
        layoutParams = null
        lastRenderedState = null
        ballSizePx = 0
    }
}
