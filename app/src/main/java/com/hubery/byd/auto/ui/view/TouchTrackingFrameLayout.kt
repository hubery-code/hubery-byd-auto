package com.hubery.byd.auto.ui.view

import android.content.Context
import android.os.SystemClock
import android.util.AttributeSet
import android.view.MotionEvent
import android.widget.FrameLayout

/**
 * 悬浮面板根容器：在 dispatchTouchEvent 层观测所有触摸交互（不消耗事件、不覆盖子视图 OnTouchListener），
 * 用于精准重置 5 秒无操作自动关闭计时器。
 */
class TouchTrackingFrameLayout @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null,
    defStyleAttr: Int = 0
) : FrameLayout(context, attrs, defStyleAttr) {

    var onUserInteraction: (() -> Unit)? = null

    private var lastMoveNotifyElapsed = 0L

    override fun dispatchTouchEvent(ev: MotionEvent): Boolean {
        when (ev.actionMasked) {
            MotionEvent.ACTION_DOWN,
            MotionEvent.ACTION_POINTER_DOWN,
            MotionEvent.ACTION_UP -> {
                lastMoveNotifyElapsed = SystemClock.elapsedRealtime()
                onUserInteraction?.invoke()
            }
            MotionEvent.ACTION_MOVE -> {
                val now = SystemClock.elapsedRealtime()
                if (now - lastMoveNotifyElapsed >= MOVE_NOTIFY_THROTTLE_MS) {
                    lastMoveNotifyElapsed = now
                    onUserInteraction?.invoke()
                }
            }
        }
        return super.dispatchTouchEvent(ev)
    }

    private companion object {
        private const val MOVE_NOTIFY_THROTTLE_MS = 250L
    }
}
